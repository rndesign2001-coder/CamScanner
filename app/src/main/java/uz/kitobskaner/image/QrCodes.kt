package uz.kitobskaner.image

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** QR/shtrix-kod o'qish va QR yasash (ZXing core, Apache 2.0). */
object QrCodes {
    private fun decode(src: LuminanceSource, hard: Boolean): String? {
        val hints = if (hard) mapOf(DecodeHintType.TRY_HARDER to true) else emptyMap()
        for (s in listOf(src, src.invert())) try {
            return MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(s)), hints).text
        } catch (_: com.google.zxing.ReaderException) {
        }
        return null
    }

    fun read(b: Bitmap): String? {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return decode(RGBLuminanceSource(b.width, b.height, px), true)
    }

    /** Kamera kadri (YUV, yorqinlik tekisligi); chiziqli kodlar uchun 90° burilgani ham sinab ko'riladi. */
    fun read(img: ImageProxy): String? {
        val pl = img.planes[0]
        val w = img.width; val h = img.height; val rs = pl.rowStride
        val buf = pl.buffer
        val y = ByteArray(w * h)
        for (r in 0 until h) { buf.position(r * rs); buf.get(y, r * w, w) }
        decode(PlanarYUVLuminanceSource(y, w, h, 0, 0, w, h, false), false)?.let { return it }
        val t = ByteArray(w * h)
        for (r in 0 until h) for (c in 0 until w) t[c * h + (h - 1 - r)] = y[r * w + c]
        return decode(PlanarYUVLuminanceSource(t, h, w, 0, 0, h, w, false), false)
    }

    fun make(text: String, size: Int): Bitmap? = try {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 2, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
        val px = IntArray(m.width * m.height) { if (m.get(it % m.width, it / m.width)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.ARGB_8888)
    } catch (_: Exception) {
        null
    }
}
