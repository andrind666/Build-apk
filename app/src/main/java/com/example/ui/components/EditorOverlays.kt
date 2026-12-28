package com.example.ui.components

import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.fonts.FontManager
import com.example.pdf.DetectedTextBlock
import com.example.pdf.ShapeElement
import com.example.pdf.ShapeType
import com.example.pdf.TableElement
import com.example.pdf.TextAlignMode
import com.example.pdf.TextOverlayEdit
import com.example.pdf.UnderlineStyle
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class AlignmentGuides(
    val verticalGuideNorms: List<Float> = emptyList(),
    val horizontalGuideNorms: List<Float> = emptyList()
)

/**
 * Hitung garis bantu putus-putus (Snap/Alignment Guides) saat elemen dipilih atau digeser
 * bila sejajar (toleransi <= 4 pt) dengan pusat halaman atau tepi teks/objek/tabel lain.
 */
fun computeAlignmentGuides(
    targetLeftPt: Float,
    targetTopPt: Float,
    targetWidthPt: Float,
    targetHeightPt: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
    activeId: String,
    textBlocks: List<DetectedTextBlock>,
    textEdits: List<TextOverlayEdit>,
    shapes: List<ShapeElement>,
    tables: List<TableElement>
): AlignmentGuides {
    val tol = 4f
    val vCandidates = mutableListOf(pageWidthPt / 2f)
    val hCandidates = mutableListOf(pageHeightPt / 2f)

    textBlocks.forEach { b ->
        vCandidates.add(b.displayBoundsPt.left)
        vCandidates.add(b.displayBoundsPt.centerX())
        vCandidates.add(b.displayBoundsPt.right)
        hCandidates.add(b.displayBoundsPt.top)
        hCandidates.add(b.baselineYPt)
    }
    textEdits.forEach { t ->
        if (t.id != activeId) {
            val l = t.normalizedX * pageWidthPt
            val tp = t.normalizedY * pageHeightPt
            vCandidates.add(l)
            hCandidates.add(tp)
        }
    }
    shapes.forEach { s ->
        if (s.id != activeId) {
            val l = min(s.normX, s.normX + s.normWidth) * pageWidthPt
            val r = max(s.normX, s.normX + s.normWidth) * pageWidthPt
            val tp = min(s.normY, s.normY + s.normHeight) * pageHeightPt
            vCandidates.add(l)
            vCandidates.add((l + r) / 2f)
            vCandidates.add(r)
            hCandidates.add(tp)
        }
    }
    tables.forEach { tbl ->
        if (tbl.id != activeId) {
            val l = tbl.normX * pageWidthPt
            val r = l + tbl.totalWidthPt
            val tp = tbl.normY * pageHeightPt
            vCandidates.add(l)
            vCandidates.add((l + r) / 2f)
            vCandidates.add(r)
            hCandidates.add(tp)
        }
    }

    val targetXs = listOf(targetLeftPt, targetLeftPt + targetWidthPt / 2f, targetLeftPt + targetWidthPt)
    val targetYs = listOf(targetTopPt, targetTopPt + targetHeightPt / 2f, targetTopPt + targetHeightPt)

    val matchedV = mutableSetOf<Float>()
    targetXs.forEach { tx ->
        vCandidates.forEach { cx ->
            if (abs(tx - cx) <= tol) {
                matchedV.add((cx / pageWidthPt).coerceIn(0f, 1f))
            }
        }
    }

    val matchedH = mutableSetOf<Float>()
    targetYs.forEach { ty ->
        hCandidates.forEach { cy ->
            if (abs(ty - cy) <= tol) {
                matchedH.add((cy / pageHeightPt).coerceIn(0f, 1f))
            }
        }
    }

    return AlignmentGuides(
        verticalGuideNorms = matchedV.toList().take(3),
        horizontalGuideNorms = matchedH.toList().take(3)
    )
}

@Composable
fun AlignmentGuidesCanvas(
    guides: AlignmentGuides,
    modifier: Modifier = Modifier
) {
    if (guides.verticalGuideNorms.isEmpty() && guides.horizontalGuideNorms.isEmpty()) return
    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }

    Canvas(modifier = modifier.fillMaxSize()) {
        guides.verticalGuideNorms.forEach { nx ->
            val x = nx * size.width
            drawLine(
                color = Color(0xFFE11D48).copy(alpha = 0.85f),
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = dash
            )
        }
        guides.horizontalGuideNorms.forEach { ny ->
            val y = ny * size.height
            drawLine(
                color = Color(0xFF2563EB).copy(alpha = 0.85f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = dash
            )
        }
    }
}

@Composable
fun FormattedTextOverlayItem(
    textItem: TextOverlayEdit,
    isSelected: Boolean,
    isInteractive: Boolean,
    selectionColor: Color,
    fontManager: FontManager,
    fittedPageWidthPx: Float,
    fittedPageHeightPx: Float,
    realPdfW: Float,
    zoomScale: Float,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onMove: (Float, Float) -> Unit,
    onDragActiveChange: (Boolean) -> Unit
) {
    val density = LocalDensity.current
    val typeface = remember(textItem.fontId, textItem.isBold, textItem.isItalic) {
        val base = fontManager.getTypeface(textItem.fontId)
        val style = when {
            textItem.isBold && textItem.isItalic -> Typeface.BOLD_ITALIC
            textItem.isBold -> Typeface.BOLD
            textItem.isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        Typeface.create(base, style)
    }
    val textFontFamily = remember(typeface) { FontFamily(typeface) }
    val scaledFontSp = with(density) {
        val pxOnPage = (textItem.fontSizePt / realPdfW) * fittedPageWidthPx
        (pxOnPage / fontScale).coerceIn(7f, 96f).toSp()
    }
    val offsetX = (textItem.normalizedX * fittedPageWidthPx).roundToInt()
    val offsetY = (textItem.normalizedY * fittedPageHeightPx).roundToInt()

    val dashPath = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }
    val hlColor = textItem.highlightColorArgb?.let { Color(it).copy(alpha = 0.35f) }
    val inkColor = Color(textItem.colorArgb)
    val decoration = when {
        textItem.isStrikethrough && textItem.underlineStyle == UnderlineStyle.SOLID ->
            TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
        textItem.isStrikethrough -> TextDecoration.LineThrough
        textItem.underlineStyle == UnderlineStyle.SOLID -> TextDecoration.Underline
        else -> TextDecoration.None
    }
    val composeAlign = when (textItem.alignment) {
        TextAlignMode.LEFT -> TextAlign.Start
        TextAlignMode.CENTER -> TextAlign.Center
        TextAlignMode.RIGHT -> TextAlign.End
        TextAlignMode.JUSTIFY -> TextAlign.Justify
    }

    Box(
        modifier = Modifier
            .offset { IntOffset(offsetX, offsetY) }
            .then(
                if (isInteractive) {
                    Modifier
                        .pointerInput(textItem.id, fittedPageWidthPx, fittedPageHeightPx) {
                            detectTapGestures(
                                onTap = { onSelect() },
                                onDoubleTap = { onEdit() }
                            )
                        }
                        .pointerInput(textItem.id, fittedPageWidthPx, fittedPageHeightPx, zoomScale) {
                            detectDragGestures(
                                onDragStart = {
                                    onSelect()
                                    onDragActiveChange(true)
                                },
                                onDragEnd = { onDragActiveChange(false) },
                                onDragCancel = { onDragActiveChange(false) },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dx = dragAmount.x / fittedPageWidthPx.coerceAtLeast(1f)
                                    val dy = dragAmount.y / fittedPageHeightPx.coerceAtLeast(1f)
                                    onMove(textItem.normalizedX + dx, textItem.normalizedY + dy)
                                }
                            )
                        }
                } else Modifier
            )
            .then(
                if (isSelected) {
                    Modifier.border(1.5.dp, selectionColor, RoundedCornerShape(3.dp))
                } else Modifier
            )
            .padding(horizontal = 2.dp, vertical = 1.dp)
    ) {
        Text(
            text = textItem.text,
            fontFamily = textFontFamily,
            fontWeight = if (textItem.isBold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (textItem.isItalic) FontStyle.Italic else FontStyle.Normal,
            textAlign = composeAlign,
            textDecoration = decoration,
            fontSize = scaledFontSp,
            lineHeight = scaledFontSp * 1.22f,
            color = inkColor,
            modifier = Modifier
                .then(
                    if (hlColor != null) {
                        Modifier.background(hlColor, RoundedCornerShape(2.dp))
                    } else Modifier
                )
                .drawBehind {
                    if (textItem.underlineStyle == UnderlineStyle.DASHED) {
                        drawLine(
                            color = inkColor,
                            start = Offset(0f, size.height + 1.dp.toPx()),
                            end = Offset(size.width, size.height + 1.dp.toPx()),
                            strokeWidth = 1.4.dp.toPx(),
                            pathEffect = dashPath
                        )
                    }
                }
                .padding(horizontal = if (hlColor != null) 2.dp else 0.dp)
        )
    }
}

@Composable
fun ShapeOverlayItem(
    shape: ShapeElement,
    isSelected: Boolean,
    isInteractive: Boolean,
    selectionColor: Color,
    fittedPageWidthPx: Float,
    fittedPageHeightPx: Float,
    fittedPageWidthDp: Dp,
    fittedPageHeightDp: Dp,
    realPdfW: Float,
    zoomScale: Float,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onMove: (Float, Float) -> Unit,
    onDragActiveChange: (Boolean) -> Unit
) {
    val density = LocalDensity.current
    val strokePx = ((shape.strokeWidthPt / realPdfW) * fittedPageWidthPx).coerceAtLeast(1.5f)
    val strokeColor = Color(shape.strokeColorArgb)
    val fillColor = shape.fillColorArgb?.let { Color(it) }
    val dashEffect = remember(shape.isDashed, strokePx) {
        if (shape.isDashed) PathEffect.dashPathEffect(floatArrayOf(strokePx * 3.5f, strokePx * 2.5f), 0f)
        else null
    }
    val selectDash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }

    val minPadPx = with(density) { 18.dp.toPx() }
    val isLinear = shape.type == ShapeType.LINE || shape.type == ShapeType.ARROW

    val rawLeftPx = shape.normX * fittedPageWidthPx
    val rawTopPx = shape.normY * fittedPageHeightPx
    val rawWPx = shape.normWidth * fittedPageWidthPx
    val rawHPx = shape.normHeight * fittedPageHeightPx

    val boxLeftPx = min(rawLeftPx, rawLeftPx + rawWPx) - if (isLinear) minPadPx else 4f
    val boxTopPx = min(rawTopPx, rawTopPx + rawHPx) - if (isLinear) minPadPx else 4f
    val boxWPx = max(abs(rawWPx), 1f) + if (isLinear) minPadPx * 2f else 8f
    val boxHPx = max(abs(rawHPx), 1f) + if (isLinear) minPadPx * 2f else 8f

    val boxWDp = with(density) { boxWPx.toDp() }
    val boxHDp = with(density) { boxHPx.toDp() }

    Box(
        modifier = Modifier
            .offset { IntOffset(boxLeftPx.roundToInt(), boxTopPx.roundToInt()) }
            .size(width = boxWDp, height = boxHDp)
            .then(
                if (isInteractive) {
                    Modifier
                        .pointerInput(shape.id) {
                            detectTapGestures(
                                onTap = { onSelect() },
                                onDoubleTap = { onEdit() }
                            )
                        }
                        .pointerInput(shape.id, fittedPageWidthPx, fittedPageHeightPx, zoomScale) {
                            detectDragGestures(
                                onDragStart = {
                                    onSelect()
                                    onDragActiveChange(true)
                                },
                                onDragEnd = { onDragActiveChange(false) },
                                onDragCancel = { onDragActiveChange(false) },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dx = dragAmount.x / fittedPageWidthPx.coerceAtLeast(1f)
                                    val dy = dragAmount.y / fittedPageHeightPx.coerceAtLeast(1f)
                                    onMove(shape.normX + dx, shape.normY + dy)
                                }
                            )
                        }
                } else Modifier
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pad = if (isLinear) minPadPx else 4f
            when (shape.type) {
                ShapeType.LINE -> {
                    val sx = if (rawWPx >= 0f) pad else size.width - pad
                    val sy = if (rawHPx >= 0f) pad else size.height - pad
                    val ex = if (rawWPx >= 0f) size.width - pad else pad
                    val ey = if (rawHPx >= 0f) size.height - pad else pad
                    drawLine(
                        color = strokeColor,
                        start = Offset(sx, sy),
                        end = Offset(ex, ey),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                        pathEffect = dashEffect
                    )
                }

                ShapeType.ARROW -> {
                    val sx = if (rawWPx >= 0f) pad else size.width - pad
                    val sy = if (rawHPx >= 0f) pad else size.height - pad
                    val ex = if (rawWPx >= 0f) size.width - pad else pad
                    val ey = if (rawHPx >= 0f) size.height - pad else pad
                    val angle = atan2((ey - sy).toDouble(), (ex - sx).toDouble())
                    val headLen = (strokePx * 4.5f).coerceIn(14f, 40f)
                    val headW = headLen * 0.56f
                    val shaftEndX = (ex - headLen * 0.85f * cos(angle)).toFloat()
                    val shaftEndY = (ey - headLen * 0.85f * sin(angle)).toFloat()

                    drawLine(
                        color = strokeColor,
                        start = Offset(sx, sy),
                        end = Offset(shaftEndX, shaftEndY),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                        pathEffect = dashEffect
                    )

                    val bx = (ex - headLen * cos(angle)).toFloat()
                    val by = (ey - headLen * sin(angle)).toFloat()
                    val perpX = (-sin(angle) * headW).toFloat()
                    val perpY = (cos(angle) * headW).toFloat()
                    val arrowPath = Path().apply {
                        moveTo(ex, ey)
                        lineTo(bx + perpX, by + perpY)
                        lineTo(bx - perpX, by - perpY)
                        close()
                    }
                    drawPath(path = arrowPath, color = strokeColor, style = Fill)
                }

                ShapeType.RECTANGLE -> {
                    val rectTopLeft = Offset(pad, pad)
                    val rectSize = Size((size.width - pad * 2).coerceAtLeast(1f), (size.height - pad * 2).coerceAtLeast(1f))
                    if (fillColor != null) {
                        drawRect(color = fillColor, topLeft = rectTopLeft, size = rectSize)
                    }
                    drawRect(
                        color = strokeColor,
                        topLeft = rectTopLeft,
                        size = rectSize,
                        style = Stroke(width = strokePx, pathEffect = dashEffect)
                    )
                }

                ShapeType.OVAL -> {
                    val ovalTopLeft = Offset(pad, pad)
                    val ovalSize = Size((size.width - pad * 2).coerceAtLeast(1f), (size.height - pad * 2).coerceAtLeast(1f))
                    if (fillColor != null) {
                        drawOval(color = fillColor, topLeft = ovalTopLeft, size = ovalSize)
                    }
                    drawOval(
                        color = strokeColor,
                        topLeft = ovalTopLeft,
                        size = ovalSize,
                        style = Stroke(width = strokePx, pathEffect = dashEffect)
                    )
                }
            }

            if (isSelected) {
                drawRect(
                    color = selectionColor.copy(alpha = 0.85f),
                    style = Stroke(width = 1.4.dp.toPx(), pathEffect = selectDash)
                )
            }
        }
    }
}

@Composable
fun TableOverlayItem(
    table: TableElement,
    isSelected: Boolean,
    isInteractive: Boolean,
    selectionColor: Color,
    fontManager: FontManager,
    fittedPageWidthPx: Float,
    fittedPageHeightPx: Float,
    realPdfW: Float,
    zoomScale: Float,
    onSelectTable: () -> Unit,
    onTapCell: (row: Int, col: Int) -> Unit,
    onMoveTable: (Float, Float) -> Unit,
    onDragActiveChange: (Boolean) -> Unit
) {
    val density = LocalDensity.current
    val ptToPx = fittedPageWidthPx / realPdfW.coerceAtLeast(1f)
    val leftPx = table.normX * fittedPageWidthPx
    val topPx = table.normY * fittedPageHeightPx
    val totalWDp = with(density) { (table.totalWidthPt * ptToPx).toDp() }
    val totalHDp = with(density) { (table.totalHeightPt * ptToPx).toDp() }
    val borderColor = Color(table.borderColorArgb)
    val borderStrokeDp = with(density) { (table.borderWidthPt * ptToPx).coerceAtLeast(1f).toDp() }

    Box(
        modifier = Modifier
            .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
            .size(width = totalWDp, height = totalHDp)
            .then(
                if (isSelected) {
                    Modifier.border(2.dp, selectionColor, RoundedCornerShape(2.dp))
                } else Modifier
            )
            .then(
                if (isInteractive) {
                    Modifier.pointerInput(table.id, fittedPageWidthPx, fittedPageHeightPx, zoomScale) {
                        detectDragGestures(
                            onDragStart = {
                                onSelectTable()
                                onDragActiveChange(true)
                            },
                            onDragEnd = { onDragActiveChange(false) },
                            onDragCancel = { onDragActiveChange(false) },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val dx = dragAmount.x / fittedPageWidthPx.coerceAtLeast(1f)
                                val dy = dragAmount.y / fittedPageHeightPx.coerceAtLeast(1f)
                                onMoveTable(table.normX + dx, table.normY + dy)
                            }
                        )
                    }
                } else Modifier
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            table.rowHeightsPt.forEachIndexed { r, rowHPt ->
                val rowHDp = with(density) { (rowHPt * ptToPx).toDp() }
                Row(modifier = Modifier.height(rowHDp)) {
                    table.columnWidthsPt.forEachIndexed { c, colWPt ->
                        val colWDp = with(density) { (colWPt * ptToPx).toDp() }
                        val cell = table.cellAt(r, c)
                        val isHeader = table.hasHeader && r == 0
                        val bg = when {
                            cell.backgroundColorArgb != null -> Color(cell.backgroundColorArgb)
                            isHeader -> Color(table.headerBgColorArgb)
                            else -> Color.Transparent
                        }

                        Box(
                            modifier = Modifier
                                .width(colWDp)
                                .fillMaxHeight()
                                .background(bg)
                                .border(borderStrokeDp, borderColor)
                                .then(
                                    if (isInteractive) {
                                        Modifier.pointerInput(table.id, r, c) {
                                            detectTapGestures(
                                                onTap = {
                                                    onSelectTable()
                                                    onTapCell(r, c)
                                                }
                                            )
                                        }
                                    } else Modifier
                                ),
                            contentAlignment = when (cell.alignment) {
                                TextAlignMode.LEFT, TextAlignMode.JUSTIFY -> Alignment.CenterStart
                                TextAlignMode.CENTER -> Alignment.Center
                                TextAlignMode.RIGHT -> Alignment.CenterEnd
                            }
                        ) {
                            val imgPath = cell.imageFilePath
                            if (!imgPath.isNullOrBlank() && File(imgPath).exists()) {
                                AsyncImage(
                                    model = File(imgPath),
                                    contentDescription = "Cell image ${r + 1},${c + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(1.dp)
                                )
                            } else if (cell.text.isNotBlank()) {
                                val cellFontSizeSp = with(density) {
                                    ((cell.fontSizePt * ptToPx) / fontScale).coerceIn(5.5f, 36f).toSp()
                                }
                                val cellTypeface = remember(cell.fontId, cell.isBold, cell.isItalic) {
                                    val base = fontManager.getTypeface(cell.fontId)
                                    val st = when {
                                        cell.isBold && cell.isItalic -> Typeface.BOLD_ITALIC
                                        cell.isBold -> Typeface.BOLD
                                        cell.isItalic -> Typeface.ITALIC
                                        else -> Typeface.NORMAL
                                    }
                                    Typeface.create(base, st)
                                }
                                val hl = cell.highlightColorArgb?.let { Color(it).copy(alpha = 0.35f) }
                                val deco = when {
                                    cell.isStrikethrough && cell.underlineStyle == UnderlineStyle.SOLID ->
                                        TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                                    cell.isStrikethrough -> TextDecoration.LineThrough
                                    cell.underlineStyle == UnderlineStyle.SOLID -> TextDecoration.Underline
                                    else -> TextDecoration.None
                                }
                                Text(
                                    text = cell.text,
                                    fontFamily = FontFamily(cellTypeface),
                                    fontWeight = if (cell.isBold || isHeader) FontWeight.Bold else FontWeight.Normal,
                                    fontStyle = if (cell.isItalic) FontStyle.Italic else FontStyle.Normal,
                                    textDecoration = deco,
                                    fontSize = cellFontSizeSp,
                                    color = Color(cell.colorArgb),
                                    textAlign = when (cell.alignment) {
                                        TextAlignMode.LEFT -> TextAlign.Start
                                        TextAlignMode.CENTER -> TextAlign.Center
                                        TextAlignMode.RIGHT -> TextAlign.End
                                        TextAlignMode.JUSTIFY -> TextAlign.Justify
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .padding(horizontal = 3.dp, vertical = 1.dp)
                                        .then(
                                            if (hl != null) Modifier.background(hl, RoundedCornerShape(1.dp))
                                            else Modifier
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
