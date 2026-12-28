package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.i18n.ProvideAppLocale
import com.example.i18n.createLocalizedContext
import com.example.pdf.ExportResult
import com.example.ui.components.CreateNewPdfDialog
import com.example.ui.components.CreateObjectsSheet
import com.example.ui.components.ExportSuccessDialog
import com.example.ui.components.FontManagerSheet
import com.example.ui.components.LanguagePickerSheet
import com.example.ui.components.LoadingOverlay
import com.example.ui.components.TableBuilderDialog
import com.example.ui.components.TableCellEditorSheet
import com.example.ui.components.TextEditorSheet
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.FastPdfTheme
import com.example.viewmodel.AppScreen
import com.example.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingPdfIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(Unit) {
                viewModel.snackbarEvents.collect { message ->
                    snackbarHostState.showSnackbar(message)
                }
            }

            // SAF Picker: Buka Dokumen PDF (zero permission)
            val openPdfLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    viewModel.openPdfFromUri(uri)
                }
            }

            // SAF Picker: Import Font .ttf / .otf permanen ke filesDir/fonts/
            val importFontLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    viewModel.importFontUri(uri)
                }
            }

            // Android Photo Picker (zero permission — Google Play compliant!)
            val pickImageLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.PickVisualMedia()
            ) { uri ->
                if (uri != null) {
                    viewModel.replaceSelectedImage(uri)
                }
            }

            // Android Photo Picker for Table Cell image insertion
            val pickCellImageLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.PickVisualMedia()
            ) { uri ->
                if (uri != null) {
                    viewModel.applyImageToTableCell(uri)
                }
            }

            // Fallback SAF Save As (ACTION_CREATE_DOCUMENT) agar export selalu berhasil
            val saveAsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/pdf")
            ) { uri ->
                if (uri != null) {
                    viewModel.exportPdfToCustomUri(uri)
                }
            }

            // Legacy WRITE_EXTERNAL_STORAGE hanya diminta pada Android 9 (API 28) ke bawah
            val legacyStoragePermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    viewModel.exportPdf()
                } else {
                    val suggested = viewModel.pdfHelper.buildExportFileName(state.documentName)
                    saveAsLauncher.launch(suggested)
                }
            }

            LaunchedEffect(state.requestFallbackSaveAs) {
                if (state.requestFallbackSaveAs) {
                    viewModel.consumeFallbackSaveAsRequest()
                    val suggested = viewModel.pdfHelper.buildExportFileName(state.documentName)
                    saveAsLauncher.launch(suggested)
                }
            }

            val triggerExport: () -> Unit = {
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                    val granted = ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        viewModel.exportPdf()
                    } else {
                        legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    }
                } else {
                    viewModel.exportPdf()
                }
            }

            val launchFontPicker: () -> Unit = {
                importFontLauncher.launch(
                    arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/x-font-otf", "application/octet-stream", "*/*")
                )
            }

            ProvideAppLocale(language = state.appLanguage) {
                FastPdfTheme(themeMode = state.themeMode) {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        modifier = Modifier.fillMaxSize()
                    ) { _ ->
                        Box(modifier = Modifier.fillMaxSize()) {
                            AnimatedContent(
                                targetState = state.screen,
                                transitionSpec = {
                                    if (targetState == AppScreen.EDITOR) {
                                        (slideInHorizontally(tween(260)) { it / 4 } + fadeIn(tween(220))) togetherWith
                                            (slideOutHorizontally(tween(220)) { -it / 6 } + fadeOut(tween(180)))
                                    } else {
                                        (slideInHorizontally(tween(260)) { -it / 6 } + fadeIn(tween(220))) togetherWith
                                            (slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(180)))
                                    }
                                },
                                label = "screen_transition"
                            ) { screen ->
                                when (screen) {
                                    AppScreen.HOME -> {
                                        HomeScreen(
                                            state = state,
                                            onOpenPdfClick = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                                            onCreateNewPdfClick = { viewModel.setShowCreatePdfDialog(true) },
                                            onTrySampleClick = viewModel::openSamplePdf,
                                            onImportFontClick = launchFontPicker,
                                            onOpenFontManager = { viewModel.setShowFontManagerSheet(true) },
                                            onOpenLanguageClick = { viewModel.setShowLanguageSheet(true) },
                                            onSelectTheme = viewModel::setThemeMode,
                                            onOpenRecent = viewModel::openRecentItem,
                                            onRemoveRecent = viewModel::removeRecentItem,
                                            onClearRecent = viewModel::clearRecentFiles
                                        )
                                    }

                                AppScreen.EDITOR -> {
                                    EditorScreen(
                                        state = state,
                                        fontManager = viewModel.fontManager,
                                        onBackClick = viewModel::navigateBackToHome,
                                        onUndoClick = viewModel::undoLastAction,
                                        onResetClick = { viewModel.requestResetConfirm(true) },
                                        onConfirmReset = viewModel::confirmResetAllChanges,
                                        onDismissReset = { viewModel.requestResetConfirm(false) },
                                        onSelectTheme = viewModel::setThemeMode,
                                        onExportClick = triggerExport,
                                        onPrevPage = { viewModel.goToPage(state.currentPageIndex - 1) },
                                        onNextPage = { viewModel.goToPage(state.currentPageIndex + 1) },
                                        onAddTextClick = viewModel::openAddTextSheet,
                                        onFontClick = { viewModel.setShowFontManagerSheet(true) },
                                        onSelectEditorTool = viewModel::setEditorTool,
                                        onSelectImage = viewModel::selectImage,
                                        onReplaceImageClick = {
                                            pickImageLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        onTapExistingTextBlock = viewModel::openExistingTextBlockEditor,
                                        onSelectText = viewModel::selectText,
                                        onEditTextClick = viewModel::openEditTextSheet,
                                        onMoveText = viewModel::moveTextOverlay,
                                        onDeleteText = viewModel::deleteText,
                                        onOpenObjectsSheet = { viewModel.setShowCreateObjectsSheet(true) },
                                        onSelectShape = viewModel::selectShape,
                                        onEditShapeClick = viewModel::openEditShapeSheet,
                                        onMoveShape = viewModel::moveShape,
                                        onDeleteShape = viewModel::deleteShape,
                                        onSelectTable = viewModel::selectTable,
                                        onEditTableClick = viewModel::openEditTableDialog,
                                        onTapTableCell = viewModel::openTableCellEditor,
                                        onMoveTable = viewModel::moveTable,
                                        onDeleteTable = viewModel::deleteTable,
                                        onToggleNudgeStep = viewModel::toggleNudgeStep,
                                        onNudgeText = viewModel::nudgeSelectedText,
                                        onNudgeShape = viewModel::nudgeSelectedShape,
                                        onNudgeTable = viewModel::nudgeSelectedTable
                                    )
                                }
                            }
                        }

                        // Font Manager Bottom Sheet
                        if (state.showFontManagerSheet) {
                            FontManagerSheet(
                                fonts = state.fonts,
                                activeFontId = state.activeFontId,
                                fontManager = viewModel.fontManager,
                                onSelectFont = { id ->
                                    viewModel.selectActiveFont(id)
                                    viewModel.setShowFontManagerSheet(false)
                                },
                                onImportFontClick = launchFontPicker,
                                onDeleteFont = viewModel::deleteFont,
                                onDismiss = { viewModel.setShowFontManagerSheet(false) }
                            )
                        }

                        // Add / Edit Vector Text or Existing PDF Text Block Bottom Sheet
                        val session = state.textSheetSession
                        if (session != null) {
                            val existingRep = session.existingReplacement
                            TextEditorSheet(
                                draft = session.draft,
                                isExistingOverlay = session.isExistingOverlay,
                                isEditingPdfText = session.sourcePdfBlock != null,
                                detectedFontMatch = session.detectedFontMatch,
                                sampledBackgroundColorArgb = session.sampledBackgroundColorArgb,
                                fonts = state.fonts,
                                fontManager = viewModel.fontManager,
                                onImportFontClick = launchFontPicker,
                                onSave = viewModel::saveTextSheet,
                                onDelete = if (session.isExistingOverlay) {
                                    { viewModel.deleteText(session.draft.id) }
                                } else null,
                                onRestoreOriginal = if (existingRep != null) {
                                    { viewModel.revertExistingTextBlock(existingRep) }
                                } else null,
                                onDismiss = viewModel::dismissTextSheet
                            )
                        }

                        // Export Success Summary Dialog
                        state.exportResult?.let { result ->
                            ExportSuccessDialog(
                                result = result,
                                onDismiss = viewModel::dismissExportResult,
                                onShare = { shareExportedPdf(it) },
                                onSaveAsCopy = {
                                    val suggested = viewModel.pdfHelper.buildExportFileName(state.documentName)
                                    saveAsLauncher.launch(suggested)
                                }
                            )
                        }

                        // Create New Blank PDF Dialog (A0-A6, B4-B5, US/Intl, F4/Folio, Custom)
                        if (state.showCreatePdfDialog) {
                            CreateNewPdfDialog(
                                onCreatePdf = viewModel::createNewBlankPdf,
                                onDismiss = { viewModel.setShowCreatePdfDialog(false) }
                            )
                        }

                        // Create / Edit Vector Shapes Sheet (Line, Arrow, Rectangle, Oval + Quick Table button)
                        if (state.showCreateObjectsSheet) {
                            CreateObjectsSheet(
                                pageIndex = state.currentPageIndex,
                                editingShape = state.editingShape,
                                onSaveShape = viewModel::saveShape,
                                onOpenCreateTable = { viewModel.setShowTableBuilder(true) },
                                onDismiss = { viewModel.setShowCreateObjectsSheet(false) }
                            )
                        }

                        // Table / Grid Builder Dialog
                        if (state.showTableBuilderDialog) {
                            TableBuilderDialog(
                                pageIndex = state.currentPageIndex,
                                pageWidthPt = state.pageWidthPt,
                                editingTable = state.editingTable,
                                onSaveTable = viewModel::saveTable,
                                onDismiss = { viewModel.setShowTableBuilder(false) }
                            )
                        }

                        // Table Cell Editor Sheet (Text OR Image)
                        state.editingTableCell?.let { (tableId, cell) ->
                            TableCellEditorSheet(
                                cell = cell,
                                fonts = state.fonts,
                                fontManager = viewModel.fontManager,
                                onSaveCell = { updatedCell -> viewModel.saveTableCell(tableId, updatedCell) },
                                onPickImageForCell = {
                                    viewModel.setPendingCellImageTarget(tableId, cell.row, cell.col)
                                    pickCellImageLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onClearImage = { viewModel.clearTableCellImage(tableId, cell.row, cell.col) },
                                onDismiss = viewModel::dismissTableCellEditor
                            )
                        }

                        // Language Picker Bottom Sheet
                        if (state.showLanguageSheet) {
                            LanguagePickerSheet(
                                currentLanguage = state.appLanguage,
                                onSelectLanguage = viewModel::setAppLanguage,
                                onDismiss = { viewModel.setShowLanguageSheet(false) }
                            )
                        }

                        // Loading Overlay
                        if (state.isLoading) {
                            LoadingOverlay(message = state.loadingMessage)
                        }
                    }
                }
            }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingPdfIntent(intent)
    }

    private fun handleIncomingPdfIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri = intent.data ?: return
            viewModel.openPdfFromUri(uri)
        }
    }

    private fun shareExportedPdf(result: ExportResult) {
        val shareUri = result.contentUri ?: result.localFile?.let { file ->
            FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        } ?: return

        val localized = createLocalizedContext(viewModel.uiState.value.appLanguage)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(sendIntent, localized.getString(R.string.share_chooser_title, result.fileName)))
    }
}
