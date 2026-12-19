package uz.kitobskaner.office

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

/**
 * HTML → DOCX (Word). HtmlRenderer bergan HTML (DOC, RTF, ODT, HTML, EPUB) dan tahrirlanadigan Word fayli:
 * sarlavhalar, paragraf tekislash va chekinish, qalin/kursiv/tagiga chizilgan/ustidan chizilgan matn,
 * shrift o'lchami/rangi/foni, yuqori/pastki indeks, ro'yxatlar, jadvallar (birlashtirilgan kataklar bilan),
 * qator va sahifa uzilishlari hamda rasmlar saqlanadi.
 *
 * images: "qoimg:N" manzilli rasmlar baytlari (HtmlRenderer kodlovchisi orqali yig'iladi).
 */
object HtmlDocx {

    private data class RunStyle(
        val b: Boolean = false, val i: Boolean = false, val u: Boolean = false, val s: Boolean = false,
        val vert: String? = null, val color: String? = null, val halfPt: Int = 0, val bg: String? = null, val font: String? = null,
    )

    private class Cell(val colspan: Int, val rowspan: Int, val header: Boolean, val bg: String?) { val body = StringBuilder() }
    private class Table { val rows = ArrayList<ArrayList<Cell>>() }
    private class Block(val tag: String, val align: String?, val indentTw: Int, val heading: Int, val pre: Boolean)
    private class ListCtx(val ordered: Boolean, var n: Int)
    private class Img(val bytes: ByteArray, val ext: String, val cx: Long, val cy: Long)

    private val tokRe = Regex("<!--|<!\\[CDATA\\[|<![^>]*+>|<\\?[^>]*+>|<(/?)([a-zA-Z][a-zA-Z0-9:-]*+)((?:[^>\"']++|\"[^\"]*+\"|'[^']*+')*+)>|[^<]++|<")

    /** Izohlar, CDATA va script/style bloklarini oldindan olib tashlaydi (regex chuqur rekursiyasiz). */
    private fun strip(h: String): String {
        val sb = StringBuilder(h.length)
        var i = 0
        val low = h.lowercase()
        while (i < h.length) {
            val lt = h.indexOf('<', i)
            if (lt < 0) { sb.append(h, i, h.length); break }
            sb.append(h, i, lt)
            val endMarker = when {
                h.startsWith("<!--", lt) -> "-->"
                h.startsWith("<![CDATA[", lt) -> "]]>"
                low.startsWith("<script", lt) && (lt + 7 >= h.length || !h[lt + 7].isLetterOrDigit()) -> "</script"
                low.startsWith("<style", lt) && (lt + 6 >= h.length || !h[lt + 6].isLetterOrDigit()) -> "</style"
                else -> null
            }
            if (endMarker == null) { sb.append('<'); i = lt + 1; continue }
            val e = (if (endMarker.startsWith("</")) low else h).indexOf(endMarker, lt + 4)
            if (e < 0) break
            i = if (endMarker.startsWith("</")) (h.indexOf('>', e).takeIf { it >= 0 } ?: (h.length - 1)) + 1 else e + endMarker.length
        }
        return sb.toString()
    }
    private val attrRe = Regex("([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*(?:=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+)))?")
    private val skipTags = setOf("script", "style", "head", "title", "noscript", "button", "select", "textarea", "svg", "template", "nav")
    private val blockTags = setOf("p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "blockquote", "pre", "dt", "dd", "caption",
        "address", "section", "article", "header", "footer", "aside", "figure", "figcaption", "main", "center", "dl", "form", "fieldset", "legend")
    private val voidTags = setOf("br", "img", "hr", "input", "meta", "link", "col", "area", "base", "wbr", "source", "param", "embed")

    private val named = mapOf(
        "nbsp" to "\u00a0", "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "emsp" to "\u2003", "ensp" to "\u2002",
        "thinsp" to "\u2009", "mdash" to "—", "ndash" to "–", "hellip" to "…", "laquo" to "«", "raquo" to "»", "ldquo" to "“", "rdquo" to "”",
        "lsquo" to "‘", "rsquo" to "’", "bull" to "•", "middot" to "·", "copy" to "©", "reg" to "®", "trade" to "™", "deg" to "°",
        "plusmn" to "±", "times" to "×", "divide" to "÷", "euro" to "€", "shy" to "", "zwj" to "", "zwnj" to "", "sect" to "§", "para" to "¶",
    )

    fun decodeEntities(s: String): String {
        if (s.indexOf('&') < 0) return s
        return Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);").replace(s) { m ->
            val v = m.groupValues[1]
            when {
                v.startsWith("#x") || v.startsWith("#X") -> v.substring(2).toIntOrNull(16)?.takeIf { it in 1..0x10FFFF }?.let { String(Character.toChars(it)) } ?: ""
                v.startsWith("#") -> v.substring(1).toIntOrNull()?.takeIf { it in 1..0x10FFFF }?.let { String(Character.toChars(it)) } ?: ""
                else -> named[v.lowercase()] ?: m.value
            }
        }
    }

    private fun xmlText(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (ch in s) when {
            ch == '&' -> sb.append("&amp;")
            ch == '<' -> sb.append("&lt;")
            ch == '>' -> sb.append("&gt;")
            ch == '"' -> sb.append("&quot;")
            ch < ' ' && ch != '\t' && ch != '\n' && ch != '\r' -> {}
            ch == '\uFFFE' || ch == '\uFFFF' -> {}
            else -> sb.append(ch)
        }
        return sb.toString()
    }

    private fun attrs(raw: String): Map<String, String> {
        val m = HashMap<String, String>()
        for (a in attrRe.findAll(raw)) m[a.groupValues[1].lowercase()] = decodeEntities(a.groupValues[2].ifEmpty { a.groupValues[3].ifEmpty { a.groupValues[4] } })
        return m
    }

    private fun css(style: String?): Map<String, String> {
        if (style.isNullOrBlank()) return emptyMap()
        val m = HashMap<String, String>()
        for (d in style.split(';')) {
            val k = d.substringBefore(':', "").trim().lowercase()
            val v = d.substringAfter(':', "").trim()
            if (k.isNotEmpty() && v.isNotEmpty()) m[k] = v.replace("!important", "").trim()
        }
        return m
    }

    private val namedColors = mapOf(
        "black" to "000000", "white" to "FFFFFF", "red" to "FF0000", "green" to "008000", "blue" to "0000FF", "yellow" to "FFFF00",
        "gray" to "808080", "grey" to "808080", "silver" to "C0C0C0", "maroon" to "800000", "navy" to "000080", "purple" to "800080",
        "teal" to "008080", "olive" to "808000", "orange" to "FFA500", "lime" to "00FF00", "aqua" to "00FFFF", "fuchsia" to "FF00FF",
    )

    /** CSS rang → "RRGGBB" (shaffof/aniqlanmagan bo'lsa null). */
    fun color(v: String?): String? {
        val s = v?.trim()?.lowercase() ?: return null
        if (s.isEmpty() || s == "transparent" || s == "inherit" || s == "initial" || s == "auto" || s == "none") return null
        namedColors[s]?.let { return it }
        if (s.startsWith("#")) {
            val h = s.substring(1)
            return when {
                h.length == 6 && h.all { it.isLetterOrDigit() } -> h.uppercase()
                h.length == 3 -> h.map { "$it$it" }.joinToString("").uppercase()
                h.length == 8 -> h.substring(0, 6).uppercase()
                else -> null
            }?.takeIf { it.all { c -> c in '0'..'9' || c in 'A'..'F' } }
        }
        Regex("rgba?\\(\\s*(\\d+)[ ,]+(\\d+)[ ,]+(\\d+)(?:[ ,/]+([0-9.]+))?").find(s)?.let { m ->
            val a = m.groupValues[4].toDoubleOrNull()
            if (a != null && a < 0.1) return null
            return "%02X%02X%02X".format(*(1..3).map { m.groupValues[it].toInt().coerceIn(0, 255) }.toTypedArray())
        }
        return null
    }

    /** CSS uzunlik → pt. */
    private fun pt(v: String?, basePt: Double = 11.0): Double? {
        val s = v?.trim()?.lowercase() ?: return null
        val m = Regex("^(-?[0-9]*\\.?[0-9]+)\\s*(pt|px|em|rem|%|cm|mm|in|pc)?").find(s) ?: return null
        val n = m.groupValues[1].toDoubleOrNull() ?: return null
        return when (m.groupValues[2]) {
            "pt", "" -> n
            "px" -> n * 0.75
            "em", "rem" -> n * basePt
            "%" -> n / 100 * basePt
            "cm" -> n * 28.3465
            "mm" -> n * 2.83465
            "in" -> n * 72
            "pc" -> n * 12
            else -> null
        }
    }

    private fun imageSize(b: ByteArray): Pair<Int, Int>? {
        fun be16(o: Int) = ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
        fun be32(o: Int) = (be16(o) shl 16) or be16(o + 2)
        if (b.size > 24 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()) return be32(16) to be32(20)
        if (b.size > 10 && b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte()) return ((b[6].toInt() and 0xFF) or ((b[7].toInt() and 0xFF) shl 8)) to ((b[8].toInt() and 0xFF) or ((b[9].toInt() and 0xFF) shl 8))
        if (b.size > 4 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) {
            var p = 2
            while (p + 9 < b.size) {
                if (b[p] != 0xFF.toByte()) { p++; continue }
                val mk = b[p + 1].toInt() and 0xFF
                if (mk in 0xC0..0xCF && mk != 0xC4 && mk != 0xC8 && mk != 0xCC) return be16(p + 7) to be16(p + 5)
                if (mk == 0xD8 || mk == 0x01 || mk in 0xD0..0xD7) { p += 2; continue }
                p += 2 + be16(p + 2)
            }
        }
        return null
    }

    private fun imageExt(b: ByteArray): String? = when {
        b.size > 4 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() -> "png"
        b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "jpeg"
        b.size > 3 && b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte() -> "gif"
        b.size > 2 && b[0] == 'B'.code.toByte() && b[1] == 'M'.code.toByte() -> "bmp"
        else -> null
    }

    /** HTML'dan DOCX baytlari; hujjatda hech qanday matn/jadval/rasm bo'lmasa null. */
    fun convert(html: String, images: Map<String, ByteArray> = emptyMap()): ByteArray? {
        val docStart = Regex("(?i)<div[^>]*\\bid=\"doc\"[^>]*>").find(html)
        val bodyM = html.lowercase().indexOf("<body").takeIf { it >= 0 }?.let { st -> html.indexOf('>', st).takeIf { it >= 0 } }?.let { gt ->
            object { val groupValues = listOf("", html.substring(gt + 1, html.lowercase().lastIndexOf("</body").takeIf { it > gt } ?: html.length)) }
        }
        val src = strip(when {
            docStart != null -> html.substring(docStart.range.last + 1)
            bodyM != null -> bodyM.groupValues[1]
            else -> html
        })
        val pageWidthPt = 467.0 // A4, 3 sm + 1.5 sm chekka
        val doc = StringBuilder()
        val targets = ArrayList<StringBuilder>().apply { add(doc) }
        val tables = ArrayList<Table>()
        val styles = ArrayList<Pair<String, RunStyle>>()
        val blocks = ArrayList<Block>()
        val lists = ArrayList<ListCtx>()
        val imgs = ArrayList<Img>()
        val para = StringBuilder()
        var paraOpen = false
        var paraHasContent = false
        var pendingPrefix: String? = null
        var skipDepth = 0
        var skipTag = ""
        var docPr = 0
        var content = false

        fun style() = styles.lastOrNull()?.second ?: RunStyle()
        fun out() = targets.last()

        fun pPr(): String {
            val blk = blocks.lastOrNull { it.tag != "div" || it.align != null || it.indentTw != 0 }
            val heading = blocks.lastOrNull { it.heading > 0 }?.heading ?: 0
            val align = blocks.lastOrNull { it.align != null }?.align
            val indent = blocks.sumOf { it.indentTw } + (if (lists.isNotEmpty() && blocks.any { it.tag == "li" }) 360 * lists.size else 0)
            val sb = StringBuilder()
            if (heading in 1..6) sb.append("<w:pStyle w:val=\"Heading${heading.coerceAtMost(3)}\"/>")
            if (blk?.tag == "blockquote" || blocks.any { it.tag == "blockquote" }) {} // chekinish orqali
            if (tables.isNotEmpty()) sb.append("<w:spacing w:before=\"0\" w:after=\"0\"/>")
            if (indent > 0) {
                val hang = if (blocks.any { it.tag == "li" }) " w:hanging=\"360\"" else ""
                sb.append("<w:ind w:left=\"${indent.coerceAtMost(8000)}\"$hang/>")
            }
            when (align) {
                "center" -> sb.append("<w:jc w:val=\"center\"/>")
                "right", "end" -> sb.append("<w:jc w:val=\"right\"/>")
                "justify" -> sb.append("<w:jc w:val=\"both\"/>")
            }
            return if (sb.isEmpty()) "" else "<w:pPr>$sb</w:pPr>"
        }

        fun rPr(st: RunStyle): String {
            val sb = StringBuilder()
            st.font?.let { f -> val n = xmlText(f); sb.append("<w:rFonts w:ascii=\"$n\" w:hAnsi=\"$n\" w:cs=\"$n\"/>") }
            if (st.b) sb.append("<w:b/>")
            if (st.i) sb.append("<w:i/>")
            if (st.s) sb.append("<w:strike/>")
            st.color?.let { sb.append("<w:color w:val=\"$it\"/>") }
            if (st.halfPt in 2..3276) sb.append("<w:sz w:val=\"${st.halfPt}\"/><w:szCs w:val=\"${st.halfPt}\"/>")
            if (st.u) sb.append("<w:u w:val=\"single\"/>")
            st.bg?.let { sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$it\"/>") }
            st.vert?.let { sb.append("<w:vertAlign w:val=\"$it\"/>") }
            return if (sb.isEmpty()) "" else "<w:rPr>$sb</w:rPr>"
        }

        fun openPara() {
            if (paraOpen) return
            paraOpen = true
            paraHasContent = false
            para.setLength(0)
            para.append("<w:p>").append(pPr())
            pendingPrefix?.let { pf ->
                pendingPrefix = null
                para.append("<w:r>").append(rPr(style())).append("<w:t xml:space=\"preserve\">").append(xmlText(pf)).append("</w:t></w:r>")
                paraHasContent = true
            }
        }

        fun closePara(force: Boolean = false) {
            if (!paraOpen) {
                if (force) out().append("<w:p>").append(pPr()).append("</w:p>")
                return
            }
            para.append("</w:p>")
            out().append(para)
            para.setLength(0)
            paraOpen = false
        }

        fun text(raw: String) {
            val pre = blocks.any { it.pre }
            var t = decodeEntities(raw)
            if (!pre) {
                t = t.replace(Regex("[ \\t\\r\\n\\f]+"), " ")
                if (!paraOpen || !paraHasContent) t = t.trimStart()
                if (t.isEmpty()) return
            }
            openPara()
            val st = style()
            val parts = if (pre) t.split('\n') else listOf(t)
            parts.forEachIndexed { idx, part ->
                if (idx > 0) para.append("<w:r>").append(rPr(st)).append("<w:br/></w:r>")
                if (part.isEmpty()) return@forEachIndexed
                para.append("<w:r>").append(rPr(st))
                // tabulyatsiya alohida element
                part.split('\t').forEachIndexed { k, seg ->
                    if (k > 0) para.append("<w:tab/>")
                    if (seg.isNotEmpty()) para.append("<w:t xml:space=\"preserve\">").append(xmlText(seg)).append("</w:t>")
                }
                para.append("</w:r>")
            }
            paraHasContent = true
            content = true
        }

        fun image(a: Map<String, String>) {
            val src = a["src"] ?: return
            val bytes = images[src] ?: return
            val ext = imageExt(bytes) ?: return
            val c = css(a["style"])
            val nat = imageSize(bytes)
            var w = pt(c["width"]) ?: pt(a["width"]?.let { if (it.all { ch -> ch.isDigit() }) "${it}px" else it })
            var h = pt(c["height"]) ?: pt(a["height"]?.let { if (it.all { ch -> ch.isDigit() }) "${it}px" else it })
            if (c["width"]?.trim()?.endsWith("%") == true) w = pageWidthPt * (c["width"]!!.trim().removeSuffix("%").toDoubleOrNull() ?: 100.0) / 100
            if (nat != null && nat.first > 0 && nat.second > 0) {
                val ratio = nat.second.toDouble() / nat.first
                if (w == null && h == null) { w = nat.first * 0.75; h = nat.second * 0.75 }
                else if (w == null) w = h!! / ratio
                else if (h == null) h = w * ratio
            }
            if (w == null || h == null || w <= 0 || h <= 0) return
            val maxW = if (tables.isNotEmpty()) pageWidthPt / 2 else pageWidthPt
            if (w > maxW) { h = h * maxW / w; w = maxW }
            if (h > 680) { w = w * 680 / h; h = 680.0 }
            val cx = (w * 12700).toLong()
            val cy = (h * 12700).toLong()
            imgs += Img(bytes, ext, cx, cy)
            val n = imgs.size
            docPr++
            openPara()
            para.append("<w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\"><wp:extent cx=\"$cx\" cy=\"$cy\"/><wp:effectExtent l=\"0\" t=\"0\" r=\"0\" b=\"0\"/>")
                .append("<wp:docPr id=\"$docPr\" name=\"Picture $docPr\"/><wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
                .append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic><pic:nvPicPr><pic:cNvPr id=\"$docPr\" name=\"image$n.$ext\"/><pic:cNvPicPr/></pic:nvPicPr>")
                .append("<pic:blipFill><a:blip r:embed=\"rIdImg$n\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r>")
            paraHasContent = true
            content = true
        }

        fun tableXml(t: Table): String {
            // ustunlar soni (colspan/rowspan hisobga olingan holda)
            val occupied = HashMap<Int, IntArray>() // boshlang'ich ustun → [qolgan rowspan qatorlari, colspan]
            val layout = ArrayList<List<Triple<Int, Int, Cell?>>>() // har qator: (ustun, colspan, katak yoki null = vMerge davomi)
            var cols = 0
            for (row in t.rows) {
                val line = ArrayList<Triple<Int, Int, Cell?>>()
                var c = 0
                var idx = 0
                while (true) {
                    val occ = occupied[c]
                    if (occ != null && occ[0] > 0) {
                        line += Triple(c, occ[1], null)
                        occ[0]--
                        c += occ[1]
                        continue
                    }
                    if (idx >= row.size) {
                        val next = occupied.filter { it.value[0] > 0 && it.key > c }.keys.minOrNull() ?: break
                        c = next
                        continue
                    }
                    val cell = row[idx++]
                    line += Triple(c, cell.colspan, cell)
                    if (cell.rowspan > 1) occupied[c] = intArrayOf(cell.rowspan - 1, cell.colspan)
                    c += cell.colspan
                }
                cols = maxOf(cols, c)
                layout += line
                occupied.entries.removeIf { it.value[0] <= 0 }
            }
            if (cols == 0) return ""
            cols = cols.coerceAtMost(63)
            val totalTw = (pageWidthPt * 20).roundToInt()
            val colTw = totalTw / cols
            val sb = StringBuilder("<w:tbl><w:tblPr><w:tblW w:w=\"$totalTw\" w:type=\"dxa\"/><w:tblBorders>")
            for (e in listOf("top", "left", "bottom", "right", "insideH", "insideV")) sb.append("<w:$e w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"808080\"/>")
            sb.append("</w:tblBorders><w:tblLayout w:type=\"fixed\"/><w:tblCellMar><w:left w:w=\"85\" w:type=\"dxa\"/><w:right w:w=\"85\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr><w:tblGrid>")
            repeat(cols) { sb.append("<w:gridCol w:w=\"$colTw\"/>") }
            sb.append("</w:tblGrid>")
            for ((ri, line) in layout.withIndex()) {
                sb.append("<w:tr>")
                if (ri == 0 && t.rows.getOrNull(0)?.all { it.header } == true) sb.append("<w:trPr><w:tblHeader/></w:trPr>")
                var used = 0
                for ((col, colspan, cell) in line.sortedBy { it.first }) {
                    if (col >= cols || col < used) continue
                    // oraliq bo'sh ustunlar
                    while (used < col) { sb.append("<w:tc><w:tcPr><w:tcW w:w=\"$colTw\" w:type=\"dxa\"/></w:tcPr><w:p/></w:tc>"); used++ }
                    val span = colspan.coerceAtMost(cols - col)
                    used = col + span
                    sb.append("<w:tc><w:tcPr><w:tcW w:w=\"${colTw * span}\" w:type=\"dxa\"/>")
                    if (span > 1) sb.append("<w:gridSpan w:val=\"$span\"/>")
                    if (cell == null) sb.append("<w:vMerge/>") else if (cell.rowspan > 1) sb.append("<w:vMerge w:val=\"restart\"/>")
                    val bg = cell?.bg ?: if (cell?.header == true) "F2F2F2" else null
                    if (bg != null) sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$bg\"/>")
                    sb.append("</w:tcPr>")
                    val body = cell?.body?.toString() ?: ""
                    sb.append(if (body.isEmpty()) "<w:p/>" else body)
                    if (body.endsWith("</w:tbl>")) sb.append("<w:p/>")
                    sb.append("</w:tc>")
                }
                // qisqa qatorlarni bo'sh kataklar bilan to'ldirish (Word buzilgan deb hisoblamasligi uchun)
                while (used < cols) { sb.append("<w:tc><w:tcPr><w:tcW w:w=\"$colTw\" w:type=\"dxa\"/></w:tcPr><w:p/></w:tc>"); used++ }
                sb.append("</w:tr>")
            }
            sb.append("</w:tbl>")
            return sb.toString()
        }

        fun closeCell() {
            val t = tables.lastOrNull() ?: return
            if (targets.size > 1 && targets.last() !== doc && t.rows.lastOrNull()?.lastOrNull()?.body === targets.last()) {
                closePara()
                targets.removeAt(targets.size - 1)
            }
        }

        fun closeTable() {
            val t = tables.lastOrNull() ?: return
            closeCell()
            tables.removeAt(tables.size - 1)
            closePara()
            if (t.rows.isNotEmpty()) { out().append(tableXml(t)); content = true }
        }

        for (m in tokRe.findAll(src)) {
            val v = m.value
            val tag = m.groupValues[2].lowercase()
            if (tag.isEmpty()) {
                if (v.startsWith("<!") || v.startsWith("<?")) continue
                if (skipDepth == 0) text(v)
                continue
            }
            val closing = m.groupValues[1] == "/"
            if (skipDepth > 0) {
                if (tag == skipTag) skipDepth += if (closing) -1 else if (m.groupValues[3].trimEnd().endsWith("/")) 0 else 1
                continue
            }
            val a = if (closing) emptyMap() else attrs(m.groupValues[3])
            if (!closing && (tag in skipTags || a["contenteditable"] == "false" && (a["class"] ?: "").contains("no") ||
                    (a["class"] ?: "").split(' ').any { it in setOf("no", "pgno", "noprint", "qo-ui") } || a["hidden"] != null ||
                    css(a["style"])["display"]?.contains("none") == true)) {
                if (tag !in voidTags && !m.groupValues[3].trimEnd().endsWith("/")) { skipDepth = 1; skipTag = tag }
                continue
            }
            if (closing) {
                // shu tegda ochilgan satr uslublari yopiladi (blok teglar uchun ham)
                styles.indexOfLast { it.first == tag }.takeIf { it >= 0 }?.let { i -> while (styles.size > i) styles.removeAt(styles.size - 1) }
                when {
                    tag == "table" -> closeTable()
                    tag == "td" || tag == "th" -> closeCell()
                    tag == "tr" -> closeCell()
                    tag in blockTags -> {
                        closePara()
                        val i = blocks.indexOfLast { it.tag == tag }
                        if (i >= 0) while (blocks.size > i) blocks.removeAt(blocks.size - 1)
                    }
                    tag == "ul" || tag == "ol" -> { closePara(); lists.removeLastOrNull() }
                    else -> {
                        val i = styles.indexOfLast { it.first == tag }
                        if (i >= 0) while (styles.size > i) styles.removeAt(styles.size - 1)
                    }
                }
                continue
            }
            val c = css(a["style"])
            when (tag) {
                "br" -> { openPara(); para.append("<w:r><w:br/></w:r>"); paraHasContent = true }
                "img" -> image(a)
                "hr" -> { closePara(); out().append("<w:p><w:pPr><w:pBdr><w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"1\" w:color=\"A0A0A0\"/></w:pBdr></w:pPr></w:p>") }
                "table" -> { closePara(); tables += Table() }
                "tr" -> {
                    val t = tables.lastOrNull() ?: continue
                    closeCell()
                    t.rows.add(ArrayList())
                }
                "td", "th" -> {
                    val t = tables.lastOrNull() ?: continue
                    closeCell()
                    if (t.rows.isEmpty()) t.rows.add(ArrayList())
                    val cell = Cell(
                        (a["colspan"]?.toIntOrNull() ?: 1).coerceIn(1, 63), (a["rowspan"]?.toIntOrNull() ?: 1).coerceIn(1, 1000),
                        tag == "th", color(c["background-color"] ?: c["background"]?.split(' ')?.firstOrNull { color(it) != null } ?: a["bgcolor"]),
                    )
                    t.rows.last() += cell
                    targets += cell.body
                }
                "ul", "ol" -> { closePara(); lists += ListCtx(tag == "ol", (a["start"]?.toIntOrNull() ?: 1) - 1) }
                "thead", "tbody", "tfoot", "colgroup", "col" -> {}
                else -> {
                    if (tag in blockTags || (a["class"] ?: "").split(' ').contains("pb") || a["data-brk"] != null) {
                        closePara()
                        val cls = (a["class"] ?: "").split(' ')
                        if (cls.contains("pb") || a["data-brk"] != null || c["page-break-before"] == "always" || c["break-before"] == "page") {
                            out().append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                            if (tag !in blockTags) continue
                        }
                        val heading = if (tag.length == 2 && tag[0] == 'h' && tag[1].isDigit()) tag[1] - '0' else 0
                        val align = (c["text-align"] ?: a["align"])?.lowercase()?.takeIf { it in setOf("center", "right", "justify", "left", "end", "start") }?.let { if (it == "start") "left" else it }
                            ?: if (tag == "center") "center" else null
                        var ind = ((pt(c["margin-left"]) ?: 0.0) + (pt(c["padding-left"]) ?: 0.0)).takeIf { it in 1.0..400.0 }?.let { (it * 20).roundToInt() } ?: 0
                        if (tag == "blockquote") ind += 567
                        blocks += Block(tag, align, ind, heading, tag == "pre" || c["white-space"]?.startsWith("pre") == true)
                        if (tag == "li") {
                            val l = lists.lastOrNull()
                            pendingPrefix = if (l == null || !l.ordered) "•\t" else "${++l.n}.\t"
                        }
                    }
                    // satr ichidagi uslub
                    var st = style()
                    if (tag == "b" || tag == "strong" || tag == "th") st = st.copy(b = true)
                    if (tag == "i" || tag == "em" || tag == "cite" || tag == "var" || tag == "dfn") st = st.copy(i = true)
                    if (tag == "u" || tag == "ins") st = st.copy(u = true)
                    if (tag == "s" || tag == "strike" || tag == "del") st = st.copy(s = true)
                    if (tag == "sup") st = st.copy(vert = "superscript")
                    if (tag == "sub") st = st.copy(vert = "subscript")
                    if (tag == "a" && a["href"] != null) st = st.copy(u = true, color = st.color ?: "0563C1")
                    if (tag == "code" || tag == "kbd" || tag == "tt" || tag == "samp") st = st.copy(font = "Courier New")
                    if (tag == "mark") st = st.copy(bg = "FFFF00")
                    if (tag == "small") st = st.copy(halfPt = ((if (st.halfPt > 0) st.halfPt else 22) * 0.83).roundToInt())
                    if (tag == "big") st = st.copy(halfPt = ((if (st.halfPt > 0) st.halfPt else 22) * 1.2).roundToInt())
                    if (tag == "font") {
                        color(a["color"])?.let { st = st.copy(color = it) }
                        a["face"]?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let { st = st.copy(font = it) }
                        a["size"]?.toIntOrNull()?.let { s -> st = st.copy(halfPt = intArrayOf(16, 20, 24, 27, 36, 48, 72).getOrElse((s - 1).coerceIn(0, 6)) { 24 }) }
                    }
                    c["font-weight"]?.let { fw -> st = st.copy(b = fw == "bold" || fw == "bolder" || (fw.toIntOrNull() ?: 400) >= 600) }
                    c["font-style"]?.let { fs -> st = st.copy(i = fs == "italic" || fs == "oblique") }
                    (c["text-decoration"] ?: c["text-decoration-line"])?.let { td -> st = st.copy(u = td.contains("underline") || (st.u && !td.contains("none")), s = td.contains("line-through") || (st.s && !td.contains("none"))) }
                    color(c["color"])?.let { st = st.copy(color = it) }
                    (c["background-color"] ?: c["background"])?.let { bg -> if (tag !in blockTags) color(bg.split(' ').firstOrNull { color(it) != null })?.let { st = st.copy(bg = it) } }
                    c["font-size"]?.let { fsz -> pt(fsz, if (st.halfPt > 0) st.halfPt / 2.0 else 11.0)?.takeIf { it in 1.0..1600.0 }?.let { st = st.copy(halfPt = (it * 2).roundToInt()) } }
                    c["font-family"]?.split(',')?.firstOrNull()?.trim()?.trim('\'', '"')?.takeIf { it.isNotEmpty() && it.lowercase() !in setOf("serif", "sans-serif", "monospace", "inherit", "system-ui") }?.let { st = st.copy(font = it) }
                    c["vertical-align"]?.let { va -> if (va == "super") st = st.copy(vert = "superscript") else if (va == "sub") st = st.copy(vert = "subscript") }
                    if (tag !in voidTags && !m.groupValues[3].trimEnd().endsWith("/")) styles += tag to st
                }
            }
        }
        while (tables.isNotEmpty()) closeTable()
        closePara()
        if (!content) return null
        if (doc.isEmpty() || doc.endsWith("</w:tbl>")) doc.append("<w:p/>")
        return pack(doc.toString(), imgs)
    }

    private fun pack(body: String, imgs: List<Img>): ByteArray {
        val base = OfficeEditor.newDocx()
        val files = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(base)).use { z ->
            var e = z.nextEntry
            while (e != null) { files[e.name] = z.readBytes(); e = z.nextEntry }
        }
        val docXml = String(files["word/document.xml"]!!, Charsets.UTF_8)
        files["word/document.xml"] = docXml.replace("<w:body><w:p/>", "<w:body>$body").toByteArray(Charsets.UTF_8)
        if (imgs.isNotEmpty()) {
            var rels = String(files["word/_rels/document.xml.rels"]!!, Charsets.UTF_8)
            var ct = String(files["[Content_Types].xml"]!!, Charsets.UTF_8)
            val exts = HashSet<String>()
            imgs.forEachIndexed { i, im ->
                val n = i + 1
                files["word/media/image$n.${im.ext}"] = im.bytes
                rels = rels.replace("</Relationships>", "<Relationship Id=\"rIdImg$n\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/image$n.${im.ext}\"/></Relationships>")
                exts += im.ext
            }
            for (e in exts) if (!ct.contains("Extension=\"$e\"")) ct = ct.replace("<Default Extension=\"xml\"", "<Default Extension=\"$e\" ContentType=\"image/$e\"/><Default Extension=\"xml\"")
            files["word/_rels/document.xml.rels"] = rels.toByteArray(Charsets.UTF_8)
            files["[Content_Types].xml"] = ct.toByteArray(Charsets.UTF_8)
        }
        val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z -> for ((k, v) in files) { z.putNextEntry(ZipEntry(k)); z.write(v); z.closeEntry() } }
        return bo.toByteArray()
    }
}
