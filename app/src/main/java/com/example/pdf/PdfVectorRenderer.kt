package com.example.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import com.example.fonts.FontManager
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix as PdfMatrix
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Mesin render vektor murni untuk PDFBox-Android (tanpa rasterisasi):
 * - Bold / Italic asli maupun synthetic (FILL_STROKE + skew matrix)
 * - Alignment: LEFT, CENTER, RIGHT, JUSTIFY (dihitung dari font.getStringWidth)
 * - Garis Bawah Solid, Garis Bawah Patah-Patah (4,3), Coret Tengah (Strikethrough)
 * - Stabilo / Highlight Marker semi-transparan via PDExtendedGraphicsState (alpha = 0.35f)
 * - Objek Vektor: Garis, Panah segitiga vektor, Kotak/Persegi, Lingkaran/Oval Bezier
 * - Grid / Tabel vektor dengan isi teks berformat maupun gambar center-crop lossless
 */
object PdfVectorRenderer {

    private const val CIRCLE_KAPPA = 0.5522848f

    data class FormattedTextSpec(
        val text: String,
        val baseX: Float,
        val baselineY: Float,
        val fontSizePt: Float,
        val colorArgb: Int,
        val fontId: String,
        val isBold: Boolean,
        val isItalic: Boolean,
        val alignment: TextAlignMode,
        val underlineStyle: UnderlineStyle,
        val isStrikethrough: Boolean,
        val highlightColorArgb: Int?,
        val boxWidthPt: Float = 0f
    )

    fun drawFormattedTextBlock(
        cs: PDPageContentStream,
        spec: FormattedTextSpec,
        fontManager: FontManager,
        resolvePdfFont: (String) -> PDFont
    ) {
        if (spec.text.isBlank()) return

        val styled = fontManager.resolveStyledFont(spec.fontId, spec.isBold, spec.isItalic)
        val pdfFont = resolvePdfFont(styled.resolvedFontId)
        val fontSize = spec.fontSizePt.coerceIn(5f, 180f)
        val lineHeight = fontSize * 1.24f

        val rawLines = spec.text.split("\n")
        val measuredLines = rawLines.map { raw ->
            val sanitized = sanitizeTextForFont(raw, pdfFont)
            val width = measureTextWidthPt(sanitized, pdfFont, fontSize)
            sanitized to width
        }

        val maxMeasuredWidth = measuredLines.maxOfOrNull { it.second } ?: 0f
        val effectiveBoxW = if (spec.boxWidthPt > maxMeasuredWidth) spec.boxWidthPt else maxMeasuredWidth

        measuredLines.forEachIndexed { idx, (lineText, lineWidth) ->
            if (lineText.isEmpty()) return@forEachIndexed
            val lineY = spec.baselineY - idx * lineHeight

            val lineX = when (spec.alignment) {
                TextAlignMode.LEFT, TextAlignMode.JUSTIFY -> spec.baseX
                TextAlignMode.CENTER -> spec.baseX + (effectiveBoxW - lineWidth) / 2f
                TextAlignMode.RIGHT -> spec.baseX + (effectiveBoxW - lineWidth)
            }

            val words = lineText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val shouldJustify = spec.alignment == TextAlignMode.JUSTIFY &&
                idx < measuredLines.lastIndex &&
                words.size > 1 &&
                effectiveBoxW > lineWidth + 1f
            val drawnWidth = if (shouldJustify) effectiveBoxW else lineWidth

            // 1. Efek Stabilo / Highlight Marker semi-transparan di belakang teks (alpha = 0.35f)
            spec.highlightColorArgb?.let { hlArgb ->
                cs.saveGraphicsState()
                val gs = PDExtendedGraphicsState().apply {
                    nonStrokingAlphaConstant = 0.35f
                }
                cs.setGraphicsStateParameters(gs)
                cs.setNonStrokingColor(
                    Color.red(hlArgb),
                    Color.green(hlArgb),
                    Color.blue(hlArgb)
                )
                val padX = 1.6f
                cs.addRect(
                    lineX - padX,
                    lineY - fontSize * 0.22f,
                    drawnWidth + padX * 2f,
                    fontSize * 1.12f
                )
                cs.fill()
                cs.restoreGraphicsState()
            }

            // 2. Render teks vektor transparan (mendukung synthetic bold & italic jika varian fisik tidak ada)
            val r = Color.red(spec.colorArgb)
            val g = Color.green(spec.colorArgb)
            val b = Color.blue(spec.colorArgb)

            cs.saveGraphicsState()
            cs.beginText()
            cs.setFont(pdfFont, fontSize)
            cs.setNonStrokingColor(r, g, b)

            if (styled.syntheticBold) {
                cs.setRenderingMode(RenderingMode.FILL_STROKE)
                cs.setLineWidth((fontSize * 0.032f).coerceAtLeast(0.25f))
                cs.setStrokingColor(r, g, b)
            } else {
                cs.setRenderingMode(RenderingMode.FILL)
            }

            if (styled.syntheticItalic) {
                // Shear/skew matrix horizontal 0.21 (~12 derajat) untuk italic sintetis
                cs.setTextMatrix(PdfMatrix(1f, 0f, 0.21f, 1f, lineX, lineY))
            } else {
                cs.newLineAtOffset(lineX, lineY)
            }

            if (shouldJustify) {
                val extraPerSpace = (effectiveBoxW - lineWidth) / (words.size - 1)
                cs.setWordSpacing(extraPerSpace)
                runCatching { cs.showText(words.joinToString(" ")) }
                cs.setWordSpacing(0f)
            } else {
                runCatching { cs.showText(lineText) }
            }
            cs.endText()
            cs.restoreGraphicsState()

            // 3. Garis Bawah Lurus / Patah-Patah (lebar otomatis mengikuti panjang teks)
            if (spec.underlineStyle != UnderlineStyle.NONE && drawnWidth > 0.5f) {
                val ulY = lineY - fontSize * 0.14f
                val strokeW = (fontSize * 0.068f).coerceIn(0.6f, 3.2f)
                cs.saveGraphicsState()
                cs.setStrokingColor(r, g, b)
                cs.setLineWidth(strokeW)
                if (spec.underlineStyle == UnderlineStyle.DASHED) {
                    cs.setLineDashPattern(floatArrayOf(4f, 3f), 0f)
                } else {
                    cs.setLineDashPattern(floatArrayOf(), 0f)
                }
                cs.moveTo(lineX, ulY)
                cs.lineTo(lineX + drawnWidth, ulY)
                cs.stroke()
                cs.restoreGraphicsState()
            }

            // 4. Coret Tengah (Strikethrough)
            if (spec.isStrikethrough && drawnWidth > 0.5f) {
                val stY = lineY + fontSize * 0.29f
                val strokeW = (fontSize * 0.065f).coerceIn(0.6f, 3.0f)
                cs.saveGraphicsState()
                cs.setStrokingColor(r, g, b)
                cs.setLineWidth(strokeW)
                cs.setLineDashPattern(floatArrayOf(), 0f)
                cs.moveTo(lineX, stY)
                cs.lineTo(lineX + drawnWidth, stY)
                cs.stroke()
                cs.restoreGraphicsState()
            }
        }
    }

    fun drawShapeElement(
        cs: PDPageContentStream,
        shape: ShapeElement,
        displayW: Float,
        displayH: Float
    ) {
        val x1 = shape.normX * displayW
        val y1Top = shape.normY * displayH
        val w = shape.normWidth * displayW
        val h = shape.normHeight * displayH
        val x2 = x1 + w
        val y2Top = y1Top + h

        val y1Pdf = displayH - y1Top
        val y2Pdf = displayH - y2Top
        val strokeW = shape.strokeWidthPt.coerceIn(0.5f, 24f)

        val sr = Color.red(shape.strokeColorArgb)
        val sg = Color.green(shape.strokeColorArgb)
        val sb = Color.blue(shape.strokeColorArgb)

        cs.saveGraphicsState()
        cs.setLineWidth(strokeW)
        cs.setStrokingColor(sr, sg, sb)
        if (shape.isDashed) {
            cs.setLineDashPattern(floatArrayOf(6f, 4f), 0f)
        } else {
            cs.setLineDashPattern(floatArrayOf(), 0f)
        }

        when (shape.type) {
            ShapeType.LINE -> {
                cs.moveTo(x1, y1Pdf)
                cs.lineTo(x2, y2Pdf)
                cs.stroke()
            }

            ShapeType.ARROW -> {
                val dx = x2 - x1
                val dy = y2Pdf - y1Pdf
                val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
                val ux = dx / len
                val uy = dy / len
                val headLen = (strokeW * 4.5f + 7f).coerceAtMost(len * 0.5f)
                val headHalfW = headLen * 0.48f

                // Shaft ends slightly inside arrowhead base so tip stays sharp
                val shaftEndX = x2 - ux * (headLen * 0.72f)
                val shaftEndY = y2Pdf - uy * (headLen * 0.72f)

                cs.moveTo(x1, y1Pdf)
                cs.lineTo(shaftEndX, shaftEndY)
                cs.stroke()

                // Pure vector filled triangle arrowhead
                val baseX = x2 - ux * headLen
                val baseY = y2Pdf - uy * headLen
                val leftX = baseX - uy * headHalfW
                val leftY = baseY + ux * headHalfW
                val rightX = baseX + uy * headHalfW
                val rightY = baseY - ux * headHalfW

                cs.setLineDashPattern(floatArrayOf(), 0f)
                cs.setNonStrokingColor(sr, sg, sb)
                cs.moveTo(x2, y2Pdf)
                cs.lineTo(leftX, leftY)
                cs.lineTo(rightX, rightY)
                cs.closePath()
                cs.fill()
            }

            ShapeType.RECTANGLE -> {
                val left = minOf(x1, x2)
                val bottom = minOf(y1Pdf, y2Pdf)
                val rw = abs(w).coerceAtLeast(1f)
                val rh = abs(h).coerceAtLeast(1f)

                shape.fillColorArgb?.let { fillArgb ->
                    cs.setNonStrokingColor(
                        Color.red(fillArgb),
                        Color.green(fillArgb),
                        Color.blue(fillArgb)
                    )
                    cs.addRect(left, bottom, rw, rh)
                    cs.fill()
                }
                cs.addRect(left, bottom, rw, rh)
                cs.stroke()
            }

            ShapeType.OVAL -> {
                val left = minOf(x1, x2)
                val bottom = minOf(y1Pdf, y2Pdf)
                val rw = abs(w).coerceAtLeast(2f)
                val rh = abs(h).coerceAtLeast(2f)
                val rx = rw / 2f
                val ry = rh / 2f
                val cx = left + rx
                val cy = bottom + ry
                val ox = rx * CIRCLE_KAPPA
                val oy = ry * CIRCLE_KAPPA

                if (shape.fillColorArgb != null) {
                    val fillArgb = shape.fillColorArgb
                    cs.setNonStrokingColor(
                        Color.red(fillArgb),
                        Color.green(fillArgb),
                        Color.blue(fillArgb)
                    )
                    appendOvalPath(cs, cx, cy, rx, ry, ox, oy)
                    cs.fill()
                }
                appendOvalPath(cs, cx, cy, rx, ry, ox, oy)
                cs.stroke()
            }
        }
        cs.restoreGraphicsState()
    }

    private fun appendOvalPath(
        cs: PDPageContentStream,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        ox: Float,
        oy: Float
    ) {
        cs.moveTo(cx - rx, cy)
        cs.curveTo(cx - rx, cy + oy, cx - ox, cy + ry, cx, cy + ry)
        cs.curveTo(cx + ox, cy + ry, cx + rx, cy + oy, cx + rx, cy)
        cs.curveTo(cx + rx, cy - oy, cx + ox, cy - ry, cx, cy - ry)
        cs.curveTo(cx - ox, cy - ry, cx - rx, cy - oy, cx - rx, cy)
        cs.closePath()
    }

    /**
     * Menggambar Grid / Tabel vektor murni: fill header/sel -> gambar sel -> teks sel berformat -> border vektor.
     */
    fun drawTableElement(
        doc: PDDocument,
        cs: PDPageContentStream,
        table: TableElement,
        displayW: Float,
        displayH: Float,
        fontManager: FontManager,
        resolvePdfFont: (String) -> PDFont
    ) {
        if (table.rowCount <= 0 || table.colCount <= 0) return

        val startX = table.normX * displayW
        val startTopY = table.normY * displayH
        val totalW = table.totalWidthPt
        val totalH = table.totalHeightPt

        // Hitung offset kumulatif tiap kolom & baris
        val colOffsets = mutableListOf(0f)
        table.columnWidthsPt.forEach { w -> colOffsets.add(colOffsets.last() + w) }

        val rowOffsets = mutableListOf(0f)
        table.rowHeightsPt.forEach { h -> rowOffsets.add(rowOffsets.last() + h) }

        // 1. Background fill header / sel (jika ada)
        for (r in 0 until table.rowCount) {
            for (c in 0 until table.colCount) {
                val cell = table.cellAt(r, c)
                val fillColor = cell.backgroundColorArgb
                    ?: if (table.hasHeader && r == 0) table.headerBgColorArgb else null
                if (fillColor != null) {
                    val cellX = startX + colOffsets[c]
                    val cellW = table.columnWidthsPt[c]
                    val cellH = table.rowHeightsPt[r]
                    val cellBottomY = displayH - (startTopY + rowOffsets[r] + cellH)
                    cs.saveGraphicsState()
                    cs.setNonStrokingColor(
                        Color.red(fillColor),
                        Color.green(fillColor),
                        Color.blue(fillColor)
                    )
                    cs.addRect(cellX, cellBottomY, cellW, cellH)
                    cs.fill()
                    cs.restoreGraphicsState()
                }
            }
        }

        // 2. Konten tiap sel (Gambar center-crop lossless atau Teks vektor berformat lengkap)
        for (r in 0 until table.rowCount) {
            for (c in 0 until table.colCount) {
                val cell = table.cellAt(r, c)
                val cellX = startX + colOffsets[c]
                val cellW = table.columnWidthsPt[c]
                val cellH = table.rowHeightsPt[r]
                val cellTopY = startTopY + rowOffsets[r]
                val cellBottomY = displayH - (cellTopY + cellH)

                val imgPath = cell.imageFilePath
                if (!imgPath.isNullOrBlank()) {
                    val imgFile = File(imgPath)
                    if (imgFile.exists()) {
                        val pad = 1.5f
                        val drawW = (cellW - pad * 2f).coerceAtLeast(2f)
                        val drawH = (cellH - pad * 2f).coerceAtLeast(2f)
                        val pdImage = createOptimalCellPdfImage(doc, imgFile, cell.imageIsDirectJpeg, drawW / drawH)
                        if (pdImage != null) {
                            cs.drawImage(pdImage, cellX + pad, cellBottomY + pad, drawW, drawH)
                        }
                    }
                } else if (cell.text.isNotBlank()) {
                    val padX = 4f
                    val availW = (cellW - padX * 2f).coerceAtLeast(6f)
                    val fontSize = cell.fontSizePt.coerceIn(5f, 48f)
                    val linesCount = cell.text.split("\n").size
                    val textBlockH = linesCount * fontSize * 1.15f
                    val firstBaselineTopOffset = max(fontSize * 0.92f, (cellH - textBlockH) / 2f + fontSize * 0.78f)
                    val baselinePdfY = displayH - (cellTopY + firstBaselineTopOffset)

                    drawFormattedTextBlock(
                        cs = cs,
                        spec = FormattedTextSpec(
                            text = cell.text,
                            baseX = cellX + padX,
                            baselineY = baselinePdfY,
                            fontSizePt = fontSize,
                            colorArgb = cell.colorArgb,
                            fontId = cell.fontId,
                            isBold = cell.isBold || (table.hasHeader && r == 0),
                            isItalic = cell.isItalic,
                            alignment = cell.alignment,
                            underlineStyle = cell.underlineStyle,
                            isStrikethrough = cell.isStrikethrough,
                            highlightColorArgb = cell.highlightColorArgb,
                            boxWidthPt = availW
                        ),
                        fontManager = fontManager,
                        resolvePdfFont = resolvePdfFont
                    )
                }
            }
        }

        // 3. Garis grid/border vektor murni (tajam di semua tingkat zoom)
        cs.saveGraphicsState()
        cs.setLineDashPattern(floatArrayOf(), 0f)
        cs.setLineWidth(table.borderWidthPt.coerceIn(0.4f, 6f))
        cs.setStrokingColor(
            Color.red(table.borderColorArgb),
            Color.green(table.borderColorArgb),
            Color.blue(table.borderColorArgb)
        )

        // Garis horizontal
        for (r in 0..table.rowCount) {
            val yPdf = displayH - (startTopY + rowOffsets[r])
            cs.moveTo(startX, yPdf)
            cs.lineTo(startX + totalW, yPdf)
            cs.stroke()
        }
        // Garis vertikal
        for (c in 0..table.colCount) {
            val xPdf = startX + colOffsets[c]
            val topPdf = displayH - startTopY
            val bottomPdf = displayH - (startTopY + totalH)
            cs.moveTo(xPdf, topPdf)
            cs.lineTo(xPdf, bottomPdf)
            cs.stroke()
        }
        cs.restoreGraphicsState()
    }

    private fun createOptimalCellPdfImage(
        doc: PDDocument,
        file: File,
        isDirectJpeg: Boolean,
        targetAspect: Float
    ): PDImageXObject? {
        return runCatching {
            if (isDirectJpeg) {
                FileInputStream(file).use { JPEGFactory.createFromStream(doc, it) }
            } else {
                val opts = BitmapFactory.Options().apply {
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
                val exifDeg = readExifDeg(file)
                val oriented = if (exifDeg != 0) {
                    val m = Matrix().apply { postRotate(exifDeg.toFloat()) }
                    Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also {
                        if (it !== raw) raw.recycle()
                    }
                } else raw

                val cropped = centerCrop(oriented, targetAspect.coerceAtLeast(0.05f))
                try {
                    LosslessFactory.createFromImage(doc, cropped)
                } finally {
                    if (cropped !== oriented) cropped.recycle()
                    oriented.recycle()
                }
            }
        }.getOrNull()
    }

    private fun centerCrop(source: Bitmap, targetAspect: Float): Bitmap {
        val srcW = source.width
        val srcH = source.height
        val srcAspect = srcW.toFloat() / srcH.toFloat()
        val cropW: Int
        val cropH: Int
        if (srcAspect > targetAspect) {
            cropH = srcH
            cropW = (srcH * targetAspect).roundToInt().coerceIn(1, srcW)
        } else {
            cropW = srcW
            cropH = (srcW / targetAspect).roundToInt().coerceIn(1, srcH)
        }
        val x = ((srcW - cropW) / 2).coerceAtLeast(0)
        val y = ((srcH - cropH) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(source, x, y, cropW, cropH)
    }

    private fun readExifDeg(file: File): Int {
        return runCatching {
            val exif = ExifInterface(ByteArrayInputStream(file.readBytes()))
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        }.getOrDefault(0)
    }

    fun measureTextWidthPt(text: String, font: PDFont, fontSizePt: Float): Float {
        if (text.isEmpty()) return 0f
        return runCatching { (font.getStringWidth(text) / 1000f) * fontSizePt }
            .getOrDefault(text.length * fontSizePt * 0.52f)
    }

    fun sanitizeTextForFont(text: String, font: PDFont): String {
        if (font is PDType0Font) return text
        val sb = StringBuilder(text.length)
        for (ch in text) {
            sb.append(if (ch.code in 32..255) ch else '?')
        }
        return sb.toString()
    }
}
