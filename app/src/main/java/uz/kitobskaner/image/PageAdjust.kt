package uz.kitobskaner.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import uz.kitobskaner.data.ImageFilter
import kotlin.math.hypot
import kotlin.math.max

/** Sahifa rasmini qo'lda tuzatish: 4 burchak bo'yicha perspektiva, yorqinlik/kontrast, filtr. */
object PageAdjust {

    /**
     * [q] — 8 ta qiymat (chap-yuqori, o'ng-yuqori, o'ng-past, chap-past), 0..1 nisbatda.
     * Natija — to'g'ri to'rtburchakka "yoyilgan" rasm.
     */
    fun warp(src: Bitmap, q: FloatArray): Bitmap {
        val p = FloatArray(8) { i -> q[i] * if (i % 2 == 0) src.width else src.height }
        fun d(a: Int, b: Int) = hypot(p[2 * a] - p[2 * b], p[2 * a + 1] - p[2 * b + 1])
        val w = max(d(0, 1), d(3, 2)).toInt().coerceIn(16, 6000)
        val h = max(d(0, 3), d(1, 2)).toInt().coerceIn(16, 6000)
        val m = Matrix()
        m.setPolyToPoly(p, 0, floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat()), 0, 4)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.eraseColor(android.graphics.Color.WHITE)
        Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** [brightness] -100..100, [contrast] 0.5..2.0. */
    fun adjust(src: Bitmap, brightness: Float, contrast: Float): Bitmap {
        if (brightness == 0f && contrast == 1f) return src
        val t = (1 - contrast) * 128f + brightness * 2.55f
        val cm = ColorMatrix(floatArrayOf(contrast, 0f, 0f, 0f, t, 0f, contrast, 0f, 0f, t, 0f, 0f, contrast, 0f, t, 0f, 0f, 0f, 1f, 0f))
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(cm) })
        return out
    }

    /** Kesish → burish → yorqinlik/kontrast → filtr. [src] o'chirilmaydi; natija [src] ning o'zi bo'lishi ham mumkin. */
    fun full(src: Bitmap, q: FloatArray?, rotation: Int, brightness: Float, contrast: Float, filter: ImageFilter): Bitmap {
        var b = if (q != null && !isIdentity(q)) warp(src, q) else src
        if (rotation % 360 != 0) {
            val r = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
            if (r !== b && b !== src) b.recycle()
            b = r
        }
        val a = adjust(b, brightness, contrast)
        if (a !== b && b !== src) b.recycle()
        b = a
        val f = ImageProcessing.applyFilter(b, filter)
        if (f !== b && b !== src) b.recycle()
        return f
    }

    fun isIdentity(q: FloatArray) = q.contentEquals(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))

    val FULL get() = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)

    /** Varaq chegarasi; ishonchli topilmasa null (rasm butunligicha qoladi). Rasmga tegilmaydi. */
    fun document(src: Bitmap): FloatArray? {
        val k = 900f / max(src.width, src.height)
        val small = if (k >= 1f) src else Bitmap.createScaledBitmap(src, (src.width * k).toInt().coerceAtLeast(1), (src.height * k).toInt().coerceAtLeast(1), true)
        val w = small.width; val h = small.height
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== src) small.recycle()
        val q = DocDetect.find(DocDetect.fromArgb(px, w, h))?.quad ?: return null
        // deyarli butun kadr — kesishning ma'nosi yo'q
        val full = FULL
        return if ((0 until 8).all { kotlin.math.abs(q[it] - full[it]) < .012f }) null else inset(q)
    }

    /** Stol chetidan ingichka qora chiziq qolmasligi uchun burchaklar varaq ichiga ozgina suriladi (kadr chetidagilari emas). */
    private fun inset(q: FloatArray): FloatArray {
        val cx = (q[0] + q[2] + q[4] + q[6]) / 4; val cy = (q[1] + q[3] + q[5] + q[7]) / 4
        return FloatArray(8) { i -> if (q[i] < .003f || q[i] > .997f) q[i] else q[i] + ((if (i % 2 == 0) cx else cy) - q[i]) * .01f }
    }

    /** Rasm soat mili bo'yicha [deg] ga burilganda burchaklar ham buriladi (tartib: yana chap-yuqoridan). */
    fun rotateQuad(q: FloatArray, deg: Int): FloatArray {
        var r = q.copyOf()
        repeat(((deg % 360 + 360) % 360) / 90) {
            val n = FloatArray(8)
            // (x, y) → (1 − y, x); eski chap-past burchak yangi chap-yuqori bo'ladi
            for (i in 0 until 4) { val f = (i + 3) % 4; n[2 * i] = 1 - r[2 * f + 1]; n[2 * i + 1] = r[2 * f] }
            r = n
        }
        return r
    }
}
