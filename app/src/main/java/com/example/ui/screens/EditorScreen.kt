package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.fonts.FontManager
import com.example.pdf.DetectedImage
import com.example.pdf.DetectedTextBlock
import com.example.pdf.EditorTool
import com.example.pdf.ShapeElement
import com.example.pdf.TableElement
import com.example.pdf.TextOverlayEdit
import com.example.ui.components.AlignmentGuides
import com.example.ui.components.AlignmentGuidesCanvas
import com.example.ui.components.CoordinateSizeBadge
import com.example.ui.components.FormattedTextOverlayItem
import com.example.ui.components.PrecisionNudgePad
import com.example.ui.components.ShapeOverlayItem
import com.example.ui.components.TableOverlayItem
import com.example.ui.components.ThemeModeButton
import com.example.ui.components.computeAlignmentGuides
import com.example.ui.theme.FastPdfThemeExtras
import com.example.ui.theme.ThemeMode
import com.example.viewmodel.FastPdfUiState
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun EditorScreen(
    state: FastPdfUiState,
    fontManager: FontManager,
    onBackClick: () -> Unit,
    onUndoClick: () -> Unit,
    onResetClick: () -> Unit,
    onConfirmReset: () -> Unit,
    onDismissReset: () -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onExportClick: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onAddTextClick: () -> Unit,
    onFontClick: () -> Unit,
    onSelectEditorTool: (EditorTool) -> Unit,
    onSelectImage: (DetectedImage?) -> Unit,
    onReplaceImageClick: () -> Unit,
    onTapExistingTextBlock: (DetectedTextBlock) -> Unit,
    onSelectText: (String?) -> Unit,
    onEditTextClick: (TextOverlayEdit) -> Unit,
    onMoveText: (String, Float, Float) -> Unit,
    onDeleteText: (String) -> Unit,
    onOpenObjectsSheet: () -> Unit,
    onSelectShape: (String?) -> Unit,
    onEditShapeClick: (ShapeElement) -> Unit,
    onMoveShape: (String, Float, Float) -> Unit,
    onDeleteShape: (String) -> Unit,
    onSelectTable: (String?) -> Unit,
    onEditTableClick: (TableElement) -> Unit,
    onTapTableCell: (tableId: String, row: Int, col: Int) -> Unit,
    onMoveTable: (String, Float, Float) -> Unit,
    onDeleteTable: (String) -> Unit,
    onToggleNudgeStep: () -> Unit,
    onNudgeText: (Float, Float) -> Unit,
    onNudgeShape: (Float, Float) -> Unit,
    onNudgeTable: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBackClick)

    var zoomScale by remember(state.currentPageIndex) { mutableFloatStateOf(1f) }
    var panOffset by remember(state.currentPageIndex) { mutableStateOf(Offset.Zero) }
    var isDraggingElement by remember { mutableStateOf(false) }

    val extras = FastPdfThemeExtras.colors
    val dotColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val textHighlightColor = MaterialTheme.colorScheme.primary
    val imageHighlightColor = extras.selectionAccent
    val objectsAccentColor = Color(0xFF7C3AED)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(extras.canvasBackdrop)
    ) {
        // Minimalist Top Toolbar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.testTag("editor_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 4.dp)
                ) {
                    Text(
                        text = state.documentName.ifBlank { "Dokumen.pdf" },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.editor_page_badge,
                            state.currentPageIndex + 1,
                            state.pageCount.coerceAtLeast(1),
                            (zoomScale * 100).roundToInt()
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onUndoClick,
                    enabled = state.canUndo,
                    modifier = Modifier.testTag("editor_undo_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = stringResource(R.string.cd_undo),
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(
                    onClick = onResetClick,
                    enabled = state.hasChanges,
                    modifier = Modifier.testTag("editor_reset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = stringResource(R.string.cd_reset),
                        modifier = Modifier.size(21.dp)
                    )
                }

                ThemeModeButton(
                    themeMode = state.themeMode,
                    onSelectTheme = onSelectTheme
                )

                Button(
                    onClick = onExportClick,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .testTag("editor_export_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.editor_action_export),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // Interactive PDF Canvas Area preserving exact real mediaBox aspect ratio
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .drawBehind {
                    val step = 28.dp.toPx()
                    var x = step / 2f
                    while (x < size.width) {
                        var y = step / 2f
                        while (y < size.height) {
                            drawCircle(color = dotColor, radius = 1.4.dp.toPx(), center = Offset(x, y))
                            y += step
                        }
                        x += step
                    }
                }
        ) {
            val density = LocalDensity.current
            val containerWidthPx = with(density) { maxWidth.toPx() }
            val containerHeightPx = with(density) { maxHeight.toPx() }

            // Hitung dimensi halaman PDF yang pas 100% mengikuti rasio asli mediaBox (tanpa stretch!)
            val horizontalMarginPx = with(density) { 28.dp.toPx() }
            val verticalMarginPx = with(density) { 52.dp.toPx() }
            val availW = (containerWidthPx - horizontalMarginPx).coerceAtLeast(100f)
            val availH = (containerHeightPx - verticalMarginPx).coerceAtLeast(100f)
            val realPdfW = state.pageWidthPt.coerceAtLeast(1f)
            val realPdfH = state.pageHeightPt.coerceAtLeast(1f)
            val fitScale = min(availW / realPdfW, availH / realPdfH)

            val fittedPageWidthPx = realPdfW * fitScale
            val fittedPageHeightPx = realPdfH * fitScale
            val fittedPageWidthDp = with(density) { fittedPageWidthPx.toDp() }
            val fittedPageHeightDp = with(density) { fittedPageHeightPx.toDp() }

            val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                val newScale = (zoomScale * zoomChange).coerceIn(1f, 4.5f)
                zoomScale = newScale
                if (newScale > 1.01f) {
                    val maxX = (containerWidthPx * (newScale - 1f)) / 2f + 120f
                    val maxY = (containerHeightPx * (newScale - 1f)) / 2f + 120f
                    panOffset = Offset(
                        x = (panOffset.x + panChange.x).coerceIn(-maxX, maxX),
                        y = (panOffset.y + panChange.y).coerceIn(-maxY, maxY)
                    )
                } else {
                    panOffset = Offset.Zero
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .transformable(state = transformState)
                    .pointerInput(state.currentPageIndex, state.activeTool) {
                        detectTapGestures(
                            onTap = {
                                onSelectImage(null)
                                onSelectText(null)
                                onSelectShape(null)
                                onSelectTable(null)
                            },
                            onDoubleTap = {
                                if (zoomScale > 1.2f) {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                } else {
                                    zoomScale = 2.2f
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        }
                        .size(width = fittedPageWidthDp, height = fittedPageHeightDp)
                        .shadow(
                            elevation = 10.dp,
                            shape = RoundedCornerShape(3.dp),
                            ambientColor = Color.Black.copy(alpha = 0.25f),
                            spotColor = Color.Black.copy(alpha = 0.25f)
                        )
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White)
                ) {
                    val bmp = state.pageBitmap
                    if (bmp != null && !bmp.isRecycled) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = stringResource(R.string.cd_pdf_canvas),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f) }
                    val subtleTextDash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

                    // ===== MODE "EDIT GAMBAR": Hanya seleksi objek gambar XObject yang aktif =====
                    if (state.activeTool == EditorTool.EDIT_IMAGE) {
                        state.detectedImages.forEach { image ->
                            val isSelected = state.selectedImageId == image.id
                            val leftDp = fittedPageWidthDp * image.normalizedBounds.left
                            val topDp = fittedPageHeightDp * image.normalizedBounds.top
                            val widthDp = (fittedPageWidthDp * image.normalizedBounds.width()).coerceAtLeast(18.dp)
                            val heightDp = (fittedPageHeightDp * image.normalizedBounds.height()).coerceAtLeast(18.dp)

                            Box(
                                modifier = Modifier
                                    .offset(x = leftDp, y = topDp)
                                    .size(width = widthDp, height = heightDp)
                                    .pointerInput(image.id) {
                                        detectTapGestures(onTap = { onSelectImage(image) })
                                    }
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    if (isSelected) {
                                        drawRect(color = imageHighlightColor.copy(alpha = 0.14f))
                                        drawRect(
                                            color = imageHighlightColor,
                                            style = Stroke(width = 2.6.dp.toPx())
                                        )
                                        val r = 5.dp.toPx()
                                        listOf(
                                            Offset(0f, 0f),
                                            Offset(size.width, 0f),
                                            Offset(0f, size.height),
                                            Offset(size.width, size.height)
                                        ).forEach { pt ->
                                            drawCircle(color = Color.White, radius = r, center = pt)
                                            drawCircle(
                                                color = imageHighlightColor,
                                                radius = r,
                                                center = pt,
                                                style = Stroke(width = 2.2.dp.toPx())
                                            )
                                        }
                                    } else {
                                        drawRect(
                                            color = imageHighlightColor.copy(alpha = 0.06f),
                                            size = Size(size.width, size.height)
                                        )
                                        drawRect(
                                            color = imageHighlightColor.copy(alpha = 0.78f),
                                            style = Stroke(width = 1.6.dp.toPx(), pathEffect = dashEffect)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // ===== MODE "EDIT TEKS": Ketuk teks asli PDF untuk edit + auto-match font =====
                    if (state.activeTool == EditorTool.EDIT_TEXT) {
                        val replacedIds = state.currentPageReplacedBlockIds
                        state.detectedTextBlocks.forEach { block ->
                            val isSelected = state.selectedTextBlockId == block.id
                            val isReplaced = replacedIds.contains(block.id)
                            val leftDp = fittedPageWidthDp * block.normalizedBounds.left
                            val topDp = fittedPageHeightDp * block.normalizedBounds.top
                            val widthDp = (fittedPageWidthDp * block.normalizedBounds.width()).coerceAtLeast(16.dp)
                            val heightDp = (fittedPageHeightDp * block.normalizedBounds.height()).coerceAtLeast(12.dp)

                            Box(
                                modifier = Modifier
                                    .offset(x = leftDp, y = topDp)
                                    .size(width = widthDp, height = heightDp)
                                    .pointerInput(block.id) {
                                        detectTapGestures(onTap = { onTapExistingTextBlock(block) })
                                    }
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    when {
                                        isSelected -> {
                                            drawRect(color = textHighlightColor.copy(alpha = 0.16f))
                                            drawRect(
                                                color = textHighlightColor,
                                                style = Stroke(width = 1.8.dp.toPx())
                                            )
                                        }
                                        isReplaced -> {
                                            drawRect(
                                                color = extras.success.copy(alpha = 0.6f),
                                                style = Stroke(width = 1.1.dp.toPx(), pathEffect = subtleTextDash)
                                            )
                                        }
                                        else -> {
                                            drawRect(
                                                color = textHighlightColor.copy(alpha = 0.28f),
                                                style = Stroke(width = 0.9.dp.toPx(), pathEffect = subtleTextDash)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ===== Overlay teks vektor tambahan (WYSIWYG formatting lengkap!) =====
                    val isTextInteractive = state.activeTool == EditorTool.EDIT_TEXT
                    state.currentPageTexts.forEach { textItem ->
                        val isSelected = state.selectedTextId == textItem.id && isTextInteractive
                        FormattedTextOverlayItem(
                            textItem = textItem,
                            isSelected = isSelected,
                            isInteractive = isTextInteractive,
                            selectionColor = textHighlightColor,
                            fontManager = fontManager,
                            fittedPageWidthPx = fittedPageWidthPx,
                            fittedPageHeightPx = fittedPageHeightPx,
                            realPdfW = realPdfW,
                            zoomScale = zoomScale,
                            onSelect = { onSelectText(textItem.id) },
                            onEdit = { onEditTextClick(textItem) },
                            onMove = { nx, ny -> onMoveText(textItem.id, nx, ny) },
                            onDragActiveChange = { isDraggingElement = it }
                        )
                    }

                    // ===== Overlay Objek Vektor (Garis, Panah, Kotak, Oval) =====
                    val isObjectsInteractive = state.activeTool == EditorTool.OBJECTS
                    state.currentPageShapes.forEach { shape ->
                        val isSelected = state.selectedShapeId == shape.id && isObjectsInteractive
                        ShapeOverlayItem(
                            shape = shape,
                            isSelected = isSelected,
                            isInteractive = isObjectsInteractive,
                            selectionColor = objectsAccentColor,
                            fittedPageWidthPx = fittedPageWidthPx,
                            fittedPageHeightPx = fittedPageHeightPx,
                            fittedPageWidthDp = fittedPageWidthDp,
                            fittedPageHeightDp = fittedPageHeightDp,
                            realPdfW = realPdfW,
                            zoomScale = zoomScale,
                            onSelect = { onSelectShape(shape.id) },
                            onEdit = { onEditShapeClick(shape) },
                            onMove = { nx, ny -> onMoveShape(shape.id, nx, ny) },
                            onDragActiveChange = { isDraggingElement = it }
                        )
                    }

                    // ===== Overlay Grid / Tabel Interaktif =====
                    state.currentPageTables.forEach { table ->
                        val isSelected = state.selectedTableId == table.id && isObjectsInteractive
                        TableOverlayItem(
                            table = table,
                            isSelected = isSelected,
                            isInteractive = isObjectsInteractive,
                            selectionColor = objectsAccentColor,
                            fontManager = fontManager,
                            fittedPageWidthPx = fittedPageWidthPx,
                            fittedPageHeightPx = fittedPageHeightPx,
                            realPdfW = realPdfW,
                            zoomScale = zoomScale,
                            onSelectTable = { onSelectTable(table.id) },
                            onTapCell = { r, c -> onTapTableCell(table.id, r, c) },
                            onMoveTable = { nx, ny -> onMoveTable(table.id, nx, ny) },
                            onDragActiveChange = { isDraggingElement = it }
                        )
                    }

                    // ===== Garis Bantu Sejajar Dinamis (Alignment Guides) =====
                    val selText = state.selectedText
                    val selShape = state.selectedShape
                    val selTable = state.selectedTable
                    val activeGuides = remember(
                        isDraggingElement,
                        selText,
                        selShape,
                        selTable,
                        state.detectedTextBlocks,
                        state.currentPageTexts,
                        state.currentPageShapes,
                        state.currentPageTables,
                        realPdfW,
                        realPdfH
                    ) {
                        when {
                            selText != null -> {
                                val estW = (selText.text.length * selText.fontSizePt * 0.52f).coerceAtLeast(24f)
                                computeAlignmentGuides(
                                    targetLeftPt = selText.normalizedX * realPdfW,
                                    targetTopPt = selText.normalizedY * realPdfH,
                                    targetWidthPt = estW,
                                    targetHeightPt = selText.fontSizePt * 1.2f,
                                    pageWidthPt = realPdfW,
                                    pageHeightPt = realPdfH,
                                    activeId = selText.id,
                                    textBlocks = state.detectedTextBlocks,
                                    textEdits = state.currentPageTexts,
                                    shapes = state.currentPageShapes,
                                    tables = state.currentPageTables
                                )
                            }
                            selShape != null -> {
                                val l = min(selShape.normX, selShape.normX + selShape.normWidth) * realPdfW
                                val tp = min(selShape.normY, selShape.normY + selShape.normHeight) * realPdfH
                                computeAlignmentGuides(
                                    targetLeftPt = l,
                                    targetTopPt = tp,
                                    targetWidthPt = abs(selShape.normWidth) * realPdfW,
                                    targetHeightPt = abs(selShape.normHeight) * realPdfH,
                                    pageWidthPt = realPdfW,
                                    pageHeightPt = realPdfH,
                                    activeId = selShape.id,
                                    textBlocks = state.detectedTextBlocks,
                                    textEdits = state.currentPageTexts,
                                    shapes = state.currentPageShapes,
                                    tables = state.currentPageTables
                                )
                            }
                            selTable != null -> {
                                computeAlignmentGuides(
                                    targetLeftPt = selTable.normX * realPdfW,
                                    targetTopPt = selTable.normY * realPdfH,
                                    targetWidthPt = selTable.totalWidthPt,
                                    targetHeightPt = selTable.totalHeightPt,
                                    pageWidthPt = realPdfW,
                                    pageHeightPt = realPdfH,
                                    activeId = selTable.id,
                                    textBlocks = state.detectedTextBlocks,
                                    textEdits = state.currentPageTexts,
                                    shapes = state.currentPageShapes,
                                    tables = state.currentPageTables
                                )
                            }
                            else -> AlignmentGuides()
                        }
                    }
                    if (isDraggingElement || selText != null || selShape != null || selTable != null) {
                        AlignmentGuidesCanvas(guides = activeGuides)
                    }
                }
            }

            // Live Coordinate & Size Readout Pill (Top Center when any editable element selected)
            val selTextTop = state.selectedText
            val selShapeTop = state.selectedShape
            val selTableTop = state.selectedTable
            val hasEditableSelection = selTextTop != null || selShapeTop != null || selTableTop != null
            if (hasEditableSelection) {
                val coords = when {
                    selTextTop != null -> {
                        val estW = (selTextTop.text.length * selTextTop.fontSizePt * 0.52f).coerceAtLeast(24f)
                        val pdfY = (realPdfH - (selTextTop.normalizedY * realPdfH) - selTextTop.fontSizePt).coerceAtLeast(0f)
                        listOf(selTextTop.normalizedX * realPdfW, pdfY, estW, selTextTop.fontSizePt * 1.2f)
                    }
                    selShapeTop != null -> {
                        val w = abs(selShapeTop.normWidth) * realPdfW
                        val h = abs(selShapeTop.normHeight) * realPdfH
                        val pdfY = (realPdfH - (min(selShapeTop.normY, selShapeTop.normY + selShapeTop.normHeight) * realPdfH) - h).coerceAtLeast(0f)
                        listOf(min(selShapeTop.normX, selShapeTop.normX + selShapeTop.normWidth) * realPdfW, pdfY, w, h)
                    }
                    selTableTop != null -> {
                        val pdfY = (realPdfH - (selTableTop.normY * realPdfH) - selTableTop.totalHeightPt).coerceAtLeast(0f)
                        listOf(selTableTop.normX * realPdfW, pdfY, selTableTop.totalWidthPt, selTableTop.totalHeightPt)
                    }
                    else -> listOf(0f, 0f, 0f, 0f)
                }
                CoordinateSizeBadge(
                    xPt = coords[0],
                    yPt = coords[1],
                    widthPt = coords[2],
                    heightPt = coords[3],
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                )
            }

            // Floating Mode Status Chip (Top Center) — jelas sesuai mode aktif
            androidx.compose.animation.AnimatedVisibility(
                visible = state.selectedImage == null && !hasEditableSelection,
                enter = fadeIn() + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp, start = 12.dp, end = 64.dp)
            ) {
                val chipColor = when (state.activeTool) {
                    EditorTool.EDIT_IMAGE -> imageHighlightColor
                    EditorTool.OBJECTS -> objectsAccentColor
                    EditorTool.EDIT_TEXT -> MaterialTheme.colorScheme.inverseSurface
                }
                val chipText = when (state.activeTool) {
                    EditorTool.EDIT_IMAGE -> if (state.detectedImages.isNotEmpty()) {
                        stringResource(R.string.editor_image_hint, state.detectedImages.size)
                    } else {
                        stringResource(R.string.editor_no_image_hint)
                    }
                    EditorTool.EDIT_TEXT -> if (state.detectedTextBlocks.isNotEmpty()) {
                        stringResource(R.string.editor_text_hint, state.detectedTextBlocks.size)
                    } else {
                        stringResource(R.string.editor_no_text_hint)
                    }
                    EditorTool.OBJECTS -> stringResource(R.string.editor_objects_hint)
                }

                Surface(
                    shape = CircleShape,
                    color = chipColor.copy(alpha = 0.92f),
                    shadowElevation = 4.dp
                ) {
                    Text(
                        text = chipText,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // Real PDF mediaBox size indicator (Top Left tiny subtle badge)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = 14.dp)
            ) {
                Text(
                    text = "${realPdfW.roundToInt()}×${realPdfH.roundToInt()} pt",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            // Zoom reset button when zoomed in
            androidx.compose.animation.AnimatedVisibility(
                visible = zoomScale > 1.1f,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 10.dp, end = 10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    IconButton(
                        onClick = {
                            zoomScale = 1f
                            panOffset = Offset.Zero
                        },
                        modifier = Modifier.testTag("editor_zoom_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ZoomOutMap,
                            contentDescription = stringResource(R.string.cd_zoom_reset),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Floating Page Switcher Pill (for multi-page PDFs)
            if (state.pageCount > 1 && state.selectedImage == null && !hasEditableSelection) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    ) {
                        IconButton(
                            onClick = onPrevPage,
                            enabled = state.currentPageIndex > 0,
                            modifier = Modifier.testTag("editor_prev_page_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.NavigateBefore,
                                contentDescription = stringResource(R.string.cd_prev_page)
                            )
                        }
                        Text(
                            text = "${state.currentPageIndex + 1} / ${state.pageCount}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        IconButton(
                            onClick = onNextPage,
                            enabled = state.currentPageIndex < state.pageCount - 1,
                            modifier = Modifier.testTag("editor_next_page_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.NavigateNext,
                                contentDescription = stringResource(R.string.cd_next_page)
                            )
                        }
                    }
                }
            }

            // Floating "+ Tambah Teks" Button (visible ONLY in Edit Teks mode when nothing is selected)
            androidx.compose.animation.AnimatedVisibility(
                visible = state.activeTool == EditorTool.EDIT_TEXT && state.selectedText == null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = 12.dp)
            ) {
                ExtendedFloatingActionButton(
                    onClick = onAddTextClick,
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(19.dp)) },
                    text = { Text(stringResource(R.string.editor_tool_add_text)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("fab_add_text_button")
                )
            }

            // Floating "+ Objek / Tabel" Button (visible in Objects mode when nothing selected)
            androidx.compose.animation.AnimatedVisibility(
                visible = state.activeTool == EditorTool.OBJECTS && state.selectedShape == null && state.selectedTable == null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = 12.dp)
            ) {
                ExtendedFloatingActionButton(
                    onClick = onOpenObjectsSheet,
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(19.dp)) },
                    text = { Text(stringResource(R.string.editor_mode_objects)) },
                    containerColor = objectsAccentColor,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("fab_add_object_button")
                )
            }

            // Floating Action Bar when Image Selected → Replace Image!
            val selectedImage = state.selectedImage
            androidx.compose.animation.AnimatedVisibility(
                visible = selectedImage != null && state.activeTool == EditorTool.EDIT_IMAGE,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                selectedImage?.let { img ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 10.dp,
                        border = BorderStroke(1.5.dp, imageHighlightColor)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = stringResource(R.string.editor_image_label, img.nameKey),
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.editor_image_meta, img.pixelWidth, img.pixelHeight),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Button(
                                onClick = onReplaceImageClick,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("floating_replace_image_button")
                            ) {
                                Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.editor_action_replace_image))
                            }

                            IconButton(
                                onClick = { onSelectImage(null) },
                                modifier = Modifier.testTag("floating_close_image_bar")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_close_dialog),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Precision D-Pad Nudge + Floating Action Bar when Added Text Overlay Selected
            val selectedText = state.selectedText
            androidx.compose.animation.AnimatedVisibility(
                visible = selectedText != null && state.activeTool == EditorTool.EDIT_TEXT,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                selectedText?.let { txt ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PrecisionNudgePad(
                            stepPt = state.nudgeStepPt,
                            onToggleStep = onToggleNudgeStep,
                            onNudge = onNudgeText
                        )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 10.dp,
                            border = BorderStroke(1.5.dp, textHighlightColor)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                    Text(
                                        text = txt.text,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(R.string.editor_text_meta, txt.fontName, txt.fontSizePt.roundToInt()),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }

                                Button(
                                    onClick = { onEditTextClick(txt) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("floating_edit_text_button")
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(stringResource(R.string.editor_action_edit))
                                }

                                IconButton(
                                    onClick = { onDeleteText(txt.id) },
                                    modifier = Modifier.testTag("floating_delete_text_button")
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.cd_delete_item),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Precision D-Pad Nudge + Floating Action Bar when Shape Selected
            val selectedShape = state.selectedShape
            androidx.compose.animation.AnimatedVisibility(
                visible = selectedShape != null && state.activeTool == EditorTool.OBJECTS,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                selectedShape?.let { shp ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PrecisionNudgePad(
                            stepPt = state.nudgeStepPt,
                            onToggleStep = onToggleNudgeStep,
                            onNudge = onNudgeShape
                        )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 10.dp,
                            border = BorderStroke(1.5.dp, objectsAccentColor)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(
                                        when (shp.type) {
                                            com.example.pdf.ShapeType.LINE -> R.string.shape_line
                                            com.example.pdf.ShapeType.ARROW -> R.string.shape_arrow
                                            com.example.pdf.ShapeType.RECTANGLE -> R.string.shape_rectangle
                                            com.example.pdf.ShapeType.OVAL -> R.string.shape_oval
                                        }
                                    ),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Button(
                                    onClick = { onEditShapeClick(shp) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("floating_edit_shape_button")
                                ) {
                                    Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(stringResource(R.string.editor_action_edit))
                                }
                                IconButton(
                                    onClick = { onDeleteShape(shp.id) },
                                    modifier = Modifier.testTag("floating_delete_shape_button")
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.cd_delete_item), modifier = Modifier.size(20.dp))
                                }
                                IconButton(onClick = { onSelectShape(null) }) {
                                    Icon(Icons.Rounded.Close, stringResource(R.string.cd_close_dialog), modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Precision D-Pad Nudge + Floating Action Bar when Table Selected
            val selectedTable = state.selectedTable
            androidx.compose.animation.AnimatedVisibility(
                visible = selectedTable != null && state.activeTool == EditorTool.OBJECTS,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                selectedTable?.let { tbl ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PrecisionNudgePad(
                            stepPt = state.nudgeStepPt,
                            onToggleStep = onToggleNudgeStep,
                            onNudge = onNudgeTable
                        )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 10.dp,
                            border = BorderStroke(1.5.dp, objectsAccentColor)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.GridOn, null, tint = objectsAccentColor, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "${tbl.rowCount}×${tbl.colCount}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Button(
                                    onClick = { onEditTableClick(tbl) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("floating_edit_table_button")
                                ) {
                                    Text(stringResource(R.string.table_edit_grid_button))
                                }
                                IconButton(
                                    onClick = { onDeleteTable(tbl.id) },
                                    modifier = Modifier.testTag("floating_delete_table_button")
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.cd_delete_item), modifier = Modifier.size(20.dp))
                                }
                                IconButton(onClick = { onSelectTable(null) }) {
                                    Icon(Icons.Rounded.Close, stringResource(R.string.cd_close_dialog), modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Clear Four-Tab Bottom Bar: [ Edit Teks ] [ Edit Gambar ] [ Objek ] [ Font ]
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EditorModeTab(
                    icon = Icons.Rounded.TextFields,
                    label = stringResource(R.string.editor_mode_text),
                    isActive = state.activeTool == EditorTool.EDIT_TEXT,
                    accentColor = textHighlightColor,
                    badgeCount = state.detectedTextBlocks.size.takeIf { it > 0 },
                    onClick = { onSelectEditorTool(EditorTool.EDIT_TEXT) },
                    testTag = "bottom_mode_edit_text",
                    modifier = Modifier.weight(1.1f)
                )

                EditorModeTab(
                    icon = Icons.Rounded.ImageSearch,
                    label = stringResource(R.string.editor_mode_image),
                    isActive = state.activeTool == EditorTool.EDIT_IMAGE,
                    accentColor = imageHighlightColor,
                    badgeCount = state.detectedImages.size.takeIf { it > 0 },
                    onClick = { onSelectEditorTool(EditorTool.EDIT_IMAGE) },
                    testTag = "bottom_mode_edit_image",
                    modifier = Modifier.weight(1.1f)
                )

                EditorModeTab(
                    icon = Icons.Rounded.Category,
                    label = stringResource(R.string.editor_mode_objects),
                    isActive = state.activeTool == EditorTool.OBJECTS,
                    accentColor = objectsAccentColor,
                    badgeCount = (state.currentPageShapes.size + state.currentPageTables.size).takeIf { it > 0 },
                    onClick = {
                        onSelectEditorTool(EditorTool.OBJECTS)
                        onOpenObjectsSheet()
                    },
                    testTag = "bottom_mode_objects",
                    modifier = Modifier.weight(1f)
                )

                EditorModeTab(
                    icon = Icons.Rounded.FontDownload,
                    label = stringResource(R.string.editor_tool_font),
                    isActive = false,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    badgeCount = state.importedFontsCount.takeIf { it > 0 },
                    onClick = onFontClick,
                    testTag = "bottom_font_button",
                    modifier = Modifier.weight(0.85f)
                )
            }
        }
    }

    if (state.showResetConfirm) {
        AlertDialog(
            onDismissRequest = onDismissReset,
            title = { Text(stringResource(R.string.reset_dialog_title)) },
            text = { Text(stringResource(R.string.reset_dialog_body)) },
            confirmButton = {
                Button(
                    onClick = onConfirmReset,
                    modifier = Modifier.testTag("confirm_reset_button")
                ) {
                    Text(stringResource(R.string.reset_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissReset) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun EditorModeTab(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isActive: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
    badgeCount: Int? = null,
    modifier: Modifier = Modifier
) {
    val contentColor = if (isActive) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
    val bgColor = if (isActive) accentColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow
    val border = if (isActive) BorderStroke(1.5.dp, accentColor) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = border,
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
                if (badgeCount != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 9.dp, y = (-5).dp)
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (isActive) accentColor else MaterialTheme.colorScheme.outline),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (badgeCount > 99) "99" else badgeCount.toString(),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            lineHeight = 8.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))

            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
