package com.example.pdf

import android.graphics.RectF
import android.net.Uri
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDResources
import java.io.File
import java.util.UUID

/**
 * Representasi font yang dapat dipilih di editor (bawaan PDF Type1 maupun file .ttf/.otf ter-import).
 */
data class PdfFontItem(
    val id: String,
    val displayName: String,
    val isBuiltIn: Boolean,
    val file: File? = null,
    val extension: String = "",
    val isBold: Boolean = false,
    val isItalic: Boolean = false
) {
    companion object {
        const val ID_HELVETICA = "builtin_helvetica"
        const val ID_HELVETICA_BOLD = "builtin_helvetica_bold"
        const val ID_HELVETICA_ITALIC = "builtin_helvetica_italic"
        const val ID_HELVETICA_BOLD_ITALIC = "builtin_helvetica_bold_italic"

        const val ID_TIMES = "builtin_times"
        const val ID_TIMES_BOLD = "builtin_times_bold"
        const val ID_TIMES_ITALIC = "builtin_times_italic"
        const val ID_TIMES_BOLD_ITALIC = "builtin_times_bold_italic"

        const val ID_COURIER = "builtin_courier"
        const val ID_COURIER_BOLD = "builtin_courier_bold"
        const val ID_COURIER_ITALIC = "builtin_courier_italic"
        const val ID_COURIER_BOLD_ITALIC = "builtin_courier_bold_italic"

        /** Daftar ringkas font standar yang ditampilkan di UI pemilih font. */
        val BUILT_IN_FONTS = listOf(
            PdfFontItem(ID_HELVETICA, "Helvetica", isBuiltIn = true, extension = "STD"),
            PdfFontItem(ID_HELVETICA_BOLD, "Helvetica Bold", isBuiltIn = true, extension = "STD", isBold = true),
            PdfFontItem(ID_HELVETICA_ITALIC, "Helvetica Italic", isBuiltIn = true, extension = "STD", isItalic = true),
            PdfFontItem(ID_TIMES, "Times Roman", isBuiltIn = true, extension = "STD"),
            PdfFontItem(ID_TIMES_BOLD, "Times Bold", isBuiltIn = true, extension = "STD", isBold = true),
            PdfFontItem(ID_COURIER, "Courier", isBuiltIn = true, extension = "STD"),
            PdfFontItem(ID_COURIER_BOLD, "Courier Bold", isBuiltIn = true, extension = "STD", isBold = true)
        )

        /** Semua varian Type1 termasuk Bold+Italic untuk auto-match PDF akurat. */
        val ALL_STANDARD_FONTS = BUILT_IN_FONTS + listOf(
            PdfFontItem(ID_HELVETICA_BOLD_ITALIC, "Helvetica Bold Italic", isBuiltIn = true, extension = "STD", isBold = true, isItalic = true),
            PdfFontItem(ID_TIMES_ITALIC, "Times Italic", isBuiltIn = true, extension = "STD", isItalic = true),
            PdfFontItem(ID_TIMES_BOLD_ITALIC, "Times Bold Italic", isBuiltIn = true, extension = "STD", isBold = true, isItalic = true),
            PdfFontItem(ID_COURIER_ITALIC, "Courier Italic", isBuiltIn = true, extension = "STD", isItalic = true),
            PdfFontItem(ID_COURIER_BOLD_ITALIC, "Courier Bold Italic", isBuiltIn = true, extension = "STD", isBold = true, isItalic = true)
        )
    }
}

enum class FontMatchSource {
    IMPORTED_FILE,
    STANDARD_PDF,
    FALLBACK_DEFAULT
}

data class FontMatchResult(
    val fontItem: PdfFontItem,
    val detectedCleanName: String,
    val source: FontMatchSource,
    val isBold: Boolean,
    val isItalic: Boolean
)

/**
 * Representasi gambar XObject yang terdeteksi oleh ImageBoundsFinder di suatu halaman PDF.
 */
data class DetectedImage(
    val id: String,
    val cosName: COSName,
    val nameKey: String,
    val pageIndex: Int,
    /** Bounding box dalam koordinat ruang halaman PDF (origin kiri-bawah, dalam point). */
    val pdfBounds: RectF,
    /** Bounding box ternormalisasi [0..1] terhadap halaman yang telah dirotasi (origin kiri-atas). */
    val normalizedBounds: RectF,
    /** Dimensi piksel asli stream gambar di dalam PDF. */
    val pixelWidth: Int,
    val pixelHeight: Int,
    /** Referensi PDResources pemilik gambar (mendukung gambar di dalam Form XObject bertingkat). */
    val ownerResources: PDResources,
    /** Path index Form XObject menuju ownerResources agar penggantian pada export selalu tepat sasaran. */
    val resourcePath: List<String> = emptyList()
) {
    val aspectRatio: Float
        get() = if (normalizedBounds.height() > 0f) {
            normalizedBounds.width() / normalizedBounds.height()
        } else 1f
}

/**
 * Representasi blok/baris teks asli yang terdeteksi di dalam halaman PDF oleh TextBlockFinder.
 */
data class DetectedTextBlock(
    val id: String,
    val pageIndex: Int,
    val text: String,
    /** Bounding box dalam koordinat PDF asli (origin kiri-bawah, satuan point). */
    val pdfBounds: RectF,
    /** Bounding box pada ruang tampil (origin kiri-atas, satuan point). */
    val displayBoundsPt: RectF,
    /** Bounding box ternormalisasi [0..1] terhadap halaman tampil (origin kiri-atas). */
    val normalizedBounds: RectF,
    /** Posisi baseline X/Y (satuan PDF point, ruang tampil origin kiri-atas) untuk menulis ulang teks tepat posisi. */
    val baselineXPt: Float,
    val baselineYPt: Float,
    val fontSizeInPt: Float,
    val rawFontName: String,
    val cleanFontName: String,
    val colorArgb: Int
)

enum class TextAlignMode {
    LEFT,
    CENTER,
    RIGHT,
    JUSTIFY
}

enum class UnderlineStyle {
    NONE,
    SOLID,
    DASHED
}

object HighlightPresets {
    const val YELLOW = 0xFFFFEB3B.toInt()
    const val NEON_GREEN = 0xFF76FF03.toInt()
    const val LIGHT_BLUE = 0xFF40C4FF.toInt()
    const val PINK = 0xFFFF80AB.toInt()

    val ALL = listOf(YELLOW, NEON_GREEN, LIGHT_BLUE, PINK)
}

/**
 * Penggantian teks asli PDF secara transparan penuh (tanpa kotak penutup background)
 * melalui modifikasi content stream (PDFStreamParser / ContentStreamWriter)
 * dan penulisan ulang teks vektor murni di posisi & fontSizeInPt yang sama persis.
 */
data class ExistingTextReplacement(
    val id: String = UUID.randomUUID().toString(),
    val sourceBlockId: String,
    val pageIndex: Int,
    val originalText: String,
    val newText: String,
    val coverRectDisplayPt: RectF,
    val baselineXPt: Float,
    val baselineYPt: Float,
    val fontSizePt: Float,
    val colorArgb: Int,
    val backgroundColorArgb: Int = 0x00000000,
    val coverOldBackground: Boolean = false,
    val fontId: String,
    val fontName: String,
    val detectedFontName: String = "",
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val alignment: TextAlignMode = TextAlignMode.LEFT,
    val underlineStyle: UnderlineStyle = UnderlineStyle.NONE,
    val isStrikethrough: Boolean = false,
    val highlightColorArgb: Int? = null,
    val originalPdfBounds: RectF = RectF()
)

/**
 * Item teks vektor baru yang ditambahkan oleh pengguna di posisi bebas (transparan penuh)
 * dengan dukungan formatting lengkap: Bold, Italic, Alignment, Underline Solid/Dashed,
 * Strikethrough, dan Stabilo semi-transparan (alpha 0.35f).
 */
data class TextOverlayEdit(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val text: String,
    val normalizedX: Float,
    val normalizedY: Float,
    val fontSizePt: Float = 18f,
    val colorArgb: Int = 0xFF101522.toInt(),
    val fontId: String = PdfFontItem.ID_HELVETICA,
    val fontName: String = "Helvetica",
    val coverBackground: Boolean = false,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val alignment: TextAlignMode = TextAlignMode.LEFT,
    val underlineStyle: UnderlineStyle = UnderlineStyle.NONE,
    val isStrikethrough: Boolean = false,
    val highlightColorArgb: Int? = null,
    /** Lebar kotak teks untuk perataan Center/Right/Justify dalam PDF point (0 = otomatis dari isi teks). */
    val boxWidthPt: Float = 0f
)

typealias TextElement = TextOverlayEdit

enum class ShapeType {
    LINE,
    ARROW,
    RECTANGLE,
    OVAL
}

/**
 * Objek vektor murni: Garis Lurus, Panah, Kotak/Persegi, Lingkaran/Oval.
 * Untuk LINE & ARROW, titik awal = (normX, normY) dan titik akhir = (normX + normWidth, normY + normHeight).
 */
data class ShapeElement(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val type: ShapeType,
    val normX: Float,
    val normY: Float,
    val normWidth: Float,
    val normHeight: Float,
    val strokeColorArgb: Int = 0xFFD9383A.toInt(),
    val strokeWidthPt: Float = 2f,
    val isDashed: Boolean = false,
    val fillColorArgb: Int? = null
)

enum class TableType {
    BLANK,
    AUTO_NUMBERED
}

data class TableCell(
    val row: Int,
    val col: Int,
    val text: String = "",
    val fontId: String = PdfFontItem.ID_HELVETICA,
    val fontName: String = "Helvetica",
    val fontSizePt: Float = 10.5f,
    val colorArgb: Int = 0xFF101522.toInt(),
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val alignment: TextAlignMode = TextAlignMode.LEFT,
    val underlineStyle: UnderlineStyle = UnderlineStyle.NONE,
    val isStrikethrough: Boolean = false,
    val highlightColorArgb: Int? = null,
    val imageFilePath: String? = null,
    val imageMimeType: String = "",
    val imageIsDirectJpeg: Boolean = false,
    val imageWasCropped: Boolean = false,
    val backgroundColorArgb: Int? = null
)

/**
 * Objek Grid / Tabel vektor interaktif dengan kustomisasi lebar tiap kolom,
 * tinggi tiap baris, tipe bernomor otomatis atau kosong, serta isi teks/gambar per sel.
 */
data class TableElement(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val type: TableType = TableType.AUTO_NUMBERED,
    val normX: Float = 0.08f,
    val normY: Float = 0.25f,
    val hasHeader: Boolean = true,
    val columnWidthsPt: List<Float>,
    val rowHeightsPt: List<Float>,
    val borderColorArgb: Int = 0xFF334155.toInt(),
    val borderWidthPt: Float = 0.8f,
    val headerBgColorArgb: Int = 0xFFE2E8F0.toInt(),
    val cells: List<TableCell> = emptyList()
) {
    val rowCount: Int get() = rowHeightsPt.size
    val colCount: Int get() = columnWidthsPt.size
    val totalWidthPt: Float get() = columnWidthsPt.sum()
    val totalHeightPt: Float get() = rowHeightsPt.sum()

    fun cellAt(row: Int, col: Int): TableCell {
        return cells.firstOrNull { it.row == row && it.col == col }
            ?: TableCell(row = row, col = col)
    }
}

/**
 * Catatan penggantian gambar tanpa kehilangan kualitas (zero re-encoding untuk JPG tanpa crop).
 */
data class ImageReplacementEdit(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val imageNameKey: String,
    val resourcePath: List<String>,
    val sourceUriString: String,
    val cachedFilePath: String,
    val mimeType: String,
    val wasCropped: Boolean,
    val targetWidthPx: Int,
    val targetHeightPx: Int,
    val boxNormalizedWidth: Float,
    val boxNormalizedHeight: Float,
    val useDirectJpegStream: Boolean
)

/**
 * Riwayat dokumen PDF yang pernah dibuka.
 */
data class RecentPdfItem(
    val uriString: String,
    val fileName: String,
    val pageCount: Int,
    val lastOpenedMillis: Long,
    val fileSizeBytes: Long,
    val isSample: Boolean = false
)

/**
 * Ringkasan hasil export lossless.
 */
data class ExportResult(
    val fileName: String,
    val savedLocationDisplay: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val embeddedFontsCount: Int,
    val replacedImagesCount: Int,
    val addedTextsCount: Int,
    val directJpegCount: Int,
    val losslessImageCount: Int,
    val contentUri: Uri? = null,
    val localFile: File? = null
)

/**
 * Aksi undo terstruktur agar Undo & Reset instan tanpa merusak file PDF asli.
 */
sealed class PdfEditAction {
    data class AddText(val item: TextOverlayEdit) : PdfEditAction()
    data class UpdateText(val previous: TextOverlayEdit, val updated: TextOverlayEdit) : PdfEditAction()
    data class DeleteText(val item: TextOverlayEdit) : PdfEditAction()
    data class ReplaceExistingText(
        val replacement: ExistingTextReplacement,
        val previous: ExistingTextReplacement?
    ) : PdfEditAction()
    data class DeleteExistingTextReplacement(val previous: ExistingTextReplacement) : PdfEditAction()
    data class ReplaceImage(
        val replacement: ImageReplacementEdit,
        val previousReplacement: ImageReplacementEdit?
    ) : PdfEditAction()
    data class AddShape(val shape: ShapeElement) : PdfEditAction()
    data class UpdateShape(val previous: ShapeElement, val updated: ShapeElement) : PdfEditAction()
    data class DeleteShape(val shape: ShapeElement) : PdfEditAction()
    data class AddTable(val table: TableElement) : PdfEditAction()
    data class UpdateTable(val previous: TableElement, val updated: TableElement) : PdfEditAction()
    data class DeleteTable(val table: TableElement) : PdfEditAction()
}

enum class EditorTool {
    EDIT_TEXT,
    EDIT_IMAGE,
    OBJECTS
}
