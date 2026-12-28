package com.example.pdf

import android.graphics.RectF
import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.DrawObject
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.state.Concatenate
import com.tom_roush.pdfbox.contentstream.operator.state.Restore
import com.tom_roush.pdfbox.contentstream.operator.state.Save
import com.tom_roush.pdfbox.contentstream.operator.state.SetGraphicsStateParameters
import com.tom_roush.pdfbox.contentstream.operator.state.SetMatrix
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlin.math.max
import kotlin.math.min

/**
 * Turunan PDFStreamEngine yang menyisir operator "Do" untuk menemukan seluruh XObject gambar
 * beserta bounding box transformasi aktual (RectF) dan PDResources pemiliknya.
 * Mendukung rekursi ke dalam PDFormXObject serta kompensasi rotasi halaman (0/90/180/270).
 */
class ImageBoundsFinder(
    private val pageIndex: Int
) : PDFStreamEngine() {

    private val _foundImages = mutableListOf<DetectedImage>()
    val foundImages: List<DetectedImage> get() = _foundImages

    private var currentCropBox: PDRectangle = PDRectangle.LETTER
    private var currentRotation: Int = 0
    private val formPathStack = ArrayDeque<String>()

    init {
        addOperator(Concatenate())
        addOperator(DrawObject())
        addOperator(SetGraphicsStateParameters())
        addOperator(Save())
        addOperator(Restore())
        addOperator(SetMatrix())
    }

    fun findImages(page: PDPage): List<DetectedImage> {
        _foundImages.clear()
        formPathStack.clear()
        currentCropBox = page.cropBox ?: page.mediaBox
        currentRotation = ((page.rotation % 360) + 360) % 360
        processPage(page)
        return _foundImages.toList()
    }

    override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
        val opName = operator.name
        if (opName == "Do") {
            val objectName = operands.firstOrNull() as? COSName ?: return
            val res = resources ?: return
            val xObject = runCatching { res.getXObject(objectName) }.getOrNull() ?: return

            when (xObject) {
                is PDImageXObject -> {
                    val ctm = graphicsState.currentTransformationMatrix
                    // Unit square gambar dalam ruang pengguna: (0,0), (1,0), (0,1), (1,1)
                    val p0 = ctm.transformPoint(0f, 0f)
                    val p1 = ctm.transformPoint(1f, 0f)
                    val p2 = ctm.transformPoint(0f, 1f)
                    val p3 = ctm.transformPoint(1f, 1f)

                    val minX = min(min(p0.x, p1.x), min(p2.x, p3.x))
                    val maxX = max(max(p0.x, p1.x), max(p2.x, p3.x))
                    val minY = min(min(p0.y, p1.y), min(p2.y, p3.y))
                    val maxY = max(max(p0.y, p1.y), max(p2.y, p3.y))

                    if (maxX - minX > 1f && maxY - minY > 1f) {
                        val pdfBounds = RectF(minX, minY, maxX, maxY)
                        val normalized = mapPdfRectToNormalizedDisplay(pdfBounds, currentCropBox, currentRotation)
                        val pathCopy = formPathStack.toList()
                        val uniqueId = "p${pageIndex}_${pathCopy.joinToString("/")}_${objectName.name}_${_foundImages.size}"

                        _foundImages.add(
                            DetectedImage(
                                id = uniqueId,
                                cosName = objectName,
                                nameKey = objectName.name,
                                pageIndex = pageIndex,
                                pdfBounds = pdfBounds,
                                normalizedBounds = normalized,
                                pixelWidth = xObject.width,
                                pixelHeight = xObject.height,
                                ownerResources = res,
                                resourcePath = pathCopy
                            )
                        )
                    }
                }

                is PDFormXObject -> {
                    formPathStack.addLast(objectName.name)
                    runCatching { showForm(xObject) }
                    formPathStack.removeLast()
                }
            }
        } else {
            super.processOperator(operator, operands)
        }
    }

    companion object {
        /**
         * Mengonversi RectF di ruang PDF (origin kiri-bawah) menjadi koordinat ternormalisasi [0..1]
         * pada halaman tampil (origin kiri-atas) setelah rotasi halaman.
         */
        fun mapPdfRectToNormalizedDisplay(
            pdfRect: RectF,
            cropBox: PDRectangle,
            rotation: Int
        ): RectF {
            val w = cropBox.width.takeIf { it > 0f } ?: 1f
            val h = cropBox.height.takeIf { it > 0f } ?: 1f

            // Koordinat relatif ke cropBox sebelum rotasi (origin kiri-atas)
            val l0 = ((pdfRect.left - cropBox.lowerLeftX) / w)
            val r0 = ((pdfRect.right - cropBox.lowerLeftX) / w)
            val t0 = ((cropBox.upperRightY - pdfRect.bottom) / h) // bottom pdf adalah y kecil
            val b0 = ((cropBox.upperRightY - pdfRect.top) / h)

            val rawLeft = min(l0, r0)
            val rawRight = max(l0, r0)
            val rawTop = min(t0, b0)
            val rawBottom = max(t0, b0)

            val rotated = when (((rotation % 360) + 360) % 360) {
                90 -> RectF(1f - rawBottom, rawLeft, 1f - rawTop, rawRight)
                180 -> RectF(1f - rawRight, 1f - rawBottom, 1f - rawLeft, 1f - rawTop)
                270 -> RectF(rawTop, 1f - rawRight, rawBottom, 1f - rawLeft)
                else -> RectF(rawLeft, rawTop, rawRight, rawBottom)
            }

            return RectF(
                rotated.left.coerceIn(0f, 1f),
                rotated.top.coerceIn(0f, 1f),
                rotated.right.coerceIn(0f, 1f),
                rotated.bottom.coerceIn(0f, 1f)
            )
        }
    }
}
