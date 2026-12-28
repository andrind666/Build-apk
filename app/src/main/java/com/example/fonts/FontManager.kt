package com.example.fonts

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import com.example.pdf.FontMatchResult
import com.example.pdf.FontMatchSource
import com.example.pdf.PdfFontItem
import com.example.pdf.TextBlockFinder
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Mengelola penyimpanan permanen font .ttf/.otf di folder internal filesDir/fonts/,
 * cache Typeface pratinjau, serta pencocokan font otomatis (Auto-Match) dari nama font PDF asli.
 */
class FontManager(private val context: Context) {

    private val fontsDir: File by lazy {
        File(context.filesDir, "fonts").apply {
            if (!exists()) mkdirs()
        }
    }

    private val typefaceCache = mutableMapOf<String, Typeface>()

    fun getAllFonts(): List<PdfFontItem> {
        val imported = getImportedFonts()
        return PdfFontItem.BUILT_IN_FONTS + imported
    }

    fun getImportedFonts(): List<PdfFontItem> {
        val files = fontsDir.listFiles { file ->
            file.isFile && (file.extension.equals("ttf", true) || file.extension.equals("otf", true))
        } ?: return emptyList()

        return files.sortedBy { it.nameWithoutExtension.lowercase() }.map { file ->
            val nameLower = file.nameWithoutExtension.lowercase()
            PdfFontItem(
                id = "custom_${file.name}",
                displayName = prettifyFontName(file.nameWithoutExtension),
                isBuiltIn = false,
                file = file,
                extension = file.extension.uppercase(),
                isBold = containsBoldHint(nameLower),
                isItalic = containsItalicHint(nameLower)
            )
        }
    }

    fun findFontById(id: String): PdfFontItem {
        return PdfFontItem.ALL_STANDARD_FONTS.firstOrNull { it.id == id }
            ?: getImportedFonts().firstOrNull { it.id == id }
            ?: PdfFontItem.BUILT_IN_FONTS.first()
    }

    /**
     * Logika Pencocokan Font Otomatis:
     * 1. Bersihkan prefix subset PDF (mis. "ABCDEF+Arial-Bold" -> "Arial-Bold").
     * 2. Cari font .ttf/.otf yang sudah di-import pengguna di filesDir/fonts/ (case-insensitive & style-aware).
     * 3. Jika tidak ada di folder import, pilih font standar PDF Type1 (Helvetica/Times/Courier + Bold/Italic).
     * 4. Jika nama font kosong/tidak dikenal, gunakan font default pilihan pengguna.
     */
    fun findMatchingFont(
        pdfFontName: String,
        fallbackFontId: String = PdfFontItem.ID_HELVETICA
    ): FontMatchResult {
        val cleanName = TextBlockFinder.cleanPdfFontName(pdfFontName)
        val fallbackItem = findFontById(fallbackFontId)

        if (cleanName.isBlank()) {
            return FontMatchResult(
                fontItem = fallbackItem,
                detectedCleanName = "",
                source = FontMatchSource.FALLBACK_DEFAULT,
                isBold = fallbackItem.isBold,
                isItalic = fallbackItem.isItalic
            )
        }

        val lowerClean = cleanName.lowercase()
        val wantsBold = containsBoldHint(lowerClean)
        val wantsItalic = containsItalicHint(lowerClean)

        val normalizedFull = normalizeToken(cleanName)
        val baseFamily = extractBaseFamily(cleanName)
        val normalizedFamily = normalizeToken(baseFamily)

        // 1. Cek daftar font .ttf/.otf yang sudah di-import pengguna di filesDir/fonts/
        val imported = getImportedFonts()
        if (imported.isNotEmpty()) {
            // 1a. Kecocokan nama penuh (setelah menghapus spasi/tanda hubung/MT/PS)
            imported.firstOrNull {
                normalizeToken(it.displayName) == normalizedFull
            }?.let { exact ->
                return FontMatchResult(exact, cleanName, FontMatchSource.IMPORTED_FILE, wantsBold, wantsItalic)
            }

            // 1b. Kecocokan family + gaya (Bold/Italic)
            val familyMatches = imported.filter { item ->
                val itemNorm = normalizeToken(item.displayName)
                normalizedFamily.length >= 3 &&
                    (itemNorm.contains(normalizedFamily) || normalizedFamily.contains(normalizeToken(extractBaseFamily(item.displayName))))
            }
            if (familyMatches.isNotEmpty()) {
                val bestStyle = familyMatches.firstOrNull { it.isBold == wantsBold && it.isItalic == wantsItalic }
                    ?: familyMatches.firstOrNull { it.isBold == wantsBold }
                    ?: familyMatches.firstOrNull()
                if (bestStyle != null) {
                    return FontMatchResult(bestStyle, cleanName, FontMatchSource.IMPORTED_FILE, wantsBold, wantsItalic)
                }
            }
        }

        // 2. Jika tidak ada di folder import, cocokkan ke font standar PDF Type1 terdekat
        val standardId = matchStandardPdfFontId(lowerClean, wantsBold, wantsItalic)
        if (standardId != null) {
            val stdItem = findFontById(standardId)
            return FontMatchResult(stdItem, cleanName, FontMatchSource.STANDARD_PDF, wantsBold, wantsItalic)
        }

        // 3. Fallback ke font default yang dipilih pengguna
        return FontMatchResult(fallbackItem, cleanName, FontMatchSource.FALLBACK_DEFAULT, wantsBold, wantsItalic)
    }

    private fun matchStandardPdfFontId(lower: String, isBold: Boolean, isItalic: Boolean): String? {
        val isSerifFamily = listOf(
            "times", "serif", "georgia", "garamond", "palatino", "cambria",
            "bookman", "baskerville", "merriweather", "playfair", "lora", "ptserif"
        ).any { lower.contains(it) }

        val isMonoFamily = listOf(
            "courier", "mono", "consolas", "menlo", "monaco", "fira", "jetbrains",
            "inconsolata", "sourcecode", "lucideconsole", "typewriter"
        ).any { lower.contains(it) }

        val isSansFamily = listOf(
            "arial", "helvetica", "roboto", "calibri", "inter", "verdana",
            "tahoma", "trebuchet", "segoe", "opensans", "lato", "montserrat",
            "poppins", "noto", "sans", "jakarta", "nunito", "ubuntu", "dejavusans", "liberation"
        ).any { lower.contains(it) }

        return when {
            isSerifFamily -> when {
                isBold && isItalic -> PdfFontItem.ID_TIMES_BOLD_ITALIC
                isBold -> PdfFontItem.ID_TIMES_BOLD
                isItalic -> PdfFontItem.ID_TIMES_ITALIC
                else -> PdfFontItem.ID_TIMES
            }
            isMonoFamily -> when {
                isBold && isItalic -> PdfFontItem.ID_COURIER_BOLD_ITALIC
                isBold -> PdfFontItem.ID_COURIER_BOLD
                isItalic -> PdfFontItem.ID_COURIER_ITALIC
                else -> PdfFontItem.ID_COURIER
            }
            isSansFamily || isBold || isItalic -> when {
                isBold && isItalic -> PdfFontItem.ID_HELVETICA_BOLD_ITALIC
                isBold -> PdfFontItem.ID_HELVETICA_BOLD
                isItalic -> PdfFontItem.ID_HELVETICA_ITALIC
                else -> PdfFontItem.ID_HELVETICA
            }
            else -> null
        }
    }

    fun getStandardPdfType1Font(fontId: String): PDType1Font {
        return when (fontId) {
            PdfFontItem.ID_HELVETICA_BOLD -> PDType1Font.HELVETICA_BOLD
            PdfFontItem.ID_HELVETICA_ITALIC -> PDType1Font.HELVETICA_OBLIQUE
            PdfFontItem.ID_HELVETICA_BOLD_ITALIC -> PDType1Font.HELVETICA_BOLD_OBLIQUE
            PdfFontItem.ID_TIMES -> PDType1Font.TIMES_ROMAN
            PdfFontItem.ID_TIMES_BOLD -> PDType1Font.TIMES_BOLD
            PdfFontItem.ID_TIMES_ITALIC -> PDType1Font.TIMES_ITALIC
            PdfFontItem.ID_TIMES_BOLD_ITALIC -> PDType1Font.TIMES_BOLD_ITALIC
            PdfFontItem.ID_COURIER -> PDType1Font.COURIER
            PdfFontItem.ID_COURIER_BOLD -> PDType1Font.COURIER_BOLD
            PdfFontItem.ID_COURIER_ITALIC -> PDType1Font.COURIER_OBLIQUE
            PdfFontItem.ID_COURIER_BOLD_ITALIC -> PDType1Font.COURIER_BOLD_OBLIQUE
            else -> PDType1Font.HELVETICA
        }
    }

    data class StyledFontResolution(
        val resolvedFontId: String,
        val syntheticBold: Boolean,
        val syntheticItalic: Boolean
    )

    /**
     * Memilih varian font Bold/Italic/Bold+Italic asli (baik dari file .ttf/.otf impor maupun PDType1Font standar).
     * Jika varian fisik tidak tersedia, mengembalikan flag syntheticBold/syntheticItalic agar PDFBox tetap merender gaya.
     */
    fun resolveStyledFont(
        baseFontId: String,
        wantsBold: Boolean,
        wantsItalic: Boolean
    ): StyledFontResolution {
        val base = findFontById(baseFontId)
        val effectiveBold = wantsBold || base.isBold
        val effectiveItalic = wantsItalic || base.isItalic

        if (base.isBuiltIn) {
            val stdFamilyId = when {
                base.id.startsWith("builtin_times") -> when {
                    effectiveBold && effectiveItalic -> PdfFontItem.ID_TIMES_BOLD_ITALIC
                    effectiveBold -> PdfFontItem.ID_TIMES_BOLD
                    effectiveItalic -> PdfFontItem.ID_TIMES_ITALIC
                    else -> PdfFontItem.ID_TIMES
                }
                base.id.startsWith("builtin_courier") -> when {
                    effectiveBold && effectiveItalic -> PdfFontItem.ID_COURIER_BOLD_ITALIC
                    effectiveBold -> PdfFontItem.ID_COURIER_BOLD
                    effectiveItalic -> PdfFontItem.ID_COURIER_ITALIC
                    else -> PdfFontItem.ID_COURIER
                }
                else -> when {
                    effectiveBold && effectiveItalic -> PdfFontItem.ID_HELVETICA_BOLD_ITALIC
                    effectiveBold -> PdfFontItem.ID_HELVETICA_BOLD
                    effectiveItalic -> PdfFontItem.ID_HELVETICA_ITALIC
                    else -> PdfFontItem.ID_HELVETICA
                }
            }
            return StyledFontResolution(stdFamilyId, syntheticBold = false, syntheticItalic = false)
        }

        // Cari varian file .ttf/.otf dengan family sama
        val familyKey = normalizeToken(extractBaseFamily(base.displayName))
        val imported = getImportedFonts()
        val matchingVariant = if (familyKey.length >= 3) {
            imported.firstOrNull { item ->
                normalizeToken(extractBaseFamily(item.displayName)) == familyKey &&
                    item.isBold == effectiveBold &&
                    item.isItalic == effectiveItalic
            }
        } else null

        if (matchingVariant != null) {
            return StyledFontResolution(matchingVariant.id, syntheticBold = false, syntheticItalic = false)
        }

        return StyledFontResolution(
            resolvedFontId = base.id,
            syntheticBold = wantsBold && !base.isBold,
            syntheticItalic = wantsItalic && !base.isItalic
        )
    }

    /**
     * Menyalin file font dari ACTION_OPEN_DOCUMENT ke filesDir/fonts/ secara permanen.
     * Memvalidasi signature byte TrueType/OpenType agar file korup ditolak dengan aman.
     */
    suspend fun importFont(uri: Uri): Result<PdfFontItem> = withContext(Dispatchers.IO) {
        runCatching {
            val rawName = queryDisplayName(uri) ?: "CustomFont_${System.currentTimeMillis()}.ttf"
            val ext = resolveExtension(rawName, uri)
            if (ext !in listOf("ttf", "otf")) {
                throw IllegalArgumentException("Format file tidak didukung. Pilih file .ttf atau .otf.")
            }

            val baseName = sanitizeFileName(rawName.substringBeforeLast("."))
                .ifBlank { "Font_${System.currentTimeMillis()}" }

            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Tidak dapat membaca file font dari perangkat.")

            if (!isValidFontHeader(bytes)) {
                throw IllegalArgumentException("File bukan font TrueType (.ttf) atau OpenType (.otf) yang valid.")
            }

            var targetFile = File(fontsDir, "$baseName.$ext")
            var suffix = 1
            while (targetFile.exists()) {
                targetFile = File(fontsDir, "${baseName}_$suffix.$ext")
                suffix++
            }

            FileOutputStream(targetFile).use { out ->
                out.write(bytes)
                out.flush()
            }

            val testTypeface = runCatching { Typeface.createFromFile(targetFile) }.getOrNull()
            if (testTypeface != null) {
                typefaceCache["custom_${targetFile.name}"] = testTypeface
            }

            val nameLower = targetFile.nameWithoutExtension.lowercase()
            PdfFontItem(
                id = "custom_${targetFile.name}",
                displayName = prettifyFontName(targetFile.nameWithoutExtension),
                isBuiltIn = false,
                file = targetFile,
                extension = ext.uppercase(),
                isBold = containsBoldHint(nameLower),
                isItalic = containsItalicHint(nameLower)
            )
        }
    }

    suspend fun deleteFont(fontItem: PdfFontItem): Boolean = withContext(Dispatchers.IO) {
        if (fontItem.isBuiltIn) return@withContext false
        val target = fontItem.file ?: return@withContext false
        typefaceCache.remove(fontItem.id)
        target.delete()
    }

    fun getTypeface(fontId: String): Typeface {
        typefaceCache[fontId]?.let { return it }

        val resolved = when (fontId) {
            PdfFontItem.ID_HELVETICA -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            PdfFontItem.ID_HELVETICA_BOLD -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            PdfFontItem.ID_HELVETICA_ITALIC -> Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
            PdfFontItem.ID_HELVETICA_BOLD_ITALIC -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)

            PdfFontItem.ID_TIMES -> Typeface.create(Typeface.SERIF, Typeface.NORMAL)
            PdfFontItem.ID_TIMES_BOLD -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
            PdfFontItem.ID_TIMES_ITALIC -> Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            PdfFontItem.ID_TIMES_BOLD_ITALIC -> Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)

            PdfFontItem.ID_COURIER -> Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            PdfFontItem.ID_COURIER_BOLD -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            PdfFontItem.ID_COURIER_ITALIC -> Typeface.create(Typeface.MONOSPACE, Typeface.ITALIC)
            PdfFontItem.ID_COURIER_BOLD_ITALIC -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD_ITALIC)

            else -> {
                val item = findFontById(fontId)
                val file = item.file
                if (file != null && file.exists()) {
                    runCatching { Typeface.createFromFile(file) }.getOrDefault(Typeface.SANS_SERIF)
                } else {
                    Typeface.SANS_SERIF
                }
            }
        }
        typefaceCache[fontId] = resolved
        return resolved
    }

    private fun containsBoldHint(lower: String): Boolean {
        return listOf("bold", "black", "heavy", "semibold", "demibold", "extrabold", "medi", "bd").any {
            if (it == "bd") lower.endsWith("bd") || lower.contains("-bd") else lower.contains(it)
        }
    }

    private fun containsItalicHint(lower: String): Boolean {
        return listOf("italic", "oblique", "slant", "it").any {
            if (it == "it") lower.endsWith("it") || lower.contains("-it") else lower.contains(it)
        }
    }

    private fun extractBaseFamily(cleanName: String): String {
        return cleanName
            .substringBefore(",")
            .substringBefore("-")
            .substringBefore("_")
            .replace(Regex("(Bold|Italic|Oblique|Regular|Medium|Light|Black|Heavy|MT|PS|STD)+$", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun normalizeToken(value: String): String {
        return value.lowercase()
            .replace(Regex("(mt|ps|std)$"), "")
            .replace(Regex("[^a-z0-9]"), "")
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }

    private fun resolveExtension(displayName: String, uri: Uri): String {
        val fromName = displayName.substringAfterLast(".", "").lowercase()
        if (fromName == "ttf" || fromName == "otf") return fromName

        val mime = context.contentResolver.getType(uri)?.lowercase().orEmpty()
        return when {
            mime.contains("otf") || mime.contains("opentype") -> "otf"
            mime.contains("ttf") || mime.contains("truetype") -> "ttf"
            else -> "ttf"
        }
    }

    private fun isValidFontHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        val isTrueType = b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00
        val isOpenType = b0 == 'O'.code && b1 == 'T'.code && b2 == 'T'.code && b3 == 'O'.code
        val isAppleTrue = b0 == 't'.code && b1 == 'r'.code && b2 == 'u'.code && b3 == 'e'.code
        val isTtc = b0 == 't'.code && b1 == 't'.code && b2 == 'c'.code && b3 == 'f'.code
        return isTrueType || isOpenType || isAppleTrue || isTtc
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9._\\- ]"), "")
            .trim()
            .replace(Regex("\\s+"), "_")
            .take(48)
    }

    private fun prettifyFontName(raw: String): String {
        return raw.replace("_", " ").replace("-", " ").trim()
    }
}
