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
    class Mark(val text: String, val size: Float, val opacity: Float, val angle: Float, val tiled: Boolean, val rgb: Int,
        /** Berilsa — matn o'rniga rasm (logo). [width] — sahifa eniga nisbatan. */
        val image: android.graphics.Bitmap? = null, val width: Float = .5f,
        /** 0 — hamma sahifa, 1 — faqat birinchi, 2 — birinchidan tashqari. */
        val pages: Int = 0)

    private fun skip(m: Mark, i: Int) = m.pages == 1 && i > 0 || m.pages == 2 && i == 0

    /** Belgi markazlari: bitta yoki shaxmat tartibida takrorlangan. */
    private inline fun spots(w: Float, h: Float, tiled: Boolean, sx: Float, sy: Float, at: (Float, Float) -> Unit) {
        if (!tiled) { at(w / 2, h / 2); return }
        var row = 0
        var y = sy / 2
        while (y < h + sy / 2) {
            var x = if (row % 2 == 0) sx / 2 else 0f
            while (x < w + sx / 2) { at(x, y); x += sx }
            y += sy; row++
        }
    }

    private fun imageSize(m: Mark, w: Float): Pair<Float, Float> {
        val b = m.image!!
        val iw = w * m.width * if (m.tiled) .45f else 1f
        return iw to iw * b.height / b.width
    }

    /** Ekrandagi ko'rinish: PDF'ga yoziladigan bilan bir xil hisob; [w], [h] — sahifa o'lchami (pt), [k] — piksel/pt. */
    fun preview(c: android.graphics.Canvas, w: Float, h: Float, k: Float, tf: android.graphics.Typeface, m: Mark) {
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
        c.save(); c.scale(k, k); c.clipRect(0f, 0f, w, h)
        if (m.image != null) {
            val (iw, ih) = imageSize(m, w)
            p.alpha = (m.opacity * 255).toInt()
            spots(w, h, m.tiled, iw * 1.6f, max(ih * 1.8f, 60f)) { x, y ->
                c.save(); c.translate(x, h - y); c.rotate(-m.angle); c.drawBitmap(m.image, null, android.graphics.RectF(-iw / 2, -ih / 2, iw / 2, ih / 2), p); c.restore()
            }
        } else if (m.text.isNotBlank()) {
            p.typeface = tf; p.textSize = 100f
            val unit = p.measureText(m.text) / 100f
            val fs = if (m.tiled) m.size else min(m.size, room(w, h, m.angle) / unit)
            p.textSize = fs; p.color = m.rgb or (0xFF shl 24); p.alpha = (m.opacity * 255).toInt()
            val tw = unit * fs
            spots(w, h, m.tiled, max(tw * 1.25f, 90f), max(fs * 4.5f, 70f)) { x, y ->
                c.save(); c.translate(x, h - y); c.rotate(-m.angle); c.drawText(m.text, -tw / 2, fs * .35f, p); c.restore()
            }
        }
        c.restore()
    }

    /** Yakka belgi sahifadan chiqib ketmasligi uchun eng katta uzunlik. */
    private fun room(w: Float, h: Float, angle: Float): Float {
        val r = Math.toRadians(angle.toDouble())
        return min(w / max(.01, abs(cos(r))), h / max(.01, abs(sin(r)))).toFloat() * .92f
    }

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
        val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = m.opacity }
        val rad = Math.toRadians(m.angle.toDouble())
        val c = cos(rad).toFloat(); val s = sin(rad).toFloat()
        if (m.image != null) {
            val img = com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(doc, m.image)
            doc.eachPage { cs, w, h, i ->
                if (skip(m, i)) return@eachPage
                val (iw, ih) = imageSize(m, w)
                cs.setGraphicsStateParameters(gs)
                spots(w, h, m.tiled, iw * 1.6f, max(ih * 1.8f, 60f)) { x, y ->
                    cs.saveGraphicsState()
                    cs.transform(Matrix(c, s, -s, c, x, y))
                    cs.drawImage(img, -iw / 2, -ih / 2, iw, ih)
                    cs.restoreGraphicsState()
                }
            }
            return
        }
        val t = safe(font, m.text)
        val unit = font.getStringWidth(t) / 1000f
        doc.eachPage { cs, w, h, i ->
            if (skip(m, i)) return@eachPage
            val fs = if (m.tiled) m.size else min(m.size, room(w, h, m.angle) / unit)
            val tw = unit * fs
            cs.setGraphicsStateParameters(gs)
            cs.setNonStrokingColor((m.rgb shr 16 and 255) / 255f, (m.rgb shr 8 and 255) / 255f, (m.rgb and 255) / 255f)
            spots(w, h, m.tiled, max(tw * 1.25f, 90f), max(fs * 4.5f, 70f)) { cx, cy ->
                cs.beginText()
                cs.setFont(font, fs)
                val dx = -tw / 2; val dy = -fs * .35f
                cs.setTextMatrix(Matrix(c, s, -s, c, cx + dx * c - dy * s, cy + dx * s + dy * c))
                cs.showText(t)
                cs.endText()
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
