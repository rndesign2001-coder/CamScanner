package uz.kitobskaner.office

/** Qog'oz o'lchamlari (mm, tik holatda). [xl] — Excel paperSize kodi. */
enum class Paper(val label: String, val w: Double, val h: Double, val xl: Int) {
    A4("A4", 210.0, 297.0, 9),
    A3("A3", 297.0, 420.0, 8),
    A5("A5", 148.0, 210.0, 11),
    B5("B5", 176.0, 250.0, 34),
    LETTER("Letter", 215.9, 279.4, 1),
    LEGAL("Legal", 215.9, 355.6, 5);

    companion object {
        /** Eng yaqin standart qog'oz (±3 mm); topilmasa null. */
        fun near(w: Double, h: Double): Paper? {
            val a = minOf(w, h); val b = maxOf(w, h)
            return entries.firstOrNull { kotlin.math.abs(it.w - a) < 3 && kotlin.math.abs(it.h - b) < 3 }
        }
    }
}

/** Hoshiyalar, mm. */
data class Margins(val top: Double, val right: Double, val bottom: Double, val left: Double) {
    companion object {
        /** Rasmiy hujjat: chap 30, o'ng 15, tepa va past 20 mm. */
        val OFFICIAL = Margins(20.0, 15.0, 20.0, 30.0)
        val NORMAL = Margins(25.4, 25.4, 25.4, 25.4)
        val NARROW = Margins(12.7, 12.7, 12.7, 12.7)
        val WIDE = Margins(25.4, 50.8, 25.4, 50.8)
        val SHEET = Margins(19.1, 17.8, 19.1, 17.8)
        val SHEET_NARROW = Margins(19.1, 6.4, 19.1, 6.4)
        val SHEET_WIDE = Margins(25.4, 25.4, 25.4, 25.4)
    }
}

/**
 * Sahifa sozlamalari. [paper] null — nostandart o'lcham (o'zgartirilmaydi).
 * [numbers] null va [header] null — hujjatdagisi qoladi.
 * [fitWidth], [gridlines] faqat Excel uchun.
 */
data class PageSpec(
    val paper: Paper? = Paper.A4,
    val landscape: Boolean = false,
    val margins: Margins = Margins.OFFICIAL,
    val numbers: Boolean? = null,
    val header: String? = null,
    val fitWidth: Boolean = false,
    val gridlines: Boolean = false,
)
