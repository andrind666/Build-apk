package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.PreferencesRepository
import com.example.fonts.FontManager
import com.example.i18n.AppLanguage
import com.example.i18n.createLocalizedContext
import com.example.i18n.syncSystemAppLocale
import com.example.pdf.DetectedImage
import com.example.pdf.DetectedTextBlock
import com.example.pdf.EditorTool
import com.example.pdf.ExistingTextReplacement
import com.example.pdf.ExportResult
import com.example.pdf.FontMatchResult
import com.example.pdf.ImageReplacementEdit
import com.example.pdf.PdfEditAction
import com.example.pdf.PdfEditorHelper
import com.example.pdf.PdfFontItem
import com.example.pdf.RecentPdfItem
import com.example.pdf.ShapeElement
import com.example.pdf.TableCell
import com.example.pdf.TableElement
import com.example.pdf.TextOverlayEdit
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class AppScreen {
    HOME,
    EDITOR
}

data class TextSheetSession(
    val draft: TextOverlayEdit,
    val isExistingOverlay: Boolean,
    val sourcePdfBlock: DetectedTextBlock? = null,
    val existingReplacement: ExistingTextReplacement? = null,
    val detectedFontMatch: FontMatchResult? = null,
    val sampledBackgroundColorArgb: Int = android.graphics.Color.WHITE
)

data class FastPdfUiState(
    val screen: AppScreen = AppScreen.HOME,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val showLanguageSheet: Boolean = false,
    val recentFiles: List<RecentPdfItem> = emptyList(),
    val fonts: List<PdfFontItem> = PdfFontItem.BUILT_IN_FONTS,
    val activeFontId: String = PdfFontItem.ID_HELVETICA,
    val showFontManagerSheet: Boolean = false,
    val isLoading: Boolean = false,
    val loadingMessage: String = "",

    // Editor state
    val originalPdfFile: File? = null,
    val previewPdfFile: File? = null,
    val documentName: String = "",
    val documentSizeBytes: Long = 0L,
    val currentPageIndex: Int = 0,
    val pageCount: Int = 0,
    val pageBitmap: Bitmap? = null,
    val pageWidthPt: Float = 595f,
    val pageHeightPt: Float = 842f,

    val activeTool: EditorTool = EditorTool.EDIT_TEXT,
    val detectedImages: List<DetectedImage> = emptyList(),
    val selectedImageId: String? = null,
    val detectedTextBlocks: List<DetectedTextBlock> = emptyList(),
    val selectedTextBlockId: String? = null,

    val textEdits: List<TextOverlayEdit> = emptyList(),
    val selectedTextId: String? = null,
    val existingTextReplacements: List<ExistingTextReplacement> = emptyList(),
    val imageReplacements: List<ImageReplacementEdit> = emptyList(),
    val shapes: List<ShapeElement> = emptyList(),
    val selectedShapeId: String? = null,
    val tables: List<TableElement> = emptyList(),
    val selectedTableId: String? = null,
    val nudgeStepPt: Float = 1f,
    val undoStack: List<PdfEditAction> = emptyList(),

    // Dialog / sheet flags
    val showCreatePdfDialog: Boolean = false,
    val textSheetSession: TextSheetSession? = null,
    val showCreateObjectsSheet: Boolean = false,
    val editingShape: ShapeElement? = null,
    val showTableBuilderDialog: Boolean = false,
    val editingTable: TableElement? = null,
    val editingTableCell: Pair<String, TableCell>? = null,
    val pendingCellImageTarget: Pair<String, Pair<Int, Int>>? = null,
    val showResetConfirm: Boolean = false,
    val exportResult: ExportResult? = null,
    val requestFallbackSaveAs: Boolean = false
) {
    val hasChanges: Boolean
        get() = textEdits.isNotEmpty() ||
            existingTextReplacements.isNotEmpty() ||
            imageReplacements.isNotEmpty() ||
            shapes.isNotEmpty() ||
            tables.isNotEmpty()
    val currentPageTexts: List<TextOverlayEdit>
        get() = textEdits.filter { it.pageIndex == currentPageIndex }
    val currentPageShapes: List<ShapeElement>
        get() = shapes.filter { it.pageIndex == currentPageIndex }
    val currentPageTables: List<TableElement>
        get() = tables.filter { it.pageIndex == currentPageIndex }
    val currentPageReplacedBlockIds: Set<String>
        get() = existingTextReplacements.filter { it.pageIndex == currentPageIndex }.map { it.sourceBlockId }.toSet()
    val selectedImage: DetectedImage?
        get() = detectedImages.firstOrNull { it.id == selectedImageId }
    val selectedText: TextOverlayEdit?
        get() = textEdits.firstOrNull { it.id == selectedTextId }
    val selectedShape: ShapeElement?
        get() = shapes.firstOrNull { it.id == selectedShapeId }
    val selectedTable: TableElement?
        get() = tables.firstOrNull { it.id == selectedTableId }
    val importedFontsCount: Int
        get() = fonts.count { !it.isBuiltIn }
    val canUndo: Boolean
        get() = undoStack.isNotEmpty()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val fontManager = FontManager(application)
    val pdfHelper = PdfEditorHelper(application, fontManager)
    private val prefsRepo = PreferencesRepository(application)

    private val _uiState = MutableStateFlow(FastPdfUiState())
    val uiState: StateFlow<FastPdfUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>()
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    init {
        refreshFonts()
        viewModelScope.launch {
            prefsRepo.themeModeFlow.collect { mode ->
                _uiState.update { it.copy(themeMode = mode) }
            }
        }
        viewModelScope.launch {
            prefsRepo.appLanguageFlow.collect { lang ->
                _uiState.update { it.copy(appLanguage = lang) }
            }
        }
        viewModelScope.launch {
            prefsRepo.recentPdfsFlow.collect { list ->
                _uiState.update { it.copy(recentFiles = list) }
            }
        }
        viewModelScope.launch {
            val lastFont = prefsRepo.lastFontIdFlow.first()
            if (lastFont != null && fontManager.getAllFonts().any { it.id == lastFont }) {
                _uiState.update { it.copy(activeFontId = lastFont) }
            }
        }
    }

    private fun localizedStr(@StringRes resId: Int, vararg formatArgs: Any): String {
        val ctx = getApplication<Application>().createLocalizedContext(_uiState.value.appLanguage)
        return ctx.getString(resId, *formatArgs)
    }

    fun setShowLanguageSheet(visible: Boolean) {
        _uiState.update { it.copy(showLanguageSheet = visible) }
    }

    fun setAppLanguage(language: AppLanguage) {
        val app = getApplication<Application>()
        _uiState.update { it.copy(appLanguage = language, showLanguageSheet = false) }
        app.syncSystemAppLocale(language)
        viewModelScope.launch {
            prefsRepo.setAppLanguage(language)
            val label = if (language == AppLanguage.SYSTEM) {
                localizedStr(R.string.language_system_title)
            } else {
                language.nativeName
            }
            _snackbarEvents.emit(localizedStr(R.string.language_changed_toast, label))
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            prefsRepo.setThemeMode(mode)
        }
    }

    fun refreshFonts() {
        val allFonts = fontManager.getAllFonts()
        _uiState.update { state ->
            val validActive = if (allFonts.any { it.id == state.activeFontId }) {
                state.activeFontId
            } else {
                PdfFontItem.ID_HELVETICA
            }
            state.copy(fonts = allFonts, activeFontId = validActive)
        }
    }

    fun setShowFontManagerSheet(visible: Boolean) {
        _uiState.update { it.copy(showFontManagerSheet = visible) }
    }

    fun selectActiveFont(fontId: String) {
        _uiState.update { it.copy(activeFontId = fontId) }
        viewModelScope.launch { prefsRepo.setLastSelectedFontId(fontId) }
    }

    fun importFontUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingMessage = localizedStr(R.string.msg_copying_font)) }
            fontManager.importFont(uri)
                .onSuccess { imported ->
                    refreshFonts()
                    selectActiveFont(imported.id)
                    _uiState.update { it.copy(isLoading = false) }
                    _snackbarEvents.emit(localizedStr(R.string.msg_font_imported, imported.displayName))
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false) }
                    _snackbarEvents.emit(err.message ?: localizedStr(R.string.msg_font_import_failed))
                }
        }
    }

    fun deleteFont(fontItem: PdfFontItem) {
        viewModelScope.launch {
            if (fontManager.deleteFont(fontItem)) {
                refreshFonts()
                _snackbarEvents.emit(localizedStr(R.string.msg_font_deleted, fontItem.displayName))
            }
        }
    }

    fun openPdfFromUri(uri: Uri) {
        val app = getApplication<Application>()
        runCatching {
            app.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingMessage = localizedStr(R.string.msg_opening_pdf)) }
            pdfHelper.importPdfToWorkspace(uri)
                .onSuccess { info ->
                    prefsRepo.addRecentPdf(
                        RecentPdfItem(
                            uriString = uri.toString(),
                            fileName = info.fileName,
                            pageCount = info.pageCount,
                            lastOpenedMillis = System.currentTimeMillis(),
                            fileSizeBytes = info.fileSizeBytes,
                            isSample = false
                        )
                    )
                    enterEditor(info)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false) }
                    _snackbarEvents.emit(err.message ?: localizedStr(R.string.msg_open_pdf_failed))
                }
        }
    }

    fun openRecentItem(item: RecentPdfItem) {
        if (item.isSample) {
            val file = File(item.uriString)
            if (file.exists()) {
                viewModelScope.launch {
                    _uiState.update { it.copy(isLoading = true, loadingMessage = localizedStr(R.string.msg_opening_sample)) }
                    pdfHelper.openLocalPdfFile(file, item.fileName)
                        .onSuccess { enterEditor(it) }
                        .onFailure { openSamplePdf() }
                }
            } else {
                openSamplePdf()
            }
        } else {
            openPdfFromUri(Uri.parse(item.uriString))
        }
    }

    fun removeRecentItem(item: RecentPdfItem) {
        viewModelScope.launch { prefsRepo.removeRecentPdf(item.uriString) }
    }

    fun clearRecentFiles() {
        viewModelScope.launch { prefsRepo.clearRecentPdfs() }
    }

    fun setShowCreatePdfDialog(visible: Boolean) {
        _uiState.update { it.copy(showCreatePdfDialog = visible) }
    }

    fun createNewBlankPdf(
        fileName: String,
        widthPt: Float,
        heightPt: Float,
        pageCount: Int
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    showCreatePdfDialog = false,
                    isLoading = true,
                    loadingMessage = localizedStr(R.string.msg_creating_new_pdf)
                )
            }
            pdfHelper.createNewPdf(
                fileName = fileName,
                widthPt = widthPt,
                heightPt = heightPt,
                pageCount = pageCount
            ).onSuccess { info ->
                prefsRepo.addRecentPdf(
                    RecentPdfItem(
                        uriString = info.originalFile.absolutePath,
                        fileName = info.fileName,
                        pageCount = info.pageCount,
                        lastOpenedMillis = System.currentTimeMillis(),
                        fileSizeBytes = info.fileSizeBytes,
                        isSample = true
                    )
                )
                enterEditor(info)
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false) }
                _snackbarEvents.emit(err.message ?: localizedStr(R.string.msg_create_pdf_failed))
            }
        }
    }

    fun openSamplePdf() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingMessage = localizedStr(R.string.msg_preparing_sample)) }
            pdfHelper.createSamplePdf()
                .onSuccess { info ->
                    prefsRepo.addRecentPdf(
                        RecentPdfItem(
                            uriString = info.originalFile.absolutePath,
                            fileName = info.fileName,
                            pageCount = info.pageCount,
                            lastOpenedMillis = System.currentTimeMillis(),
                            fileSizeBytes = info.fileSizeBytes,
                            isSample = true
                        )
                    )
                    enterEditor(info)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false) }
                    _snackbarEvents.emit(err.message ?: localizedStr(R.string.msg_sample_failed))
                }
        }
    }

    private suspend fun enterEditor(info: PdfEditorHelper.LoadedPdfInfo) {
        _uiState.update {
            it.copy(
                screen = AppScreen.EDITOR,
                originalPdfFile = info.originalFile,
                previewPdfFile = info.originalFile,
                documentName = info.fileName,
                documentSizeBytes = info.fileSizeBytes,
                currentPageIndex = 0,
                pageCount = info.pageCount,
                activeTool = EditorTool.EDIT_TEXT,
                detectedImages = emptyList(),
                selectedImageId = null,
                detectedTextBlocks = emptyList(),
                selectedTextBlockId = null,
                textEdits = emptyList(),
                selectedTextId = null,
                existingTextReplacements = emptyList(),
                imageReplacements = emptyList(),
                shapes = emptyList(),
                selectedShapeId = null,
                tables = emptyList(),
                selectedTableId = null,
                undoStack = emptyList(),
                textSheetSession = null,
                showCreateObjectsSheet = false,
                editingShape = null,
                showTableBuilderDialog = false,
                editingTable = null,
                editingTableCell = null,
                exportResult = null,
                isLoading = true,
                loadingMessage = localizedStr(R.string.msg_rendering_page)
            )
        }
        loadPageAndDetectObjects(info.originalFile, info.originalFile, 0)
    }

    private suspend fun loadPageAndDetectObjects(
        originalFile: File,
        previewFile: File,
        pageIndex: Int
    ) {
        val rendered = pdfHelper.renderPage(previewFile, pageIndex)
        val images = pdfHelper.detectImagesOnPage(previewFile, pageIndex)
        // Deteksi blok teks selalu dari file PDF asli agar posisi & font asli konsisten saat re-edit
        val textBlocks = pdfHelper.detectTextBlocksOnPage(originalFile, pageIndex)

        rendered.onSuccess { page ->
            val oldBitmap = _uiState.value.pageBitmap
            _uiState.update {
                it.copy(
                    currentPageIndex = pageIndex,
                    pageBitmap = page.bitmap,
                    pageWidthPt = page.pageWidthPt,
                    pageHeightPt = page.pageHeightPt,
                    detectedImages = images,
                    detectedTextBlocks = textBlocks,
                    selectedImageId = null,
                    selectedTextBlockId = null,
                    isLoading = false
                )
            }
            if (oldBitmap != null && oldBitmap !== page.bitmap && !oldBitmap.isRecycled) {
                oldBitmap.recycle()
            }
        }.onFailure { err ->
            _uiState.update { it.copy(isLoading = false) }
            _snackbarEvents.emit(err.message ?: localizedStr(R.string.msg_render_failed))
        }
    }

    fun navigateBackToHome() {
        val oldBitmap = _uiState.value.pageBitmap
        _uiState.update {
            it.copy(
                screen = AppScreen.HOME,
                selectedImageId = null,
                selectedTextId = null,
                selectedTextBlockId = null,
                textSheetSession = null,
                showResetConfirm = false,
                pageBitmap = null
            )
        }
        if (oldBitmap != null && !oldBitmap.isRecycled) {
            oldBitmap.recycle()
        }
        pdfHelper.closeRenderer()
    }

    fun goToPage(targetIndex: Int) {
        val state = _uiState.value
        val original = state.originalPdfFile ?: return
        val preview = state.previewPdfFile ?: original
        val clamped = targetIndex.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
        if (clamped == state.currentPageIndex) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = localizedStr(R.string.msg_loading_page, clamped + 1),
                    selectedTextId = null,
                    selectedTextBlockId = null,
                    selectedImageId = null
                )
            }
            loadPageAndDetectObjects(original, preview, clamped)
        }
    }

    /**
     * Beralih tegas antara Mode "Edit Teks" dan Mode "Edit Gambar".
     */
    fun setEditorTool(tool: EditorTool) {
        val state = _uiState.value
        if (tool == EditorTool.OBJECTS) {
            _uiState.update {
                it.copy(
                    activeTool = EditorTool.OBJECTS,
                    selectedImageId = null,
                    selectedTextId = null,
                    selectedTextBlockId = null
                )
            }
            return
        }
        if (state.activeTool == tool) return

        _uiState.update {
            it.copy(
                activeTool = tool,
                selectedImageId = null,
                selectedTextId = null,
                selectedTextBlockId = null,
                selectedShapeId = null,
                selectedTableId = null
            )
        }

        viewModelScope.launch {
            val msg = when (tool) {
                EditorTool.EDIT_IMAGE -> {
                    val count = state.detectedImages.size
                    if (count > 0) localizedStr(R.string.msg_images_detected, count)
                    else localizedStr(R.string.msg_no_images_page)
                }
                EditorTool.EDIT_TEXT -> {
                    val count = state.detectedTextBlocks.size
                    if (count > 0) localizedStr(R.string.msg_text_blocks_detected, count)
                    else localizedStr(R.string.msg_no_text_blocks_page)
                }
                EditorTool.OBJECTS -> localizedStr(R.string.editor_objects_hint)
            }
            _snackbarEvents.emit(msg)
        }
    }

    fun selectImage(image: DetectedImage?) {
        if (_uiState.value.activeTool != EditorTool.EDIT_IMAGE) return
        _uiState.update {
            it.copy(
                selectedImageId = image?.id,
                selectedTextId = null,
                selectedTextBlockId = null
            )
        }
    }

    fun replaceSelectedImage(uri: Uri) {
        val state = _uiState.value
        val targetImage = state.selectedImage ?: return
        val originalFile = state.originalPdfFile ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingMessage = localizedStr(R.string.msg_processing_image)) }
            pdfHelper.prepareImageReplacement(uri, targetImage)
                .onSuccess { newRep ->
                    val existing = state.imageReplacements.firstOrNull {
                        it.pageIndex == newRep.pageIndex &&
                            it.imageNameKey == newRep.imageNameKey &&
                            it.resourcePath == newRep.resourcePath
                    }
                    val updatedList = state.imageReplacements.filterNot { it === existing } + newRep
                    val action = PdfEditAction.ReplaceImage(
                        replacement = newRep,
                        previousReplacement = existing
                    )

                    val rebuilt = pdfHelper.buildPreviewPdfWithEdits(
                        originalFile = originalFile,
                        imageReplacements = updatedList,
                        existingTextReplacements = state.existingTextReplacements
                    )
                    rebuilt.onSuccess { previewFile ->
                        _uiState.update {
                            it.copy(
                                imageReplacements = updatedList,
                                undoStack = it.undoStack + action,
                                previewPdfFile = previewFile
                            )
                        }
                        loadPageAndDetectObjects(originalFile, previewFile, state.currentPageIndex)
                        val modeInfo = when {
                            newRep.useDirectJpegStream -> localizedStr(R.string.msg_jpg_direct)
                            newRep.wasCropped -> localizedStr(R.string.msg_img_cropped, newRep.targetWidthPx, newRep.targetHeightPx)
                            else -> localizedStr(R.string.msg_img_lossless, newRep.targetWidthPx, newRep.targetHeightPx)
                        }
                        _snackbarEvents.emit(modeInfo)
                    }.onFailure { err ->
                        _uiState.update { it.copy(isLoading = false) }
                        _snackbarEvents.emit(err.message ?: localizedStr(R.string.msg_img_preview_failed))
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false) }
                    _snackbarEvents.emit(err.message ?: localizedStr(R.string.msg_img_process_failed))
                }
        }
    }

    /**
     * Saat pengguna mengetuk teks asli PDF di Mode "Edit Teks":
     * Auto-match font via FontManager.findMatchingFont(pdfFontName) + ambil sampel warna background lokal!
     */
    fun openExistingTextBlockEditor(block: DetectedTextBlock) {
        if (_uiState.value.activeTool != EditorTool.EDIT_TEXT) return
        val state = _uiState.value
        val existingRep = state.existingTextReplacements.firstOrNull {
            it.pageIndex == block.pageIndex && it.sourceBlockId == block.id
        }

        val fontMatch = fontManager.findMatchingFont(
            pdfFontName = block.rawFontName,
            fallbackFontId = state.activeFontId
        )

        val sampledBg = existingRep?.backgroundColorArgb
            ?: pdfHelper.sampleBackgroundColor(state.pageBitmap, block.normalizedBounds)

        val draft = TextOverlayEdit(
            id = existingRep?.id ?: block.id,
            pageIndex = block.pageIndex,
            text = existingRep?.newText ?: block.text,
            normalizedX = block.normalizedBounds.left,
            normalizedY = block.normalizedBounds.top,
            fontSizePt = existingRep?.fontSizePt ?: block.fontSizeInPt,
            colorArgb = existingRep?.colorArgb ?: block.colorArgb,
            fontId = existingRep?.fontId ?: fontMatch.fontItem.id,
            fontName = existingRep?.fontName ?: fontMatch.fontItem.displayName,
            coverBackground = false,
            isBold = existingRep?.isBold ?: fontMatch.isBold,
            isItalic = existingRep?.isItalic ?: fontMatch.isItalic,
            alignment = existingRep?.alignment ?: com.example.pdf.TextAlignMode.LEFT,
            underlineStyle = existingRep?.underlineStyle ?: com.example.pdf.UnderlineStyle.NONE,
            isStrikethrough = existingRep?.isStrikethrough ?: false,
            highlightColorArgb = existingRep?.highlightColorArgb
        )

        _uiState.update {
            it.copy(
                selectedTextBlockId = block.id,
                selectedTextId = null,
                selectedImageId = null,
                textSheetSession = TextSheetSession(
                    draft = draft,
                    isExistingOverlay = false,
                    sourcePdfBlock = block,
                    existingReplacement = existingRep,
                    detectedFontMatch = fontMatch,
                    sampledBackgroundColorArgb = sampledBg
                )
            )
        }
    }

    fun openAddTextSheet() {
        val state = _uiState.value
        val activeFont = fontManager.findFontById(state.activeFontId)
        val draft = TextOverlayEdit(
            pageIndex = state.currentPageIndex,
            text = "",
            normalizedX = 0.14f,
            normalizedY = 0.22f,
            fontSizePt = 20f,
            colorArgb = 0xFF101522.toInt(),
            fontId = activeFont.id,
            fontName = activeFont.displayName,
            coverBackground = false
        )
        _uiState.update {
            it.copy(
                selectedImageId = null,
                selectedTextBlockId = null,
                textSheetSession = TextSheetSession(
                    draft = draft,
                    isExistingOverlay = false
                )
            )
        }
    }

    fun openEditTextSheet(item: TextOverlayEdit) {
        _uiState.update {
            it.copy(
                selectedTextId = item.id,
                selectedImageId = null,
                selectedTextBlockId = null,
                textSheetSession = TextSheetSession(
                    draft = item,
                    isExistingOverlay = true
                )
            )
        }
    }

    fun dismissTextSheet() {
        _uiState.update { it.copy(textSheetSession = null, selectedTextBlockId = null) }
    }

    fun saveTextSheet(updatedDraft: TextOverlayEdit) {
        val state = _uiState.value
        val session = state.textSheetSession ?: return
        val sourceBlock = session.sourcePdfBlock

        // Kasus A: Mengedit blok teks asli yang sudah ada di PDF
        if (sourceBlock != null) {
            val originalFile = state.originalPdfFile ?: return
            val fontMeta = fontManager.findFontById(updatedDraft.fontId)
            val newRep = ExistingTextReplacement(
                sourceBlockId = sourceBlock.id,
                pageIndex = sourceBlock.pageIndex,
                originalText = sourceBlock.text,
                newText = updatedDraft.text,
                coverRectDisplayPt = sourceBlock.displayBoundsPt,
                baselineXPt = sourceBlock.baselineXPt,
                baselineYPt = sourceBlock.baselineYPt,
                fontSizePt = updatedDraft.fontSizePt,
                colorArgb = updatedDraft.colorArgb,
                backgroundColorArgb = 0x00000000,
                coverOldBackground = false,
                fontId = fontMeta.id,
                fontName = fontMeta.displayName,
                detectedFontName = sourceBlock.cleanFontName,
                isBold = updatedDraft.isBold,
                isItalic = updatedDraft.isItalic,
                alignment = updatedDraft.alignment,
                underlineStyle = updatedDraft.underlineStyle,
                isStrikethrough = updatedDraft.isStrikethrough,
                highlightColorArgb = updatedDraft.highlightColorArgb,
                originalPdfBounds = sourceBlock.pdfBounds
            )

            val previousRep = session.existingReplacement
            val updatedList = state.existingTextReplacements
                .filterNot { it.pageIndex == newRep.pageIndex && it.sourceBlockId == newRep.sourceBlockId } + newRep

            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        textSheetSession = null,
                        selectedTextBlockId = null,
                        isLoading = true,
                        loadingMessage = localizedStr(R.string.msg_updating_text)
                    )
                }
                val rebuilt = pdfHelper.buildPreviewPdfWithEdits(
                    originalFile = originalFile,
                    imageReplacements = state.imageReplacements,
                    existingTextReplacements = updatedList
                )
                rebuilt.onSuccess { previewFile ->
                    _uiState.update {
                        it.copy(
                            existingTextReplacements = updatedList,
                            undoStack = it.undoStack + PdfEditAction.ReplaceExistingText(newRep, previousRep),
                            previewPdfFile = previewFile
                        )
                    }
                    loadPageAndDetectObjects(originalFile, previewFile, state.currentPageIndex)
                }.onFailure { err ->
                    _uiState.update { it.copy(isLoading = false) }
                    _snackbarEvents.emit(err.message ?: localizedStr(R.string.msg_render_failed))
                }
            }
            return
        }

        // Kasus B: Menambah / mengedit teks vektor overlay baru
        if (updatedDraft.text.isBlank()) {
            dismissTextSheet()
            return
        }
        val existing = state.textEdits.firstOrNull { it.id == updatedDraft.id }
        val font = fontManager.findFontById(updatedDraft.fontId)
        val finalized = updatedDraft.copy(fontName = font.displayName)

        if (existing == null) {
            _uiState.update {
                it.copy(
                    textEdits = it.textEdits + finalized,
                    undoStack = it.undoStack + PdfEditAction.AddText(finalized),
                    selectedTextId = finalized.id,
                    activeFontId = font.id,
                    activeTool = EditorTool.EDIT_TEXT,
                    textSheetSession = null
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    textEdits = it.textEdits.map { item -> if (item.id == finalized.id) finalized else item },
                    undoStack = it.undoStack + PdfEditAction.UpdateText(existing, finalized),
                    selectedTextId = finalized.id,
                    activeFontId = font.id,
                    textSheetSession = null
                )
            }
        }
        viewModelScope.launch { prefsRepo.setLastSelectedFontId(font.id) }
    }

    fun revertExistingTextBlock(rep: ExistingTextReplacement) {
        val state = _uiState.value
        val originalFile = state.originalPdfFile ?: return
        val updatedList = state.existingTextReplacements.filterNot {
            it.pageIndex == rep.pageIndex && it.sourceBlockId == rep.sourceBlockId
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    textSheetSession = null,
                    selectedTextBlockId = null,
                    isLoading = true,
                    loadingMessage = localizedStr(R.string.msg_restoring_text)
                )
            }
            val rebuilt = pdfHelper.buildPreviewPdfWithEdits(
                originalFile = originalFile,
                imageReplacements = state.imageReplacements,
                existingTextReplacements = updatedList
            )
            rebuilt.onSuccess { previewFile ->
                _uiState.update {
                    it.copy(
                        existingTextReplacements = updatedList,
                        undoStack = it.undoStack + PdfEditAction.DeleteExistingTextReplacement(rep),
                        previewPdfFile = previewFile
                    )
                }
                loadPageAndDetectObjects(originalFile, previewFile, state.currentPageIndex)
            }.onFailure {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun selectText(textId: String?) {
        if (_uiState.value.activeTool != EditorTool.EDIT_TEXT) return
        _uiState.update {
            it.copy(
                selectedTextId = textId,
                selectedTextBlockId = null,
                selectedImageId = null
            )
        }
    }

    fun moveTextOverlay(textId: String, newNormX: Float, newNormY: Float) {
        _uiState.update { state ->
            state.copy(
                textEdits = state.textEdits.map { item ->
                    if (item.id == textId) {
                        item.copy(
                            normalizedX = newNormX.coerceIn(0.01f, 0.92f),
                            normalizedY = newNormY.coerceIn(0.01f, 0.94f)
                        )
                    } else item
                }
            )
        }
    }

    fun deleteText(textId: String) {
        val state = _uiState.value
        val existing = state.textEdits.firstOrNull { it.id == textId } ?: return
        _uiState.update {
            it.copy(
                textEdits = it.textEdits.filterNot { item -> item.id == textId },
                undoStack = it.undoStack + PdfEditAction.DeleteText(existing),
                selectedTextId = null,
                textSheetSession = null
            )
        }
    }

    fun toggleNudgeStep() {
        _uiState.update {
            it.copy(nudgeStepPt = if (it.nudgeStepPt < 0.75f) 1f else 0.5f)
        }
    }

    fun nudgeSelectedText(dxPt: Float, dyPt: Float) {
        val state = _uiState.value
        val target = state.selectedText ?: return
        val wPt = state.pageWidthPt.coerceAtLeast(1f)
        val hPt = state.pageHeightPt.coerceAtLeast(1f)
        moveTextOverlay(
            textId = target.id,
            newNormX = target.normalizedX + (dxPt / wPt),
            newNormY = target.normalizedY + (dyPt / hPt)
        )
    }

    // ===== OBJEK VEKTOR (Garis, Panah, Kotak, Oval) =====

    fun setShowCreateObjectsSheet(visible: Boolean) {
        _uiState.update {
            it.copy(
                showCreateObjectsSheet = visible,
                editingShape = if (visible) it.editingShape else null
            )
        }
    }

    fun openEditShapeSheet(shape: ShapeElement) {
        _uiState.update {
            it.copy(
                editingShape = shape,
                showCreateObjectsSheet = true,
                selectedShapeId = shape.id,
                selectedTableId = null
            )
        }
    }

    fun saveShape(shape: ShapeElement) {
        val state = _uiState.value
        val existing = state.shapes.firstOrNull { it.id == shape.id }
        if (existing == null) {
            _uiState.update {
                it.copy(
                    shapes = it.shapes + shape,
                    undoStack = it.undoStack + PdfEditAction.AddShape(shape),
                    selectedShapeId = shape.id,
                    selectedTableId = null,
                    activeTool = EditorTool.OBJECTS,
                    showCreateObjectsSheet = false,
                    editingShape = null
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    shapes = it.shapes.map { s -> if (s.id == shape.id) shape else s },
                    undoStack = it.undoStack + PdfEditAction.UpdateShape(existing, shape),
                    selectedShapeId = shape.id,
                    showCreateObjectsSheet = false,
                    editingShape = null
                )
            }
        }
    }

    fun selectShape(shapeId: String?) {
        _uiState.update {
            it.copy(
                selectedShapeId = shapeId,
                selectedTableId = if (shapeId != null) null else it.selectedTableId,
                selectedTextId = null,
                selectedImageId = null
            )
        }
    }

    fun moveShape(shapeId: String, newNormX: Float, newNormY: Float) {
        _uiState.update { state ->
            state.copy(
                shapes = state.shapes.map { s ->
                    if (s.id == shapeId) {
                        s.copy(
                            normX = newNormX.coerceIn(0f, 0.96f),
                            normY = newNormY.coerceIn(0f, 0.96f)
                        )
                    } else s
                }
            )
        }
    }

    fun nudgeSelectedShape(dxPt: Float, dyPt: Float) {
        val state = _uiState.value
        val target = state.selectedShape ?: return
        val wPt = state.pageWidthPt.coerceAtLeast(1f)
        val hPt = state.pageHeightPt.coerceAtLeast(1f)
        moveShape(target.id, target.normX + dxPt / wPt, target.normY + dyPt / hPt)
    }

    fun deleteShape(shapeId: String) {
        val existing = _uiState.value.shapes.firstOrNull { it.id == shapeId } ?: return
        _uiState.update {
            it.copy(
                shapes = it.shapes.filterNot { s -> s.id == shapeId },
                undoStack = it.undoStack + PdfEditAction.DeleteShape(existing),
                selectedShapeId = null
            )
        }
    }

    // ===== GRID / TABEL INTERAKTIF =====

    fun setShowTableBuilder(visible: Boolean) {
        _uiState.update {
            it.copy(
                showTableBuilderDialog = visible,
                editingTable = if (visible) it.editingTable else null
            )
        }
    }

    fun openEditTableDialog(table: TableElement) {
        _uiState.update {
            it.copy(
                editingTable = table,
                showTableBuilderDialog = true,
                selectedTableId = table.id,
                selectedShapeId = null
            )
        }
    }

    fun saveTable(table: TableElement) {
        val state = _uiState.value
        val existing = state.tables.firstOrNull { it.id == table.id }
        if (existing == null) {
            _uiState.update {
                it.copy(
                    tables = it.tables + table,
                    undoStack = it.undoStack + PdfEditAction.AddTable(table),
                    selectedTableId = table.id,
                    selectedShapeId = null,
                    activeTool = EditorTool.OBJECTS,
                    showTableBuilderDialog = false,
                    editingTable = null
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    tables = it.tables.map { t -> if (t.id == table.id) table else t },
                    undoStack = it.undoStack + PdfEditAction.UpdateTable(existing, table),
                    selectedTableId = table.id,
                    showTableBuilderDialog = false,
                    editingTable = null
                )
            }
        }
    }

    fun selectTable(tableId: String?) {
        _uiState.update {
            it.copy(
                selectedTableId = tableId,
                selectedShapeId = if (tableId != null) null else it.selectedShapeId,
                selectedTextId = null,
                selectedImageId = null
            )
        }
    }

    fun moveTable(tableId: String, newNormX: Float, newNormY: Float) {
        _uiState.update { state ->
            state.copy(
                tables = state.tables.map { t ->
                    if (t.id == tableId) {
                        t.copy(
                            normX = newNormX.coerceIn(0f, 0.94f),
                            normY = newNormY.coerceIn(0f, 0.94f)
                        )
                    } else t
                }
            )
        }
    }

    fun nudgeSelectedTable(dxPt: Float, dyPt: Float) {
        val state = _uiState.value
        val target = state.selectedTable ?: return
        val wPt = state.pageWidthPt.coerceAtLeast(1f)
        val hPt = state.pageHeightPt.coerceAtLeast(1f)
        moveTable(target.id, target.normX + dxPt / wPt, target.normY + dyPt / hPt)
    }

    fun deleteTable(tableId: String) {
        val existing = _uiState.value.tables.firstOrNull { it.id == tableId } ?: return
        _uiState.update {
            it.copy(
                tables = it.tables.filterNot { t -> t.id == tableId },
                undoStack = it.undoStack + PdfEditAction.DeleteTable(existing),
                selectedTableId = null,
                editingTableCell = null
            )
        }
    }

    fun openTableCellEditor(tableId: String, row: Int, col: Int) {
        val table = _uiState.value.tables.firstOrNull { it.id == tableId } ?: return
        val cell = table.cellAt(row, col)
        _uiState.update {
            it.copy(
                selectedTableId = tableId,
                selectedShapeId = null,
                editingTableCell = tableId to cell
            )
        }
    }

    fun dismissTableCellEditor() {
        _uiState.update { it.copy(editingTableCell = null) }
    }

    fun saveTableCell(tableId: String, updatedCell: TableCell) {
        val state = _uiState.value
        val table = state.tables.firstOrNull { it.id == tableId } ?: return
        val updatedCells = table.cells.filterNot { it.row == updatedCell.row && it.col == updatedCell.col } + updatedCell
        val updatedTable = table.copy(cells = updatedCells)
        _uiState.update {
            it.copy(
                tables = it.tables.map { t -> if (t.id == tableId) updatedTable else t },
                undoStack = it.undoStack + PdfEditAction.UpdateTable(table, updatedTable),
                editingTableCell = null
            )
        }
    }

    fun clearTableCellImage(tableId: String, row: Int, col: Int) {
        val state = _uiState.value
        val table = state.tables.firstOrNull { it.id == tableId } ?: return
        val cell = table.cellAt(row, col).copy(
            imageFilePath = null,
            imageMimeType = "",
            imageIsDirectJpeg = false,
            imageWasCropped = false
        )
        val updatedCells = table.cells.filterNot { it.row == row && it.col == col } + cell
        val updatedTable = table.copy(cells = updatedCells)
        _uiState.update {
            it.copy(
                tables = it.tables.map { t -> if (t.id == tableId) updatedTable else t },
                undoStack = it.undoStack + PdfEditAction.UpdateTable(table, updatedTable),
                editingTableCell = tableId to cell
            )
        }
    }

    fun setPendingCellImageTarget(tableId: String, row: Int, col: Int) {
        _uiState.update { it.copy(pendingCellImageTarget = tableId to (row to col)) }
    }

    fun applyImageToTableCell(uri: Uri) {
        val state = _uiState.value
        val target = state.pendingCellImageTarget ?: return
        val (tableId, coords) = target
        val (row, col) = coords
        val table = state.tables.firstOrNull { it.id == tableId } ?: return
        val colW = table.columnWidthsPt.getOrNull(col) ?: 60f
        val rowH = table.rowHeightsPt.getOrNull(row) ?: 28f

        viewModelScope.launch {
            _uiState.update { it.copy(pendingCellImageTarget = null, isLoading = true, loadingMessage = localizedStr(R.string.msg_processing_image)) }
            pdfHelper.prepareTableCellImage(uri, colW, rowH)
                .onSuccess { cached ->
                    val updatedCell = table.cellAt(row, col).copy(
                        imageFilePath = cached.filePath,
                        imageMimeType = cached.mimeType,
                        imageIsDirectJpeg = cached.isDirectJpeg,
                        imageWasCropped = cached.wasCropped
                    )
                    val updatedCells = table.cells.filterNot { it.row == row && it.col == col } + updatedCell
                    val updatedTable = table.copy(cells = updatedCells)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            tables = it.tables.map { t -> if (t.id == tableId) updatedTable else t },
                            undoStack = it.undoStack + PdfEditAction.UpdateTable(table, updatedTable),
                            editingTableCell = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false) }
                    _snackbarEvents.emit(err.message ?: localizedStr(R.string.msg_img_process_failed))
                }
        }
    }

    fun undoLastAction() {
        val state = _uiState.value
        val last = state.undoStack.lastOrNull() ?: return
        val remaining = state.undoStack.dropLast(1)

        when (last) {
            is PdfEditAction.AddText -> {
                _uiState.update {
                    it.copy(
                        textEdits = it.textEdits.filterNot { t -> t.id == last.item.id },
                        undoStack = remaining,
                        selectedTextId = if (it.selectedTextId == last.item.id) null else it.selectedTextId
                    )
                }
            }

            is PdfEditAction.UpdateText -> {
                _uiState.update {
                    it.copy(
                        textEdits = it.textEdits.map { t -> if (t.id == last.previous.id) last.previous else t },
                        undoStack = remaining
                    )
                }
            }

            is PdfEditAction.DeleteText -> {
                _uiState.update {
                    it.copy(
                        textEdits = it.textEdits + last.item,
                        undoStack = remaining,
                        selectedTextId = last.item.id
                    )
                }
            }

            is PdfEditAction.ReplaceExistingText -> {
                val originalFile = state.originalPdfFile ?: return
                val updatedList = state.existingTextReplacements
                    .filterNot {
                        it.pageIndex == last.replacement.pageIndex &&
                            it.sourceBlockId == last.replacement.sourceBlockId
                    }
                    .let { list -> if (last.previous != null) list + last.previous else list }

                rebuildPreviewAndRefresh(originalFile, state.imageReplacements, updatedList, remaining, state.currentPageIndex)
            }

            is PdfEditAction.DeleteExistingTextReplacement -> {
                val originalFile = state.originalPdfFile ?: return
                val updatedList = state.existingTextReplacements + last.previous
                rebuildPreviewAndRefresh(originalFile, state.imageReplacements, updatedList, remaining, state.currentPageIndex)
            }

            is PdfEditAction.ReplaceImage -> {
                val originalFile = state.originalPdfFile ?: return
                val updatedReplacements = state.imageReplacements
                    .filterNot {
                        it.pageIndex == last.replacement.pageIndex &&
                            it.imageNameKey == last.replacement.imageNameKey &&
                            it.resourcePath == last.replacement.resourcePath
                    }
                    .let { list ->
                        if (last.previousReplacement != null) list + last.previousReplacement else list
                    }

                rebuildPreviewAndRefresh(originalFile, updatedReplacements, state.existingTextReplacements, remaining, state.currentPageIndex)
            }

            is PdfEditAction.AddShape -> {
                _uiState.update {
                    it.copy(
                        shapes = it.shapes.filterNot { s -> s.id == last.shape.id },
                        undoStack = remaining,
                        selectedShapeId = if (it.selectedShapeId == last.shape.id) null else it.selectedShapeId
                    )
                }
            }

            is PdfEditAction.UpdateShape -> {
                _uiState.update {
                    it.copy(
                        shapes = it.shapes.map { s -> if (s.id == last.previous.id) last.previous else s },
                        undoStack = remaining
                    )
                }
            }

            is PdfEditAction.DeleteShape -> {
                _uiState.update {
                    it.copy(
                        shapes = it.shapes + last.shape,
                        undoStack = remaining,
                        selectedShapeId = last.shape.id
                    )
                }
            }

            is PdfEditAction.AddTable -> {
                _uiState.update {
                    it.copy(
                        tables = it.tables.filterNot { t -> t.id == last.table.id },
                        undoStack = remaining,
                        selectedTableId = if (it.selectedTableId == last.table.id) null else it.selectedTableId
                    )
                }
            }

            is PdfEditAction.UpdateTable -> {
                _uiState.update {
                    it.copy(
                        tables = it.tables.map { t -> if (t.id == last.previous.id) last.previous else t },
                        undoStack = remaining
                    )
                }
            }

            is PdfEditAction.DeleteTable -> {
                _uiState.update {
                    it.copy(
                        tables = it.tables + last.table,
                        undoStack = remaining,
                        selectedTableId = last.table.id
                    )
                }
            }
        }
    }

    private fun rebuildPreviewAndRefresh(
        originalFile: File,
        images: List<ImageReplacementEdit>,
        existingTexts: List<ExistingTextReplacement>,
        remainingUndo: List<PdfEditAction>,
        pageIndex: Int
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingMessage = localizedStr(R.string.msg_restoring_image)) }
            pdfHelper.buildPreviewPdfWithEdits(originalFile, images, existingTexts)
                .onSuccess { previewFile ->
                    _uiState.update {
                        it.copy(
                            imageReplacements = images,
                            existingTextReplacements = existingTexts,
                            undoStack = remainingUndo,
                            previewPdfFile = previewFile
                        )
                    }
                    loadPageAndDetectObjects(originalFile, previewFile, pageIndex)
                }
                .onFailure {
                    _uiState.update { it.copy(isLoading = false) }
                }
        }
    }

    fun requestResetConfirm(visible: Boolean) {
        _uiState.update { it.copy(showResetConfirm = visible) }
    }

    fun confirmResetAllChanges() {
        val original = _uiState.value.originalPdfFile ?: return
        val currentPage = _uiState.value.currentPageIndex
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    showResetConfirm = false,
                    textEdits = emptyList(),
                    existingTextReplacements = emptyList(),
                    imageReplacements = emptyList(),
                    shapes = emptyList(),
                    tables = emptyList(),
                    undoStack = emptyList(),
                    selectedTextId = null,
                    selectedTextBlockId = null,
                    selectedImageId = null,
                    selectedShapeId = null,
                    selectedTableId = null,
                    editingTableCell = null,
                    previewPdfFile = original,
                    isLoading = true,
                    loadingMessage = localizedStr(R.string.msg_resetting_doc)
                )
            }
            loadPageAndDetectObjects(original, original, currentPage)
            _snackbarEvents.emit(localizedStr(R.string.msg_reset_done))
        }
    }

    fun exportPdf() {
        val state = _uiState.value
        val original = state.originalPdfFile ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingMessage = localizedStr(R.string.msg_exporting)) }
            pdfHelper.exportToFastPdfFolder(
                originalFile = original,
                baseFileName = state.documentName,
                existingTextReplacements = state.existingTextReplacements,
                textEdits = state.textEdits,
                imageReplacements = state.imageReplacements,
                shapes = state.shapes,
                tables = state.tables
            ).onSuccess { result ->
                _uiState.update { it.copy(isLoading = false, exportResult = result) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, requestFallbackSaveAs = true) }
                _snackbarEvents.emit(err.message ?: localizedStr(R.string.msg_export_pick_folder))
            }
        }
    }

    fun consumeFallbackSaveAsRequest() {
        _uiState.update { it.copy(requestFallbackSaveAs = false) }
    }

    fun exportPdfToCustomUri(uri: Uri) {
        val state = _uiState.value
        val original = state.originalPdfFile ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadingMessage = localizedStr(R.string.msg_exporting_custom)) }
            pdfHelper.exportToCustomUri(
                destinationUri = uri,
                originalFile = original,
                existingTextReplacements = state.existingTextReplacements,
                textEdits = state.textEdits,
                imageReplacements = state.imageReplacements,
                shapes = state.shapes,
                tables = state.tables
            ).onSuccess { result ->
                _uiState.update { it.copy(isLoading = false, exportResult = result) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false) }
                _snackbarEvents.emit(err.message ?: localizedStr(R.string.msg_export_failed))
            }
        }
    }

    fun dismissExportResult() {
        _uiState.update { it.copy(exportResult = null) }
    }

    override fun onCleared() {
        super.onCleared()
        pdfHelper.closeRenderer()
        _uiState.value.pageBitmap?.let { if (!it.isRecycled) it.recycle() }
    }
}
