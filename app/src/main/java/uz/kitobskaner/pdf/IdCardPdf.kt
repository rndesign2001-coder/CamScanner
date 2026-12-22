package uz.kitobskaner.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uz.kitobskaner.image.ImageUtils
import java.io.File

/** Guvohnoma nusxasi: ikki tomoni bitta A4 varaqda, haqiqiy o'lchamida. */
object IdCardPdf {
    /** Millimetrda: ID-1 karta va pasport ochilmasi (125 × 176, yotiq holda 176 × 125). */
    enum class Kind(val w: Float, val h: Float) { CARD(85.6f, 54f), PASSPORT(176f, 125f) }

    suspend fun write(context: Context, sides: List<Pair<Uri, Int>>, kind: Kind, gray: Boolean, out: File) = withContext(Dispatchers.IO) {
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val pw = page.mediaBox.width; val ph = page.mediaBox.height
            val mm = 72f / 25.4f
            var drawn = 0
            PDPageContentStream(doc, page).use { cs ->
                sides.take(2).forEachIndexed { i, (uri, rot) ->
                    var bmp = ImageUtils.decodeUri(context, uri, 2200) ?: return@forEachIndexed
                    if (rot % 360 != 0) bmp = ImageUtils.rotate(bmp, rot.toFloat())
                    val flat = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                    Canvas(flat).apply {
                        drawColor(Color.WHITE)
                        drawBitmap(bmp, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { if (gray) colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) })
                    }
                    bmp.recycle()
                    val k = minOf(kind.w * mm / flat.width, kind.h * mm / flat.height)
                    val w = flat.width * k; val h = flat.height * k
                    val cy = if (sides.size == 1) ph / 2 else ph * (if (i == 0) .73f else .27f)
                    cs.drawImage(JPEGFactory.createFromImage(doc, flat, .92f), (pw - w) / 2, cy - h / 2, w, h)
                    flat.recycle()
                    drawn++
                }
            }
            require(drawn == sides.size) { "image" }
            out.parentFile?.mkdirs()
            out.outputStream().buffered().use { doc.save(it) }
        }
    }
}
