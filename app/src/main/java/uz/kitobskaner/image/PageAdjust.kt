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

    fun full(src: Bitmap, q: FloatArray?, brightness: Float, contrast: Float, filter: ImageFilter): Bitmap {
        var b = if (q != null && !isIdentity(q)) warp(src, q) else src
        val a = adjust(b, brightness, contrast)
        if (a !== b && b !== src) b.recycle()
        b = a
        val f = ImageProcessing.applyFilter(b, filter)
        if (f !== b && b !== src) b.recycle()
        return f
    }

    /** Kichik nusxa; ImageUtils.scaleDown'dan farqi — asl rasm (ekranda turgan bo'lishi mumkin) o'chirilmaydi. */
    private fun shrink(src: Bitmap, side: Int): Bitmap {
        val k = side.toFloat() / max(src.width, src.height)
        return if (k >= 1f) src else Bitmap.createScaledBitmap(src, (src.width * k).toInt().coerceAtLeast(1), (src.height * k).toInt().coerceAtLeast(1), true)
    }

    fun isIdentity(q: FloatArray) = q.contentEquals(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))

    /**
     * Skanerdagi avtomatik kesish: varaq ishonchli topilgandagina chegarasi qaytadi, aks holda null
     * (shubhali holatda rasm butunligicha qoladi — mazmun yo'qolmaydi).
     */
    fun document(src: Bitmap): FloatArray? {
        val q = detect(src)
        if (isIdentity(q)) return null
        val small = shrink(src, 200)
        val w = small.width; val h = small.height
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== src) small.recycle()
        val lum = IntArray(px.size) { val c = px[it]; ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000 }
        val th = ImageProcessing.otsu(IntArray(256).also { hh -> lum.forEach { hh[it]++ } })
        val p = Array(4) { i -> floatArrayOf(q[2 * i] * w, q[2 * i + 1] * h) }
        // burchaklar 60–120°, qarama-qarshi tomonlar yaqin uzunlikda
        fun len(a: Int, b: Int) = hypot(p[a][0] - p[b][0], p[a][1] - p[b][1])
        for (i in 0..3) {
            val a = p[(i + 3) % 4]; val b = p[i]; val c = p[(i + 1) % 4]
            val x1 = a[0] - b[0]; val y1 = a[1] - b[1]; val x2 = c[0] - b[0]; val y2 = c[1] - b[1]
            val d = hypot(x1, y1) * hypot(x2, y2)
            if (d < 1f || kotlin.math.abs((x1 * x2 + y1 * y2) / d) > .5f || x2 * y1 - y2 * x1 <= 0) return null
        }
        fun near(a: Float, b: Float) = minOf(a, b) / max(a, b) > .6f
        if (!near(len(0, 1), len(3, 2)) || !near(len(0, 3), len(1, 2))) return null
        fun inside(x: Float, y: Float): Boolean {
            for (i in 0..3) { val a = p[i]; val b = p[(i + 1) % 4]; if ((b[0] - a[0]) * (y - a[1]) - (b[1] - a[1]) * (x - a[0]) < 0) return false }
            return true
        }
        var inN = 0; var inB = 0; var outN = 0; var outB = 0
        for (y in 0 until h) for (x in 0 until w) {
            val b = lum[y * w + x] > th
            if (inside(x.toFloat(), y.toFloat())) { inN++; if (b) inB++ } else { outN++; if (b) outB++ }
        }
        // varaq ichi asosan yorug', tashqarisi asosan qorong'i bo'lishi shart
        if (inN < w * h * .2f || inB < inN * .75f || outB > outN * .1f) return null
        return q
    }

    /**
     * Hujjat chegarasini taxminiy topadi: fondan yorqinroq katta soha, burchaklari
     * (x+y) va (x−y) ekstremumlari bo'yicha. Topilmasa — butun rasm.
     */
    fun detect(src: Bitmap): FloatArray {
        val small = shrink(src, 240)
        val w = small.width
        val h = small.height
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== src) small.recycle()
        val lum = IntArray(px.size) { val c = px[it]; ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000 }
        val hist = IntArray(256).also { hh -> lum.forEach { hh[it]++ } }
        val th = ImageProcessing.otsu(hist)
        // eng katta yaxlit yorug' soha — varaq (alohida yorug' dog'lar burchaklarni siljitmaydi)
        val seen = BooleanArray(lum.size)
        val stack = IntArray(lum.size)
        var best = 0
        var c = IntArray(8)
        for (s0 in lum.indices) {
            if (seen[s0] || lum[s0] <= th) continue
            var top = 0; var n = 0
            stack[top++] = s0; seen[s0] = true
            // [tl, tr, br, bl] burchaklarning indekslari
            var tl = s0; var tr = s0; var br = s0; var bl = s0
            while (top > 0) {
                val i = stack[--top]; n++
                val x = i % w; val y = i / w
                if (x + y < tl % w + tl / w) tl = i
                if (x + y > br % w + br / w) br = i
                if (x - y > tr % w - tr / w) tr = i
                if (x - y < bl % w - bl / w) bl = i
                if (x > 0 && !seen[i - 1] && lum[i - 1] > th) { seen[i - 1] = true; stack[top++] = i - 1 }
                if (x < w - 1 && !seen[i + 1] && lum[i + 1] > th) { seen[i + 1] = true; stack[top++] = i + 1 }
                if (y > 0 && !seen[i - w] && lum[i - w] > th) { seen[i - w] = true; stack[top++] = i - w }
                if (y < h - 1 && !seen[i + w] && lum[i + w] > th) { seen[i + w] = true; stack[top++] = i + w }
            }
            if (n > best) { best = n; c = intArrayOf(tl % w, tl / w, tr % w, tr / w, br % w, br / w, bl % w, bl / w) }
        }
        val all = lum.count { it > th }
        if (best < w * h * 0.15 || all > w * h * 0.97) return floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
        val fw = (w - 1).toFloat(); val fh = (h - 1).toFloat()
        return FloatArray(8) { c[it] / if (it % 2 == 0) fw else fh }
    }
}
