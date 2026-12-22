package uz.kitobskaner.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** PDF'ga suv belgisi (watermark) va sahifa raqamlarini qo'shish. Koordinatalar ko'rinayotgan (burilgan) sahifaga nisbatan. */
object PdfStamp {
    class Mark(val text: String, val size: Float, val opacity: Float, val angle: Float, val tiled: Boolean, val rgb: Int)

    /** [pos]: "bc" (past o'rta), "br", "bl", "tc", "tr", "tl". [style]: "1", "1/n", "-1-". [skipFirst] — muqovada yozilmaydi. */
    class Numbers(val style: String, val pos: String, val size: Float, val start: Int, val skipFirst: Boolean)

    fun label(n: Numbers, no: Int, total: Int) = when (n.style) { "1/n" -> "$no / $total"; "-1-" -> "– $no –"; else -> "$no" }

    private fun safe(font: PDFont, t: String): String {
        val sb = StringBuilder()
        for (c in t) try { font.encode(c.toString()); sb.append(c) } catch (_: Exception) { sb.append(if (c == '‘' || c == 'ʻ' || c == 'ʼ') "'" else "?") }
        return sb.toString()
    }

    private fun PDDocument.eachPage(draw: (PDPageContentStream, Float, Float, Int) -> Unit) {
        for (i in 0 until numberOfPages) {
            val page = getPage(i)
            val b = page.cropBox
            val rot = ((page.rotation % 360) + 360) % 360
            PDPageContentStream(this, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.saveGraphicsState()
                val w = b.width; val h = b.height; val x = b.lowerLeftX; val y = b.lowerLeftY
                cs.transform(when (rot) {
                    90 -> Matrix(0f, 1f, -1f, 0f, x + w, y)
                    180 -> Matrix(-1f, 0f, 0f, -1f, x + w, y + h)
                    270 -> Matrix(0f, -1f, 1f, 0f, x, y + h)
                    else -> Matrix(1f, 0f, 0f, 1f, x, y)
                })
                if (rot % 180 == 0) draw(cs, w, h, i) else draw(cs, h, w, i)
                cs.restoreGraphicsState()
            }
        }
    }

    fun watermark(doc: PDDocument, font: PDFont, m: Mark) {
        val t = safe(font, m.text)
        val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = m.opacity }
        val rad = Math.toRadians(m.angle.toDouble())
        val unit = font.getStringWidth(t) / 1000f
        doc.eachPage { cs, w, h, _ ->
            // yakka belgi sahifadan chiqib ketmasin
            val room = min(w / max(.01, abs(cos(rad))), h / max(.01, abs(sin(rad)))).toFloat() * .92f
            val fs = if (m.tiled) m.size else min(m.size, room / unit)
            val tw = unit * fs
            cs.setGraphicsStateParameters(gs)
            cs.setNonStrokingColor((m.rgb shr 16 and 255) / 255f, (m.rgb shr 8 and 255) / 255f, (m.rgb and 255) / 255f)
            fun at(cx: Float, cy: Float) {
                cs.beginText()
                cs.setFont(font, fs)
                val dx = -tw / 2; val dy = -fs * .35f
                val c = cos(rad).toFloat(); val s = sin(rad).toFloat()
                cs.setTextMatrix(Matrix(c, s, -s, c, cx + dx * c - dy * s, cy + dx * s + dy * c))
                cs.showText(t)
                cs.endText()
            }
            if (!m.tiled) at(w / 2, h / 2) else {
                val sx = max(tw * 1.25f, 90f); val sy = max(fs * 4.5f, 70f)
                var row = 0
                var y = sy / 2
                while (y < h + sy / 2) {
                    var x = if (row % 2 == 0) sx / 2 else 0f
                    while (x < w + sx / 2) { at(x, y); x += sx }
                    y += sy; row++
                }
            }
        }
    }

    fun numbers(doc: PDDocument, font: PDFont, n: Numbers) {
        val skip = if (n.skipFirst) 1 else 0
        val total = n.start + doc.numberOfPages - skip - 1
        doc.eachPage { cs, w, h, i ->
            if (i < skip) return@eachPage
            val t = safe(font, label(n, n.start + i - skip, total))
            val tw = font.getStringWidth(t) / 1000f * n.size
            val m = 28f
            cs.beginText()
            cs.setFont(font, n.size)
            cs.setNonStrokingColor(.2f, .2f, .22f)
            cs.newLineAtOffset(when (n.pos[1]) { 'l' -> m; 'r' -> w - m - tw; else -> (w - tw) / 2 }, if (n.pos[0] == 'b') m - n.size * .3f else h - m - n.size * .4f)
            cs.showText(t)
            cs.endText()
        }
    }
}
