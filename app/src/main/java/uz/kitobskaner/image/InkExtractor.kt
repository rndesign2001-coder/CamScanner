package uz.kitobskaner.image

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class InkColor { ORIGINAL, BLUE, BLACK, RED, PURPLE }

/**
 * Rasmdan imzo yoki muhrni ajratib oladi: qog'oz foni shaffof bo'ladi, faqat siyoh qoladi.
 *
 * Har bir piksel qog'oz yorqinligiga (mahalliy fon) nisbatan qanchalik to'qligi va rangliligi
 * bo'yicha baholanadi. Muhrlar (ko'k/binafsha/qizil) uchun rang to'yinganligi ham hisobga olinadi,
 * shuning uchun ustiga tushgan qora matn kamroq qo'shiladi.
 */
object InkExtractor {

    /**
     * @param sensitivity 0..1 — yuqori qiymat xira chiziqlarni ham oladi
     * @param stampMode muhr rejimi: rangli siyohni afzal ko'radi, qora matnni susaytiradi
     * @param clean 0..1 — mayda dog' va begona belgilarni olib tashlash darajasi
     * @param recolor siyohni bir xil toza rangga bo'yash (ORIGINAL — asl rangi)
     */
    fun extract(src: Bitmap, sensitivity: Float, stampMode: Boolean, recolor: InkColor, clean: Float = 0f): Bitmap {
        val w = src.width
        val h = src.height
        val gray = ImageProcessing.toGray(src)
        val bg = ImageProcessing.background(gray)
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        val lo = 0.10f + (1f - sensitivity) * 0.22f   // shundan kam to'qlik — fon
        val hi = lo + 0.28f
        val out = IntArray(w * h)
        val target = when (recolor) {
            InkColor.BLUE -> Color.rgb(24, 52, 168)
            InkColor.BLACK -> Color.rgb(18, 18, 22)
            InkColor.RED -> Color.rgb(196, 28, 36)
            InkColor.PURPLE -> Color.rgb(92, 40, 160)
            InkColor.ORIGINAL -> 0
        }
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (i in 0 until w * h) {
            val c = px[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val l = (r * 77 + g * 150 + b * 29) shr 8
            val paper = (bg[i].toInt() and 0xFF).coerceAtLeast(1)
            val dark = (1f - l.toFloat() / paper).coerceIn(0f, 1f)
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            val sat = if (mx == 0) 0f else (mx - mn).toFloat() / mx
            var ink = if (stampMode) {
                // rangli siyoh: to'yinganlik asosiy belgi; rangsiz qora matn susaytiriladi
                (sat * 1.25f - 0.12f).coerceIn(0f, 1f) * 0.75f + dark * (if (sat > 0.18f) 0.6f else 0.15f)
            } else {
                dark + sat * 0.25f * dark
            }
            ink = ((ink - lo) / (hi - lo)).coerceIn(0f, 1f)
            if (ink <= 0.02f) { out[i] = 0; continue }
            val a = (ink * ink * (3 - 2 * ink) * 255).roundToInt()
            val color = if (recolor == InkColor.ORIGINAL) {
                // fon ta'sirini olib tashlab, rangni to'yintiramiz
                val k = 255f / paper
                val rr = (r * k).toInt().coerceIn(0, 255)
                val gg = (g * k).toInt().coerceIn(0, 255)
                val bb = (b * k).toInt().coerceIn(0, 255)
                // shaffoflik bilan qo'shilganda xira ko'rinmasligi uchun to'qlashtiramiz
                Color.rgb((rr * 0.82f).toInt(), (gg * 0.82f).toInt(), (bb * 0.82f).toInt())
            } else target
            out[i] = (a shl 24) or (color and 0x00FFFFFF)
        }
        if (clean > 0f) despeckle(out, w, h, clean)
        for (i in out.indices) if (out[i] ushr 24 > 40) {
            val x = i % w
            val y = i / w
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        val full = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        if (maxX < 0) return full
        val pad = (max(w, h) * 0.02f).toInt()
        val x0 = max(0, minX - pad)
        val y0 = max(0, minY - pad)
        val x1 = min(w, maxX + pad + 1)
        val y1 = min(h, maxY + pad + 1)
        val cropped = Bitmap.createBitmap(full, x0, y0, x1 - x0, y1 - y0)
        if (cropped !== full) full.recycle()
        return cropped
    }

    /** Eng katta chiziqqa nisbatan juda kichik alohida bo'laklar (dog', chang, harf qoldig'i) o'chiriladi. */
    private fun despeckle(px: IntArray, w: Int, h: Int, level: Float) {
        val id = IntArray(px.size)
        val stack = IntArray(px.size)
        val area = ArrayList<Int>().apply { add(0) }
        for (s in px.indices) {
            if (id[s] != 0 || px[s] ushr 24 <= 24) continue
            val n = area.size
            var top = 0; var cnt = 0
            stack[top++] = s; id[s] = n
            while (top > 0) {
                val i = stack[--top]; cnt++
                val x = i % w; val y = i / w
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val j = ny * w + nx
                    if (id[j] == 0 && px[j] ushr 24 > 24) { id[j] = n; stack[top++] = j }
                }
            }
            area += cnt
        }
        val min = 6 + (area.max() * .05f * level).toInt()
        val keep = BooleanArray(area.size) { it > 0 && area[it] >= min }
        for (i in px.indices) {
            if (px[i] ushr 24 == 0 || keep[id[i]]) continue
            // chiziq chetidagi yarim shaffof piksellar qoladi — chet tekis ko'rinadi
            val x = i % w; val y = i / w
            var near = false
            if (id[i] == 0) for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx; val ny = y + dy
                if (nx in 0 until w && ny in 0 until h && keep[id[ny * w + nx]]) near = true
            }
            if (!near) px[i] = 0
        }
    }

    /** Shaffof chetlarni kesib tashlaydi (o'chirg'ichdan keyin). Hech narsa qolmagan bo'lsa — null. */
    fun trim(b: Bitmap): Bitmap? {
        val w = b.width; val h = b.height
        val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (i in px.indices) if (px[i] ushr 24 > 24) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
        if (x1 < 0) return null
        val p = 6
        x0 = max(0, x0 - p); y0 = max(0, y0 - p); x1 = min(w - 1, x1 + p); y1 = min(h - 1, y1 + p)
        return Bitmap.createBitmap(b, x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }
}
