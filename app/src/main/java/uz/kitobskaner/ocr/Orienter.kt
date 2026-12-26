package uz.kitobskaner.ocr

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import uz.kitobskaner.image.GrayImage
import uz.kitobskaner.image.ImageProcessing
import java.io.Closeable
import kotlin.math.min

/**
 * Teskari yoki yonboshlab olingan sahifani topadi: matn eng zich joyidan kichik bo'lak olinib,
 * tik va ag'darilgan holatda o'qib ko'riladi — to'g'ri holatda ishonch ancha yuqori chiqadi.
 * Shubha bo'lsa sahifaga tegilmaydi. Thread-safe emas.
 */
class Orienter(context: Context) : Closeable {
    private val tess = TessBaseAPI()

    init {
        TessData.ensure(context)
        // yo'nalishni bilish uchun eng yengil model yetarli
        if (!tess.init(TessData.dataPath(context), "uzb_cyrl", TessBaseAPI.OEM_LSTM_ONLY)) {
            tess.recycle()
            throw IllegalStateException("Tesseract init failed")
        }
        tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
        tess.setVariable("user_defined_dpi", "200")
        tess.setVariable("tessedit_do_invert", "0")
    }

    /** @return sahifani tik qilish uchun soat mili bo'yicha burchak: 0, 90, 180 yoki 270 */
    fun needed(page: Bitmap): Int {
        val norm = ImageProcessing.normalize(ImageProcessing.toGray(page))
        val part = textBand(norm) ?: return 0
        val up = confidence(part)
        if (up >= SURE) return 0
        val down = confidence(turn(turn(part)))
        if (down >= MIN && down - up >= GAP) return 180
        if (max(up, down) >= MIN) return 0
        // matn yonboshlab yotgan bo'lishi mumkin
        val side = textBand(turn(norm)) ?: return 0
        val cw = confidence(side)
        val ccw = if (cw >= SURE) 0 else confidence(turn(turn(side)))
        val best = max(up, down)
        return when {
            cw >= MIN + 5 && cw - max(best, ccw) >= GAP -> 90
            ccw >= MIN + 5 && ccw - max(best, cw) >= GAP -> 270
            else -> 0
        }
    }

    private fun max(a: Int, b: Int) = if (a > b) a else b

    private fun confidence(g: GrayImage): Int {
        tess.setImage(g.data, g.width, g.height, 1, g.width)
        val t = tess.getUTF8Text() ?: ""
        val c = tess.meanConfidence()
        tess.clear()
        return if (t.count { it.isLetter() } < 12) 0 else c
    }

    override fun close() = tess.recycle()

    companion object {
        private const val SURE = 70
        private const val MIN = 50
        private const val GAP = 20

        /** Matni eng zich yotiq bo'lak; matn bo'lmasa null. */
        fun textBand(g: GrayImage): GrayImage? {
            val w = g.width; val h = g.height
            val bh = min(h, 200); val x0 = w / 14; val bw = min(w - 2 * x0, 900)
            val ink = IntArray(h)
            for (y in 0 until h) { var c = 0; for (x in x0 until x0 + bw) if (g[x, y] < 140) c++; ink[y] = c }
            var sum = 0L; var best = -1L; var at = 0
            val lo = (h * .07f).toInt(); val hi = h - (h * .07f).toInt()
            for (y in lo until hi) {
                // qop-qora qatorlar (chet, rasm) matn hisoblanmaydi
                sum += if (ink[y] > bw * .6f) -bw.toLong() else ink[y].toLong()
                if (y - bh >= lo) sum -= if (ink[y - bh] > bw * .6f) -bw.toLong() else ink[y - bh].toLong()
                if (y - lo >= bh - 1 && sum > best) { best = sum; at = y - bh + 1 }
            }
            if (best < bw.toLong() * bh / 50) return null
            val out = ByteArray(bw * bh)
            for (y in 0 until bh) System.arraycopy(g.data, (at + y) * w + x0, out, y * bw, bw)
            return GrayImage(bw, bh, out)
        }

        /** Soat mili bo'yicha 90°. */
        fun turn(g: GrayImage): GrayImage {
            val w = g.width; val h = g.height
            val o = ByteArray(w * h)
            for (y in 0 until h) for (x in 0 until w) o[x * h + (h - 1 - y)] = g.data[y * w + x]
            return GrayImage(h, w, o)
        }
    }
}
