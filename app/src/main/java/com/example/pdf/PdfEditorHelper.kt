package com.example.pdf

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.fonts.FontManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.util.Matrix as PdfMatrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Mesin inti manipulasi PDF berbasis PDFBox-Android (vektor & lossless),
 * deteksi teks/gambar akurat (TextBlockFinder & ImageBoundsFinder),
 * dan perenderan pratinjau beresolusi tinggi berbasis PdfRenderer dengan ukuran asli mediaBox.
 */
class PdfEditorHelper(
    private val context: Context,
    private val fontManager: FontManager
) {
    private val workspaceDir: File by lazy {
        File(context.cacheDir, "workspace").apply { if (!exists()) mkdirs() }
    }

    private val replacedImagesDir: File by lazy {
        File(context.cacheDir, "replaced_images").apply { if (!exists()) mkdirs() }
    }

    private val rendererLock = Any()
    private var activeDescriptor: ParcelFileDescriptor? = null
    private var activeRenderer: PdfRenderer? = null
    private var activeRendererFile: File? = null

    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    data class LoadedPdfInfo(
        val originalFile: File,
        val fileName: String,
        val pageCount: Int,
        val fileSizeBytes: Long
    )

    data class RenderedPage(
        val bitmap: Bitmap,
        /** Lebar halaman tampil sesungguhnya dari mediaBox (dalam satuan PDF point, setelah rotasi). */
        val pageWidthPt: Float,
        /** Tinggi halaman tampil sesungguhnya dari mediaBox (dalam satuan PDF point, setelah rotasi). */
        val pageHeightPt: Float,
        val displayWidthPx: Int,
        val displayHeightPx: Int
    )

    data class ExportStats(
        val pageCount: Int,
        val embeddedFontsCount: Int,
        val replacedImagesCount: Int,
        val addedTextsCount: Int,
        val directJpegCount: Int,
        val losslessImageCount: Int
    )

    suspend fun importPdfToWorkspace(uri: Uri): Result<LoadedPdfInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = queryDisplayName(uri) ?: "Dokumen.pdf"
            val target = File(workspaceDir, "original_${System.currentTimeMillis()}.pdf")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            } ?: throw IllegalStateException("Cannot open PDF stream.")

            val pageCount = PDDocument.load(target).use { it.numberOfPages }
            if (pageCount <= 0) {
                target.delete()
                throw IllegalStateException("PDF file has no pages.")
            }

            LoadedPdfInfo(
                originalFile = target,
                fileName = fileName,
                pageCount = pageCount,
                fileSizeBytes = target.length()
            )
        }
    }

    suspend fun openLocalPdfFile(file: File, displayName: String? = null): Result<LoadedPdfInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!file.exists()) {
                    throw IllegalStateException("PDF file not found.")
                }
                val pageCount = PDDocument.load(file).use { it.numberOfPages }
                LoadedPdfInfo(
                    originalFile = file,
                    fileName = displayName ?: file.name,
                    pageCount = pageCount,
                    fileSizeBytes = file.length()
                )
            }
        }

    /**
     * Membuat dokumen PDF baru kosong dengan ukuran mediaBox & jumlah halaman persis sesuai pilihan pengguna.
     */
    suspend fun createNewPdf(
        fileName: String,
        widthPt: Float,
        heightPt: Float,
        pageCount: Int = 1
    ): Result<LoadedPdfInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val safeWidthPt = widthPt.coerceIn(20f, 14400f)
            val safeHeightPt = heightPt.coerceIn(20f, 14400f)
            val safePages = pageCount.coerceIn(1, 50)

            val sanitizedBase = fileName.trim()
                .removeSuffix(".pdf")
                .removeSuffix(".PDF")
                .replace(Regex("[^a-zA-Z0-9._\\- ]"), "")
                .trim()
                .ifBlank { "FastPdf_Baru" }
            val finalFileName = "$sanitizedBase.pdf"

            val outFile = File(workspaceDir, "new_${System.currentTimeMillis()}_$finalFileName")
            val mediaBox = PDRectangle(safeWidthPt, safeHeightPt)

            PDDocument().use { doc ->
                repeat(safePages) {
                    doc.addPage(PDPage(mediaBox))
                }
                doc.save(outFile)
            }

            LoadedPdfInfo(
                originalFile = outFile,
                fileName = finalFileName,
                pageCount = safePages,
                fileSizeBytes = outFile.length()
            )
        }
    }

    /**
     * Membuat dokumen PDF contoh vektor 2 halaman lengkap dengan gambar XObject asli
     * agar pengguna bisa langsung menguji Edit Teks asli, auto-match font, zoom, dan replace gambar.
     */
    suspend fun createSamplePdf(): Result<LoadedPdfInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val sampleFile = File(workspaceDir, "FastPdf_Contoh_Dokumen.pdf")
            val doc = PDDocument()

            // Halaman 1 — Portrait A4 dengan teks vektor asli (Regular/Bold) + Banner XObject
            val page1 = PDPage(PDRectangle.A4)
            doc.addPage(page1)

            val bannerBitmap = createSampleBannerBitmap(1200, 620)
            val bannerPdfImage = LosslessFactory.createFromImage(doc, bannerBitmap)
            bannerBitmap.recycle()

            PDPageContentStream(doc, page1).use { cs ->
                cs.setNonStrokingColor(217, 56, 58)
                cs.addRect(0f, page1.mediaBox.height - 16f, page1.mediaBox.width, 16f)
                cs.fill()

                cs.beginText()
                cs.setNonStrokingColor(16, 21, 34)
                cs.setFont(PDType1Font.HELVETICA_BOLD, 28f)
                cs.newLineAtOffset(48f, 760f)
                cs.showText("FastPdf Studio")
                cs.endText()

                cs.beginText()
                cs.setNonStrokingColor(85, 96, 117)
                cs.setFont(PDType1Font.HELVETICA, 13f)
                cs.newLineAtOffset(48f, 736f)
                cs.showText("Dokumen Contoh Vektor Murni • Zero Quality Loss")
                cs.endText()

                cs.setStrokingColor(226, 230, 240)
                cs.setLineWidth(1f)
                cs.moveTo(48f, 718f)
                cs.lineTo(page1.mediaBox.width - 48f, 718f)
                cs.stroke()

                cs.drawImage(bannerPdfImage, 48f, 440f, 500f, 258f)

                cs.beginText()
                cs.setNonStrokingColor(37, 99, 235)
                cs.setFont(PDType1Font.HELVETICA_BOLD, 10.5f)
                cs.newLineAtOffset(48f, 418f)
                cs.showText("GAMBAR 01 - Pilih mode Edit Gambar lalu tap banner untuk mengganti.")
                cs.endText()

                cs.setNonStrokingColor(245, 246, 250)
                cs.addRect(48f, 248f, 500f, 146f)
                cs.fill()

                cs.setNonStrokingColor(217, 56, 58)
                cs.addRect(48f, 248f, 5f, 146f)
                cs.fill()

                cs.beginText()
                cs.setNonStrokingColor(16, 21, 34)
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(68f, 362f)
                cs.showText("Fitur Utama Pengeditan Presisi")
                cs.endText()

                val bullets = listOf(
                    "1. Ketuk teks mana pun di mode Edit Teks untuk mengubah isinya.",
                    "2. Font otomatis dicocokkan ke .ttf/.otf import atau standar PDF.",
                    "3. Ganti gambar dengan posisi dan ukuran mediaBox tetap presisi.",
                    "4. Export langsung via document.save() tanpa merasterisasi halaman."
                )
                var bulletY = 334f
                bullets.forEach { line ->
                    cs.beginText()
                    cs.setNonStrokingColor(52, 62, 82)
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(68f, bulletY)
                    cs.showText(line)
                    cs.endText()
                    bulletY -= 22f
                }

                cs.beginText()
                cs.setNonStrokingColor(130, 140, 160)
                cs.setFont(PDType1Font.TIMES_ITALIC, 11f)
                cs.newLineAtOffset(48f, 44f)
                cs.showText("FastPdf • Halaman 1 dari 2 • Times Italic Demo")
                cs.endText()
            }

            // Halaman 2 — Portrait A4 dengan kartu gambar 1:1 dan teks Times/Courier
            val page2 = PDPage(PDRectangle.A4)
            doc.addPage(page2)
            val cardBitmap = createSampleCardBitmap(900, 900)
            val cardPdfImage = LosslessFactory.createFromImage(doc, cardBitmap)
            cardBitmap.recycle()

            PDPageContentStream(doc, page2).use { cs ->
                cs.setNonStrokingColor(37, 99, 235)
                cs.addRect(0f, page2.mediaBox.height - 16f, page2.mediaBox.width, 16f)
                cs.fill()

                cs.beginText()
                cs.setNonStrokingColor(16, 21, 34)
                cs.setFont(PDType1Font.TIMES_BOLD, 24f)
                cs.newLineAtOffset(48f, 760f)
                cs.showText("Lampiran Visual & Catatan")
                cs.endText()

                cs.drawImage(cardPdfImage, 48f, 480f, 240f, 240f)

                cs.beginText()
                cs.setNonStrokingColor(16, 21, 34)
                cs.setFont(PDType1Font.COURIER_BOLD, 13f)
                cs.newLineAtOffset(312f, 690f)
                cs.showText("Area Uji Center-Crop")
                cs.endText()

                val notes = listOf(
                    "Kotak gambar ini berbentuk persegi (1:1).",
                    "Coba ganti dengan foto landscape atau",
                    "portrait untuk melihat center-crop",
                    "otomatis tanpa menurunkan ketajaman."
                )
                var ny = 664f
                notes.forEach { n ->
                    cs.beginText()
                    cs.setNonStrokingColor(70, 80, 100)
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(312f, ny)
                    cs.showText(n)
                    cs.endText()
                    ny -= 20f
                }

                cs.setStrokingColor(200, 208, 224)
                cs.setLineWidth(1f)
                cs.moveTo(48f, 380f)
                cs.lineTo(page2.mediaBox.width - 48f, 380f)
                cs.stroke()

                cs.beginText()
                cs.setNonStrokingColor(130, 140, 160)
                cs.setFont(PDType1Font.HELVETICA, 10f)
                cs.newLineAtOffset(48f, 44f)
                cs.showText("FastPdf • Halaman 2 dari 2 • Ukuran asli A4 (595×842 pt)")
                cs.endText()
            }

            doc.use {
                it.save(sampleFile)
            }

            LoadedPdfInfo(
                originalFile = sampleFile,
                fileName = "FastPdf_Contoh_Dokumen.pdf",
                pageCount = 2,
                fileSizeBytes = sampleFile.length()
            )
        }
    }

    /**
     * Merender halaman PDF dengan skala resolusi tinggi memakai PdfRenderer bawaan Android.
     * Rasio aspek dan dimensi asli page.mediaBox (portrait/landscape) dipertahankan 100%.
     */
    suspend fun renderPage(
        pdfFile: File,
        pageIndex: Int,
        maxDimensionPx: Int = 2200
    ): Result<RenderedPage> = withContext(Dispatchers.IO) {
        runCatching {
            // Baca dimensi asli mediaBox & rotasi langsung dari PDFBox
            val (mediaW, mediaH) = PDDocument.load(pdfFile).use { doc ->
                val p = doc.getPage(pageIndex.coerceIn(0, doc.numberOfPages - 1))
                val mb = p.mediaBox ?: PDRectangle.A4
                val rot = ((p.rotation % 360) + 360) % 360
                if (rot == 90 || rot == 270) mb.height to mb.width else mb.width to mb.height
            }

            synchronized(rendererLock) {
                ensureRenderer(pdfFile)
                val renderer = activeRenderer
                    ?: throw IllegalStateException("PdfRenderer not initialized.")
                val safeIndex = pageIndex.coerceIn(0, renderer.pageCount - 1)
                renderer.openPage(safeIndex).use { page ->
                    val realW = if (mediaW > 1f) mediaW else page.width.toFloat()
                    val realH = if (mediaH > 1f) mediaH else page.height.toFloat()
                    val aspect = (realW / realH).coerceIn(0.2f, 5f)

                    val targetW: Int
                    val targetH: Int
                    if (realW >= realH) {
                        targetW = maxDimensionPx
                        targetH = (maxDimensionPx / aspect).roundToInt().coerceAtLeast(1)
                    } else {
                        targetH = maxDimensionPx
                        targetW = (maxDimensionPx * aspect).roundToInt().coerceAtLeast(1)
                    }

                    val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    RenderedPage(
                        bitmap = bitmap,
                        pageWidthPt = realW,
                        pageHeightPt = realH,
                        displayWidthPx = targetW,
                        displayHeightPx = targetH
                    )
                }
            }
        }
    }

    /**
     * Mendeteksi seluruh gambar XObject pada halaman tertentu menggunakan ImageBoundsFinder.
     */
    suspend fun detectImagesOnPage(
        pdfFile: File,
        pageIndex: Int
    ): List<DetectedImage> = withContext(Dispatchers.IO) {
        runCatching {
            PDDocument.load(pdfFile).use { doc ->
                if (pageIndex !in 0 until doc.numberOfPages) return@use emptyList()
                val page = doc.getPage(pageIndex)
                ImageBoundsFinder(pageIndex).findImages(page)
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Mendeteksi seluruh baris/blok teks yang sudah ada di halaman PDF menggunakan TextBlockFinder.
     */
    suspend fun detectTextBlocksOnPage(
        pdfFile: File,
        pageIndex: Int
    ): List<DetectedTextBlock> = withContext(Dispatchers.IO) {
        runCatching {
            PDDocument.load(pdfFile).use { doc ->
                if (pageIndex !in 0 until doc.numberOfPages) return@use emptyList()
                val page = doc.getPage(pageIndex)
                TextBlockFinder(pageIndex).findTextBlocks(doc, page)
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Mengambil sampel warna latar belakang kertas tepat di sekeliling kotak teks lama
     * agar penutupan area teks lama menyatu mulus (bukan hanya putih polos jika halaman berwarna).
     */
    fun sampleBackgroundColor(bitmap: Bitmap?, normalizedBounds: RectF): Int {
        if (bitmap == null || bitmap.isRecycled) return Color.WHITE
        val w = bitmap.width
        val h = bitmap.height
        val pad = 4

        val x0 = (normalizedBounds.left * w).toInt().coerceIn(0, w - 1)
        val x1 = (normalizedBounds.right * w).toInt().coerceIn(0, w - 1)
        val y0 = (normalizedBounds.top * h).toInt().coerceIn(0, h - 1)
        val y1 = (normalizedBounds.bottom * h).toInt().coerceIn(0, h - 1)

        val samples = mutableListOf<Int>()
        val stepX = max(1, (x1 - x0) / 8)
        val sampleTopY = (y0 - pad).coerceAtLeast(0)
        val sampleBottomY = (y1 + pad).coerceAtMost(h - 1)

        var sx = x0
        while (sx <= x1) {
            samples.add(bitmap.getPixel(sx, sampleTopY))
            samples.add(bitmap.getPixel(sx, sampleBottomY))
            sx += stepX
        }
        val leftX = (x0 - pad).coerceAtLeast(0)
        val rightX = (x1 + pad).coerceAtMost(w - 1)
        val midY = ((y0 + y1) / 2).coerceIn(0, h - 1)
        samples.add(bitmap.getPixel(leftX, midY))
        samples.add(bitmap.getPixel(rightX, midY))

        if (samples.isEmpty()) return Color.WHITE

        // Kuantisasi ringan 16-level lalu pilih warna yang paling dominan (mode)
        return samples
            .groupingBy { px ->
                val r = (Color.red(px) / 8) * 8
                val g = (Color.green(px) / 8) * 8
                val b = (Color.blue(px) / 8) * 8
                Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
            }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
            ?: Color.WHITE
    }

    /**
     * Menyiapkan penggantian gambar dari Uri Photo Picker ke cache lokal untuk
     * menentukan JPEGFactory.createFromStream() langsung (zero re-encode) atau LosslessFactory.
     */
    suspend fun prepareImageReplacement(
        uri: Uri,
        targetImage: DetectedImage
    ): Result<ImageReplacementEdit> = withContext(Dispatchers.IO) {
        runCatching {
            val mimeType = context.contentResolver.getType(uri)?.lowercase().orEmpty()
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Cannot read selected image.")

            val isJpeg = mimeType.contains("jpeg") || mimeType.contains("jpg") || isJpegHeader(bytes)

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            val rawW = boundsOpts.outWidth
            val rawH = boundsOpts.outHeight
            if (rawW <= 0 || rawH <= 0) {
                throw IllegalArgumentException("Unsupported or corrupted image format.")
            }

            val exifRotation = readExifRotationDegrees(bytes)
            val effectiveW = if (exifRotation == 90 || exifRotation == 270) rawH else rawW
            val effectiveH = if (exifRotation == 90 || exifRotation == 270) rawW else rawH

            val srcAspect = effectiveW.toFloat() / effectiveH.toFloat()
            val targetAspect = targetImage.aspectRatio.coerceAtLeast(0.05f)
            val aspectDiff = abs(srcAspect - targetAspect) / targetAspect
            val needsCrop = aspectDiff > 0.025f

            val useDirectJpeg = isJpeg && !needsCrop && exifRotation == 0
            val ext = if (useDirectJpeg) "jpg" else "png"
            val cachedFile = File(replacedImagesDir, "rep_${System.currentTimeMillis()}.$ext")
            FileOutputStream(cachedFile).use { out ->
                out.write(bytes)
                out.flush()
            }

            val croppedSize = if (needsCrop) {
                if (srcAspect > targetAspect) {
                    val newW = (effectiveH * targetAspect).roundToInt().coerceAtLeast(1)
                    newW to effectiveH
                } else {
                    val newH = (effectiveW / targetAspect).roundToInt().coerceAtLeast(1)
                    effectiveW to newH
                }
            } else {
                effectiveW to effectiveH
            }

            ImageReplacementEdit(
                pageIndex = targetImage.pageIndex,
                imageNameKey = targetImage.nameKey,
                resourcePath = targetImage.resourcePath,
                sourceUriString = uri.toString(),
                cachedFilePath = cachedFile.absolutePath,
                mimeType = mimeType.ifBlank { if (isJpeg) "image/jpeg" else "image/png" },
                wasCropped = needsCrop,
                targetWidthPx = croppedSize.first,
                targetHeightPx = croppedSize.second,
                boxNormalizedWidth = targetImage.normalizedBounds.width(),
                boxNormalizedHeight = targetImage.normalizedBounds.height(),
                useDirectJpegStream = useDirectJpeg
            )
        }
    }

    /**
     * Membangun file preview PDF sementara berisi penggantian gambar DAN penggantian teks asli PDF
     * sehingga kanvas PdfRenderer langsung menampilkan hasil edit tajam tanpa rasterisasi.
     */
    suspend fun buildPreviewPdfWithEdits(
        originalFile: File,
        imageReplacements: List<ImageReplacementEdit>,
        existingTextReplacements: List<ExistingTextReplacement>
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (imageReplacements.isEmpty() && existingTextReplacements.isEmpty()) {
                return@runCatching originalFile
            }
            val previewFile = File(workspaceDir, "preview_${System.currentTimeMillis()}.pdf")
            applyEditsToDocument(
                sourcePdf = originalFile,
                existingTextReplacements = existingTextReplacements,
                textEdits = emptyList(),
                imageReplacements = imageReplacements,
                shapes = emptyList(),
                tables = emptyList()
            ) { doc, _ ->
                FileOutputStream(previewFile).use { out -> doc.save(out) }
            }
            previewFile
        }
    }

    data class CachedCellImage(
        val filePath: String,
        val mimeType: String,
        val isDirectJpeg: Boolean,
        val wasCropped: Boolean
    )

    /**
     * Menyimpan gambar pilihan Photo Picker ke cache lokal untuk disematkan ke dalam sel Grid/Tabel
     * secara center-crop otomatis tanpa merusak resolusi asli.
     */
    suspend fun prepareTableCellImage(
        uri: Uri,
        cellWidthPt: Float,
        cellHeightPt: Float
    ): Result<CachedCellImage> = withContext(Dispatchers.IO) {
        runCatching {
            val mimeType = context.contentResolver.getType(uri)?.lowercase().orEmpty()
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Cannot read selected image.")
            val isJpeg = mimeType.contains("jpeg") || mimeType.contains("jpg") || isJpegHeader(bytes)

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            val rawW = boundsOpts.outWidth
            val rawH = boundsOpts.outHeight
            if (rawW <= 0 || rawH <= 0) throw IllegalArgumentException("Invalid image file.")

            val exifRot = readExifRotationDegrees(bytes)
            val effW = if (exifRot == 90 || exifRot == 270) rawH else rawW
            val effH = if (exifRot == 90 || exifRot == 270) rawW else rawH
            val srcAspect = effW.toFloat() / effH.toFloat()
            val cellAspect = (cellWidthPt / cellHeightPt.coerceAtLeast(1f)).coerceAtLeast(0.05f)
            val needsCrop = abs(srcAspect - cellAspect) / cellAspect > 0.025f
            val useDirectJpeg = isJpeg && !needsCrop && exifRot == 0

            val ext = if (useDirectJpeg) "jpg" else "png"
            val cachedFile = File(replacedImagesDir, "cell_${System.currentTimeMillis()}.$ext")
            FileOutputStream(cachedFile).use { out ->
                out.write(bytes)
                out.flush()
            }

            CachedCellImage(
                filePath = cachedFile.absolutePath,
                mimeType = mimeType.ifBlank { if (isJpeg) "image/jpeg" else "image/png" },
                isDirectJpeg = useDirectJpeg,
                wasCropped = needsCrop
            )
        }
    }

    /**
     * Menyimpan hasil export ke Documents/FastPdf/ tanpa merasterisasi halaman,
     * menjaga 100% ukuran mediaBox, orientasi asli, dan ketajaman vektor.
     */
    suspend fun exportToFastPdfFolder(
        originalFile: File,
        baseFileName: String,
        existingTextReplacements: List<ExistingTextReplacement>,
        textEdits: List<TextOverlayEdit>,
        imageReplacements: List<ImageReplacementEdit>,
        shapes: List<ShapeElement> = emptyList(),
        tables: List<TableElement> = emptyList()
    ): Result<ExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val exportName = buildExportFileName(baseFileName)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val relativePath = "${Environment.DIRECTORY_DOCUMENTS}/FastPdf"
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, exportName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val collection = MediaStore.Files.getContentUri("external")
                val uri = context.contentResolver.insert(collection, contentValues)
                    ?: throw IllegalStateException("MediaStore could not create target file.")

                try {
                    val stats = context.contentResolver.openOutputStream(uri)?.use { out ->
                        applyEditsToDocument(
                            originalFile,
                            existingTextReplacements,
                            textEdits,
                            imageReplacements,
                            shapes,
                            tables
                        ) { doc, st ->
                            doc.save(out)
                            out.flush()
                            st
                        }
                    } ?: throw IllegalStateException("Failed to open output stream.")

                    val doneValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    context.contentResolver.update(uri, doneValues, null, null)

                    val size = queryFileSize(uri)
                    ExportResult(
                        fileName = exportName,
                        savedLocationDisplay = "$relativePath/$exportName",
                        fileSizeBytes = size,
                        pageCount = stats.pageCount,
                        embeddedFontsCount = stats.embeddedFontsCount,
                        replacedImagesCount = stats.replacedImagesCount,
                        addedTextsCount = stats.addedTextsCount,
                        directJpegCount = stats.directJpegCount,
                        losslessImageCount = stats.losslessImageCount,
                        contentUri = uri
                    )
                } catch (t: Throwable) {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    throw t
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStorageDirectory(), "Document/FastPdf")
                if (!dir.exists() && !dir.mkdirs()) {
                    throw IllegalStateException("Cannot create folder ${dir.absolutePath}")
                }
                val outFile = File(dir, exportName)
                val stats = FileOutputStream(outFile).use { out ->
                    applyEditsToDocument(
                        originalFile,
                        existingTextReplacements,
                        textEdits,
                        imageReplacements,
                        shapes,
                        tables
                    ) { doc, st ->
                        doc.save(out)
                        out.flush()
                        st
                    }
                }
                ExportResult(
                    fileName = exportName,
                    savedLocationDisplay = outFile.absolutePath,
                    fileSizeBytes = outFile.length(),
                    pageCount = stats.pageCount,
                    embeddedFontsCount = stats.embeddedFontsCount,
                    replacedImagesCount = stats.replacedImagesCount,
                    addedTextsCount = stats.addedTextsCount,
                    directJpegCount = stats.directJpegCount,
                    losslessImageCount = stats.losslessImageCount,
                    localFile = outFile
                )
            }
        }
    }

    suspend fun exportToCustomUri(
        destinationUri: Uri,
        originalFile: File,
        existingTextReplacements: List<ExistingTextReplacement>,
        textEdits: List<TextOverlayEdit>,
        imageReplacements: List<ImageReplacementEdit>,
        shapes: List<ShapeElement> = emptyList(),
        tables: List<TableElement> = emptyList()
    ): Result<ExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = queryDisplayName(destinationUri) ?: "FastPdf_Export.pdf"
            val stats = context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                applyEditsToDocument(
                    originalFile,
                    existingTextReplacements,
                    textEdits,
                    imageReplacements,
                    shapes,
                    tables
                ) { doc, st ->
                    doc.save(out)
                    out.flush()
                    st
                }
            } ?: throw IllegalStateException("Cannot write to destination URI.")

            ExportResult(
                fileName = fileName,
                savedLocationDisplay = fileName,
                fileSizeBytes = queryFileSize(destinationUri),
                pageCount = stats.pageCount,
                embeddedFontsCount = stats.embeddedFontsCount,
                replacedImagesCount = stats.replacedImagesCount,
                addedTextsCount = stats.addedTextsCount,
                directJpegCount = stats.directJpegCount,
                losslessImageCount = stats.losslessImageCount,
                contentUri = destinationUri
            )
        }
    }

    private fun <T> applyEditsToDocument(
        sourcePdf: File,
        existingTextReplacements: List<ExistingTextReplacement>,
        textEdits: List<TextOverlayEdit>,
        imageReplacements: List<ImageReplacementEdit>,
        shapes: List<ShapeElement>,
        tables: List<TableElement>,
        saveBlock: (PDDocument, ExportStats) -> T
    ): T {
        return PDDocument.load(sourcePdf).use { doc ->
            val embeddedFontCache = mutableMapOf<String, PDFont>()
            val usedCustomFontIds = mutableSetOf<String>()
            var replacedImagesCount = 0
            var directJpegCount = 0
            var losslessCount = 0

            fun resolvePdfFont(fontId: String): PDFont {
                return embeddedFontCache.getOrPut(fontId) {
                    val fontMeta = fontManager.findFontById(fontId)
                    val fontFile = fontMeta.file
                    if (!fontMeta.isBuiltIn && fontFile != null && fontFile.exists()) {
                        usedCustomFontIds.add(fontMeta.id)
                        PDType0Font.load(doc, fontFile)
                    } else {
                        fontManager.getStandardPdfType1Font(fontMeta.id)
                    }
                }
            }

            // 1. Penggantian gambar XObject di tempat (posisi & ukuran tetap identik)
            imageReplacements.groupBy { it.pageIndex }.forEach { (pageIndex, replacements) ->
                if (pageIndex !in 0 until doc.numberOfPages) return@forEach
                val page = doc.getPage(pageIndex)
                replacements.forEach { rep ->
                    val targetResources = resolveTargetResources(page.resources, rep.resourcePath)
                        ?: page.resources
                    val cosName = COSName.getPDFName(rep.imageNameKey)
                    val newPdfImage = createOptimalPdfImage(doc, rep)
                    if (newPdfImage != null) {
                        targetResources.put(cosName, newPdfImage)
                        replacedImagesCount++
                        if (rep.useDirectJpegStream) directJpegCount++ else losslessCount++
                    }
                }
            }

            // 2. Penggantian teks asli PDF, teks baru berformat lengkap, objek vektor (garis/panah/bentuk),
            //    dan Grid/Tabel vektor murni (semua tajam di zoom berapa pun tanpa rasterisasi!).
            val pagesWithChanges = (
                existingTextReplacements.map { it.pageIndex } +
                    textEdits.map { it.pageIndex } +
                    shapes.map { it.pageIndex } +
                    tables.map { it.pageIndex }
                ).toSet()

            pagesWithChanges.forEach { pageIndex ->
                if (pageIndex !in 0 until doc.numberOfPages) return@forEach
                val page = doc.getPage(pageIndex)
                val mediaBox = page.mediaBox ?: PDRectangle.A4
                val rotation = ((page.rotation % 360) + 360) % 360
                val displayH = if (rotation == 90 || rotation == 270) mediaBox.width else mediaBox.height
                val displayW = if (rotation == 90 || rotation == 270) mediaBox.height else mediaBox.width

                val pageReplacements = existingTextReplacements.filter { it.pageIndex == pageIndex }
                val pageOverlays = textEdits.filter { it.pageIndex == pageIndex }
                val pageShapes = shapes.filter { it.pageIndex == pageIndex }
                val pageTables = tables.filter { it.pageIndex == pageIndex }

                // 2a. Edit / hapus token teks lama langsung di dalam content stream PDF (tanpa addRect/fill!)
                val pendingTransparentWrites = if (pageReplacements.isNotEmpty()) {
                    modifyPageContentStreamForTextReplacements(
                        doc = doc,
                        page = page,
                        mediaBox = mediaBox,
                        displayH = displayH,
                        replacements = pageReplacements
                    )
                } else {
                    emptyList()
                }

                // 2b. Tulis seluruh elemen vektor baru dengan PDPageContentStream (murni vektor!)
                if (pendingTransparentWrites.isNotEmpty() ||
                    pageOverlays.isNotEmpty() ||
                    pageShapes.isNotEmpty() ||
                    pageTables.isNotEmpty()
                ) {
                    PDPageContentStream(
                        doc,
                        page,
                        PDPageContentStream.AppendMode.APPEND,
                        true,
                        true
                    ).use { cs ->
                        cs.saveGraphicsState()
                        applyRotationTransform(cs, mediaBox, rotation)

                        // Tabel/Grid vektor (termasuk isi teks berformat & gambar center-crop)
                        pageTables.forEach { table ->
                            PdfVectorRenderer.drawTableElement(
                                doc = doc,
                                cs = cs,
                                table = table,
                                displayW = displayW,
                                displayH = displayH,
                                fontManager = fontManager,
                                resolvePdfFont = ::resolvePdfFont
                            )
                        }

                        // Objek vektor: Garis, Panah, Kotak/Persegi, Lingkaran/Oval
                        pageShapes.forEach { shape ->
                            PdfVectorRenderer.drawShapeElement(
                                cs = cs,
                                shape = shape,
                                displayW = displayW,
                                displayH = displayH
                            )
                        }

                        // Teks pengganti transparan lengkap dengan formatting & stabilo alpha
                        pendingTransparentWrites.forEach { rep ->
                            if (rep.newText.isBlank()) return@forEach
                            PdfVectorRenderer.drawFormattedTextBlock(
                                cs = cs,
                                spec = PdfVectorRenderer.FormattedTextSpec(
                                    text = rep.newText,
                                    baseX = rep.baselineXPt,
                                    baselineY = displayH - rep.baselineYPt,
                                    fontSizePt = rep.fontSizePt,
                                    colorArgb = rep.colorArgb,
                                    fontId = rep.fontId,
                                    isBold = rep.isBold,
                                    isItalic = rep.isItalic,
                                    alignment = rep.alignment,
                                    underlineStyle = rep.underlineStyle,
                                    isStrikethrough = rep.isStrikethrough,
                                    highlightColorArgb = rep.highlightColorArgb,
                                    boxWidthPt = rep.coverRectDisplayPt.width()
                                ),
                                fontManager = fontManager,
                                resolvePdfFont = ::resolvePdfFont
                            )
                        }

                        // Teks vektor tambahan lengkap dengan formatting & stabilo alpha
                        pageOverlays.forEach { item ->
                            if (item.text.isBlank()) return@forEach
                            val fontSize = item.fontSizePt.coerceIn(6f, 144f)
                            val xDisp = item.normalizedX.coerceIn(0f, 0.98f) * displayW
                            val yTopDisp = item.normalizedY.coerceIn(0f, 0.98f) * displayH
                            val yBottomBaseDisp = displayH - yTopDisp - fontSize * 0.85f

                            PdfVectorRenderer.drawFormattedTextBlock(
                                cs = cs,
                                spec = PdfVectorRenderer.FormattedTextSpec(
                                    text = item.text,
                                    baseX = xDisp,
                                    baselineY = yBottomBaseDisp,
                                    fontSizePt = fontSize,
                                    colorArgb = item.colorArgb,
                                    fontId = item.fontId,
                                    isBold = item.isBold,
                                    isItalic = item.isItalic,
                                    alignment = item.alignment,
                                    underlineStyle = item.underlineStyle,
                                    isStrikethrough = item.isStrikethrough,
                                    highlightColorArgb = item.highlightColorArgb,
                                    boxWidthPt = item.boxWidthPt
                                ),
                                fontManager = fontManager,
                                resolvePdfFont = ::resolvePdfFont
                            )
                        }

                        cs.restoreGraphicsState()
                    }
                }
            }

            val stats = ExportStats(
                pageCount = doc.numberOfPages,
                embeddedFontsCount = usedCustomFontIds.size,
                replacedImagesCount = replacedImagesCount,
                addedTextsCount = textEdits.size + existingTextReplacements.size,
                directJpegCount = directJpegCount,
                losslessImageCount = losslessCount
            )
            saveBlock(doc, stats)
        }
    }

    /**
     * Memodifikasi content stream halaman PDF secara langsung dengan PDFStreamParser & ContentStreamWriter.
     * Mencari operator teks (Tj, TJ, ', ") yang cocok dengan blok teks yang dipilih:
     * - Jika teks dapat diganti langsung di dalam operator tanpa mengubah font/warna/ukuran (non-subset),
     *   token COSString langsung diganti di tempat.
     * - Jika font bersifat subset/kompleks atau pengguna mengganti font/warna/ukuran/multiline,
     *   token teks lama dikosongkan (COSString("") / COSArray()) tanpa menggambar kotak background,
     *   dan dikembalikan agar ditulis ulang secara transparan di koordinat & fontSizeInPt asli.
     */
    private fun modifyPageContentStreamForTextReplacements(
        doc: PDDocument,
        page: PDPage,
        mediaBox: PDRectangle,
        displayH: Float,
        replacements: List<ExistingTextReplacement>
    ): List<ExistingTextReplacement> {
        val pendingWrites = mutableListOf<ExistingTextReplacement>()
        val tokens: MutableList<Any> = runCatching {
            val parser = PDFStreamParser(page)
            parser.parse()
            parser.tokens.toMutableList()
        }.getOrElse {
            return replacements
        }

        val resources = page.resources
        val stateStack = ArrayDeque<StreamGraphicsState>()
        var ctm = StreamMatrix2D.IDENTITY
        var activeFont: PDFont? = null
        var activeFontName = ""
        var activeFontSize = 12f
        var tm = StreamMatrix2D.IDENTITY
        var tlm = StreamMatrix2D.IDENTITY
        var leading = 0f

        val occurrences = mutableListOf<TextOpOccurrence>()
        var operandStart = 0

        for (i in tokens.indices) {
            val token = tokens[i]
            if (token is Operator) {
                val opName = token.name
                val operands = if (operandStart <= i) tokens.subList(operandStart, i) else emptyList()

                when (opName) {
                    "q" -> {
                        stateStack.addLast(StreamGraphicsState(ctm, activeFont, activeFontName, activeFontSize))
                    }
                    "Q" -> {
                        stateStack.removeLastOrNull()?.let { saved ->
                            ctm = saved.ctm
                            activeFont = saved.font
                            activeFontName = saved.fontName
                            activeFontSize = saved.fontSize
                        }
                    }
                    "cm" -> {
                        if (operands.size >= 6) {
                            val m = StreamMatrix2D(
                                (operands[0] as? COSNumber)?.floatValue() ?: 1f,
                                (operands[1] as? COSNumber)?.floatValue() ?: 0f,
                                (operands[2] as? COSNumber)?.floatValue() ?: 0f,
                                (operands[3] as? COSNumber)?.floatValue() ?: 1f,
                                (operands[4] as? COSNumber)?.floatValue() ?: 0f,
                                (operands[5] as? COSNumber)?.floatValue() ?: 0f
                            )
                            ctm = m.concat(ctm)
                        }
                    }
                    "BT" -> {
                        tm = StreamMatrix2D.IDENTITY
                        tlm = StreamMatrix2D.IDENTITY
                    }
                    "ET" -> {
                        // Text object selesai
                    }
                    "TL" -> {
                        if (operands.isNotEmpty()) {
                            leading = (operands[0] as? COSNumber)?.floatValue() ?: leading
                        }
                    }
                    "Tf" -> {
                        if (operands.size >= 2) {
                            val fName = (operands[0] as? COSName)?.name.orEmpty()
                            activeFontName = fName
                            activeFont = if (fName.isNotEmpty()) {
                                runCatching { resources?.getFont(COSName.getPDFName(fName)) }.getOrNull()
                            } else null
                            activeFontSize = (operands[1] as? COSNumber)?.floatValue() ?: activeFontSize
                        }
                    }
                    "Tm" -> {
                        if (operands.size >= 6) {
                            tm = StreamMatrix2D(
                                (operands[0] as? COSNumber)?.floatValue() ?: 1f,
                                (operands[1] as? COSNumber)?.floatValue() ?: 0f,
                                (operands[2] as? COSNumber)?.floatValue() ?: 0f,
                                (operands[3] as? COSNumber)?.floatValue() ?: 1f,
                                (operands[4] as? COSNumber)?.floatValue() ?: 0f,
                                (operands[5] as? COSNumber)?.floatValue() ?: 0f
                            )
                            tlm = tm
                        }
                    }
                    "Td" -> {
                        if (operands.size >= 2) {
                            val tx = (operands[0] as? COSNumber)?.floatValue() ?: 0f
                            val ty = (operands[1] as? COSNumber)?.floatValue() ?: 0f
                            tlm = StreamMatrix2D.translate(tx, ty).concat(tlm)
                            tm = tlm
                        }
                    }
                    "TD" -> {
                        if (operands.size >= 2) {
                            val tx = (operands[0] as? COSNumber)?.floatValue() ?: 0f
                            val ty = (operands[1] as? COSNumber)?.floatValue() ?: 0f
                            leading = -ty
                            tlm = StreamMatrix2D.translate(tx, ty).concat(tlm)
                            tm = tlm
                        }
                    }
                    "T*" -> {
                        tlm = StreamMatrix2D.translate(0f, -leading).concat(tlm)
                        tm = tlm
                    }
                    "Tj", "'" -> {
                        if (opName == "'") {
                            tlm = StreamMatrix2D.translate(0f, -leading).concat(tlm)
                            tm = tlm
                        }
                        if (operands.isNotEmpty() && operands[0] is COSString) {
                            val strIndex = operandStart
                            val cosStr = operands[0] as COSString
                            val decoded = decodePdfString(activeFont, cosStr.bytes)
                            val world = tm.concat(ctm)
                            occurrences.add(
                                TextOpOccurrence(
                                    opName = opName,
                                    targetOperandIndex = strIndex,
                                    decodedText = decoded,
                                    xPdf = world.e,
                                    yPdf = world.f,
                                    font = activeFont,
                                    fontSize = activeFontSize
                                )
                            )
                        }
                    }
                    "\"" -> {
                        tlm = StreamMatrix2D.translate(0f, -leading).concat(tlm)
                        tm = tlm
                        if (operands.size >= 3 && operands[2] is COSString) {
                            val strIndex = operandStart + 2
                            val cosStr = operands[2] as COSString
                            val decoded = decodePdfString(activeFont, cosStr.bytes)
                            val world = tm.concat(ctm)
                            occurrences.add(
                                TextOpOccurrence(
                                    opName = opName,
                                    targetOperandIndex = strIndex,
                                    decodedText = decoded,
                                    xPdf = world.e,
                                    yPdf = world.f,
                                    font = activeFont,
                                    fontSize = activeFontSize
                                )
                            )
                        }
                    }
                    "TJ" -> {
                        if (operands.isNotEmpty() && operands[0] is COSArray) {
                            val arrIndex = operandStart
                            val arr = operands[0] as COSArray
                            val decoded = decodeTjArray(activeFont, arr)
                            val world = tm.concat(ctm)
                            occurrences.add(
                                TextOpOccurrence(
                                    opName = opName,
                                    targetOperandIndex = arrIndex,
                                    decodedText = decoded,
                                    xPdf = world.e,
                                    yPdf = world.f,
                                    font = activeFont,
                                    fontSize = activeFontSize
                                )
                            )
                        }
                    }
                }
                operandStart = i + 1
            }
        }

        val claimedIndices = mutableSetOf<Int>()
        var streamModified = false

        replacements.forEach { rep ->
            val targetNorm = normalizeForMatch(rep.originalText)
            val targetBaselineY = (displayH - rep.baselineYPt) + mediaBox.lowerLeftY
            val targetLeftX = rep.baselineXPt + mediaBox.lowerLeftX
            val bounds = rep.originalPdfBounds

            // Pass 1: Cari satu operator Tj/TJ/'/" yang teksnya cocok persis (normalisasi spasi)
            val exactCandidates = occurrences.filter { occ ->
                occ.targetOperandIndex !in claimedIndices &&
                    normalizeForMatch(occ.decodedText) == targetNorm &&
                    targetNorm.isNotEmpty()
            }

            val exactMatch = when {
                exactCandidates.size == 1 -> exactCandidates.first()
                exactCandidates.size > 1 -> exactCandidates.minByOrNull { occ ->
                    val dx = occ.xPdf - targetLeftX
                    val dy = occ.yPdf - targetBaselineY
                    dx * dx + dy * dy
                }
                else -> null
            }

            if (exactMatch != null) {
                claimedIndices.add(exactMatch.targetOperandIndex)
                val fontMeta = fontManager.findFontById(rep.fontId)
                val hasCustomFormatting = rep.underlineStyle != UnderlineStyle.NONE ||
                    rep.isStrikethrough ||
                    rep.highlightColorArgb != null ||
                    rep.alignment != TextAlignMode.LEFT ||
                    rep.isBold ||
                    rep.isItalic
                val canReplaceInPlace = !hasCustomFormatting &&
                    rep.newText.isNotBlank() &&
                    !rep.newText.contains('\n') &&
                    canEncodeDirectlyWithOriginalFont(exactMatch.font, rep.newText, fontMeta) &&
                    abs(exactMatch.fontSize - rep.fontSizePt) < 0.75f &&
                    exactMatch.opName == "Tj"

                if (canReplaceInPlace) {
                    val encodedBytes = runCatching { exactMatch.font?.encode(rep.newText) }.getOrNull()
                    if (encodedBytes != null) {
                        tokens[exactMatch.targetOperandIndex] = COSString(encodedBytes)
                        streamModified = true
                        // Tidak perlu menulis ulang di AppendMode karena sudah terganti di tempat!
                        return@forEach
                    }
                }

                // Kosongkan token teks lama tanpa merusak posisi baris operator berikutnya
                clearTextOperand(tokens, exactMatch)
                streamModified = true
                if (rep.newText.isNotBlank()) pendingWrites.add(rep)
                return@forEach
            }

            // Pass 2: Jika satu baris dipecah menjadi beberapa operator Tj/TJ/'" atau font subset kompleks,
            // cocokkan seluruh operator yang berada tepat di baris/bounding box blok teks lama tersebut.
            val yTol = max(rep.fontSizePt * 0.95f, 10f)
            val minX = if (bounds.width() > 0f) bounds.left - 24f else targetLeftX - 24f
            val maxX = if (bounds.width() > 0f) bounds.right + 16f else targetLeftX + 260f

            val spatialMatches = occurrences.filter { occ ->
                occ.targetOperandIndex !in claimedIndices &&
                    occ.decodedText.isNotBlank() &&
                    abs(occ.yPdf - targetBaselineY) <= yTol &&
                    occ.xPdf in minX..maxX
            }

            val fallbackMatches = if (spatialMatches.isNotEmpty()) {
                spatialMatches
            } else {
                // Fallback terakhir: cocokkan substring bermakna yang unik di halaman
                val targetCompact = targetNorm.replace(" ", "")
                if (targetCompact.length >= 4) {
                    occurrences.filter { occ ->
                        val occCompact = normalizeForMatch(occ.decodedText).replace(" ", "")
                        occ.targetOperandIndex !in claimedIndices &&
                            occCompact.length >= 3 &&
                            (targetCompact.contains(occCompact) || occCompact.contains(targetCompact))
                    }
                } else {
                    emptyList()
                }
            }

            fallbackMatches.forEach { occ ->
                claimedIndices.add(occ.targetOperandIndex)
                clearTextOperand(tokens, occ)
                streamModified = true
            }

            if (rep.newText.isNotBlank()) {
                pendingWrites.add(rep)
            }
        }

        if (streamModified) {
            runCatching {
                val newStream = PDStream(doc)
                newStream.createOutputStream(COSName.FLATE_DECODE).use { out ->
                    ContentStreamWriter(out).writeTokens(tokens)
                }
                page.setContents(newStream)
            }
        }

        return pendingWrites
    }

    private fun clearTextOperand(tokens: MutableList<Any>, occ: TextOpOccurrence) {
        val idx = occ.targetOperandIndex
        if (idx !in tokens.indices) return
        when (occ.opName) {
            "TJ" -> tokens[idx] = COSArray()
            else -> tokens[idx] = COSString("")
        }
    }

    private fun canEncodeDirectlyWithOriginalFont(
        originalFont: PDFont?,
        newText: String,
        selectedFont: PdfFontItem
    ): Boolean {
        if (originalFont == null) return false
        // Jika pengguna memilih file .ttf/.otf ter-import, gunakan AppendMode dengan PDType0Font
        if (!selectedFont.isBuiltIn) return false
        val rawName = originalFont.name.orEmpty()
        // Font subset (contoh ABCDEF+Arial) sering tidak memiliki glyph lengkap untuk huruf baru
        if (Regex("^[A-Z]{6}\\+").containsMatchIn(rawName)) return false
        // Pastikan encoding berhasil tanpa exception
        return runCatching {
            originalFont.encode(newText)
            true
        }.getOrDefault(false)
    }

    private fun decodePdfString(font: PDFont?, bytes: ByteArray): String {
        if (font == null) return String(bytes, Charsets.ISO_8859_1)
        return runCatching {
            val stream = ByteArrayInputStream(bytes)
            val sb = StringBuilder()
            while (stream.available() > 0) {
                val code = font.readCode(stream)
                val unicode = font.toUnicode(code)
                if (unicode != null) {
                    sb.append(unicode)
                } else if (code in 32..126) {
                    sb.append(code.toChar())
                }
            }
            sb.toString()
        }.getOrElse {
            String(bytes, Charsets.ISO_8859_1)
        }
    }

    private fun decodeTjArray(font: PDFont?, array: COSArray): String {
        val sb = StringBuilder()
        for (i in 0 until array.size()) {
            when (val item = array.getObject(i)) {
                is COSString -> sb.append(decodePdfString(font, item.bytes))
                is COSNumber -> {
                    if (item.floatValue() <= -120f && sb.isNotEmpty() && !sb.endsWith(" ")) {
                        sb.append(' ')
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun normalizeForMatch(raw: String): String {
        return raw.replace(Regex("\\s+"), " ").trim().lowercase(Locale.ROOT)
    }

    private data class StreamMatrix2D(
        val a: Float,
        val b: Float,
        val c: Float,
        val d: Float,
        val e: Float,
        val f: Float
    ) {
        fun concat(other: StreamMatrix2D): StreamMatrix2D = StreamMatrix2D(
            a = a * other.a + b * other.c,
            b = a * other.b + b * other.d,
            c = c * other.a + d * other.c,
            d = c * other.b + d * other.d,
            e = e * other.a + f * other.c + other.e,
            f = e * other.b + f * other.d + other.f
        )

        companion object {
            val IDENTITY = StreamMatrix2D(1f, 0f, 0f, 1f, 0f, 0f)
            fun translate(tx: Float, ty: Float) = StreamMatrix2D(1f, 0f, 0f, 1f, tx, ty)
        }
    }

    private data class StreamGraphicsState(
        val ctm: StreamMatrix2D,
        val font: PDFont?,
        val fontName: String,
        val fontSize: Float
    )

    private data class TextOpOccurrence(
        val opName: String,
        val targetOperandIndex: Int,
        val decodedText: String,
        val xPdf: Float,
        val yPdf: Float,
        val font: PDFont?,
        val fontSize: Float
    )

    private fun applyRotationTransform(
        cs: PDPageContentStream,
        mediaBox: PDRectangle,
        rotation: Int
    ) {
        when (rotation) {
            90 -> {
                cs.transform(PdfMatrix.getTranslateInstance(mediaBox.lowerLeftX + mediaBox.width, mediaBox.lowerLeftY))
                cs.transform(PdfMatrix.getRotateInstance(Math.toRadians(90.0), 0f, 0f))
            }
            180 -> {
                cs.transform(PdfMatrix.getTranslateInstance(mediaBox.lowerLeftX + mediaBox.width, mediaBox.lowerLeftY + mediaBox.height))
                cs.transform(PdfMatrix.getRotateInstance(Math.toRadians(180.0), 0f, 0f))
            }
            270 -> {
                cs.transform(PdfMatrix.getTranslateInstance(mediaBox.lowerLeftX, mediaBox.lowerLeftY + mediaBox.height))
                cs.transform(PdfMatrix.getRotateInstance(Math.toRadians(270.0), 0f, 0f))
            }
            else -> {
                cs.transform(PdfMatrix.getTranslateInstance(mediaBox.lowerLeftX, mediaBox.lowerLeftY))
            }
        }
    }

    private fun resolveTargetResources(root: PDResources?, path: List<String>): PDResources? {
        var current = root ?: return null
        for (segment in path) {
            val xObj = runCatching { current.getXObject(COSName.getPDFName(segment)) }.getOrNull()
            if (xObj is PDFormXObject) {
                current = xObj.resources ?: return null
            } else {
                return null
            }
        }
        return current
    }

    private fun createOptimalPdfImage(
        doc: PDDocument,
        rep: ImageReplacementEdit
    ): PDImageXObject? {
        val file = File(rep.cachedFilePath)
        if (!file.exists()) return null

        if (rep.useDirectJpegStream) {
            return FileInputStream(file).use { input ->
                JPEGFactory.createFromStream(doc, input)
            }
        }

        val opts = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null

        val exifDeg = runCatching {
            readExifRotationDegrees(file.readBytes())
        }.getOrDefault(0)

        val oriented = if (exifDeg != 0) {
            val m = Matrix().apply { postRotate(exifDeg.toFloat()) }
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
            if (rotated !== decoded) decoded.recycle()
            rotated
        } else {
            decoded
        }

        val finalBitmap = if (rep.wasCropped && rep.boxNormalizedHeight > 0f) {
            val targetAspect = (rep.boxNormalizedWidth / rep.boxNormalizedHeight).coerceAtLeast(0.05f)
            centerCropWithoutDownscaling(oriented, targetAspect)
        } else {
            oriented
        }

        return try {
            LosslessFactory.createFromImage(doc, finalBitmap)
        } finally {
            if (finalBitmap !== oriented) finalBitmap.recycle()
            oriented.recycle()
        }
    }

    private fun centerCropWithoutDownscaling(source: Bitmap, targetAspect: Float): Bitmap {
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

    private fun sanitizeTextForFont(text: String, font: PDFont): String {
        if (font is PDType0Font) return text
        val sb = StringBuilder(text.length)
        for (ch in text) {
            sb.append(if (ch.code in 32..255) ch else '?')
        }
        return sb.toString()
    }

    private fun ensureRenderer(pdfFile: File) {
        if (activeRendererFile?.absolutePath == pdfFile.absolutePath && activeRenderer != null) {
            return
        }
        closeRendererInternal()
        val fd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        activeDescriptor = fd
        activeRenderer = PdfRenderer(fd)
        activeRendererFile = pdfFile
    }

    fun closeRenderer() {
        synchronized(rendererLock) {
            closeRendererInternal()
        }
    }

    private fun closeRendererInternal() {
        runCatching { activeRenderer?.close() }
        runCatching { activeDescriptor?.close() }
        activeRenderer = null
        activeDescriptor = null
        activeRendererFile = null
    }

    fun buildExportFileName(originalName: String): String {
        val clean = originalName.substringBeforeLast(".")
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "")
            .trim()
            .replace(Regex("\\s+"), "_")
            .ifBlank { "FastPdf" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "${clean}_edited_$stamp.pdf"
    }

    private fun isJpegHeader(bytes: ByteArray): Boolean {
        return bytes.size >= 3 &&
            (bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xD8 &&
            (bytes[2].toInt() and 0xFF) == 0xFF
    }

    private fun readExifRotationDegrees(bytes: ByteArray): Int {
        return runCatching {
            val exif = ExifInterface(ByteArrayInputStream(bytes))
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        }.getOrDefault(0)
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

    private fun queryFileSize(uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0) cursor.getLong(idx) else 0L
                    } else 0L
                } ?: 0L
        }.getOrDefault(0L)
    }

    private fun createSampleBannerBitmap(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.rgb(20, 28, 46), Color.rgb(37, 99, 235), Color.rgb(217, 56, 58)),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(38, 255, 255, 255)
            strokeWidth = 2f
        }
        var x = 80f
        while (x < w) {
            canvas.drawLine(x, 0f, x, h.toFloat(), gridPaint)
            x += 80f
        }
        var y = 80f
        while (y < h) {
            canvas.drawLine(0f, y, w.toFloat(), y, gridPaint)
            y += 80f
        }

        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(55, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        canvas.drawCircle(w * 0.78f, h * 0.48f, 170f, circlePaint)
        canvas.drawCircle(w * 0.78f, h * 0.48f, 110f, circlePaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 68f
            isFakeBoldText = true
        }
        canvas.drawText("AREA GAMBAR 01", 84f, h * 0.46f, labelPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 235, 240, 255)
            textSize = 34f
        }
        canvas.drawText("Tap di mode Edit Gambar untuk mengganti", 84f, h * 0.59f, subPaint)
        return bmp
    }

    private fun createSampleCardBitmap(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.rgb(217, 56, 58), Color.rgb(30, 41, 59)),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 8f
        }
        canvas.drawRect(RectF(70f, 70f, w - 70f, h - 70f), ringPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 110f
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("1 : 1", w / 2f, h / 2f + 16f, textPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(230, 245, 246, 250)
            textSize = 40f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("Center-Crop Otomatis", w / 2f, h / 2f + 86f, subPaint)
        return bmp
    }
}
