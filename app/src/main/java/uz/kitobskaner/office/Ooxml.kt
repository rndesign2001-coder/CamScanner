package uz.kitobskaner.office

import java.nio.charset.Charset

/**
 * Office paketini yagona ko'rinishga keltiradi. Bir xil hujjatni turli dasturlar (Excel, Google, 1C, ClosedXML,
 * Open XML SDK, LibreOffice, docx4j, veb-xizmatlar) turlicha yozadi: `<x:sheet>` yoki `<sheet>`, qismlar boshqa
 * papkada yoki nomda, UTF-16 yoki BOM bilan, yo'llar "\" bilan. Ko'ruvchi va tahrirlovchi teglarni odatdagi
 * prefiks bo'yicha qidiradi, shuning uchun ochishdan oldin hammasi odatdagi shaklga o'tkaziladi.
 * Odatdagi fayllar o'zgarishsiz (baytma-bayt) qoladi.
 */
object Ooxml {
    private const val T = "http://schemas.openxmlformats.org/"
    private const val S = "http://purl.oclc.org/ooxml/"
    private const val O = "urn:oasis:names:tc:opendocument:xmlns:"
    private const val MS = "http://schemas.microsoft.com/office/"

    /** Nomlar fazosi → kodda ishlatiladigan prefiks. */
    private val canon = HashMap<String, String>().apply {
        fun both(path: String, strict: String, p: String) { put(T + path, p); put(S + strict, p) }
        both("wordprocessingml/2006/main", "wordprocessingml/main", "w")
        both("spreadsheetml/2006/main", "spreadsheetml/main", "")
        both("presentationml/2006/main", "presentationml/main", "p")
        both("drawingml/2006/main", "drawingml/main", "a")
        both("drawingml/2006/chart", "drawingml/chart", "c")
        both("drawingml/2006/picture", "drawingml/picture", "pic")
        both("drawingml/2006/wordprocessingDrawing", "drawingml/wordprocessingDrawing", "wp")
        both("drawingml/2006/spreadsheetDrawing", "drawingml/spreadsheetDrawing", "xdr")
        both("drawingml/2006/diagram", "drawingml/diagram", "dgm")
        both("officeDocument/2006/relationships", "officeDocument/relationships", "r")
        both("officeDocument/2006/math", "officeDocument/math", "m")
        both("package/2006/relationships", "package/relationships", "")
        both("package/2006/content-types", "package/content-types", "")
        both("markup-compatibility/2006", "markup-compatibility", "mc")
        put("urn:schemas-microsoft-com:vml", "v")
        put("urn:schemas-microsoft-com:office:office", "o")
        put("urn:schemas-microsoft-com:office:word", "w10")
        put(MS + "word/2010/wordprocessingShape", "wps")
        put(MS + "word/2010/wordprocessingGroup", "wpg")
        put(MS + "word/2010/wordml", "w14")
        put(MS + "powerpoint/2010/main", "p14")
        for (n in listOf("office", "text", "table", "style", "drawing", "presentation")) put("$O$n:1.0", if (n == "drawing") "draw" else n)
        put(O + "xsl-fo-compatible:1.0", "fo"); put(O + "svg-compatible:1.0", "svg")
    }
    private val canonPrefixes = canon.values.toSet() - ""

    fun <M : MutableMap<String, ByteArray>> normalize(files: M): M {
        cleanNames(files)
        if (files.containsKey("mimetype") && files.keys.none { it.endsWith("[Content_Types].xml", true) } && !files.containsKey("content.xml")) return files // EPUB
        for (k in files.keys.toList()) {
            if (!(k.endsWith(".xml", true) || k.endsWith(".rels", true)) || k.startsWith("customXml/")) continue
            val b = files.getValue(k)
            val n = try { part(b) } catch (_: Exception) { b }
            if (n !== b) files[k] = n
        }
        try { relocate(files) } catch (_: Exception) {}
        for (k in files.keys.toList()) if (k.startsWith("xl/worksheets/") && k.endsWith(".xml")) files[k] = cellRefs(files.getValue(k))
        return files
    }

    private fun cleanNames(files: MutableMap<String, ByteArray>) {
        for (k in files.keys.toList()) {
            var n = k.replace('\\', '/').trimStart('/').removePrefix("./")
            if (n.equals("[Content_Types].xml", true)) n = "[Content_Types].xml"
            if (n.equals("_rels/.rels", true)) n = "_rels/.rels"
            if (n != k && !files.containsKey(n)) files[n] = files.remove(k)!!
        }
    }

    /** Oqimni oxirigacha yoki buzilgan joygacha o'qiydi (chala yuklangan fayldan ham bori olinadi). */
    fun readTolerant(i: java.io.InputStream): ByteArray {
        val o = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16384)
        try { while (true) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n) } } catch (e: java.io.IOException) { if (o.size() == 0) throw e }
        return o.toByteArray()
    }

    private val rowOrCell = Regex("<(row|c)(?=[\\s/>])([^>]*)>")
    private val refAttr = Regex("\\sr\\s*=\\s*[\"']([A-Za-z]*)(\\d+)[\"']")

    /** Ayrim dasturlar qator va katak manzilini (r="B2") yozmaydi — o'rni tartibidan tiklanadi. */
    private fun cellRefs(b: ByteArray): ByteArray {
        var i = 0; var bad = false
        val lt = '<'.code.toByte(); val gt = '>'.code.toByte()
        while (i < b.size - 4) {
            if (b[i] == lt && (b[i + 1] == 'c'.code.toByte() && (b[i + 2] <= 32 || b[i + 2] == gt || b[i + 2] == '/'.code.toByte()) || b[i + 1] == 'r'.code.toByte() && b[i + 2] == 'o'.code.toByte() && b[i + 3] == 'w'.code.toByte() && (b[i + 4] <= 32 || b[i + 4] == gt || b[i + 4] == '/'.code.toByte()))) {
                var j = i + 2; var ok = false
                while (j < b.size && b[j] != gt) { if (b[j] == 'r'.code.toByte() && b[j - 1] <= 32 && j + 1 < b.size && (b[j + 1] == '='.code.toByte() || b[j + 1] <= 32)) ok = true; j++ }
                if (!ok) { bad = true; break }
                i = j
            }
            i++
        }
        if (!bad) return b
        var row = 0; var col = 0
        return rowOrCell.replace(String(b, Charsets.UTF_8)) { m ->
            val r = refAttr.find(m.groupValues[2])
            if (m.groupValues[1] == "row") {
                row = r?.groupValues?.get(2)?.toIntOrNull() ?: (row + 1); col = 0
                if (r != null) m.value else "<row r=\"$row\"${m.groupValues[2]}>"
            } else if (r != null) {
                col = r.groupValues[1].uppercase().fold(0) { a, ch -> a * 26 + (ch - 'A' + 1) }; m.value
            } else {
                col++
                var n = col; val s = StringBuilder()
                while (n > 0) { s.insert(0, 'A' + (n - 1) % 26); n = (n - 1) / 26 }
                "<c r=\"$s$row\"${m.groupValues[2]}>"
            }
        }.toByteArray(Charsets.UTF_8)
    }

    // ---------------------------------------------------------------- XML qismi

    private fun find(b: ByteArray, s: String, from: Int = 0, to: Int = b.size): Int {
        val f = s[0].code.toByte()
        var i = from
        val end = minOf(to, b.size) - s.length
        while (i <= end) {
            if (b[i] == f) {
                var j = 1
                while (j < s.length && b[i + j] == s[j].code.toByte()) j++
                if (j == s.length) return i
            }
            i++
        }
        return -1
    }

    /** Kodlash: UTF-16 / BOM / boshqa kodlashdagi qism UTF-8 ga o'tkaziladi. null — o'zgartirish kerak emas. */
    private fun decode(b: ByteArray): String? {
        if (b.size < 4) return null
        val b0 = b[0].toInt() and 255; val b1 = b[1].toInt() and 255
        fun fix(s: String) = s.trimStart('\uFEFF').replaceFirst(Regex("^(<\\?xml[^>]*?encoding=[\"'])[^\"']*"), "$1UTF-8")
        if (b0 == 0xFF && b1 == 0xFE || b0 == 0x3C && b1 == 0) return fix(String(b, Charsets.UTF_16LE))
        if (b0 == 0xFE && b1 == 0xFF || b0 == 0 && b1 == 0x3C) return fix(String(b, Charsets.UTF_16BE))
        if (b0 == 0xEF && b1 == 0xBB) return fix(String(b, Charsets.UTF_8))
        val head = String(b, 0, minOf(b.size, 160), Charsets.ISO_8859_1)
        val enc = Regex("^\\s*<\\?xml[^>]*?encoding=[\"']([^\"']+)").find(head)?.groupValues?.get(1)
        if (enc != null && !enc.equals("utf-8", true) && !enc.equals("us-ascii", true)) return try { fix(String(b, Charset.forName(enc))) } catch (_: Exception) { null }
        // XML e'lonidan oldingi bo'shliq — ayrim generatorlar xatosi, tahlilchilar rad etadi
        if (head.isNotEmpty() && head[0].isWhitespace()) return String(b, Charsets.UTF_8).trimStart()
        return null
    }

    private fun part(b: ByteArray): ByteArray {
        val dec = decode(b)
        val raw = if (dec != null) dec.toByteArray(Charsets.UTF_8) else b
        val doctype = find(raw, "<!DOCTYPE", 0, 4096) >= 0
        // &#128540; kabi (emoji) belgilar: ayrim tahlilchilar ularni noto'g'ri o'qiydi — harfning o'ziga almashtiriladi
        val big = find(raw, "&#") >= 0 && bigRef.containsMatchIn(String(raw, Charsets.UTF_8))
        val ok = !doctype && regular(raw)
        if (ok && !big) return raw
        var s = dec ?: String(raw, Charsets.UTF_8)
        if (big) s = bigRef.replace(s) { m ->
            val c = if (m.groupValues[1].isNotEmpty()) m.groupValues[1].toIntOrNull(16) else m.groupValues[2].toIntOrNull()
            if (c != null && c in 0x10000..0x10FFFF) String(Character.toChars(c)) else m.value
        }
        return (if (ok) s else Rewriter(s).run()).toByteArray(Charsets.UTF_8)
    }

    private val bigRef = Regex("&#(?:[xX]0*([1-9a-fA-F][0-9a-fA-F]{4,5})|0*([1-9]\\d{4,6}));")

    /** Barcha nomlar fazosi odatdagi prefiks bilan e'lon qilinganmi. */
    private fun regular(b: ByteArray): Boolean {
        var i = find(b, "xmlns")
        while (i >= 0) {
            var j = i + 5
            val p = StringBuilder()
            if (j < b.size && b[j] == ':'.code.toByte()) { j++; while (j < b.size && b[j] != '='.code.toByte() && b[j] > 32) p.append(b[j++].toInt().toChar()) }
            while (j < b.size && b[j] <= 32) j++
            if (j < b.size && b[j] == '='.code.toByte()) {
                j++
                while (j < b.size && b[j] <= 32) j++
                val q = if (j < b.size) b[j] else 0
                val u = StringBuilder()
                if (q == '"'.code.toByte() || q == '\''.code.toByte()) { j++; while (j < b.size && b[j] != q && u.length < 200) u.append((b[j++].toInt() and 255).toChar()) }
                val c = canon[u.toString()]
                if (if (c != null) c != p.toString() else p.toString() in canonPrefixes) return false
            }
            i = find(b, "xmlns", maxOf(j, i + 5))
        }
        return true
    }

    /** Prefikslarni odatdagisiga almashtiradi; nomlar fazosi ko'lami (ichki e'lonlar) hisobga olinadi. */
    private class Rewriter(val s: String) {
        val out = StringBuilder(s.length)
        val ownDefault = canon.any { (u, p) -> p.isEmpty() && s.contains(u) }
        val extra = HashMap<String, String>()

        class Scope(val name: String, val inn: Map<String, String>, val outt: Map<String, String>)

        fun pre(uri: String, orig: String): String = canon[uri]
            ?: if (orig in canonPrefixes || orig.isEmpty() && ownDefault && uri.isNotEmpty()) extra.getOrPut(uri) { "q${extra.size + 1}" } else orig

        fun run(): String {
            val stack = ArrayList<Scope>()
            var i = 0
            while (i < s.length) {
                val lt = s.indexOf('<', i)
                if (lt < 0) { out.append(s, i, s.length); break }
                out.append(s, i, lt)
                when {
                    s.startsWith("<!--", lt) -> i = copy(lt, "-->")
                    s.startsWith("<![CDATA[", lt) -> i = copy(lt, "]]>")
                    s.startsWith("<?", lt) -> i = copy(lt, "?>")
                    s.startsWith("<!DOCTYPE", lt) -> {
                        var j = lt; var br = 0
                        while (j < s.length) { val ch = s[j]; if (ch == '[') br++ else if (ch == ']') br-- else if (ch == '>' && br <= 0) break; j++ }
                        i = j + 1
                    }
                    s.startsWith("</", lt) -> {
                        val gt = s.indexOf('>', lt).let { if (it < 0) s.length - 1 else it }
                        val sc = if (stack.isEmpty()) null else stack.removeAt(stack.size - 1)
                        out.append("</").append(sc?.name ?: s.substring(lt + 2, gt).trim()).append('>')
                        i = gt + 1
                    }
                    else -> i = start(lt, stack)
                }
            }
            return out.toString()
        }

        private fun copy(from: Int, end: String): Int {
            val e = s.indexOf(end, from).let { if (it < 0) s.length else it + end.length }
            out.append(s, from, e)
            return e
        }

        private fun start(lt: Int, stack: ArrayList<Scope>): Int {
            var j = lt + 1
            while (j < s.length && !s[j].isWhitespace() && s[j] != '>' && s[j] != '/') j++
            val name = s.substring(lt + 1, j)
            val attrs = ArrayList<Pair<String, String>>() // nom → qo'shtirnoqli xom qiymat
            var self = false
            while (j < s.length) {
                while (j < s.length && s[j].isWhitespace()) j++
                if (j >= s.length) break
                if (s[j] == '>') { j++; break }
                if (s[j] == '/') { self = true; j++; continue }
                val a0 = j
                while (j < s.length && s[j] != '=' && !s[j].isWhitespace() && s[j] != '>') j++
                val an = s.substring(a0, j)
                while (j < s.length && s[j].isWhitespace()) j++
                if (j >= s.length || s[j] != '=') { if (j == a0) j++; continue }
                j++
                while (j < s.length && s[j].isWhitespace()) j++
                if (j >= s.length) break
                val q = s[j]
                if (q != '"' && q != '\'') continue
                val e = s.indexOf(q, j + 1).let { if (it < 0) s.length - 1 else it }
                attrs += an to s.substring(j, e + 1)
                j = e + 1
            }
            val top = stack.lastOrNull()
            var inn = top?.inn ?: emptyMap()
            val decl = attrs.filter { it.first == "xmlns" || it.first.startsWith("xmlns:") }
            if (decl.isNotEmpty()) inn = HashMap(inn).also { m -> for ((n, v) in decl) m[if (n == "xmlns") "" else n.substring(6)] = v.substring(1, v.length - 1) }
            var outt = top?.outt ?: emptyMap()
            val add = LinkedHashMap<String, String>()
            fun bind(p: String, u: String) { if ((outt[p] ?: "") != u) { outt = HashMap(outt).also { it[p] = u }; add[p] = u } }
            fun map(q: String, attr: Boolean): String {
                val c = q.indexOf(':')
                val p = if (c < 0) "" else q.substring(0, c)
                if (attr && c < 0 || p == "xml") return q
                val u = inn[p] ?: if (p.isEmpty()) "" else return q
                var np = pre(u, p)
                if (attr && np.isEmpty()) np = "x"
                bind(np, u)
                val l = q.substring(c + 1)
                return if (np.isEmpty()) l else "$np:$l"
            }
            // e'lonlar o'z joyida qoladi (Ignorable kabi atributlar ularga tayanadi)
            for ((n, v) in decl) { val u = v.substring(1, v.length - 1); if (u.isNotEmpty()) bind(pre(u, if (n == "xmlns") "" else n.substring(6)), u) }
            val nn = map(name, false)
            val sb = StringBuilder()
            for ((n, v) in attrs) {
                if (n == "xmlns" || n.startsWith("xmlns:")) continue
                val an = map(n, true)
                val av = if (an == "mc:Ignorable" || an == "mc:ProcessContent" || an == "Requires" || an == "mc:MustUnderstand") {
                    v[0] + v.substring(1, v.length - 1).split(' ').filter { it.isNotEmpty() }.joinToString(" ") { t -> inn[t.substringBefore(':')]?.let { u -> pre(u, t.substringBefore(':')) + t.substring(t.substringBefore(':').length) } ?: t } + v[0]
                } else v
                sb.append(' ').append(an).append('=').append(av)
            }
            out.append('<').append(nn)
            for ((p, u) in add) out.append(if (p.isEmpty()) " xmlns=\"" else " xmlns:$p=\"").append(u).append('"')
            out.append(sb).append(if (self) "/>" else ">")
            if (!self) stack += Scope(nn, inn, outt)
            return j
        }
    }

    // ---------------------------------------------------------------- qismlarning joylashuvi

    private class Rel(val id: String, val type: String, val target: String, val ext: Boolean)

    private val relTag = Regex("<Relationship\\s[^>]*>")
    private fun attr(tag: String, n: String) = Regex("\\s$n\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')").find(tag)?.let { it.groupValues[1] + it.groupValues[2] }

    fun relsPath(p: String) = (if (p.contains('/')) p.substringBeforeLast('/') + "/" else "") + "_rels/" + p.substringAfterLast('/') + ".rels"

    fun resolve(dir: String, target: String): String {
        val t = (if (target.contains('%')) try { java.net.URLDecoder.decode(target.replace("+", "%2B"), "UTF-8") } catch (_: Exception) { target } else target).replace('\\', '/')
        val parts = ArrayList(if (dir.isEmpty() || t.startsWith("/")) emptyList() else dir.split('/'))
        for (seg in t.split('/')) when (seg) { ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1); ".", "" -> {}; else -> parts += seg }
        return parts.joinToString("/")
    }

    private fun rels(files: Map<String, ByteArray>, owner: String): List<Rel> {
        val b = files[if (owner.isEmpty()) "_rels/.rels" else relsPath(owner)] ?: return emptyList()
        val dir = owner.substringBeforeLast('/', "")
        return relTag.findAll(String(b, Charsets.UTF_8)).map { m ->
            val ext = attr(m.value, "TargetMode").equals("External", true)
            val t = (attr(m.value, "Target") ?: "").replace("&amp;", "&")
            Rel(attr(m.value, "Id") ?: "", (attr(m.value, "Type") ?: "").substringAfterLast('/'), if (ext) t else resolve(dir, t), ext)
        }.toList()
    }

    private fun relocate(files: MutableMap<String, ByteArray>) {
        if (files.containsKey("content.xml") && !files.containsKey("[Content_Types].xml")) return
        // havola va fayl nomi faqat katta-kichik harf bilan farq qilsa
        val lower = files.keys.groupBy { it.lowercase() }
        val ren = LinkedHashMap<String, String>()
        fun actual(p: String): String? = if (files.containsKey(p)) p else lower[p.lowercase()]?.firstOrNull()
        val main = rels(files, "").firstOrNull { it.type == "officeDocument" }?.target?.let { actual(it) }
            ?: listOf("word/document.xml", "xl/workbook.xml", "ppt/presentation.xml").firstNotNullOfOrNull { actual(it) }
            ?: files.keys.firstOrNull { it.substringAfterLast('/').lowercase() in setOf("document.xml", "workbook.xml", "presentation.xml") }
            ?: return
        val head = String(files.getValue(main), 0, minOf(files.getValue(main).size, 3000), Charsets.UTF_8)
        val kind = when {
            head.contains("<w:document") -> "word"
            head.contains("<workbook") -> "xl"
            head.contains("<p:presentation") -> "ppt"
            else -> return
        }
        val used = HashSet<String>()
        fun want(from: String, to: String) {
            val a = actual(from) ?: return
            if (a in ren || !used.add(to)) return
            ren[a] = to
        }
        want(main, when (kind) { "word" -> "word/document.xml"; "xl" -> "xl/workbook.xml"; else -> "ppt/presentation.xml" })
        fun numbered(from: String, ok: Regex, pat: (Int) -> String) {
            val a = actual(from) ?: return
            if (a in ren) return
            if (ok.matches(a) && used.add(a)) { ren[a] = a; return }
            var n = 1
            while (pat(n) in used || files.containsKey(pat(n))) n++
            want(a, pat(n))
        }
        val mr = rels(files, main).ifEmpty { lower[relsPath(main).lowercase()]?.firstOrNull()?.let { k -> files[relsPath(main)] = files.remove(k)!!; rels(files, main) } ?: emptyList() }
        for (r in mr) if (!r.ext) when (kind) {
            "xl" -> when (r.type) {
                "styles" -> want(r.target, "xl/styles.xml")
                "sharedStrings" -> want(r.target, "xl/sharedStrings.xml")
                "calcChain" -> want(r.target, "xl/calcChain.xml")
                "theme" -> want(r.target, "xl/theme/theme1.xml")
                "worksheet" -> numbered(r.target, Regex("xl/worksheets/[^/]+\\.xml")) { "xl/worksheets/sheet$it.xml" }
            }
            "word" -> when (r.type) {
                "styles" -> want(r.target, "word/styles.xml")
                "numbering" -> want(r.target, "word/numbering.xml")
                "settings" -> want(r.target, "word/settings.xml")
                "footnotes" -> want(r.target, "word/footnotes.xml")
                "endnotes" -> want(r.target, "word/endnotes.xml")
                "comments" -> want(r.target, "word/comments.xml")
                "theme" -> want(r.target, "word/theme/theme1.xml")
                "header" -> numbered(r.target, Regex("word/[^/]+\\.xml")) { "word/header$it.xml" }
                "footer" -> numbered(r.target, Regex("word/[^/]+\\.xml")) { "word/footer$it.xml" }
            }
            else -> when (r.type) {
                "slide" -> numbered(r.target, Regex("ppt/slides/slide\\d+\\.xml")) { "ppt/slides/slide$it.xml" }
                "slideMaster" -> {
                    actual(r.target)?.let { m -> for (l in rels(files, m)) if (l.type == "slideLayout") numbered(l.target, Regex("ppt/slideLayouts/slideLayout\\d+\\.xml")) { "ppt/slideLayouts/slideLayout$it.xml" } }
                    numbered(r.target, Regex("ppt/slideMasters/slideMaster\\d+\\.xml")) { "ppt/slideMasters/slideMaster$it.xml" }
                }
            }
        }
        val moves = ren.filter { it.key != it.value }.toMutableMap()
        // qolgan qismlar: faqat harf farqi (rasm, chizma)
        for (o in files.keys.toList()) if (o.endsWith(".rels")) {
            val owner = o.replace("_rels/", "").removeSuffix(".rels")
            for (r in rels(files, owner)) if (!r.ext && !files.containsKey(r.target)) lower[r.target.lowercase()]?.firstOrNull()?.let { if (it !in ren && it !in moves) moves[it] = r.target }
        }
        if (moves.isEmpty()) return
        // egallab turgan begona fayl chetga suriladi
        for (to in moves.values.toList()) if (files.containsKey(to) && to !in moves) moves[to] = to.substringBeforeLast('/', "") + "/old_" + to.substringAfterLast('/')
        val lowMoves = moves.entries.associate { it.key.lowercase() to it.value }
        // avval havolalar (eski joylashuv bo'yicha), keyin fayllar
        for (k in files.keys.toList()) if (k.endsWith(".rels")) {
            val owner = k.replace("_rels/", "").removeSuffix(".rels")
            val dir = owner.substringBeforeLast('/', "")
            val txt = String(files.getValue(k), Charsets.UTF_8)
            val nt = relTag.replace(txt) { m ->
                val t = attr(m.value, "Target")
                if (t == null || attr(m.value, "TargetMode").equals("External", true) || t.startsWith("#")) m.value else {
                    val abs = resolve(dir, t.replace("&amp;", "&"))
                    val to = lowMoves[abs.lowercase()] ?: if (owner in moves) abs else null
                    if (to == null) m.value else m.value.replace(Regex("(\\sTarget\\s*=\\s*)(\"[^\"]*\"|'[^']*')")) { x -> x.groupValues[1] + "\"/" + to.replace("&", "&amp;") + "\"" }
                }
            }
            if (nt != txt) files[k] = nt.toByteArray(Charsets.UTF_8)
        }
        files["[Content_Types].xml"]?.let { b ->
            val txt = String(b, Charsets.UTF_8)
            files["[Content_Types].xml"] = Regex("(PartName\\s*=\\s*[\"'])/?([^\"']+)").replace(txt) { m -> m.groupValues[1] + "/" + (lowMoves[m.groupValues[2].lowercase()] ?: m.groupValues[2]) }.toByteArray(Charsets.UTF_8)
        }
        val taken = HashMap<String, ByteArray>()
        for ((from, to) in moves) {
            files.remove(from)?.let { taken[to] = it }
            if (from.endsWith(".xml", true)) files.remove(relsPath(from))?.let { taken[relsPath(to)] = it }
        }
        files.putAll(taken)
    }
}
