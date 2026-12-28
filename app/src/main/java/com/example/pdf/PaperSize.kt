package com.example.pdf

import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Faktor konversi akurat ke satuan PDF point:
 * 1 inci = 72 pt, 1 mm = 2.83465 pt, 1 cm = 28.3465 pt.
 */
object PdfUnits {
    const val PT_PER_MM = 2.83465f
    const val PT_PER_CM = 28.3465f
    const val PT_PER_INCH = 72f

    fun mmToPt(mm: Float): Float = mm * PT_PER_MM
    fun cmToPt(cm: Float): Float = cm * PT_PER_CM
    fun inchToPt(inch: Float): Float = inch * PT_PER_INCH
    fun ptToMm(pt: Float): Float = pt / PT_PER_MM
}

enum class PageOrientation {
    PORTRAIT,
    LANDSCAPE
}

enum class CustomSizeUnit(val symbol: String) {
    MM("mm"),
    CM("cm")
}

enum class PaperCategory {
    SERIES_A,
    SERIES_B,
    US_INTL,
    INDONESIA,
    CUSTOM
}

data class PaperSizePreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val widthPt: Float,
    val heightPt: Float,
    val category: PaperCategory,
    val isCustom: Boolean = false
) {
    fun resolveDimensionsPt(orientation: PageOrientation): Pair<Float, Float> {
        val shortSide = min(widthPt, heightPt)
        val longSide = max(widthPt, heightPt)
        return when (orientation) {
            PageOrientation.PORTRAIT -> shortSide to longSide
            PageOrientation.LANDSCAPE -> longSide to shortSide
        }
    }

    fun formattedMm(orientation: PageOrientation): String {
        val (wPt, hPt) = resolveDimensionsPt(orientation)
        return "${PdfUnits.ptToMm(wPt).roundToInt()} × ${PdfUnits.ptToMm(hPt).roundToInt()} mm"
    }

    companion object {
        val A0 = PaperSizePreset("a0", "A0", "841 × 1189 mm", PDRectangle.A0.width, PDRectangle.A0.height, PaperCategory.SERIES_A)
        val A1 = PaperSizePreset("a1", "A1", "594 × 841 mm", PDRectangle.A1.width, PDRectangle.A1.height, PaperCategory.SERIES_A)
        val A2 = PaperSizePreset("a2", "A2", "420 × 594 mm", PDRectangle.A2.width, PDRectangle.A2.height, PaperCategory.SERIES_A)
        val A3 = PaperSizePreset("a3", "A3", "297 × 420 mm", PDRectangle.A3.width, PDRectangle.A3.height, PaperCategory.SERIES_A)
        val A4 = PaperSizePreset("a4", "A4", "210 × 297 mm", PDRectangle.A4.width, PDRectangle.A4.height, PaperCategory.SERIES_A)
        val A5 = PaperSizePreset("a5", "A5", "148 × 210 mm", PDRectangle.A5.width, PDRectangle.A5.height, PaperCategory.SERIES_A)
        val A6 = PaperSizePreset("a6", "A6", "105 × 148 mm", PDRectangle.A6.width, PDRectangle.A6.height, PaperCategory.SERIES_A)

        // Seri B ISO (dikonversi akurat dari mm ke PDF point)
        val B4 = PaperSizePreset(
            "b4", "B4", "250 × 353 mm",
            PdfUnits.mmToPt(250f), PdfUnits.mmToPt(353f),
            PaperCategory.SERIES_B
        )
        val B5 = PaperSizePreset(
            "b5", "B5", "176 × 250 mm",
            PdfUnits.mmToPt(176f), PdfUnits.mmToPt(250f),
            PaperCategory.SERIES_B
        )

        // Standar Amerika / Internasional
        val LETTER = PaperSizePreset(
            "letter", "Letter", "8.5 × 11 in (216 × 279 mm)",
            PDRectangle.LETTER.width, PDRectangle.LETTER.height,
            PaperCategory.US_INTL
        )
        val LEGAL = PaperSizePreset(
            "legal", "Legal", "8.5 × 14 in (216 × 356 mm)",
            PDRectangle.LEGAL.width, PDRectangle.LEGAL.height,
            PaperCategory.US_INTL
        )
        val TABLOID = PaperSizePreset(
            "tabloid", "Tabloid / Ledger", "11 × 17 in (279 × 432 mm)",
            PdfUnits.inchToPt(11f), PdfUnits.inchToPt(17f),
            PaperCategory.US_INTL
        )
        val EXECUTIVE = PaperSizePreset(
            "executive", "Executive", "7.25 × 10.5 in (184 × 267 mm)",
            PdfUnits.inchToPt(7.25f), PdfUnits.inchToPt(10.5f),
            PaperCategory.US_INTL
        )

        // F4 / Folio Indonesia (210 × 330 mm)
        val F4_FOLIO = PaperSizePreset(
            "f4", "F4 / Folio", "210 × 330 mm",
            PdfUnits.mmToPt(210f), PdfUnits.mmToPt(330f),
            PaperCategory.INDONESIA
        )

        // Custom Size placeholder (dimensi aktual dihitung dari input user)
        val CUSTOM = PaperSizePreset(
            "custom", "Custom", "mm / cm",
            PDRectangle.A4.width, PDRectangle.A4.height,
            PaperCategory.CUSTOM,
            isCustom = true
        )

        val ALL_PRESETS: List<PaperSizePreset> = listOf(
            A0, A1, A2, A3, A4, A5, A6,
            B4, B5,
            LETTER, LEGAL, TABLOID, EXECUTIVE,
            F4_FOLIO,
            CUSTOM
        )
    }
}
