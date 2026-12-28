package com.example.pdf

import android.graphics.Color
import android.graphics.RectF
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.StringWriter
import kotlin.math.max
import kotlin.math.min

/**
 * Turunan PDFTextStripper untuk mengekstrak setiap baris/blok teks yang sudah ada di halaman PDF
 * lengkap dengan isi teks, koordinat RectF (PDF point), nama font asli, ukuran font asli (fontSizeInPt),
 * dan warna teks asli dari graphics state (RGB/Gray/CMYK jika tersedia).
 */
class TextBlockFinder(
    private val pageIndex: Int
) : PDFTextStripper() {

    private val blocks = mutableListOf<DetectedTextBlock>()
    private val colorByPosition = java.util.IdentityHashMap<TextPosition, Int>()

    private var currentMediaBox: PDRectangle = PDRectangle.A4
    private var currentCropBox: PDRectangle = PDRectangle.A4
    private var currentRotation: Int = 0

    init {
        sortByPosition = true
        suppressDuplicateOverlappingText = false
    }

    fun findTextBlocks(document: PDDocument, page: PDPage): List<DetectedTextBlock> {
        blocks.clear()
        colorByPosition.clear()

        currentMediaBox = page.mediaBox ?: PDRectangle.A4
        currentCropBox = page.cropBox ?: currentMediaBox
        currentRotation = ((page.rotation % 360) + 360) % 360

        startPage = pageIndex + 1
        endPage = pageIndex + 1

        // Jalankan ekstraksi tanpa memodifikasi dokumen asli
        runCatching {
            val writer = StringWriter()
            writeText(document, writer)
        }

        return blocks.toList()
    }

    override fun processTextPosition(text: TextPosition) {
        // Tangkap warna teks aktual langsung dari graphicsState saat glyph diproses
        val argb = runCatching {
            val pdColor = graphicsState.nonStrokingColor ?: return@runCatching DEFAULT_TEXT_COLOR
            val cs = pdColor.colorSpace ?: return@runCatching DEFAULT_TEXT_COLOR
            val rgb = cs.toRGB(pdColor.components)
            if (rgb != null && rgb.size >= 3) {
                val r = (rgb[0].coerceIn(0f, 1f) * 255f).toInt()
                val g = (rgb[1].coerceIn(0f, 1f) * 255f).toInt()
                val b = (rgb[2].coerceIn(0f, 1f) * 255f).toInt()
                Color.rgb(r, g, b)
            } else {
                DEFAULT_TEXT_COLOR
            }
        }.getOrDefault(DEFAULT_TEXT_COLOR)

        colorByPosition[text] = argb
        super.processTextPosition(text)
    }

    override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
        val rawText = text?.trimEnd('\r', '\n') ?: return
        if (rawText.isBlank() || textPositions.isNullOrEmpty()) return

        // Pecah jika dalam satu string ada celah horizontal sangat besar (misal 2 kolom terpisah)
        val segments = splitIntoLogicalSegments(textPositions)
        segments.forEach { segPositions ->
            val segText = buildSegmentText(segPositions)
            if (segText.isBlank()) return@forEach

            val rectTopLeftDisplay = computeDisplayTopLeftRect(segPositions)
            val displayW = if (currentRotation == 90 || currentRotation == 270) {
                currentMediaBox.height
            } else {
                currentMediaBox.width
            }.coerceAtLeast(1f)
            val displayH = if (currentRotation == 90 || currentRotation == 270) {
                currentMediaBox.width
            } else {
                currentMediaBox.height
            }.coerceAtLeast(1f)

            val normRect = RectF(
                (rectTopLeftDisplay.left / displayW).coerceIn(0f, 1f),
                (rectTopLeftDisplay.top / displayH).coerceIn(0f, 1f),
                (rectTopLeftDisplay.right / displayW).coerceIn(0f, 1f),
                (rectTopLeftDisplay.bottom / displayH).coerceIn(0f, 1f)
            )
            if (normRect.width() <= 0.002f || normRect.height() <= 0.002f) return@forEach

            // Hitung bounding box dalam ruang PDF asli (origin kiri-bawah dalam point)
            val pdfRect = RectF(
                rectTopLeftDisplay.left + currentMediaBox.lowerLeftX,
                currentMediaBox.upperRightY - rectTopLeftDisplay.bottom,
                rectTopLeftDisplay.right + currentMediaBox.lowerLeftX,
                currentMediaBox.upperRightY - rectTopLeftDisplay.top
            )

            // Ambil font & ukuran font dominan (berdasarkan jumlah karakter non-spasi)
            val nonSpacePositions = segPositions.filter { !it.unicode.isNullOrBlank() }
                .ifEmpty { segPositions }

            val dominantFontName = nonSpacePositions
                .mapNotNull { it.font?.name }
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
                .orEmpty()

            val dominantFontSize = nonSpacePositions
                .map { resolveEffectiveFontSizePt(it) }
                .filter { it > 0.5f }
                .sorted()
                .let { sorted ->
                    if (sorted.isEmpty()) 12f else sorted[sorted.size / 2]
                }

            val dominantColor = nonSpacePositions
                .map { colorByPosition[it] ?: DEFAULT_TEXT_COLOR }
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
                ?: DEFAULT_TEXT_COLOR

            // Baseline y dalam koordinat ruang tampil kiri-atas (PDF points)
            val baselineYDisp = nonSpacePositions
                .map { it.yDirAdj }
                .average()
                .toFloat()

            val cleanName = cleanPdfFontName(dominantFontName)
            val blockId = "tb_p${pageIndex}_${blocks.size}_${segText.hashCode()}"

            blocks.add(
                DetectedTextBlock(
                    id = blockId,
                    pageIndex = pageIndex,
                    text = segText,
                    pdfBounds = pdfRect,
                    displayBoundsPt = rectTopLeftDisplay,
                    normalizedBounds = normRect,
                    baselineXPt = rectTopLeftDisplay.left,
                    baselineYPt = baselineYDisp,
                    fontSizeInPt = dominantFontSize,
                    rawFontName = dominantFontName,
                    cleanFontName = cleanName,
                    colorArgb = dominantColor
                )
            )
        }
    }

    private fun splitIntoLogicalSegments(positions: List<TextPosition>): List<List<TextPosition>> {
        val result = mutableListOf<List<TextPosition>>()
        var current = mutableListOf<TextPosition>()
        for (tp in positions) {
            if (current.isEmpty()) {
                current.add(tp)
                continue
            }
            val prev = current.last()
            val gap = tp.xDirAdj - (prev.xDirAdj + prev.widthDirAdj)
            val charSize = max(resolveEffectiveFontSizePt(prev), 6f)
            // Pecah blok hanya jika jarak horizontal jauh (lebih dari 2.5x ukuran font)
            if (gap > charSize * 2.5f) {
                if (current.any { !it.unicode.isNullOrBlank() }) {
                    result.add(current)
                }
                current = mutableListOf(tp)
            } else {
                current.add(tp)
            }
        }
        if (current.any { !it.unicode.isNullOrBlank() }) {
            result.add(current)
        }
        return result
    }

    private fun buildSegmentText(positions: List<TextPosition>): String {
        val sb = StringBuilder()
        var prev: TextPosition? = null
        for (tp in positions) {
            val ch = tp.unicode ?: continue
            if (prev != null) {
                val gap = tp.xDirAdj - (prev.xDirAdj + prev.widthDirAdj)
                val spaceThreshold = max(prev.widthOfSpace * 0.45f, resolveEffectiveFontSizePt(prev) * 0.22f)
                if (gap > spaceThreshold && !sb.endsWith(" ") && !ch.startsWith(" ")) {
                    sb.append(' ')
                }
            }
            sb.append(ch)
            prev = tp
        }
        return sb.toString().trim()
    }

    private fun computeDisplayTopLeftRect(positions: List<TextPosition>): RectF {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE

        for (tp in positions) {
            if (tp.unicode.isNullOrBlank()) continue
            val fontSize = resolveEffectiveFontSizePt(tp)
            val x0 = tp.xDirAdj
            val x1 = tp.xDirAdj + tp.widthDirAdj
            // yDirAdj adalah posisi baseline dari atas halaman tampil
            val glyphTop = tp.yDirAdj - max(tp.heightDir * 1.15f, fontSize * 0.88f)
            val glyphBottom = tp.yDirAdj + fontSize * 0.24f

            minX = min(minX, x0)
            maxX = max(maxX, x1)
            minY = min(minY, glyphTop)
            maxY = max(maxY, glyphBottom)
        }

        if (minX == Float.MAX_VALUE) {
            val first = positions.first()
            return RectF(first.xDirAdj, first.yDirAdj - 12f, first.xDirAdj + 20f, first.yDirAdj + 4f)
        }
        return RectF(minX, minY, maxX, maxY)
    }

    private fun resolveEffectiveFontSizePt(tp: TextPosition): Float {
        val raw = tp.fontSizeInPt
        if (raw > 0.5f && raw < 400f) return raw
        val fallback = tp.heightDir
        return if (fallback > 0.5f) fallback * 1.15f else 12f
    }

    companion object {
        private val DEFAULT_TEXT_COLOR = Color.rgb(16, 21, 34)
        private val SUBSET_PREFIX_REGEX = Regex("^[A-Z]{6}\\+")

        /**
         * Membersihkan prefix subset PDF (misal "ABCDEF+Arial-BoldMT" -> "Arial-BoldMT").
         */
        fun cleanPdfFontName(rawName: String): String {
            if (rawName.isBlank()) return ""
            return rawName.replace(SUBSET_PREFIX_REGEX, "").trim()
        }
    }
}
