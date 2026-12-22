package uz.kitobskaner.pdf

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.StringWriter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * PDF tuzilmasini tiklash: harflar joylashuvidan satr, xatboshi, sarlavha, ustun, jadval va rasmlar aniqlanadi.
 * Natija — bloklar HTML'i: telefon ekraniga moslashgan ("mobil") o'qish va PDF → Word uchun.
 */
object PdfReflow {
    class Mark(val title: String, val level: Int, val page: Int)
    class Result(val body: String, val chars: Int, val outline: List<Mark>, val pages: Int)

    private class Ch(val t: String, val x: Float, val y: Float, val w: Float, val fs: Float, val b: Boolean, val i: Boolean)
    private class Seg(val chars: List<Ch>) {
        val x0 = chars.first().x
        val x1 = chars.maxOf { it.x + it.w }
        val len get() = chars.sumOf { it.t.length }
    }
    private class Line(val y: Float, val fs: Float, val segs: List<Seg>) {
        val x0 = segs.first().x0
        val x1 = segs.last().x1
        val text: String by lazy { segs.joinToString(" ") { plain(it.chars) } }
        val bold = segs.all { s -> s.chars.all { it.b || it.t.isBlank() } }
    }
    private class Pic(val x: Float, val y: Float, val w: Float, val h: Float, val src: String)
    private class PageData(val w: Float, val h: Float, val lines: List<Line>, val pics: List<Pic>)

    private class Grab(val image: (PDImageXObject) -> String?) : PDFTextStripper() {
        val chars = ArrayList<Ch>()
        val pics = ArrayList<Triple<PDImageXObject, FloatArray, Unit>>()
        private val fonts = HashMap<String, Pair<Boolean, Boolean>>()

        override fun processTextPosition(p: TextPosition) {
            val u = p.unicode ?: return
            if (u.isEmpty() || u[0].code < 32 || u[0] == '\uFFFD') return
            val name = p.font?.name ?: ""
            val (b, i) = fonts.getOrPut(name) {
                val n = name.lowercase()
                val d = try { p.font?.fontDescriptor } catch (_: Exception) { null }
                (n.contains("bold") || n.contains("black") || n.contains("heavy") || n.contains("semibd") || (d?.isForceBold == true)) to
                    (n.contains("italic") || n.contains("oblique") || (d?.isItalic == true))
            }
            val fs = p.fontSizeInPt.let { if (it > 0.5f) it else p.heightDir * 1.4f }.coerceIn(1f, 200f)
            chars += Ch(u, p.xDirAdj, p.yDirAdj, p.widthDirAdj, fs, b, i)
        }

        override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
            if (operator.name == "Do" && operands.isNotEmpty()) {
                val x = try { (operands[0] as? COSName)?.let { resources.getXObject(it) } } catch (_: Exception) { null }
                if (x is PDImageXObject) {
                    val m = graphicsState.currentTransformationMatrix
                    pics += Triple(x, floatArrayOf(m.translateX, m.translateY, m.scalingFactorX, m.scalingFactorY), Unit)
                    return
                }
            }
            super.processOperator(operator, operands)
        }
    }

    /** [image] — rasmni HTML src qiymatiga aylantiradi (null — tashlab ketiladi). [stop] — bekor qilish. */
    fun extract(doc: PDDocument, maxPages: Int = 600, onProgress: (Float) -> Unit = {}, stop: () -> Boolean = { false }, image: (PDImageXObject) -> String?): Result {
        val n = min(doc.numberOfPages, maxPages)
        val pages = ArrayList<PageData>()
        val cache = HashMap<Any, String?>()
        for (k in 0 until n) {
            if (stop()) break
            pages += try { page(doc, k, cache, image) } catch (_: Exception) { PageData(595f, 842f, emptyList(), emptyList()) }
            onProgress((k + 1f) / n)
        }
        dropRunning(pages)?.let { r -> for (i in pages.indices) pages[i] = PageData(pages[i].w, pages[i].h, pages[i].lines.filterNot { it in r }, pages[i].pics) }
        // asosiy matn o'lchami — eng ko'p harfli o'lcham
        val sizes = HashMap<Int, Int>()
        for (p in pages) for (l in p.lines) sizes.merge((l.fs * 2).roundToInt(), l.text.length, Int::plus)
        val body = (sizes.maxByOrNull { it.value }?.key ?: 22) / 2f
        val sb = StringBuilder()
        val marks = ArrayList<Mark>()
        var chars = 0
        pages.forEachIndexed { i, p ->
            sb.append("<div data-pn=\"${i + 1}\" class=\"pn\">${i + 1}</div>")
            chars += p.lines.sumOf { it.text.length }
            blocks(p, body, i + 1, sb, marks)
        }
        return Result(sb.toString(), chars, outline(doc).ifEmpty { marks }, n)
    }

    /** PDF ichidagi tayyor mundarija (bookmarks). */
    private fun outline(doc: PDDocument): List<Mark> {
        val out = ArrayList<Mark>()
        val index = HashMap<Any, Int>()
        try {
            val root = doc.documentCatalog.documentOutline ?: return out
            doc.pages.forEachIndexed { i, p -> index[p.cosObject] = i + 1 }
            fun walk(node: PDOutlineNode, lvl: Int) {
                for (it in node.children()) {
                    if (out.size > 2000) return
                    val pg = try { it.findDestinationPage(doc)?.let { p -> index[p.cosObject] } } catch (_: Exception) { null }
                    val t = it.title?.trim() ?: ""
                    if (t.isNotEmpty() && pg != null) out += Mark(t, lvl, pg)
                    if (lvl < 5) walk(it, lvl + 1)
                }
            }
            walk(root, 1)
        } catch (_: Exception) {
        }
        return out
    }

    private fun page(doc: PDDocument, k: Int, cache: HashMap<Any, String?>, image: (PDImageXObject) -> String?): PageData {
        val g = Grab(image)
        g.startPage = k + 1; g.endPage = k + 1
        g.writeText(doc, StringWriter())
        val pg = doc.getPage(k)
        val rot = pg.rotation % 180 != 0
        val box = pg.cropBox
        val w = if (rot) box.height else box.width
        val h = if (rot) box.width else box.height
        val lines = lines(g.chars)
        val pics = ArrayList<Pic>()
        if (!rot) for ((x, m, _) in g.pics) {
            val iw = abs(m[2]); val ih = abs(m[3])
            if (iw < 14 || ih < 14 || x.isStencil) continue
            // skan + matn qatlami: butun sahifalik fon rasmi matn bor bo'lsa kerak emas
            if (iw * ih > w * h * 0.8f && lines.sumOf { it.text.length } > 40) continue
            val src = cache.getOrPut(x.cosObject) { try { image(x) } catch (_: Throwable) { null } } ?: continue
            pics += Pic(m[0] - box.lowerLeftX, h - (m[1] - box.lowerLeftY) - ih, iw, ih, src)
        }
        return PageData(w, h, lines, pics)
    }

    private fun lines(src: List<Ch>): List<Line> {
        val out = ArrayList<Line>()
        val sorted = src.sortedBy { it.y }
        var i = 0
        while (i < sorted.size) {
            val y = sorted[i].y
            val row = ArrayList<Ch>()
            var j = i
            var ry = y
            while (j < sorted.size && sorted[j].y - ry <= max(1.5f, 0.33f * min(sorted[j].fs, 40f))) { row += sorted[j]; if (sorted[j].fs >= (row.maxOf { it.fs }) * .9f) ry = sorted[j].y; j++ }
            i = j
            row.sortBy { it.x }
            // soxta qalin (ikki marta bosilgan) harflar
            val c = ArrayList<Ch>(row.size)
            for (ch in row) { val p = c.lastOrNull(); if (p != null && p.t == ch.t && ch.x - p.x < max(.4f, ch.w * .3f) && !ch.t.isBlank()) continue; c += ch }
            val fs = c.filter { !it.t.isBlank() }.groupingBy { (it.fs * 2).roundToInt() }.eachCount().maxByOrNull { it.value }?.key?.div(2f) ?: continue
            val segs = ArrayList<Seg>()
            var cur = ArrayList<Ch>()
            for (ch in c) {
                if (ch.t.isBlank()) { if (cur.isNotEmpty()) cur += ch; continue }
                val last = cur.lastOrNull { !it.t.isBlank() }
                if (last != null && ch.x - (last.x + last.w) > max(fs * 1.7f, 11f)) { trim(cur)?.let { segs += Seg(it) }; cur = ArrayList() }
                cur += ch
            }
            trim(cur)?.let { segs += Seg(it) }
            if (segs.isNotEmpty()) out += Line(ry, fs, segs)
        }
        return out
    }

    private fun trim(c: MutableList<Ch>): List<Ch>? { while (c.isNotEmpty() && c.last().t.isBlank()) c.removeAt(c.size - 1); return c.takeIf { it.isNotEmpty() } }

    private fun needSpace(a: Ch, b: Ch) = !a.t.last().isWhitespace() && !b.t.first().isWhitespace() && b.x - (a.x + a.w) > max(a.fs, b.fs) * .17f

    private fun plain(c: List<Ch>): String {
        val sb = StringBuilder()
        c.forEachIndexed { i, ch -> if (i > 0 && needSpace(c[i - 1], ch)) sb.append(' '); sb.append(ch.t) }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    /** Har sahifada takrorlanuvchi kolontitul va sahifa raqamlari. */
    private fun dropRunning(pages: List<PageData>): Set<Line>? {
        if (pages.size < 3) return null
        val seen = HashMap<String, ArrayList<Line>>()
        for (p in pages) {
            val edge = p.lines.filter { it.y < p.h * .09f || it.y > p.h * .92f }
            for (l in edge) seen.getOrPut((if (l.y < p.h / 2) "t" else "b") + l.text.replace(Regex("\\d+"), "#").lowercase()) { ArrayList() } += l
        }
        return seen.values.filter { it.size >= max(3, (pages.size * .4f).roundToInt()) }.flatten().toSet().takeIf { it.isNotEmpty() }
    }

    /** Ikki ustunli sahifada ustunlar orasidagi bo'shliq (x) yoki null. */
    private fun gutter(p: PageData): Float? {
        val ls = p.lines
        if (ls.size < 14) return null
        var best: Float? = null
        var bestScore = 0
        var x = p.w * .35f
        while (x <= p.w * .65f) {
            var both = 0; var cross = 0; var long = 0
            for (l in ls) {
                if (l.segs.any { it.x0 < x - 3 && it.x1 > x + 3 }) { cross++; continue }
                val a = l.segs.any { it.x1 <= x + 3 }; val b = l.segs.any { it.x0 >= x - 3 }
                if (a && b) { both++; if (l.segs.size == 2 && l.segs.all { it.len > 18 }) long++ }
            }
            val score = both - cross * 2
            if (both >= 8 && long >= both * .6f && score > bestScore) { bestScore = score; best = x }
            x += 4f
        }
        return best
    }

    private fun blocks(p: PageData, body: Float, no: Int, sb: StringBuilder, marks: MutableList<Mark>) {
        val g = gutter(p)
        val pics = p.pics.sortedBy { it.y }.toMutableList()
        fun flushPics(y: Float) { while (pics.isNotEmpty() && pics[0].y + pics[0].h * .5f < y) { val q = pics.removeAt(0); sb.append("<p style=\"text-align:center\"><img src=\"${q.src}\" style=\"width:${q.w.roundToInt()}pt;max-width:100%;height:auto\"></p>") } }
        if (g == null) flow(p.lines, p, body, no, sb, marks, ::flushPics)
        else {
            val left = ArrayList<Line>(); val right = ArrayList<Line>()
            fun flush() { flow(left, p, body, no, sb, marks) {}; flow(right, p, body, no, sb, marks) {}; left.clear(); right.clear() }
            for (l in p.lines) {
                if (l.segs.any { it.x0 < g - 3 && it.x1 > g + 3 }) { flush(); flushPics(l.y); flow(listOf(l), p, body, no, sb, marks) {}; continue }
                l.segs.filter { it.x1 <= g + 3 }.takeIf { it.isNotEmpty() }?.let { left += Line(l.y, l.fs, it) }
                l.segs.filter { it.x0 >= g - 3 }.takeIf { it.isNotEmpty() }?.let { right += Line(l.y, l.fs, it) }
            }
            flush()
        }
        flushPics(Float.MAX_VALUE)
    }

    private val bullet = Regex("^([•▪●○■◦–—\\-*➢✓]|\\(?\\d{1,3}[.)]|\\d{1,3}(\\.\\d{1,3}){1,4}\\.?|[a-zа-я][.)])\\s.*", RegexOption.IGNORE_CASE)

    private fun flow(ls: List<Line>, p: PageData, body: Float, no: Int, sb: StringBuilder, marks: MutableList<Mark>, before: (Float) -> Unit) {
        if (ls.isEmpty()) return
        val x0 = ls.minOf { it.x0 }; val x1 = ls.maxOf { it.x1 }
        val width = max(1f, x1 - x0)
        val gaps = ls.zipWithNext { a, b -> (b.y - a.y) / max(a.fs, b.fs) }.filter { it in .8f..2.2f }.sorted()
        val pitch = if (gaps.isEmpty()) 1.25f else gaps[gaps.size / 3]
        var i = 0
        while (i < ls.size) {
            before(ls[i].y - ls[i].fs)
            // jadval: ketma-ket kamida 2 satr, har birida kamida 2 bo'lak
            var j = i
            while (j < ls.size && (ls[j].segs.size >= 2 || (j > i && j + 1 < ls.size && ls[j + 1].segs.size >= 2 && ls[j].y - ls[j - 1].y < ls[j].fs * 2.4f)) && (j == i || ls[j].y - ls[j - 1].y < ls[j].fs * 4.5f)) j++
            if (j - i >= 2 && table(ls.subList(i, j), sb)) { i = j; continue }
            val first = ls[i]
            val para = arrayListOf(first)
            var k = i + 1
            while (k < ls.size) {
                val a = ls[k - 1]; val b = ls[k]
                if (b.segs.size >= 2 && k + 1 < ls.size && ls[k + 1].segs.size >= 2) break
                if (abs(a.fs - b.fs) > max(a.fs, b.fs) * .12f || a.bold != b.bold && a.text.length < 60) break
                if ((b.y - a.y) / max(a.fs, b.fs) > pitch * 1.35f) break
                if (a.x1 < x0 + width * .84f && !(centered(a, x0, x1) && centered(b, x0, x1) && a.fs > body * 1.1f)) break
                if (b.x0 - a.x0 > b.fs * .9f && k - i >= 1 && !(k == i + 1 && bullet.matches(first.text)) && !centered(a, x0, x1)) break
                if (bullet.matches(b.text) && (bullet.matches(first.text) || a.text.last() in ".;:")) break
                para += b; k++
            }
            i = k
            val txt = para.joinToString(" ") { it.text }
            if (txt.isBlank()) continue
            val lvl = when {
                txt.length > 160 || !txt.any { it.isLetter() } -> 0
                first.fs >= body * 1.55f -> 1
                first.fs >= body * 1.18f -> 2
                para.all { it.bold } && para.size <= 3 && txt.length < 120 && txt.last() !in ".,;" && txt.length > 2 -> 3
                else -> 0
            }
            val cen = !bullet.matches(first.text) && para.all { centered(it, x0, x1) } && first.x0 - x0 > width * .06f
            val right = !cen && para.size <= 2 && first.x0 - x0 > width * .5f && x1 - first.x1 < width * .05f
            val tag = if (lvl > 0) "h$lvl" else "p"
            val css = StringBuilder()
            if (cen) css.append("text-align:center;") else if (right) css.append("text-align:right;") else if (para.size > 2) css.append("text-align:justify;")
            if (!cen && !right && lvl == 0 && para.size > 1 && first.x0 - para[1].x0 in first.fs * .8f..60f) css.append("text-indent:20pt;")
            if (lvl == 0 && abs(first.fs - body) > .9f) css.append("font-size:${((first.fs * 11 / body) * 2).roundToInt() / 2f}pt;")
            if (lvl > 0) marks += Mark(txt.take(140), lvl, no)
            sb.append("<$tag${if (css.isEmpty()) "" else " style=\"$css\""}>").append(runs(para, lvl > 0)).append("</$tag>")
        }
    }

    private fun centered(l: Line, x0: Float, x1: Float) = l.x0 - x0 > 12 && abs((l.x0 - x0) - (x1 - l.x1)) < max(10f, (x1 - x0) * .04f)

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Satrlarni bitta matnga ulaydi: qalin/kursiv saqlanadi, satr oxiridagi bo'g'in ko'chirish olib tashlanadi. */
    private fun runs(ls: List<Line>, heading: Boolean): String {
        val sb = StringBuilder()
        var b = false; var i = false
        fun set(nb: Boolean, ni: Boolean) {
            if (nb == b && ni == i) return
            if (i) sb.append("</i>"); if (b) sb.append("</b>")
            b = nb; i = ni
            if (b) sb.append("<b>"); if (i) sb.append("<i>")
        }
        ls.forEachIndexed { li, l ->
            val chars = l.segs.flatMap { it.chars }
            chars.forEachIndexed { ci, ch ->
                if (ci > 0 && needSpace(chars[ci - 1], ch)) sb.append(' ')
                if (!ch.t.isBlank()) set(ch.b && !heading, ch.i)
                sb.append(if (ch.t.isBlank()) " " else esc(ch.t))
            }
            val next = ls.getOrNull(li + 1)?.segs?.first()?.chars?.first()?.t?.first()
            if (next != null) {
                if (sb.length > 1 && (sb.last() == '-' || sb.last() == '\u00AD') && sb[sb.length - 2].isLetter() && next.isLowerCase()) sb.setLength(sb.length - 1) else sb.append(' ')
            }
        }
        set(false, false)
        return sb.toString().replace(Regex(" ?[.…]{6,} ?"), " … ").replace(Regex(" {2,}"), " ").trim()
    }

    private fun table(ls: List<Line>, sb: StringBuilder): Boolean {
        val multi = ls.filter { it.segs.size >= 2 }
        if (multi.size < 2) return false
        // ustunlar: x oraliqlari kesishadigan bo'laklar birlashtiriladi (faqat ko'p bo'lakli satrlar bo'yicha)
        val cols = ArrayList<FloatArray>()
        for (s in multi.flatMap { it.segs }.sortedBy { it.x0 }) {
            val c = cols.lastOrNull()
            if (c != null && s.x0 < c[1] - 1f) c[1] = max(c[1], s.x1) else cols += floatArrayOf(s.x0, s.x1)
        }
        if (cols.size < 2 || cols.size > 24) return false
        if (multi.count { it.segs.size >= 2 && it.segs.size * 2 >= cols.size } < multi.size * .5f) return false
        val html = StringBuilder("<table class=\"t\">")
        var rows = ArrayList<Array<ArrayList<Ch>>>()
        var lastY = 0f
        for (l in ls) {
            val cont = rows.isNotEmpty() && l.segs.size < cols.size && l.segs.none { it.x0 < cols[0][1] } && l.y - lastY < l.fs * 1.5f
            if (!cont) rows.add(Array(cols.size) { ArrayList() })
            for (s in l.segs) {
                val c = cols.indices.minByOrNull { val o = min(cols[it][1], s.x1) - max(cols[it][0], s.x0); -o } ?: 0
                val cell = rows.last()[c]
                if (cell.isNotEmpty()) cell += Ch(" ", 0f, 0f, 0f, l.fs, false, false)
                cell += s.chars
            }
            lastY = l.y
        }
        for (r in rows) {
            html.append("<tr>")
            for (c in r) html.append("<td>").append(if (c.isEmpty()) "" else { val t = esc(plain(c)); if (c.all { it.b || it.t.isBlank() }) "<b>$t</b>" else t }).append("</td>")
            html.append("</tr>")
        }
        sb.append(html).append("</table>")
        return true
    }
}
