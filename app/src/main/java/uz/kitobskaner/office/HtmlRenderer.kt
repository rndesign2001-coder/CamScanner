package uz.kitobskaner.office

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt

/**
 * Office hujjatlarini (DOCX, XLSX, PPTX, CSV) asl ko'rinishiga yaqin HTML'ga aylantiradi:
 * shriftlar, o'lchamlar, ranglar, tekislash, jadvallar (birlashgan kataklar bilan), rasmlar,
 * ro'yxatlar, Excel formatlari va slaydlardagi elementlarning joylashuvi saqlanadi.
 * HTML WebView'da ko'rsatiladi (kattalashtirish, qidirish, chop etish/PDF).
 */
class HtmlRenderer(
    /** Rasm baytlari → data: URI (kerak bo'lsa kichraytiradi). null — rasm tashlab ketiladi. */
    private val imageUri: (ByteArray, String) -> String?,
) {

    // ---------------------------------------------------------------- umumiy

    /** Parol bilan himoyalangan (shifrlangan) Office fayli. */
    class EncryptedException : Exception("encrypted")



    private fun readZip(input: InputStream): Map<String, ByteArray> {
        val buf = java.io.BufferedInputStream(input)
        buf.mark(8)
        val sig = ByteArray(4)
        val n = buf.read(sig)
        buf.reset()
        // OLE2 konteyner (D0 CF 11 E0): shifrlangan OOXML yoki eski binar format
        if (n == 4 && sig[0] == 0xD0.toByte() && sig[1] == 0xCF.toByte() && sig[2] == 0x11.toByte() && sig[3] == 0xE0.toByte()) throw EncryptedException()
        return readZipStream(buf)
    }

    /**
     * Arxivni markaziy katalog orqali o'qiydi (ZipFile). Oqimli o'qish (ZipInputStream) ba'zi
     * dasturlar yozgan fayllarda (STORED + data descriptor) birinchi yozuvlardan keyin jim
     * to'xtab qolardi — shunda faqat 1-slayd ochilib, rasmlar yo'qolardi.
     */
    private fun readZipStream(input: InputStream): Map<String, ByteArray> {
        val tmp = File.createTempFile("qo_zip", ".bin")
        try {
            tmp.outputStream().use { input.copyTo(it) }
            val out = HashMap<String, ByteArray>()
            try {
                var total = 0L
                java.util.zip.ZipFile(tmp).use { z ->
                    for (e in z.entries()) {
                        if (e.isDirectory) continue
                        val b = try { z.getInputStream(e).use { Ooxml.readTolerant(it) } } catch (_: Exception) { continue }
                        total += b.size
                        if (total > 400L * 1024 * 1024) throw IllegalStateException("too large")
                        out[e.name.removePrefix("/")] = b
                    }
                }
            } catch (e: IllegalStateException) {
                throw e
            } catch (_: Exception) {
            }
            // zaxira: oqimli o'qish (markaziy katalog buzilgan fayllar uchun)
            if (out.isEmpty() || out.keys.none { it.endsWith("[Content_Types].xml", true) }) {
                tmp.inputStream().use { readZipEntries(it, out) }
            }
            return Ooxml.normalize(out)
        } finally {
            tmp.delete()
        }
    }

    private fun readZipEntries(input: InputStream, out: HashMap<String, ByteArray>) {
        var total = 0L
        try {
            ZipInputStream(input.buffered()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    if (!e.isDirectory) {
                        val b = z.readBytes()
                        total += b.size
                        if (total > 400L * 1024 * 1024) throw IllegalStateException("too large")
                        out.putIfAbsent(e.name.removePrefix("/"), b)
                    }
                    z.closeEntry()
                }
            }
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            if (out.isEmpty()) throw e
        }
    }

    private fun parser(b: ByteArray): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        setInput(b.inputStream(), null)
    }

    private fun XmlPullParser.a(n: String): String? = getAttributeValue(null, n)

    /** Joriy START_TAG ichidagi barcha elementlarni o'tkazib yuboradi. */
    private fun XmlPullParser.skipTag() {
        var depth = 1
        while (depth > 0) {
            when (next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> return
            }
        }
    }

    /** Joriy element ichidagi bolalar uchun [onChild] chaqiriladi; element oxirida qaytadi. */
    private inline fun XmlPullParser.children(onChild: (String) -> Unit, onText: (String) -> Unit = {}) {
        val depth = depth
        while (true) {
            val ev = next()
            if (ev == XmlPullParser.END_DOCUMENT) return
            if (ev == XmlPullParser.END_TAG && this.depth == depth) return
            if (ev == XmlPullParser.START_TAG) onChild(name)
            else if (ev == XmlPullParser.TEXT) onText(text)
        }
    }

    private fun esc(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (c in s) when (c) {
            '&' -> sb.append("&amp;")
            '<' -> sb.append("&lt;")
            '>' -> sb.append("&gt;")
            '"' -> sb.append("&quot;")
            else -> sb.append(c)
        }
        return sb.toString()
    }

    private fun rels(files: Map<String, ByteArray>, path: String): Map<String, String> {
        val dir = path.substringBeforeLast('/', "")
        val relPath = (if (dir.isEmpty()) "" else "$dir/") + "_rels/" + path.substringAfterLast('/') + ".rels"
        val b = files[relPath] ?: files.entries.firstOrNull { it.key.equals(relPath, true) }?.value ?: return emptyMap()
        val out = HashMap<String, String>()
        val p = parser(b)
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "Relationship") {
                val id = p.a("Id") ?: continue
                val t = p.a("Target") ?: continue
                if (p.a("TargetMode") == "External") { out[id] = t; continue }
                out[id] = resolve(dir, t).let { r -> if (r in files) r else Ooxml.resolve(dir, t) }
            }
        }
        return out
    }

    private fun resolve(dir: String, target: String): String {
        if (target.startsWith("/")) return target.removePrefix("/")
        val parts = ArrayList(if (dir.isEmpty()) emptyList() else dir.split('/'))
        for (seg in target.split('/')) {
            when (seg) {
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                ".", "" -> {}
                else -> parts += seg
            }
        }
        return parts.joinToString("/")
    }

    private fun image(files: Map<String, ByteArray>, path: String?): String? {
        val b = path?.let { files[it] } ?: return null
        return imageUri(b, path)
    }

    /** Joriy qism (tahrirlash identifikatorlari uchun): DOCX — "d", PPTX — slayd tartib raqami, XLSX — varaq. */
    private var part = ""

    /**
     * Tahrirlash uchun berilgan teglarga tartib raqamini (qo="N") qo'shadi. [OfficeEditor] asl XML'da
     * xuddi shu tartibda (getElementsByTagName) elementni topadi.
     */
    private fun tagXml(b: ByteArray, tags: List<String>): ByteArray {
        val re = Regex("<(" + tags.joinToString("|") { Regex.escape(it) } + ")(?=[\\s>/])")
        val cnt = HashMap<String, Int>()
        return re.replace(String(b, Charsets.UTF_8)) { m ->
            val t = m.groupValues[1]
            val n = cnt.getOrDefault(t, 0)
            cnt[t] = n + 1
            "<$t qo=\"$n\""
        }.toByteArray(Charsets.UTF_8)
    }

    /** Element identifikatori: "qism|teg|tartib". */
    private fun XmlPullParser.eid(): String? = a("qo")?.let { "$part|$name|$it" }

    /** Hujjatda ishlatilgan Office shriftlarining o'lchamdosh erkin nusxalari (satrlar Word'dagidek bo'linishi uchun). */
    private fun fontFaces(html: String): String {
        val load = fontData ?: return ""
        val sb = StringBuilder()
        val italic = html.contains("font-style:italic") || html.contains("<i>") || html.contains("<em")
        for ((fam, names) in officeFonts) {
            val used = names.filter { fam == "carlito" && it == "Calibri" || html.contains(it, ignoreCase = true) }
            if (used.isEmpty()) continue
            for ((sfx, css) in fontStyles) {
                if (!italic && (sfx == "i" || sfx == "z")) continue
                val b = load("$fam-$sfx") ?: continue
                val data = base64(b)
                for (n in used) sb.append("@font-face{font-family:'$n';$css;src:url(data:font/woff2;base64,$data) format('woff2')}\n")
            }
        }
        return sb.toString()
    }

    private fun page(title: String, css: String, body: String, script: String = "", kind: String = "", attrs: String = "", csp: Boolean = false): String = """<!DOCTYPE html>
<html><head><meta charset="utf-8">${if (csp) "<meta http-equiv=\"Content-Security-Policy\" content=\"script-src 'nonce-qulayofis'\">" else ""}<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=8">
<title>${esc(title)}</title><style>
${if (kind == "image") "" else fontFaces(css + body)}html,body{margin:0;padding:0;background:#E9EBF0;-webkit-text-size-adjust:100%}
body{font-family:'Calibri','Carlito','Noto Sans',sans-serif;color:#111}
body.th-sepia,body.th-sepia .xhead{background:#E9DFC9}body.th-sepia .page{background:#F8F0DC;color:#3B2F1E}
body.th-green,body.th-green .xhead{background:#CFE0CB}body.th-green .page{background:#DCEBD8;color:#1E2F1E}
body.th-dark,body.th-dark .xhead,body.th-dark .tabs{background:#0E0F12}body.th-dark .tabs button:not(.on){background:#1C1E23;color:#D5D8DF;border-color:#33363D}body.th-sepia .tabs,body.th-green .tabs{background:transparent}
body.th-dark .page,body.th-dark .sheet>table.x,body.th-dark .xpg,body.th-dark .card,body.th-dark .oc,body.th-dark #fbar{filter:invert(.92) hue-rotate(180deg)}
body.th-dark.mobile .page{filter:none;background:#15171B;color:#D5D8DF}
body.th-dark.mobile .page *:not(svg):not(svg *):not(mark){color:inherit!important;background-color:transparent!important;border-color:#3A3E47!important}
body.th-dark:not(.mobile) .page img,body.th-dark .xpg img,body.th-dark:not(.mobile) .page svg{filter:invert(1) hue-rotate(180deg)}
.say{background-color:rgba(255,196,0,.38)!important;border-radius:4px}
a[data-a],a[href]{color:#1E5BD8;text-decoration:none}.toc-x{display:none}
@media print{html,body{background:#fff!important}.zhud,.tabs,.bar,.pgno,#fbar,.xhead,.cards{display:none!important}
#docwrap,.a4w{height:auto!important;overflow:visible!important}#doc,.a4{transform:none!important;margin:0!important;padding:0!important}
.page,.xpg{box-shadow:none!important;margin:0!important;break-after:page;page-break-after:always;overflow:hidden}
body.prep .page{overflow:visible}
.sheet{display:block!important;height:auto!important;overflow:visible!important}.say{background:none!important}}
.qsel{outline:2px dashed #1E6BFF!important;outline-offset:1px}
.hdl{position:absolute;right:0;bottom:0;width:26px;height:26px;background:#1E6BFF;border:3px solid #fff;border-radius:50%;z-index:60;box-shadow:0 1px 4px rgba(0,0,0,.4)}
[contenteditable=true]{outline:none;-webkit-user-modify:read-write}
body.editing .sp[contenteditable=true]{outline:1px dashed rgba(30,107,255,.55)}
body.lay .sp[data-s],body.lay .sp[data-new]{outline:1px dashed rgba(30,107,255,.7)}
body.editing td[data-c]:focus{outline:2px solid #1D6F42;outline-offset:-2px}
#outline,.cards{display:none}
$css
</style></head><body data-kind="$kind"$attrs>$body<script nonce="qulayofis">$script
$VIEWER_JS
$EDITOR_JS
${if (kind == "xlsx") XLSX_JS else ""}</script></body></html>"""

    // ---------------------------------------------------------------- DOCX

    private class RunStyle {
        var b = false; var i = false; var u = false; var strike = false
        var sizePt = 0f; var color: String? = null; var bg: String? = null; var font: String? = null
        var vert: String? = null; var caps = false; var hide = false
        fun copy() = RunStyle().also {
            it.b = b; it.i = i; it.u = u; it.strike = strike; it.sizePt = sizePt; it.color = color; it.bg = bg
            it.font = font; it.vert = vert; it.caps = caps; it.hide = hide
        }
        fun css(): String {
            val sb = StringBuilder()
            if (b) sb.append("font-weight:bold;")
            if (i) sb.append("font-style:italic;")
            val dec = listOfNotNull(if (u) "underline" else null, if (strike) "line-through" else null)
            if (dec.isNotEmpty()) sb.append("text-decoration:${dec.joinToString(" ")};")
            if (sizePt > 0) sb.append("font-size:${fmt(sizePt)}pt;")
            color?.let { sb.append("color:#$it;") }
            bg?.let { sb.append("background:$it;") }
            font?.let { sb.append("font-family:'${it.replace("'", "")}',sans-serif;") }
            if (caps) sb.append("text-transform:uppercase;")
            if (hide) sb.append("display:none;")
            when (vert) { "superscript" -> sb.append("vertical-align:super;font-size:smaller;line-height:0;"); "subscript" -> sb.append("vertical-align:sub;font-size:smaller;line-height:0;") }
            return sb.toString()
        }
    }

    private class ParaStyle {
        var align: String? = null; var before = -1f; var after = -1f; var indLeft = 0f; var indFirst = 0f
        var line = 0f; var linePt = 0f; var lineMin = false; var indSet = false; var heading = 0; var run = RunStyle(); var shading: String? = null
        var numId: String? = null; var numLvl = 0
        var pbb = false; var sect = false; var sectInfo: Sect? = null; var kwn = false
        var tabs: String? = null // "pos:val:leader;..."
        var indRight = 0f; var bord: Map<Char, String>? = null; var ctx = false; var id: String? = null; var mark: RunStyle? = null
        fun copy() = ParaStyle().also {
            it.indRight = indRight; it.bord = bord; it.ctx = ctx; it.id = id
            it.align = align; it.before = before; it.after = after; it.indLeft = indLeft; it.indFirst = indFirst
            it.line = line; it.heading = heading; it.run = run.copy(); it.shading = shading; it.numId = numId; it.numLvl = numLvl
            it.pbb = pbb; it.kwn = kwn; it.tabs = tabs; it.indSet = indSet; it.linePt = linePt; it.lineMin = lineMin
        }
    }

    /** Bo'lim (w:sectPr): qog'oz o'lchami, hoshiyalar, kolontitullar, ustunlar. O'lchamlar pt'da. */
    private class Sect {
        var w = 595f; var h = 842f; var mt = 72f; var mr = 72f; var mb = 72f; var ml = 72f; var hd = 36f; var fd = 36f
        var type = "nextPage"; var titlePg = false; var cols = 1; var gap = 36f; var start = -1
        val refs = HashMap<String, String>() // "hd" (header default), "ff" (footer first), "he"... → r:id
    }

    private class Docx(
        val files: Map<String, ByteArray>,
        val rels: Map<String, String>,
        val styles: Map<String, ParaStyle>,
        val defaults: ParaStyle,
        val nums: Map<String, Num>,
        val counters: HashMap<String, IntArray> = HashMap(),
    ) {
        var theme: Map<String, String> = emptyMap()
        var prevStyle: String? = null; var prevAfter = 0f
        var maxSize = 0f; var runFont: String? = null
        val numSeen = HashSet<String>()
        /** Joriy jadval katagidagi paragraflar uchun boshlang'ich xususiyatlar (jadval uslubidan). */
        var cellBase: ParaStyle? = null
    }

    /** Jadval uslubi: chegaralar (t,l,b,r,h,v) va shartli formatlar (firstRow, band1Horz...). */
    private class TblStyle { val b = HashMap<Char, String>(); var fill: String? = null; var bold = false; var color: String? = null; var ps: ParaStyle? = null; var cond = HashMap<String, TblStyle>() }
    private val tblStyles = HashMap<String, TblStyle>()
    private var charStyles: Map<String, ParaStyle> = emptyMap()
    private var defaultPara: String? = null

    private fun XmlPullParser.readBorders(out: HashMap<Char, String>) = children({ n ->
        val k = when (n) { "w:top" -> 't'; "w:left", "w:start" -> 'l'; "w:bottom" -> 'b'; "w:right", "w:end" -> 'r'; "w:insideH" -> 'h'; "w:insideV" -> 'v'; else -> null }
        if (k != null) {
            val v = a("w:val")
            out[k] = if (v == null || v == "nil" || v == "none") "none" else {
                val px = maxOf(1, ((a("w:sz")?.toFloatOrNull() ?: 4f) / 8f * 1.333f).roundToInt())
                val c = a("w:color")?.takeIf { it.length == 6 } ?: "000000"
                if (v == "double") "3px double #$c" else "${px}px ${if (v.contains("ash")) "dashed" else if (v.startsWith("dot")) "dotted" else "solid"} #$c"
            }
        }
        skipTag()
    })

    private fun XmlPullParser.readTblStylePart(t: TblStyle, n: String) {
        when (n) {
            "w:tblPr", "w:tcPr" -> children({ c ->
                when (c) {
                    "w:tblBorders", "w:tcBorders" -> readBorders(t.b)
                    "w:shd" -> { a("w:fill")?.takeIf { it.length == 6 && it != "auto" }?.let { t.fill = it }; skipTag() }
                    else -> skipTag()
                }
            })
            "w:pPr" -> { val x = ParaStyle(); readParaProps(x, null, null); t.ps = x }
            "w:rPr" -> { val r = RunStyle(); readRunProps(r); t.bold = r.b; t.color = r.color }
            else -> skipTag()
        }
    }

    private val highlight = mapOf(
        "yellow" to "#FFFF00", "green" to "#00FF00", "cyan" to "#00FFFF", "magenta" to "#FF00FF", "blue" to "#0000FF",
        "red" to "#FF0000", "darkBlue" to "#000080", "darkCyan" to "#008080", "darkGreen" to "#008000",
        "darkMagenta" to "#800080", "darkRed" to "#800000", "darkYellow" to "#808000", "darkGray" to "#808080",
        "lightGray" to "#C0C0C0", "black" to "#000000",
    )

    private fun XmlPullParser.readRunProps(rs: RunStyle) {
        children({ n ->
            when (n) {
                "w:b" -> rs.b = a("w:val").let { it == null || (it != "0" && it != "false") }
                "w:i" -> rs.i = a("w:val").let { it == null || (it != "0" && it != "false") }
                "w:u" -> rs.u = a("w:val").let { it != null && it != "none" }
                "w:strike", "w:dstrike" -> rs.strike = a("w:val").let { it == null || it != "0" }
                "w:caps" -> rs.caps = a("w:val").let { it == null || it != "0" }
                "w:sz" -> a("w:val")?.toFloatOrNull()?.let { rs.sizePt = it / 2f }
                "w:color" -> a("w:val")?.takeIf { it.length == 6 }?.let { rs.color = it }
                "w:highlight" -> highlight[a("w:val")]?.let { rs.bg = it }
                "w:shd" -> a("w:fill")?.takeIf { it.length == 6 && it != "auto" }?.let { rs.bg = "#$it" }
                "w:vanish", "w:webHidden" -> if (n == "w:vanish") rs.hide = a("w:val").let { it == null || (it != "0" && it != "false") }
                "w:rStyle" -> charStyles[a("w:val") ?: ""]?.run?.let { c ->
                    if (c.b) rs.b = true; if (c.i) rs.i = true; if (c.u) rs.u = true; if (c.strike) rs.strike = true; if (c.caps) rs.caps = true
                    if (c.sizePt > 0) rs.sizePt = c.sizePt; c.color?.let { rs.color = it }; c.bg?.let { rs.bg = it }; c.font?.let { rs.font = it }; c.vert?.let { rs.vert = it }
                }
                "w:rFonts" -> (a("w:ascii") ?: a("w:hAnsi") ?: a("w:asciiTheme")?.let { if (it.startsWith("major")) majorFont else minorFont })?.let { rs.font = it }
                "w:vertAlign" -> rs.vert = a("w:val")
            }
            skipTag()
        })
    }

    private fun XmlPullParser.readSect(): Sect {
        val s = Sect()
        fun f(n: String) = a(n)?.toFloatOrNull()?.let { it / 20f }
        children({ c ->
            when (c) {
                "w:headerReference" -> a("r:id")?.let { s.refs["h" + (a("w:type") ?: "default").take(1)] = it }
                "w:footerReference" -> a("r:id")?.let { s.refs["f" + (a("w:type") ?: "default").take(1)] = it }
                "w:type" -> s.type = a("w:val") ?: "nextPage"
                "w:titlePg" -> s.titlePg = a("w:val").let { it == null || (it != "0" && it != "false") }
                "w:cols" -> { s.cols = (a("w:num")?.toIntOrNull() ?: 1).coerceIn(1, 8); f("w:space")?.let { s.gap = it } }
                "w:pgNumType" -> a("w:start")?.toIntOrNull()?.let { s.start = it }
                "w:pgSz" -> { f("w:w")?.let { s.w = it }; f("w:h")?.let { s.h = it } }
                "w:pgMar" -> {
                    f("w:left")?.let { s.ml = it }; f("w:right")?.let { s.mr = it }
                    f("w:top")?.let { s.mt = kotlin.math.abs(it) }; f("w:bottom")?.let { s.mb = kotlin.math.abs(it) }
                    f("w:header")?.let { s.hd = it }; f("w:footer")?.let { s.fd = it }
                }
            }
            skipTag()
        })
        if (s.w < 100f || s.w > 3000f) s.w = 595f
        if (s.h < 100f || s.h > 4000f) s.h = 842f
        s.mt = s.mt.coerceIn(0f, s.h / 3); s.mb = s.mb.coerceIn(0f, s.h / 3)
        s.ml = s.ml.coerceIn(0f, s.w / 3); s.mr = s.mr.coerceIn(0f, s.w / 3)
        s.hd = s.hd.coerceIn(0f, s.h / 4); s.fd = s.fd.coerceIn(0f, s.h / 4)
        return s
    }

    private fun applyStyle(ps: ParaStyle, st: ParaStyle, base: ParaStyle) {
        ps.align = st.align ?: base.align
        ps.before = if (st.before >= 0) st.before else base.before
        ps.after = if (st.after >= 0) st.after else base.after
        if (st.line > 0f || st.linePt > 0f) { ps.line = st.line; ps.linePt = st.linePt; ps.lineMin = st.lineMin } else { ps.line = base.line; ps.linePt = base.linePt; ps.lineMin = base.lineMin }
        ps.indLeft = st.indLeft; ps.indFirst = st.indFirst; ps.heading = st.heading; ps.indSet = st.indSet
        ps.indRight = st.indRight; ps.bord = st.bord; ps.ctx = st.ctx; ps.id = st.id; ps.pbb = st.pbb
        ps.kwn = st.kwn; ps.tabs = st.tabs
        ps.run = st.run.copy(); ps.shading = st.shading
        ps.numId = st.numId; ps.numLvl = st.numLvl
    }

    private fun XmlPullParser.readParaProps(ps: ParaStyle, d: Docx?, numOut: Array<String?>?) {
        children({ n ->
            when (n) {
                "w:pStyle" -> {
                    d?.styles?.get(a("w:val") ?: "")?.let { applyStyle(ps, it, d.cellBase ?: d.defaults) }
                    skipTag()
                }
                "w:jc" -> { ps.align = when (a("w:val")) { "center" -> "center"; "right", "end" -> "right"; "both", "distribute" -> "justify"; else -> "left" }; skipTag() }
                "w:spacing" -> {
                    a("w:before")?.toFloatOrNull()?.let { ps.before = it / 20f }
                    a("w:after")?.toFloatOrNull()?.let { ps.after = it / 20f }
                    if (a("w:beforeAutospacing").let { it == "1" || it == "true" }) ps.before = 14f
                    if (a("w:afterAutospacing").let { it == "1" || it == "true" }) ps.after = 14f
                    val line = a("w:line")?.toFloatOrNull()
                    if (line != null && (a("w:lineRule") == null || a("w:lineRule") == "auto")) { ps.line = line / 240f; ps.linePt = 0f }
                    else if (line != null) { ps.linePt = line / 20f; ps.lineMin = a("w:lineRule") == "atLeast"; ps.line = 0f }
                    skipTag()
                }
                "w:ind" -> {
                    ps.indSet = true
                    (a("w:left") ?: a("w:start"))?.toFloatOrNull()?.let { ps.indLeft = it / 20f }
                    a("w:firstLine")?.toFloatOrNull()?.let { ps.indFirst = it / 20f }
                    a("w:hanging")?.toFloatOrNull()?.let { ps.indFirst = -it / 20f }
                    (a("w:right") ?: a("w:end"))?.toFloatOrNull()?.let { ps.indRight = it / 20f }
                    skipTag()
                }
                "w:shd" -> { a("w:fill")?.takeIf { it.length == 6 && it != "auto" }?.let { ps.shading = "#$it" }; skipTag() }
                "w:outlineLvl" -> { a("w:val")?.toIntOrNull()?.let { ps.heading = it + 1 }; skipTag() }
                "w:numPr" -> {
                    var numId: String? = null
                    var lvl = 0
                    children({ c ->
                        when (c) { "w:numId" -> numId = a("w:val"); "w:ilvl" -> lvl = a("w:val")?.toIntOrNull() ?: 0 }
                        skipTag()
                    })
                    if (numId != null) {
                        ps.numId = if (numId == "0") null else numId; ps.numLvl = lvl
                        d?.nums?.get(numId!!)?.lv?.get(lvl)?.let { l -> if (l.ind) { ps.indLeft = l.left; ps.indFirst = l.first } }
                    }
                    if (numOut != null && numId != null && numId != "0") { numOut[0] = numId; numOut[1] = lvl.toString() }
                }
                // paragraf belgisining o'z uslubi matnga o'tmaydi (faqat bo'sh qator va ro'yxat belgisiga)
                "w:rPr" -> { val m = ps.run.copy(); readRunProps(m); ps.mark = m }
                "w:contextualSpacing" -> { ps.ctx = a("w:val").let { it == null || (it != "0" && it != "false") }; skipTag() }
                "w:pBdr" -> { val m = HashMap<Char, String>(); readBorders(m); ps.bord = m.filterValues { it != "none" } }
                "w:pageBreakBefore" -> { ps.pbb = a("w:val").let { it == null || (it != "0" && it != "false") }; skipTag() }
                "w:keepNext" -> { ps.kwn = a("w:val").let { it == null || (it != "0" && it != "false") }; skipTag() }
                "w:tabs" -> {
                    val t = StringBuilder(ps.tabs ?: "")
                    children({ c ->
                        val pos = a("w:pos")?.toFloatOrNull()
                        val v = a("w:val") ?: "left"
                        if (c == "w:tab" && pos != null && v != "bar") {
                            if (v == "clear") { val keep = t.split(';').filter { it.isNotEmpty() && !it.startsWith(fmt(pos / 20f) + ":") }; t.setLength(0); keep.forEach { t.append(it).append(';') } }
                            else t.append(fmt(pos / 20f)).append(':').append(v).append(':').append(a("w:leader") ?: "").append(';')
                        }
                        skipTag()
                    })
                    ps.tabs = t.toString().ifEmpty { null }
                }
                "w:sectPr" -> { ps.sect = true; ps.sectInfo = readSect() }
                else -> skipTag()
            }
        })
    }

    private fun docxStyles(files: Map<String, ByteArray>): Pair<Map<String, ParaStyle>, ParaStyle> {
        val out = HashMap<String, ParaStyle>()
        val defaults = ParaStyle().apply { run.sizePt = 11f; after = 8f; line = 1.08f }
        val b = files["word/styles.xml"] ?: return out to defaults
        // fayl o'zi aytmagan bo'lsa Word qiymatlari: 10 pt, oraliqsiz
        defaults.run.sizePt = 10f; defaults.after = 0f; defaults.line = 0f
        val p = parser(b)
        val basedOn = HashMap<String, String>()
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG) continue
            when (p.name) {
                "w:docDefaults" -> p.children({ n ->
                    when (n) {
                        "w:rPrDefault" -> p.children({ m -> if (m == "w:rPr") p.readRunProps(defaults.run) else p.skipTag() })
                        "w:pPrDefault" -> p.children({ m -> if (m == "w:pPr") p.readParaProps(defaults, null, null) else p.skipTag() })
                        else -> p.skipTag()
                    }
                })
                "w:style" -> {
                    val id = p.a("w:styleId") ?: ""
                    val type = p.a("w:type")
                    val st = ParaStyle()
                    var nameV = ""
                    if (type == "paragraph" && p.a("w:default").let { it == "1" || it == "true" }) defaultPara = id
                    if (type == "table") {
                        val ts = TblStyle()
                        p.children({ n ->
                            when (n) {
                                "w:basedOn" -> { p.a("w:val")?.let { tblStyles[it] }?.let { b -> ts.b.putAll(b.b); ts.fill = b.fill; ts.bold = b.bold; ts.color = b.color; ts.ps = b.ps; ts.cond.putAll(b.cond) }; p.skipTag() }
                                "w:tblStylePr" -> { val k = p.a("w:type") ?: ""; val c = TblStyle(); p.children({ m -> p.readTblStylePart(c, m) }); ts.cond[k] = c }
                                else -> p.readTblStylePart(ts, n)
                            }
                        })
                        tblStyles[id] = ts
                        continue
                    }
                    p.children({ n ->
                        when (n) {
                            "w:name" -> { nameV = p.a("w:val") ?: ""; p.skipTag() }
                            "w:basedOn" -> { p.a("w:val")?.let { basedOn[id] = it }; p.skipTag() }
                            "w:pPr" -> p.readParaProps(st, null, null)
                            "w:rPr" -> p.readRunProps(st.run)
                            else -> p.skipTag()
                        }
                    })
                    if (type == "paragraph" || type == "character") {
                        val lower = nameV.lowercase()
                        if (st.heading == 0) {
                            if (lower == "title") st.heading = 1
                            else Regex("heading ?(\\d)").find(lower)?.let { st.heading = it.groupValues[1].toInt() }
                        }
                        st.id = id
                        out[id] = st
                    }
                }
            }
        }
        // meros (basedOn) — bo'sh qiymatlarni ota uslubdan to'ldirish
        fun resolveStyle(id: String, seen: MutableSet<String>): ParaStyle? {
            val st = out[id] ?: return null
            val parent = basedOn[id]?.takeIf { seen.add(it) }?.let { resolveStyle(it, seen) } ?: return st
            if (st.align == null) st.align = parent.align
            if (st.before < 0) st.before = parent.before
            if (st.after < 0) st.after = parent.after
            if (st.run.sizePt == 0f) st.run.sizePt = parent.run.sizePt
            if (st.run.color == null) st.run.color = parent.run.color
            if (st.run.font == null) st.run.font = parent.run.font
            if (!st.run.b) st.run.b = parent.run.b
            if (!st.run.i) st.run.i = parent.run.i
            if (st.heading == 0) st.heading = parent.heading
            if (st.numId == null) { st.numId = parent.numId; st.numLvl = parent.numLvl }
            if (st.tabs == null) st.tabs = parent.tabs
            if (st.line == 0f && st.linePt == 0f) { st.line = parent.line; st.linePt = parent.linePt; st.lineMin = parent.lineMin }
            if (!st.indSet) { st.indLeft = parent.indLeft; st.indFirst = parent.indFirst; st.indSet = parent.indSet; st.indRight = parent.indRight }
            if (st.bord == null) st.bord = parent.bord
            if (!st.ctx) st.ctx = parent.ctx
            if (st.shading == null) st.shading = parent.shading
            if (!st.kwn) st.kwn = parent.kwn
            return st
        }
        out.keys.toList().forEach { resolveStyle(it, mutableSetOf(it)) }
        return out to defaults
    }

    private class NumLvl { var fmt = "decimal"; var text = ""; var start = 1; var ind = false; var left = 0f; var first = 0f; var suff = "tab"; var lgl = false; var pStyle: String? = null; val run = RunStyle() }
    private class Num(val abs: String, val lv: Map<Int, NumLvl>, val restart: Map<Int, Int>)

    private fun docxNumbering(files: Map<String, ByteArray>): Map<String, Num> {
        val b = files["word/numbering.xml"] ?: return emptyMap()
        val abstract = HashMap<String, HashMap<Int, NumLvl>>()
        val styleOf = HashMap<String, String>(); val linkOf = HashMap<String, String>()
        val nums = LinkedHashMap<String, Num>()
        val p = parser(b)
        fun level(): NumLvl {
            val l = NumLvl()
            p.children({ m ->
                when (m) {
                    "w:numFmt" -> { l.fmt = p.a("w:val") ?: "bullet"; p.skipTag() }
                    "w:lvlText" -> { l.text = p.a("w:val") ?: ""; p.skipTag() }
                    "w:start" -> { l.start = p.a("w:val")?.toIntOrNull() ?: 1; p.skipTag() }
                    "w:suff" -> { l.suff = p.a("w:val") ?: "tab"; p.skipTag() }
                    "w:isLgl" -> { l.lgl = p.a("w:val").let { it == null || (it != "0" && it != "false") }; p.skipTag() }
                    "w:pStyle" -> { l.pStyle = p.a("w:val"); p.skipTag() }
                    "w:pPr" -> { val x = ParaStyle(); p.readParaProps(x, null, null); l.ind = x.indSet; l.left = x.indLeft; l.first = x.indFirst }
                    "w:rPr" -> p.readRunProps(l.run)
                    else -> p.skipTag()
                }
            })
            return l
        }
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG) continue
            when (p.name) {
                "w:abstractNum" -> {
                    val id = p.a("w:abstractNumId") ?: continue
                    val levels = HashMap<Int, NumLvl>()
                    p.children({ n ->
                        when (n) {
                            "w:lvl" -> { val k = p.a("w:ilvl")?.toIntOrNull() ?: 0; levels[k] = level() }
                            "w:styleLink" -> { p.a("w:val")?.let { styleOf[it] = id }; p.skipTag() }
                            "w:numStyleLink" -> { p.a("w:val")?.let { linkOf[id] = it }; p.skipTag() }
                            else -> p.skipTag()
                        }
                    })
                    abstract[id] = levels
                }
                "w:num" -> {
                    val id = p.a("w:numId") ?: continue
                    var abs = ""
                    val over = HashMap<Int, NumLvl>(); val restart = HashMap<Int, Int>()
                    p.children({ n ->
                        when (n) {
                            "w:abstractNumId" -> { abs = p.a("w:val") ?: ""; p.skipTag() }
                            "w:lvlOverride" -> {
                                val k = p.a("w:ilvl")?.toIntOrNull() ?: 0
                                p.children({ m -> when (m) { "w:startOverride" -> { p.a("w:val")?.toIntOrNull()?.let { restart[k] = it }; p.skipTag() }; "w:lvl" -> over[k] = level(); else -> p.skipTag() } })
                            }
                            else -> p.skipTag()
                        }
                    })
                    val real = linkOf[abs]?.let { styleOf[it] } ?: abs
                    nums[id] = Num(real, (abstract[real] ?: emptyMap<Int, NumLvl>()) + over, restart)
                }
            }
        }
        return nums
    }

    /** Uslubga bog'langan raqamlash (masalan "Heading 2" → 2-daraja) va uning xatboshisi. */
    private fun linkNumbering(styles: Map<String, ParaStyle>, nums: Map<String, Num>) {
        for ((id, st) in styles) {
            val n = nums[st.numId ?: continue] ?: continue
            n.lv.entries.firstOrNull { it.value.pStyle == id }?.let { st.numLvl = it.key }
            val l = n.lv[st.numLvl] ?: continue
            if (!st.indSet && l.ind) { st.indLeft = l.left; st.indFirst = l.first; st.indSet = true }
        }
    }

    private fun numText(v: Int, f: String): String = when (f) {
        "lowerLetter", "upperLetter" -> { val n = maxOf(1, v) - 1; val c = ((if (f[0] == 'l') 'a' else 'A') + n % 26).toString(); c.repeat(n / 26 + 1) }
        "lowerRoman" -> roman(maxOf(1, v)).lowercase()
        "upperRoman" -> roman(maxOf(1, v))
        "decimalZero" -> if (v < 10) "0$v" else "$v"
        "russianLower", "russianUpper" -> { val abc = "абвгдежзиклмнопрстуфхцчшщэюя"; val c = abc[(maxOf(1, v) - 1) % abc.length].toString(); if (f == "russianLower") c else c.uppercase() }
        "none" -> ""
        else -> "$v"
    }

    private fun bulletChar(t: String, font: String?): String {
        val c = t.firstOrNull() ?: return ""
        val sym = font == "Symbol" || font?.startsWith("Wingdings") == true || c.code in 0xF000..0xF0FF
        if (!sym) return if (c == 'o' && t.length == 1) "○" else t
        return when (c.code and 0xFF) {
            0xB7, 0x9F -> "•"; 0xA7 -> "▪"; 0xD8 -> "➢"; 0xFC -> "✓"; 0x76 -> "❖"; 0xA8, 0x6F, 0x71 -> "□"; 0x6E -> "■"; 0x6C -> "●"
            0x2D -> "–"; 0xE0, 0xF0 -> "→"; 0xFE -> "☑"; 0x2A -> "*"; else -> "•"
        }
    }

    fun docx(input: InputStream, title: String): String {
        val files = readZip(input)
        if (files.isEmpty() || files.containsKey("EncryptedPackage")) throw EncryptedException()
        val docPath = "word/document.xml"
        val xml = tagXml(files[docPath] ?: throw IllegalArgumentException("not docx"), DOCX_TAGS)
        part = "d"
        files.keys.firstOrNull { it.startsWith("word/theme/theme") }?.let { files[it] }?.let { b ->
            val t = String(b, Charsets.UTF_8)
            fun f(n: String) = Regex("<a:$n>\\s*<a:latin[^>]*typeface=\"([^\"]+)\"").find(t)?.groupValues?.get(1)
            majorFont = f("majorFont"); minorFont = f("minorFont")
        }
        val (styles, defaults) = docxStyles(files)
        charStyles = styles
        val nums = docxNumbering(files)
        linkNumbering(styles, nums)
        val d = Docx(files, rels(files, docPath), styles, defaults, nums)
        d.theme = if (files.keys.any { it.startsWith("word/theme/") }) themeColors(files, files.keys.first { it.startsWith("word/theme/theme") || it.startsWith("word/theme/") }) else schemeDefault
        val p = parser(xml)
        val body = StringBuilder()
        var last: Sect? = null
        sects.clear(); noteOrder.clear(); endOrder.clear()
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "w:body") last = docxBlocks(p, d, body)
        }
        sects += last ?: Sect()
        // kolontitullar: bo'limda ko'rsatilmagan bo'lsa oldingi bo'limdan meros
        for (i in 1 until sects.size) for ((k, v) in sects[i - 1].refs) sects[i].refs.putIfAbsent(k, v)
        val evenOdd = files["word/settings.xml"]?.let { Regex("<w:evenAndOddHeaders(?![^>]*w:val=\"(0|false)\")").containsMatchIn(String(it, Charsets.UTF_8)) } == true
        val hidden = StringBuilder()
        val done = HashMap<String, Int>()
        val secJson = sects.joinToString(",") { x ->
            val refs = x.refs.entries.mapNotNull { (k, rid) ->
                val path = d.rels[rid] ?: return@mapNotNull null
                val id = done.getOrPut(path) {
                    val html = try { hfHtml(files, path, d) } catch (_: Exception) { "" }
                    if (html.isEmpty()) -1 else { hidden.append("<div id=\"hf${done.size}\">$html</div>"); done.size }
                }
                // bo'sh birinchi-bet kolontituli ham ahamiyatli (standartini yashiradi)
                "\"$k\":$id"
            }.joinToString(",")
            "{\"w\":${fmt(x.w)},\"h\":${fmt(x.h)},\"mt\":${fmt(x.mt)},\"mr\":${fmt(x.mr)},\"mb\":${fmt(x.mb)},\"ml\":${fmt(x.ml)},\"hd\":${fmt(x.hd)},\"fd\":${fmt(x.fd)}," +
                "\"ty\":\"${if (x.type == "continuous") "c" else "n"}\",\"tp\":${if (x.titlePg) 1 else 0},\"cols\":${x.cols},\"gap\":${fmt(x.gap)},\"st\":${x.start},\"hf\":{$refs}}"
        }
        fun notes(file: String, tag: String, order: List<String>, attr: String) {
            if (order.isEmpty()) return
            val path = "word/$file"
            val np = parser(files[path] ?: return)
            val nd = Docx(files, rels(files, path), styles, defaults, d.nums).also { it.theme = d.theme }
            while (np.next() != XmlPullParser.END_DOCUMENT) {
                if (np.eventType != XmlPullParser.START_TAG || np.name != tag) continue
                val n = order.indexOf(np.a("w:id") ?: "")
                if (n < 0) { np.skipTag(); continue }
                val sb = StringBuilder()
                docxBlocks(np, nd, sb)
                hidden.append("<div class=\"note\" $attr=\"${n + 1}\">${noteNo(plainBlocks(sb.toString()), if (attr == "data-en") roman(n + 1).lowercase() else (n + 1).toString())}</div>")
            }
        }
        try { notes("footnotes.xml", "w:footnote", noteOrder, "data-note") } catch (_: Exception) {}
        try { notes("endnotes.xml", "w:endnote", endOrder, "data-en") } catch (_: Exception) {}
        val s0 = sects[0]
        val css = pageCss(s0.w, s0.h, "${fmt(s0.mt)}pt ${fmt(s0.mr)}pt ${fmt(s0.mb)}pt ${fmt(s0.ml)}pt", defaults.run.sizePt.takeIf { it > 0 } ?: 10f, "${lineK(defaults.run.font)}") + """
.page,.hf{${defaults.run.font?.let { "font-family:'${it.replace("'", "")}',sans-serif" } ?: ""}}
p{margin:0}
table.t{border-collapse:collapse;margin:0;max-width:100%}
table.t td{border:1px solid #999;padding:0 5.4pt;vertical-align:top}
table.t td.vmc{border-top:hidden!important}
"""
        val pg = "{\"eo\":${if (evenOdd) 1 else 0},\"s\":[$secJson]}"
        return page(title, css, "<div id=\"docwrap\"><div id=\"doc\"><div class=\"page\">$body</div></div></div><div id=\"hfs\">$hidden</div>", "", "docx", " data-pg='$pg'")
    }

    /** Izoh raqamini birinchi xatboshi ichiga qo'yadi. */
    private fun noteNo(html: String, no: String): String {
        val i = html.indexOf('>')
        return if (i < 0 || !html.startsWith("<div")) "<sup>$no</sup>$html" else html.substring(0, i + 1) + "<sup>$no</sup> " + html.substring(i + 1)
    }

    private var majorFont: String? = null
    private var minorFont: String? = null
    private val sects = ArrayList<Sect>()
    private val noteOrder = ArrayList<String>()
    private val endOrder = ArrayList<String>()

    /** Varaqli hujjatlar (DOCX, DOC, RTF, ODT, EPUB, TXT) uchun umumiy uslub. */
    private fun pageCss(w: Float, h: Float, pad: String, size: Float, line: String) = """
#docwrap{overflow:hidden}
#doc{padding:12px 12px 2px;box-sizing:border-box}
.page{background:#fff;width:${fmt(w)}pt;min-height:${fmt(h)}pt;margin:0 auto 16px;padding:$pad;
box-sizing:border-box;position:relative;box-shadow:0 2px 10px rgba(0,0,0,.18);font-size:${fmt(size)}pt;line-height:$line;overflow-wrap:break-word}
#hfs{display:none}
.hf{position:absolute;color:#333;-webkit-user-select:none;user-select:none}
.fnt{position:absolute;font-size:9pt;line-height:1.2;-webkit-user-select:none;user-select:none}
.fnt:before{content:'';display:block;width:33%;border-top:1px solid #555;margin-bottom:3pt}
.note{margin-bottom:2pt}.note sup,.fnr{line-height:0}
.tbx{display:inline-block;box-sizing:border-box;max-width:100%;padding:4pt 6pt;vertical-align:middle;text-indent:0;white-space:normal}
.cols>*{break-inside:avoid-column}
.tab.dot{border-bottom:1.5px dotted currentColor}
img,svg{max-width:100%;height:auto}
.pb{display:block;height:0;border-top:1px dashed #bbb;margin:10pt 0}
body:not(.mobile) .pb{border:none;margin:0}
body.mobile #doc{padding:0;width:auto!important;transform:none!important;margin:0!important}
body.mobile #docwrap{height:auto!important}
body.mobile .page{width:auto!important;min-height:100vh!important;padding:18px 18px 90px!important;margin:0;box-shadow:none;line-height:1.5}
body.mobile .page>p,body.mobile .page>li{line-height:1.5!important}
body.mobile .page>[style*=margin-left]{max-width:100%}
body.mobile .fnt{position:static;margin-top:18px}
body.mobile table.t td{min-width:52px}
"""

    /** w:body, w:hdr, w:ftr, w:footnote... ichidagi bloklar; oxirgi w:sectPr qaytadi. */
    private fun docxBlocks(p: XmlPullParser, d: Docx, out: StringBuilder): Sect? {
        var last: Sect? = null
        p.children({ n -> if (n == "w:sectPr") last = p.readSect() else docxBlock(n, p, d, out) })
        return last
    }

    private fun docxBlock(n: String, p: XmlPullParser, d: Docx, out: StringBuilder) {
        when (n) {
            "w:p" -> out.append(docxPara(p, d))
            "w:tbl" -> out.append(docxTable(p, d))
            "w:sdt" -> p.children({ c -> if (c == "w:sdtContent") docxBlocks(p, d, out) else p.skipTag() })
            "w:customXml", "w:smartTag", "w:ins", "w:moveTo" -> docxBlocks(p, d, out)
            "mc:AlternateContent" -> { var done = false; p.children({ c -> if (!done && (c == "mc:Choice" || c == "mc:Fallback")) { done = true; docxBlocks(p, d, out) } else p.skipTag() }) }
            "m:oMathPara", "m:oMath" -> out.append("<div style=\"text-align:center\">").append(math(p)).append("</div>")
            else -> p.skipTag()
        }
    }

    /** Word formulasi (OMML) → HTML. Joriy element ichidagilar o'qiladi. */
    private fun math(p: XmlPullParser): String {
        val sb = StringBuilder()
        /** Nomlangan bo'laklar (m:num, m:den, m:e, m:sup...) va xususiyatlar (chr, begChr...). */
        fun parts(): Pair<ArrayList<Pair<String, String>>, HashMap<String, String?>> {
            val l = ArrayList<Pair<String, String>>(); val pr = HashMap<String, String?>()
            p.children({ c -> if (c.endsWith("Pr")) p.children({ x -> pr[x] = p.a("m:val") ?: "1"; p.skipTag() }) else l += c to math(p) })
            return l to pr
        }
        fun List<Pair<String, String>>.g(n: String) = firstOrNull { it.first == n }?.second ?: ""
        fun off(v: String?) = v == "1" || v == "on" || v == "true"
        fun stack(top: String, mid: String, bot: String) =
            "<span style=\"display:inline-block;vertical-align:middle;text-align:center;line-height:1.15\">" + (if (top.isEmpty()) "" else "<span style=\"display:block;font-size:.7em\">$top</span>") +
                "<span style=\"display:block\">$mid</span>" + (if (bot.isEmpty()) "" else "<span style=\"display:block;font-size:.7em\">$bot</span>") + "</span>"
        p.children({ n ->
            when (n) {
                "m:r" -> {
                    var plain = false; var col: String? = null
                    p.children({ c ->
                        when (c) {
                            "a:rPr" -> p.children({ x -> if (x == "a:solidFill") col = p.readColor(mathTheme) else p.skipTag() })
                            "w:rPr" -> p.children({ x -> if (x == "w:color") col = p.a("w:val")?.takeIf { it.length == 6 }; p.skipTag() })
                            "m:rPr" -> p.children({ x -> if (x == "m:nor" || x == "m:sty" && p.a("m:val") == "p") plain = true; p.skipTag() })
                            "m:t", "w:t" -> { val t = StringBuilder(); p.children({ p.skipTag() }, { t.append(it) }); val x = esc(mathAlpha(t.toString())); sb.append((if (plain) x else "<i>$x</i>").let { h -> if (col != null) "<span style=\"color:#$col\">$h</span>" else h }) }
                            else -> p.skipTag()
                        }
                    })
                }
                "m:f" -> { val (l, pr) = parts()
                    if (pr["m:type"] == "lin" || pr["m:type"] == "skw") sb.append(l.g("m:num")).append("/").append(l.g("m:den"))
                    else sb.append("<span style=\"display:inline-block;vertical-align:middle;text-align:center;line-height:1.2;margin:0 2px\"><span style=\"display:block;padding:0 3px${if (pr["m:type"] == "noBar") "" else ";border-bottom:1px solid"}\">${l.g("m:num")}</span><span style=\"display:block;padding:0 3px\">${l.g("m:den")}</span></span>") }
                "m:sSup" -> { val (l, _) = parts(); sb.append(l.g("m:e")).append("<sup style=\"line-height:0\">${l.g("m:sup")}</sup>") }
                "m:sSub" -> { val (l, _) = parts(); sb.append(l.g("m:e")).append("<sub style=\"line-height:0\">${l.g("m:sub")}</sub>") }
                "m:sSubSup" -> { val (l, _) = parts(); sb.append(l.g("m:e")).append(stack(l.g("m:sup"), "", l.g("m:sub"))) }
                "m:sPre" -> { val (l, _) = parts(); sb.append(stack(l.g("m:sup"), "", l.g("m:sub"))).append(l.g("m:e")) }
                "m:rad" -> { val (l, pr) = parts(); val dg = l.g("m:deg")
                    sb.append(if (dg.isEmpty() || off(pr["m:degHide"])) "" else "<sup style=\"line-height:0;font-size:.6em\">$dg</sup>").append("√<span style=\"border-top:1px solid;padding:0 2px\">${l.g("m:e")}</span>") }
                "m:nary" -> { val (l, pr) = parts()
                    sb.append(stack(if (off(pr["m:supHide"])) "" else l.g("m:sup"), "<span style=\"font-size:1.5em;line-height:1\">${esc(pr["m:chr"] ?: "∫")}</span>", if (off(pr["m:subHide"])) "" else l.g("m:sub"))).append(l.g("m:e")) }
                "m:d" -> { val (l, pr) = parts()
                    sb.append(esc(pr["m:begChr"] ?: "(").ifBlank { "" }).append(l.filter { it.first == "m:e" }.joinToString(esc(pr["m:sepChr"] ?: "|")) { it.second }).append(esc(pr["m:endChr"] ?: ")").ifBlank { "" }) }
                "m:m" -> { sb.append("<span style=\"display:inline-table;vertical-align:middle\">")
                    p.children({ r -> if (r == "m:mr") { val (l, _) = parts(); sb.append("<span style=\"display:table-row\">"); l.forEach { sb.append("<span style=\"display:table-cell;padding:0 5px;text-align:center\">${it.second}</span>") }; sb.append("</span>") } else p.skipTag() })
                    sb.append("</span>") }
                "m:eqArr" -> { val (l, _) = parts(); sb.append("<span style=\"display:inline-block;vertical-align:middle\">" + l.joinToString("") { "<span style=\"display:block\">${it.second.replace("&amp;", "")}</span>" } + "</span>") }
                "m:func" -> { val (l, _) = parts(); sb.append(l.g("m:fName")).append(" ").append(l.g("m:e")) }
                "m:limLow" -> { val (l, _) = parts(); sb.append(stack("", l.g("m:e"), l.g("m:lim"))) }
                "m:limUpp" -> { val (l, _) = parts(); sb.append(stack(l.g("m:lim"), l.g("m:e"), "")) }
                "m:groupChr" -> { val (l, pr) = parts(); val ch = esc(pr["m:chr"] ?: "⏟"); sb.append(if (pr["m:pos"] == "top") stack(ch, l.g("m:e"), "") else stack("", l.g("m:e"), ch)) }
                "m:acc" -> { val (l, pr) = parts(); sb.append(l.g("m:e")).append(esc(pr["m:chr"] ?: "\u0302")) }
                "m:bar" -> { val (l, pr) = parts(); sb.append("<span style=\"border-${if (pr["m:pos"] == "top") "top" else "bottom"}:1px solid\">${l.g("m:e")}</span>") }
                else -> if (n.endsWith("Pr")) p.skipTag() else sb.append(math(p))
            }
        })
        return sb.toString()
    }

    /** 𝑥, 𝛽 kabi maxsus matematik harflar ko'p telefon shriftida yo'q — oddiy harfga (x, β) almashtiriladi. */
    private fun mathAlpha(t: String) = if (t.none { it == '\uD835' }) t else Regex("\uD835[\uDC00-\uDFFF]").replace(t) { java.text.Normalizer.normalize(it.value, java.text.Normalizer.Form.NFKC) }

    private fun mathObj(p: XmlPullParser): String {
        val id = p.eid(); val block = p.name == "m:oMathPara"
        val h = math(p)
        return "<span" + (id?.let { " data-r=\"$it\" data-obj=\"1\"" } ?: "") + " class=\"mth\" contenteditable=\"false\" style=\"font-family:'Cambria','Caladea',serif;${if (block) "display:block;text-align:center" else ""}\">$h</span>"
    }

    /** Paragraf ichidagi elementlar; to'ldiriladigan maydonlar (w:sdt) istalgancha ichma-ich bo'lishi mumkin. */
    private fun docxInline(n: String, p: XmlPullParser, d: Docx, base: RunStyle, out: StringBuilder, onRun: (() -> Unit) -> Unit = { it() }) {
        fun all() { p.children({ c -> docxInline(c, p, d, base, out, onRun) }) }
        when (n) {
            "w:r" -> onRun { out.append(docxRun(p, d, base)) }
            "w:sdt" -> p.children({ c -> if (c == "w:sdtContent") all() else p.skipTag() })
            "w:hyperlink" -> {
                val href = p.a("r:id")?.let { d.rels[it] }
                val anchor = p.a("w:anchor")
                val inner = StringBuilder()
                p.children({ c -> docxInline(c, p, d, base, inner) })
                out.append(if (href != null) "<a href=\"${esc(href)}\">$inner</a>" else if (anchor != null) "<a data-a=\"${esc(anchor)}\">$inner</a>" else inner)
            }
            "w:fldSimple" -> {
                val f = if (hfMode) pageField(p.a("w:instr") ?: "") else null
                if (f != null) { out.append(f); p.skipTag() } else all()
            }
            "w:ins", "w:smartTag", "w:customXml", "w:moveTo", "w:dir", "w:bdo" -> all()
            "m:oMath", "m:oMathPara" -> out.append(mathObj(p))
            "mc:AlternateContent" -> { var done = false; p.children({ c -> if (!done && (c == "mc:Choice" || c == "mc:Fallback")) { done = true; all() } else p.skipTag() }) }
            else -> p.skipTag()
        }
    }

    /** Bloklarni (p, h1..h6) oddiy div'ga aylantiradi — tahrir dvigateli ularni paragraf deb hisoblamasin. */
    private fun plainBlocks(h: String) = h.replace(Regex("<(/?)(?:p|h[1-6])(?=[ >])"), "<$1div").replace(Regex(" data-(?:p|r|tbl|tr|obj|brk|sect)=\"[^\"]*\""), "")

    private var hfMode = false

    private fun hfHtml(files: Map<String, ByteArray>, path: String, d: Docx): String {
        val p = parser(files[path] ?: return "")
        val hd = Docx(files, rels(files, path), d.styles, d.defaults, d.nums).also { it.theme = d.theme }
        val sb = StringBuilder()
        hfMode = true
        try {
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG && (p.name == "w:hdr" || p.name == "w:ftr")) docxBlocks(p, hd, sb)
            }
        } finally { hfMode = false; fldSkip = false; fldInstr.setLength(0); fldOn = false }
        val h = plainBlocks(sb.toString())
        return if (h.replace(Regex("<(?!img|svg|span class=\"f)[^>]*>"), "").isBlank()) "" else h
    }

    // kolontituldagi maydonlar (PAGE, NUMPAGES) — sahifalashda to'ldiriladi
    private val fldInstr = StringBuilder()
    private var fldOn = false
    private var fldSkip = false
    private fun pageField(instr: String): String? {
        val t = instr.trim().uppercase()
        return when {
            t.startsWith("PAGE") && !t.startsWith("PAGEREF") -> "<span class=\"fpg\"></span>"
            t.startsWith("NUMPAGES") || t.startsWith("SECTIONPAGES") -> "<span class=\"fnp\"></span>"
            else -> null
        }
    }

    private var pageBreakFlag = false

    private fun docxPara(p: XmlPullParser, d: Docx): String {
        val pid = p.eid()
        val ps = (d.cellBase ?: d.defaults).copy()
        defaultPara?.let { d.styles[it] }?.let { applyStyle(ps, it, d.cellBase ?: d.defaults) }
        val num = arrayOf<String?>(null, null)
        val content = StringBuilder()
        var brk: String? = null
        val marks = ArrayList<String>()
        val (outSize, outFont) = d.maxSize to d.runFont
        d.maxSize = 0f; d.runFont = null
        p.children({ n ->
            when (n) {
                "w:bookmarkStart" -> { p.a("w:name")?.let { if (it != "_GoBack") marks += it }; p.skipTag() }
                "w:pPr" -> p.readParaProps(ps, d, num)
                else -> docxInline(n, p, d, ps.run, content) { run ->
                    val before = content.length
                    pageBreakFlag = false
                    run()
                    if (pageBreakFlag && brk == null) brk = if (before == 0) "before" else "after"
                }
            }
        })
        val css = StringBuilder()
        ps.align?.let { css.append("text-align:$it;") }
        val empty = content.isEmpty()
        // satr balandligi matnning haqiqiy o'lchamidan (Word kabi): paragraf uslubi kattaroq bo'lsa ham
        val pr = (if (empty) ps.mark else null) ?: ps.run
        val baseSize = d.defaults.run.sizePt.takeIf { it > 0 } ?: 10f
        val prSize = pr.sizePt.takeIf { it > 0 } ?: baseSize
        val lineSize = if (empty || d.maxSize == 0f) prSize else d.maxSize
        val lineFont = (if (empty) null else d.runFont) ?: pr.font ?: d.defaults.run.font
        d.maxSize = outSize; d.runFont = outFont
        var before = maxOf(0f, ps.before); val after = maxOf(0f, ps.after)
        if (ps.ctx && ps.id == d.prevStyle && d.prevStyle != null) before = -d.prevAfter
        d.prevStyle = if (ps.ctx) ps.id else null; d.prevAfter = after
        css.append("margin-top:${fmt(before)}pt;margin-bottom:${fmt(after)}pt;")
        val numId = num[0] ?: ps.numId
        val lvl = num[1]?.toIntOrNull() ?: ps.numLvl
        val nd = numId?.let { d.nums[it] }
        val nl = nd?.lv?.get(lvl)
        val left = ps.indLeft
        val first = ps.indFirst
        if (left != 0f) css.append("margin-left:${fmt(left)}pt;")
        if (ps.indRight != 0f) css.append("margin-right:${fmt(ps.indRight)}pt;")
        if (first != 0f) css.append("text-indent:${fmt(first)}pt;")
        val lk = lineK(lineFont)
        val natural = lineSize * lk
        if (ps.linePt > 0f && (!ps.lineMin || ps.linePt > natural)) css.append("line-height:${fmt(ps.linePt)}pt;")
        else if (ps.linePt > 0f || ps.line > 0f || lk != lineK(d.defaults.run.font)) css.append("line-height:${((if (ps.line > 0f) ps.line else 1f) * lk * 1000).roundToInt() / 1000f};")
        ps.shading?.let { css.append("background:$it;") }
        ps.bord?.forEach { (k, v) -> val sd = when (k) { 't' -> "top"; 'b' -> "bottom"; 'l' -> "left"; 'r' -> "right"; else -> null }; if (sd != null) css.append("border-$sd:$v;padding-$sd:${if (k == 't' || k == 'b') 1 else 4}pt;") }
        val runCss = pr.css() + if (lineSize < prSize) "font-size:${fmt(lineSize)}pt;" else ""
        // ro'yxat belgisi: fayldagi raqamlash (ko'p darajali "1.2.3", boshlanish qiymati, belgi turi)
        var prefix = ""
        var olist: String? = null
        if (numId != null && nd != null) {
            val cnt = d.counters.getOrPut(nd.abs) { IntArray(10) { Int.MIN_VALUE } }
            nd.restart.forEach { (k, v) -> if (k in 0..8 && d.numSeen.add("$numId/$k")) cnt[k] = v - 1 }
            val l = nl ?: NumLvl().also { it.fmt = "bullet"; it.text = "•" }
            val k = lvl.coerceIn(0, 8)
            cnt[k] = if (cnt[k] == Int.MIN_VALUE) l.start else cnt[k] + 1
            for (i in k + 1 until cnt.size) cnt[i] = Int.MIN_VALUE
            val bullet = l.fmt == "bullet"
            val txt = if (bullet) bulletChar(l.text, l.run.font) else Regex("%(\\d)").replace(l.text) { m ->
                val x = m.groupValues[1].toInt() - 1
                val xl = nd.lv[x]
                numText(cnt[x].takeIf { it != Int.MIN_VALUE } ?: xl?.start ?: 1, if (l.lgl) "decimal" else xl?.fmt ?: "decimal")
            }
            olist = if (bullet || l.fmt == "none") "bullet" else "number"
            if (txt.isNotEmpty()) {
                val m = (ps.mark ?: ps.run).copy().also { it.u = false; it.bg = null; it.hide = false }
                if (l.run.b) m.b = true; if (l.run.i) m.i = true; if (l.run.sizePt > 0) m.sizePt = l.run.sizePt; l.run.color?.let { m.color = it }
                if (!bullet) l.run.font?.let { m.font = it } else m.font = null
                if (lineSize < prSize && m.sizePt <= 0f) m.sizePt = prSize
                val w = when (l.suff) { "nothing" -> "0"; "space" -> "0;padding-right:3pt"; else -> if (first < 0) "${fmt(-first)}pt" else "${fmt(maxOf(12f, lineSize * 1.4f))}pt;padding-right:6pt" }
                prefix = "<span class=\"bul\" contenteditable=\"false\" style=\"display:inline-block;text-indent:0;min-width:$w;box-sizing:border-box;${m.css()}\">${esc(txt)}</span>"
            }
        }
        val body = if (content.isEmpty()) "<br>" else content.toString()
        val tag = if (ps.heading in 1..6) "h${ps.heading}" else "p"
        val headingCss = if (ps.heading in 1..6) "font-weight:normal;" else ""
        if (ps.pbb) brk = "before"
        var sectAttr = ""
        if (ps.sect && tableDepth == 0 && !hfMode && pid != null) { sects += ps.sectInfo ?: Sect(); sectAttr = " data-sect=\"${sects.size - 1}\"" }
        if (marks.isNotEmpty()) sectAttr += " data-bm=\" ${esc(marks.joinToString(" "))} \""
        if (ps.kwn) sectAttr += " data-kwn=\"1\""
        if (ps.tabs != null && content.contains("class=\"tab\"")) sectAttr += " data-ts=\"${ps.tabs}\""
        val attrs = sectAttr + (pid?.let { " data-p=\"$it\"" } ?: "") + (brk?.let { " data-brk=\"$it\"" } ?: "") + (olist?.let { " data-olist=\"$it\"" } ?: "")
        return "<$tag$attrs style=\"$css$headingCss$runCss\">$prefix$body</$tag>"
    }

    private fun roman(n: Int): String {
        val v = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
        val s = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
        var x = n; val sb = StringBuilder()
        for (i in v.indices) while (x >= v[i]) { sb.append(s[i]); x -= v[i] }
        return sb.toString()
    }

    private fun docxRun(p: XmlPullParser, d: Docx, base: RunStyle): String {
        val rid = p.eid()
        val rs = base.copy()
        // paragraf uslubidagi run xususiyatlari allaqachon <p> da; bu yerda faqat farqlar
        val inherited = base.css()
        val sb = StringBuilder()
        // obj — matndan boshqa narsa (rasm, maydon, izoh belgisi...): tahrirda bir butun saqlanadi
        var obj = false
        p.children({ n ->
            when (n) {
                "w:rPr" -> p.readRunProps(rs)
                "w:fldChar" -> {
                    obj = true
                    if (hfMode) when (p.a("w:fldCharType")) {
                        "begin" -> { fldInstr.setLength(0); fldOn = true }
                        "separate" -> { fldOn = false; pageField(fldInstr.toString())?.let { sb.append(it); fldSkip = true } }
                        "end" -> { if (fldOn) pageField(fldInstr.toString())?.let { sb.append(it) }; fldOn = false; fldSkip = false }
                    }
                    p.skipTag()
                }
                "w:instrText" -> { obj = true; if (hfMode) p.children({ p.skipTag() }, { fldInstr.append(it) }) else p.skipTag() }
                "w:footnoteReference" -> {
                    val id = p.a("w:id") ?: ""
                    if (id !in noteOrder) noteOrder += id
                    val k = noteOrder.indexOf(id) + 1
                    sb.append("<span class=\"fnr\" data-fn=\"$k\">$k</span>"); obj = true; p.skipTag()
                }
                "w:endnoteReference" -> {
                    val id = p.a("w:id") ?: ""
                    if (id !in endOrder) endOrder += id
                    sb.append(roman(endOrder.indexOf(id) + 1).lowercase()); obj = true; p.skipTag()
                }
                "w:t" -> if (fldSkip) p.skipTag() else {
                    val t = StringBuilder()
                    p.children({ p.skipTag() }, { t.append(it) })
                    sb.append(esc(t.toString()).replace("  ", " &nbsp;"))
                }
                "w:tab", "w:ptab" -> { sb.append("<span class=\"tab\" contenteditable=\"false\" style=\"display:inline-block;width:36pt\"></span>"); p.skipTag() }
                "w:br" -> {
                    if (p.a("w:type") == "page" || p.a("w:type") == "column") { sb.append("<span class=\"pb\"></span>"); obj = true; pageBreakFlag = true }
                    else sb.append("<br>")
                    p.skipTag()
                }
                "w:cr" -> { sb.append("<br>"); p.skipTag() }
                "w:noBreakHyphen" -> { sb.append("&#8209;"); p.skipTag() }
                "w:softHyphen", "w:lastRenderedPageBreak", "w:proofErr" -> p.skipTag()
                "w:sym" -> { p.a("w:char")?.toIntOrNull(16)?.let { sb.append("&#$it;") }; obj = true; p.skipTag() }
                "w:ruby" -> {
                    obj = true
                    p.children({ c -> if (c == "w:rubyBase" || c == "w:rt") { if (c == "w:rt") sb.append("<sup style=\"line-height:0\">"); p.children({ x -> docxInline(x, p, d, base, sb) }); if (c == "w:rt") sb.append("</sup>") } else p.skipTag() })
                }
                "w:drawing", "w:pict", "mc:AlternateContent", "w:object" -> { sb.append(docxDrawing(p, d)); obj = true }
                else -> { obj = true; p.skipTag() }
            }
        })
        if (sb.isNotEmpty() && !rs.hide) { d.maxSize = maxOf(d.maxSize, rs.sizePt.takeIf { it > 0 } ?: d.defaults.run.sizePt); d.runFont = rs.font ?: d.runFont }
        val css = rs.css() + (if (base.b && !rs.b) "font-weight:normal;" else "") + (if (base.i && !rs.i) "font-style:normal;" else "")
        val st = if (css == inherited) "" else " style=\"$css\""
        if (rid == null) return if (sb.isEmpty()) "" else if (st.isEmpty()) sb.toString() else "<span$st>$sb</span>"
        return if (obj) "<span data-r=\"$rid\" data-obj=\"1\" contenteditable=\"false\"$st>$sb</span>"
        else "<span data-r=\"$rid\"$st>$sb</span>"
    }

    /** Rasm: a:blip r:embed (DrawingML) yoki v:imagedata r:id (VML); o'lcham wp:extent dan. */
    private fun docxDrawing(p: XmlPullParser, d: Docx): String {
        var rid: String? = null
        var cx = 0f
        var cy = 0f
        var chart: String? = null
        val box = StringBuilder()
        var hasBox = false
        var boxFill: String? = null
        var boxLine: String? = null
        var inBox = false
        val depth = p.depth
        while (true) {
            val ev = p.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            if (ev == XmlPullParser.END_TAG && p.depth == depth) break
            if (ev != XmlPullParser.START_TAG) continue
            when (p.name) {
                "mc:Fallback" -> if (rid != null || hasBox || chart != null) p.skipTag()
                "wp:extent" -> if (cx == 0f) { cx = (p.a("cx")?.toFloatOrNull() ?: 0f) / 12700f; cy = (p.a("cy")?.toFloatOrNull() ?: 0f) / 12700f }
                "a:blip" -> if (rid == null) rid = p.a("r:embed") ?: p.a("r:link")
                "v:imagedata" -> if (rid == null) rid = p.a("r:id")
                "c:chart" -> if (chart == null) chart = p.a("r:id")
                "wps:wsp" -> inBox = true
                "wps:spPr" -> if (!hasBox) p.children({ c ->
                    when (c) {
                        "a:solidFill" -> boxFill = p.readColor(d.theme)
                        "a:ln" -> p.children({ l -> if (l == "a:solidFill") boxLine = p.readColor(d.theme) else p.skipTag() })
                        else -> p.skipTag()
                    }
                })
                "v:shape", "v:rect", "v:roundrect" -> {
                    inBox = true
                    if (cx == 0f) p.a("style")?.let { st ->
                        Regex("(?:^|;)\\s*width:([\\d.]+)pt").find(st)?.let { cx = it.groupValues[1].toFloatOrNull() ?: 0f }
                        Regex("(?:^|;)\\s*height:([\\d.]+)pt").find(st)?.let { cy = it.groupValues[1].toFloatOrNull() ?: 0f }
                    }
                }
                "w:txbxContent" -> {
                    // matn qutisi: matni ko'rinadi, tahrirda bir butun obyekt sifatida saqlanadi
                    val inner = StringBuilder()
                    docxBlocks(p, d, inner)
                    box.append(
                        plainBlocks(inner.toString()).replace("</tr>", "<br></tr>").replace(Regex("<(/?)(?:div|table|tr)(?=[ >])"), "<$1span").replace(Regex("<(/?)td(?=[ >])"), "<$1i")
                            .replace("<span style=\"", "<span style=\"display:block;").replace("<span class=\"t\"", "<span style=\"display:block\"").replace("<i style=\"", "<i style=\"font-style:normal;display:inline-block;padding:0 6pt 0 0;")
                    )
                    hasBox = true
                }
            }
        }
        val w = if (cx > 0) "width:${fmt(cx)}pt;" else ""
        val sb = StringBuilder()
        chart?.let { c -> d.rels[c]?.let { d.files[it] }?.let { b -> try { sb.append(ChartSvg.render(b, cx, cy, d.theme)) } catch (_: Exception) {} } }
        image(d.files, rid?.let { d.rels[it] })?.let { sb.append("<img src=\"$it\" style=\"$w max-width:100%;height:auto;vertical-align:middle\">") }
        if (hasBox && box.contains(Regex(">[^<\\s]"))) {
            sb.append("<span class=\"tbx\" style=\"$w${boxFill?.let { "background:#$it;" } ?: ""}${boxLine?.let { "border:1px solid #$it;" } ?: ""}\">$box</span>")
        }
        @Suppress("UNUSED_VARIABLE") val used = inBox
        return sb.toString()
    }

    private var tableDepth = 0

    private fun docxTable(p: XmlPullParser, d: Docx): String {
        if (tableDepth > 8) { p.skipTag(); return "" }
        tableDepth++
        try { return docxTableInner(p, d) } finally { tableDepth-- }
    }

    private class TCell(val span: Int, val merge: String?, val fill: String?, val va: String?, val width: Float, val b: Map<Char, String>, val html: String)
    private class TRow(val attrs: String, val cells: ArrayList<TCell>)

    private fun docxTableInner(p: XmlPullParser, d: Docx): String {
        val tid = p.eid()
        val rows = ArrayList<TRow>()
        val own = HashMap<Char, String>()
        var style: TblStyle? = null
        var jc = ""
        var firstRow = true; var lastRow = false; var firstCol = true; var lastCol = false; var band = true
        var pad: String? = null
        val oldBase = d.cellBase
        d.prevStyle = null
        fun tr() {
            var trAttr = p.eid()?.let { " data-tr=\"$it\"" } ?: ""
            val cells = ArrayList<TCell>()
            fun tcs() { p.children({ c ->
                when (c) {
                    "w:sdt" -> p.children({ x -> if (x == "w:sdtContent") tcs() else p.skipTag() })
                    "w:customXml", "w:ins" -> tcs()
                    "w:trPr" -> p.children({ x ->
                        when (x) {
                            "w:tblHeader" -> trAttr += " data-th=\"1\""
                            "w:trHeight" -> p.a("w:val")?.toFloatOrNull()?.let { h -> trAttr += " style=\"height:${fmt(h / 20f)}pt\"" }
                        }
                        p.skipTag()
                    })
                    "w:tc" -> {
                        var span = 1
                        var merge: String? = null
                        var fill: String? = null
                        var va: String? = null
                        var width = 0f
                        val cb = HashMap<Char, String>()
                        val cell = StringBuilder()
                        d.prevStyle = null
                        p.children({ cc ->
                            when (cc) {
                                "w:tcPr" -> p.children({ x ->
                                    if (x == "w:tcBorders") p.readBorders(cb) else {
                                        when (x) {
                                            "w:gridSpan" -> span = p.a("w:val")?.toIntOrNull() ?: 1
                                            "w:vMerge" -> merge = p.a("w:val") ?: "continue"
                                            "w:shd" -> fill = p.a("w:fill")?.takeIf { it.length == 6 && it != "auto" }
                                            "w:vAlign" -> va = when (p.a("w:val")) { "center" -> "middle"; "bottom" -> "bottom"; else -> null }
                                            "w:tcW" -> if (p.a("w:type") == "dxa") width = (p.a("w:w")?.toFloatOrNull() ?: 0f) / 20f
                                        }
                                        p.skipTag()
                                    }
                                })
                                else -> docxBlock(cc, p, d, cell)
                            }
                        })
                        cells += TCell(span, merge, fill, va, width, cb, cell.toString())
                    }
                    else -> p.skipTag()
                }
            }) }
            tcs()
            rows += TRow(trAttr, cells)
        }
        fun trs() { p.children({ y ->
            when (y) {
                "w:tr" -> tr()
                "w:sdt" -> p.children({ x -> if (x == "w:sdtContent") trs() else p.skipTag() })
                "w:customXml", "w:ins" -> trs()
                else -> p.skipTag()
            }
        }) }
        try {
            p.children({ n ->
                when (n) {
                    "w:tblPr" -> p.children({ c ->
                        when (c) {
                            "w:tblStyle" -> {
                                style = tblStyles[p.a("w:val") ?: ""]
                                style?.ps?.let { x -> d.cellBase = d.defaults.copy().also { b -> if (x.before >= 0) b.before = x.before; if (x.after >= 0) b.after = x.after; if (x.line > 0) b.line = x.line; if (x.align != null) b.align = x.align } }
                                p.skipTag()
                            }
                            "w:tblBorders" -> p.readBorders(own)
                            "w:jc" -> { when (p.a("w:val")) { "center" -> jc = "margin-left:auto;margin-right:auto;"; "right", "end" -> jc = "margin-left:auto;" }; p.skipTag() }
                            "w:tblCellMar" -> {
                                val m = HashMap<String, Float>()
                                p.children({ x -> p.a("w:w")?.toFloatOrNull()?.let { m[x] = it / 20f }; p.skipTag() })
                                pad = "${fmt(m["w:top"] ?: 0f)}pt ${fmt(m["w:right"] ?: m["w:end"] ?: 5.4f)}pt ${fmt(m["w:bottom"] ?: 0f)}pt ${fmt(m["w:left"] ?: m["w:start"] ?: 5.4f)}pt"
                            }
                            "w:tblLook" -> {
                                val v = p.a("w:val")?.toIntOrNull(16)
                                fun on(name: String, bit: Int, def: Boolean) = p.a(name)?.let { it == "1" || it == "true" } ?: v?.let { it and bit != 0 } ?: def
                                firstRow = on("w:firstRow", 0x20, true); lastRow = on("w:lastRow", 0x40, false)
                                firstCol = on("w:firstColumn", 0x80, true); lastCol = on("w:lastColumn", 0x100, false); band = !on("w:noHBand", 0x200, false)
                                p.skipTag()
                            }
                            else -> p.skipTag()
                        }
                    })
                    "w:tr" -> tr()
                    "w:sdt" -> p.children({ x -> if (x == "w:sdtContent") trs() else p.skipTag() })
                    "w:customXml", "w:ins" -> trs()
                    else -> p.skipTag()
                }
            })
        } finally { d.cellBase = oldBase }
        val st = style
        val tb = HashMap<Char, String>().apply { st?.let { putAll(it.b) }; putAll(own) }
        val sb = StringBuilder("<div style=\"overflow-x:auto\"><table class=\"t\"" + (tid?.let { " data-tbl=\"$it\"" } ?: "") + (if (jc.isEmpty()) "" else " style=\"$jc\"") + ">")
        rows.forEachIndexed { ri, r ->
            sb.append("<tr${r.attrs}>")
            r.cells.forEachIndexed { ci, c ->
                val css = StringBuilder()
                // shartli formatlar: umumiy → chiziqli qator → ustun → sarlavha/oxirgi qator
                val conds = if (st == null) emptyList() else listOfNotNull(
                    if (band) st.cond[if ((ri - (if (firstRow) 1 else 0)) % 2 == 0) "band1Horz" else "band2Horz"].takeIf { !(firstRow && ri == 0) } else null,
                    if (firstCol && ci == 0) st.cond["firstCol"] else null,
                    if (lastCol && ci == r.cells.size - 1) st.cond["lastCol"] else null,
                    if (lastRow && ri == rows.size - 1 && ri > 0) st.cond["lastRow"] else null,
                    if (firstRow && ri == 0) st.cond["firstRow"] else null,
                )
                fun side(k: Char): String {
                    c.b[k]?.let { return it }
                    val outer = when (k) { 't' -> ri == 0; 'b' -> ri == rows.size - 1; 'l' -> ci == 0; else -> ci == r.cells.size - 1 }
                    for (x in conds.asReversed()) (x.b[k] ?: if (!outer) x.b[if (k == 't' || k == 'b') 'h' else 'v'] else null)?.let { return it }
                    return (if (outer) tb[k] else tb[if (k == 't' || k == 'b') 'h' else 'v']) ?: "none"
                }
                val (t, rt, b) = Triple(side('t'), side('r'), side('b')); val l = side('l')
                if (t == rt && t == b && t == l) css.append("border:$t;") else css.append("border-top:$t;border-right:$rt;border-bottom:$b;border-left:$l;")
                pad?.let { css.append("padding:$it;") }
                (c.fill ?: conds.lastOrNull { it.fill != null }?.fill ?: st?.fill)?.let { css.append("background:#$it;") }
                if (conds.any { it.bold } || st?.bold == true) css.append("font-weight:bold;")
                (conds.lastOrNull { it.color != null }?.color ?: st?.color)?.let { css.append("color:#$it;") }
                val sp = if (c.span > 1) " colspan=\"${c.span}\"" else ""
                if (c.merge == "continue") sb.append("<td class=\"vmc\"$sp style=\"$css\"></td>")
                else {
                    if (c.width > 0) css.append("width:${fmt(c.width)}pt;")
                    c.va?.let { css.append("vertical-align:$it;") }
                    sb.append("<td$sp style=\"$css\">${c.html}</td>")
                }
            }
            sb.append("</tr>")
        }
        return sb.append("</table></div>").toString()
    }

    // ---------------------------------------------------------------- XLSX

    private class CellXf(val font: Int, val fill: Int, val numFmt: Int, val hAlign: String?, val wrap: Boolean, val border: Int, val vAlign: String?, val indent: Int)
    /** Katak chegaralari: chap, o'ng, yuqori, past — CSS ("1px solid #000") yoki null. */
    private class XBorder(val l: String?, val r: String?, val t: String?, val b: String?) { val any get() = l != null || r != null || t != null || b != null }

    private val indexedColors = listOf(
        "000000", "FFFFFF", "FF0000", "00FF00", "0000FF", "FFFF00", "FF00FF", "00FFFF", "000000", "FFFFFF", "FF0000", "00FF00", "0000FF", "FFFF00", "FF00FF", "00FFFF",
        "800000", "008000", "000080", "808000", "800080", "008080", "C0C0C0", "808080", "9999FF", "993366", "FFFFCC", "CCFFFF", "660066", "FF8080", "0066CC", "CCCCFF",
        "000080", "FF00FF", "FFFF00", "00FFFF", "800080", "800000", "008080", "0000FF", "00CCFF", "CCFFFF", "CCFFCC", "FFFF99", "99CCFF", "FF99CC", "CC99FF", "FFCC99",
        "3366FF", "33CCCC", "99CC00", "FFCC00", "FF9900", "FF6600", "666699", "969696", "003366", "339966", "003300", "333300", "993300", "993366", "333399", "333333",
    )
    private val themeOrder = listOf("lt1", "dk1", "lt2", "dk2", "accent1", "accent2", "accent3", "accent4", "accent5", "accent6", "hlink", "folHlink")

    /** Excel rangi: rgb, theme+tint yoki indexed. */
    private fun XmlPullParser.xlColor(theme: Map<String, String>): String? {
        val base = a("rgb")?.takeLast(6) ?: a("theme")?.toIntOrNull()?.let { theme[themeOrder.getOrNull(it) ?: ""] }
            ?: a("indexed")?.toIntOrNull()?.let { indexedColors.getOrNull(it) } ?: return null
        val t = a("tint")?.toFloatOrNull() ?: return base
        if (t == 0f || base.length != 6) return base
        val v = base.toIntOrNull(16) ?: return base
        val rgb = floatArrayOf((v shr 16 and 255) / 255f, (v shr 8 and 255) / 255f, (v and 255) / 255f)
        val mx = rgb.max(); val mn = rgb.min()
        val l = (mx + mn) / 2
        val sat = if (mx == mn) 0f else if (l > .5f) (mx - mn) / (2 - mx - mn) else (mx - mn) / (mx + mn)
        val h = if (mx == mn) 0f else when (mx) { rgb[0] -> ((rgb[1] - rgb[2]) / (mx - mn) + 6) % 6; rgb[1] -> (rgb[2] - rgb[0]) / (mx - mn) + 2; else -> (rgb[0] - rgb[1]) / (mx - mn) + 4 } / 6
        val nl = if (t < 0) l * (1 + t) else l * (1 - t) + t
        val q = if (nl < .5f) nl * (1 + sat) else nl + sat - nl * sat
        val pp = 2 * nl - q
        fun ch(x0: Float): Int {
            val x = (x0 + 1) % 1
            val c = if (x < 1 / 6f) pp + (q - pp) * 6 * x else if (x < .5f) q else if (x < 2 / 3f) pp + (q - pp) * (2 / 3f - x) * 6 else pp
            return (c * 255).roundToInt().coerceIn(0, 255)
        }
        return String.format("%02X%02X%02X", ch(h + 1 / 3f), ch(h), ch(h - 1 / 3f))
    }
    private class XFont(val b: Boolean, val i: Boolean, val u: Boolean, val size: Float, val color: String?)

    fun xlsx(input: InputStream, title: String): String {
        val files = readZip(input)
        val shared = ArrayList<String>()
        files["xl/sharedStrings.xml"]?.let { b ->
            val p = parser(b)
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG && p.name == "si") {
                    val sb = StringBuilder()
                    var inT = false
                    p.children({ n ->
                        when (n) {
                            "t" -> { p.children({ p.skipTag() }, { sb.append(it) }) }
                            "r" -> p.children({ m -> if (m == "t") p.children({ p.skipTag() }, { sb.append(it) }) else p.skipTag() })
                            else -> p.skipTag()
                        }
                    })
                    @Suppress("UNUSED_VARIABLE") val x = inT
                    shared += sb.toString()
                }
            }
        }
        // uslublar
        val fonts = ArrayList<XFont>()
        val fills = ArrayList<String?>()
        val borders = ArrayList<XBorder>()
        val xfs = ArrayList<CellXf>()
        val theme = files.keys.firstOrNull { it.startsWith("xl/theme/theme") }?.let { themeColors(files, it) } ?: schemeDefault
        val customFmt = HashMap<Int, String>()
        files["xl/styles.xml"]?.let { b ->
            val p = parser(b)
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType != XmlPullParser.START_TAG) continue
                when (p.name) {
                    "numFmt" -> { p.a("numFmtId")?.toIntOrNull()?.let { p.a("formatCode")?.takeIf { c -> c.isNotBlank() }?.let { c -> customFmt[it] = c } } }
                    "fonts" -> p.children({ n ->
                        if (n == "font") {
                            var bb = false; var ii = false; var uu = false; var sz = 11f; var col: String? = null
                            p.children({ m ->
                                when (m) {
                                    "b" -> bb = p.a("val") != "0"
                                    "i" -> ii = p.a("val") != "0"
                                    "u" -> uu = p.a("val") != "none"
                                    "sz" -> sz = p.a("val")?.toFloatOrNull() ?: 11f
                                    "color" -> col = p.xlColor(theme)
                                }
                                p.skipTag()
                            })
                            fonts += XFont(bb, ii, uu, sz, col)
                        } else p.skipTag()
                    })
                    "fills" -> p.children({ n ->
                        if (n == "fill") {
                            var c: String? = null
                            p.children({ m ->
                                if (m == "patternFill") {
                                    val solid = p.a("patternType") == "solid"
                                    p.children({ x -> if (x == "fgColor" && solid) c = p.xlColor(theme); p.skipTag() })
                                } else p.skipTag()
                            })
                            fills += c
                        } else p.skipTag()
                    })
                    "borders" -> p.children({ n ->
                        if (n == "border") {
                            val sd = HashMap<String, String>()
                            p.children({ m ->
                                val st = p.a("style")
                                if (st != null && st != "none") {
                                    var c = "000000"
                                    p.children({ x -> if (x == "color") p.xlColor(theme)?.let { c = it }; p.skipTag() })
                                    sd[m] = when (st) { "medium", "mediumDashed", "mediumDashDot" -> "2px"; "thick" -> "3px"; "double" -> "3px"; else -> "1px" } + " " +
                                        when { st == "double" -> "double"; st.contains("ash") -> "dashed"; st == "dotted" || st == "hair" -> "dotted"; else -> "solid" } + " #" + c
                                } else p.skipTag()
                            })
                            borders += XBorder(sd["left"] ?: sd["start"], sd["right"] ?: sd["end"], sd["top"], sd["bottom"])
                        } else p.skipTag()
                    })
                    "cellXfs" -> p.children({ n ->
                        if (n == "xf") {
                            val f = p.a("fontId")?.toIntOrNull() ?: 0
                            val fi = p.a("fillId")?.toIntOrNull() ?: 0
                            val nf = p.a("numFmtId")?.toIntOrNull() ?: 0
                            val bo = p.a("borderId")?.toIntOrNull() ?: 0
                            var h: String? = null
                            var wrap = false
                            var va: String? = null
                            var ind = 0
                            p.children({ m -> if (m == "alignment") { h = p.a("horizontal"); wrap = p.a("wrapText") == "1"; va = p.a("vertical"); ind = p.a("indent")?.toIntOrNull() ?: 0 }; p.skipTag() })
                            xfs += CellXf(f, fi, nf, h, wrap, bo, va, ind)
                        } else p.skipTag()
                    })
                }
            }
        }
        // varaqlar
        val wbRels = rels(files, "xl/workbook.xml")
        val sheets = ArrayList<Pair<String, String>>()
        val printArea = HashMap<Int, String>()
        val printTitles = HashMap<Int, String>()
        var sheetNo = -1
        val order = HashMap<Int, Int>() // varaqning kitobdagi tartibi → ko'rsatiladigan tartib
        files["xl/workbook.xml"]?.let { b ->
            val p = parser(b)
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG && p.name == "definedName") {
                    val nm = p.a("name")
                    val si = p.a("localSheetId")?.toIntOrNull()?.let { order[it] }
                    var v = ""
                    p.children({ p.skipTag() }, { v += it })
                    if (si != null && nm == "_xlnm.Print_Area") printArea[si] = v.substringAfterLast('!').replace("$", "")
                    if (si != null && nm == "_xlnm.Print_Titles") Regex("\\$(\\d+):\\$(\\d+)").find(v)?.let { printTitles[si] = it.groupValues[1] + ":" + it.groupValues[2] }
                }
                if (p.eventType == XmlPullParser.START_TAG && p.name == "sheet") {
                    sheetNo++
                    val path = p.a("r:id")?.let { wbRels[it] } ?: continue
                    order[sheetNo] = sheets.size
                    sheets += (p.a("name") ?: "Sheet") to path
                }
            }
        }
        val date1904 = files["xl/workbook.xml"]?.let { String(it).contains("date1904=\"1\"") } == true
        // diagramma keshi bo'lmagan fayllar (masalan dasturda yaratilgan) uchun qiymatlar varaqdan olinadi
        val raw = HashMap<String, Map<String, String>>()
        val values: (String) -> List<String> = v@{ ref ->
            val m = Regex("^(?:'((?:[^']|'')+)'|([^!']+))!\\$?([A-Z]+)\\$?(\\d+)(?::\\$?([A-Z]+)\\$?(\\d+))?$").find(ref.trim()) ?: return@v emptyList()
            val g = m.groupValues
            val path = sheets.firstOrNull { it.first == g[1].replace("''", "'").ifEmpty { g[2] } }?.second ?: return@v emptyList()
            val map = raw.getOrPut(path) { files[path]?.let { rawCells(it, shared) } ?: emptyMap() }
            val c0 = colIndex(g[3]); val r0 = g[4].toInt(); val c1 = if (g[5].isEmpty()) c0 else colIndex(g[5]); val r1 = g[6].toIntOrNull() ?: r0
            val o = ArrayList<String>()
            for (r in r0..minOf(r1, r0 + 4999)) for (c in c0..minOf(c1, c0 + 255)) o += map[colName(c) + r] ?: ""
            o
        }
        return sheetsPage(title, sheets.mapIndexed { si, (name, path) ->
            name to (files[path]?.let { 
                xlsxSheet(it, shared, fonts, fills, borders, xfs, customFmt, date1904, si, printArea[si], printTitles[si]) + xlsxDrawings(files, path, theme, values)
            } ?: "")
        })
    }

    private val sheetCss = """
table.x td.fzb{background:#fff}
.xhead{position:sticky;top:0;z-index:6;background:#E9EBF0}
#fbar{display:none;align-items:center;gap:6px;padding:6px 8px;background:#fff;border-bottom:1px solid #D5D8DE}
body.editing #fbar{display:flex}
#fref{min-width:46px;font:600 13px sans-serif;color:#1D6F42}
.fx{font:italic 600 13px serif;color:#888}
#fin{flex:1;min-width:0;border:1px solid #C9CCD6;border-radius:8px;padding:7px 8px;font:15px monospace}
#fok{border:0;background:#1D6F42;color:#fff;border-radius:8px;padding:7px 12px;font-size:15px}
td.csel{outline:2px solid #1D6F42;outline-offset:-2px}
td.crng{background-color:rgba(29,111,66,.14)!important}
.tabs{position:relative;z-index:5;display:flex;gap:6px;overflow-x:auto;padding:8px;background:#E9EBF0}
.tabs button{border:1px solid #c9ccd6;background:#fff;border-radius:16px;padding:6px 14px;font-size:14px;white-space:nowrap}
.tabs button.on{background:#1D6F42;color:#fff;border-color:#1D6F42}
.sheet{overflow:auto;background:#fff;position:relative;touch-action:pan-x pan-y}
.dw{position:absolute;z-index:1;pointer-events:none}.dw img,.dw svg{width:100%!important;height:100%!important;max-width:none;display:block}
table.x td.fz,table.x th.fz{position:sticky;z-index:4;background-color:#fff}table.x th.fz{background:#F3F4F6;z-index:5}
table.x{border-collapse:collapse;font-size:11pt;table-layout:fixed}
table.x td{border:1px solid #E1E3E8;padding:1px 5px;height:18px;vertical-align:bottom;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
table.x td.w{white-space:normal}
body:not(.editing) table.x td.ov,table.xa td.ov{overflow:visible}
table.x th{background:#F3F4F6;color:#555;font-weight:normal;font-size:12px;border:1px solid #D5D8DE;position:sticky;top:0;z-index:2}
table.x th.r{position:sticky;left:0;z-index:3;min-width:34px}
table.x tr:not(:first-child)>th.r{top:auto}table.x tr:first-child>th.r{z-index:9}table.x th.r.fz{z-index:7}table.x td.fz,table.x th{box-shadow:0 0 0 1px #DDE0E6}
body.mobile table.x,body.mobile .dw,body.a4 .sheet>table.x,body.a4 .sheet>.dw,body.a4 .cards{display:none}
.a4w{overflow:hidden;display:none}body.a4 .a4w{display:block}
.a4{padding:12px 12px 2px;box-sizing:border-box;transform-origin:0 0}
.xpg{position:relative;background:#fff;margin:0 auto 16px;box-shadow:0 2px 10px rgba(0,0,0,.18);overflow:hidden}
.xin{position:absolute;overflow:hidden}.xsc{transform-origin:0 0;position:relative}
table.xa{border-collapse:collapse;font-size:11pt;table-layout:fixed}
table.xa td{padding:1px 5px;vertical-align:bottom;white-space:nowrap;overflow:hidden;text-overflow:clip;border:0 solid transparent}
table.xa.gl td{border:1px solid #bbb}table.xa td.w{white-space:normal}
.xhf{position:absolute;display:flex;font-size:9pt;color:#333}.xhf>div{flex:1;white-space:pre-wrap}.xhf>div:nth-child(2){text-align:center}.xhf>div:nth-child(3){text-align:right}
body.a4 .sheet{background:transparent;overflow:visible}
body.mobile .cards{display:block;padding:4px}
body.mobile .sheet{background:transparent;box-shadow:none}
.card{background:#fff;border-radius:12px;margin:8px 2px;padding:10px 14px;box-shadow:0 1px 6px rgba(0,0,0,.14);font-size:15px}
.rn{font:700 11px sans-serif;color:#1D6F42;margin-bottom:4px}
.kv{display:flex;justify-content:space-between;gap:14px;padding:4px 0;border-bottom:1px solid #f0f0f0}
.kv span{color:#7a7f8c}.kv b{font-weight:600;text-align:right}
"""

    /** Varaqlar (yorliqlar bilan) sahifasi — XLSX, XLS, ODS uchun umumiy. */
    private fun sheetsPage(title: String, parts: List<Pair<String, String>>): String {
        val tabs = StringBuilder("<div class=\"tabs\">")
        val body = StringBuilder()
        parts.forEachIndexed { si, (name, html) ->
            tabs.append("<button onclick=\"show($si)\" id=\"tb$si\"${if (si == 0) " class=\"on\"" else ""}>${esc(name)}</button>")
            body.append("<div class=\"sheet\" id=\"sh$si\" data-name=\"${esc(name)}\" style=\"display:${if (si == 0) "block" else "none"}\">").append(html).append("</div>")
        }
        tabs.append("</div>")
        val script = """function show(i){var s=document.querySelectorAll('.sheet');for(var k=0;k<s.length;k++){s[k].style.display=k==i?'block':'none';document.getElementById('tb'+k).className=k==i?'on':''}if(window.QV)QV.sheet(i)}"""
        val fbar = "<div id=\"fbar\"><b id=\"fref\"></b><span class=\"fx\">fx</span><input id=\"fin\" autocomplete=\"off\" autocapitalize=\"off\" spellcheck=\"false\"><button id=\"fok\">✓</button></div>"
        return page(title, sheetCss, "<div class=\"xhead\">" + (if (parts.size > 1) tabs.toString() else "") + fbar + "</div>" + body, script, "xlsx")
    }

    /** Oddiy qiymatlar jadvali (formatlashsiz): kalit = qator*1000 + ustun. */
    private fun gridTable(cells: Map<Long, String>): String {
        var maxR = -1
        var maxC = -1
        for ((k, v) in cells) if (v.isNotEmpty()) { val r = (k / 1000).toInt(); val c = (k % 1000).toInt(); if (r > maxR) maxR = r; if (c > maxC) maxC = c }
        if (maxR < 0) return "<p style=\"padding:16px;color:#777\">—</p>"
        maxR = minOf(maxR, 10000); maxC = minOf(maxC, 255)
        val sb = StringBuilder("<table class=\"x\" style=\"width:${(maxC + 1) * 96 + 38}px\"><colgroup><col style=\"width:38px\">")
        for (c in 0..maxC) sb.append("<col style=\"width:96px\">")
        sb.append("</colgroup><tr><th class=\"r\"></th>")
        for (c in 0..maxC) sb.append("<th>${colName(c)}</th>")
        sb.append("</tr>")
        for (r in 0..maxR) {
            sb.append("<tr><th class=\"r\">${r + 1}</th>")
            for (c in 0..maxC) {
                val v = cells[r.toLong() * 1000 + c] ?: ""
                val num = v.isNotEmpty() && v.toDoubleOrNull() != null
                sb.append(if (num) "<td style=\"text-align:right\">" else "<td>").append(esc(v)).append("</td>")
            }
            sb.append("</tr>")
        }
        return sb.append("</table>").toString()
    }

    private fun colIndex(ref: String): Int {
        var n = 0
        for (c in ref) { if (c.isLetter()) n = n * 26 + (c.uppercaseChar() - 'A' + 1) else break }
        return n - 1
    }

    private fun colName(i: Int): String {
        var n = i + 1
        val sb = StringBuilder()
        while (n > 0) { val m = (n - 1) % 26; sb.insert(0, 'A' + m); n = (n - 1) / 26 }
        return sb.toString()
    }

    private class XCell(
        val text: String, val css: String, val numeric: Boolean, val wrap: Boolean, val bordered: Boolean,
        val f: String? = null, val sharedF: Boolean = false, val raw: String? = null, val nfmt: String? = null,
        val arrayF: Boolean = false, val bool: Boolean = false,
    )

    private fun xlsxSheet(
        b: ByteArray, shared: List<String>, fonts: List<XFont>, fills: List<String?>, borders: List<XBorder>,
        xfs: List<CellXf>, customFmt: Map<Int, String>, date1904: Boolean, si: Int, printArea: String?, printTitles: String?,
    ): String {
        // chop etish sozlamalari (A4 ko'rinishi uchun)
        var landscape = false; var paper = 9; var scale = 100; var fitW = 1; var fitH = 1; var fit = false; var gridL = false; var hCenter = false
        var frozenR = 0; var frozenC = 0
        var margins = floatArrayOf(50.4f, 50.4f, 54f, 54f) // l r t b (pt)
        var hdr = ""; var ftr = ""
        val rowBreaks = ArrayList<Int>()
        var inRowBreaks = false
        var defH = 0f; var defW = 0f
        val hiddenRows = HashSet<Int>()
        val sides = HashMap<Long, XBorder>()
        val p = parser(b)
        val cells = HashMap<Long, XCell>()
        val colW = HashMap<Int, Float>()
        val rowH = HashMap<Int, Float>()
        val merges = ArrayList<IntArray>() // r0,c0,r1,c1
        var maxR = -1
        var maxC = -1
        var rowIdx = -1
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG) continue
            when (p.name) {
                "pageSetUpPr" -> fit = p.a("fitToPage") == "1"
                "pane" -> if (p.a("state")?.startsWith("frozen") == true) { frozenR = p.a("ySplit")?.toFloatOrNull()?.toInt() ?: 0; frozenC = p.a("xSplit")?.toFloatOrNull()?.toInt() ?: 0 }
                "sheetFormatPr" -> { if (p.a("customHeight") == "1" || p.a("defaultRowHeight") != null) defH = p.a("defaultRowHeight")?.toFloatOrNull() ?: 0f; defW = p.a("defaultColWidth")?.toFloatOrNull() ?: 0f }
                "pageMargins" -> margins = floatArrayOf(p.a("left").in72(.7f), p.a("right").in72(.7f), p.a("top").in72(.75f), p.a("bottom").in72(.75f))
                "printOptions" -> { gridL = p.a("gridLines") == "1"; hCenter = p.a("horizontalCentered") == "1" }
                "pageSetup" -> {
                    landscape = p.a("orientation") == "landscape"; paper = p.a("paperSize")?.toIntOrNull() ?: 9; scale = (p.a("scale")?.toIntOrNull() ?: 100).coerceIn(10, 400)
                    fitW = p.a("fitToWidth")?.toIntOrNull() ?: 1; fitH = p.a("fitToHeight")?.toIntOrNull() ?: 1
                }
                "oddHeader" -> p.children({ p.skipTag() }, { hdr += it })
                "oddFooter" -> p.children({ p.skipTag() }, { ftr += it })
                "rowBreaks" -> inRowBreaks = true
                "colBreaks" -> inRowBreaks = false
                "brk" -> if (inRowBreaks) p.a("id")?.toIntOrNull()?.let { rowBreaks += it }
                "col" -> {
                    val min = p.a("min")?.toIntOrNull() ?: continue
                    val max = p.a("max")?.toIntOrNull() ?: min
                    val w = p.a("width")?.toFloatOrNull() ?: continue
                    val hidden = p.a("hidden") == "1"
                    for (c in min..minOf(max, min + 200)) colW[c - 1] = if (hidden) 0f else w
                }
                "row" -> {
                    rowIdx = (p.a("r")?.toIntOrNull()?.minus(1)) ?: (rowIdx + 1)
                    p.a("ht")?.toFloatOrNull()?.let { rowH[rowIdx] = it }
                    if (p.a("hidden") == "1") hiddenRows += rowIdx
                }
                "c" -> {
                    val ref = p.a("r")
                    val col = ref?.let { colIndex(it) } ?: (maxC + 1)
                    val t = p.a("t")
                    val s = p.a("s")?.toIntOrNull() ?: 0
                    var v = ""
                    var fText: String? = null
                    var fShared = false
                    var fArray = false
                    p.children({ n ->
                        when (n) {
                            "f" -> { if (p.a("t") == "shared") fShared = true; if (p.a("t") == "array") fArray = true; var ft = ""; p.children({ p.skipTag() }, { ft += it }); if (ft.isNotEmpty()) fText = ft }
                            "v" -> p.children({ p.skipTag() }, { v += it })
                            "is" -> p.children({ m ->
                                when (m) {
                                    "t" -> p.children({ p.skipTag() }, { v += it })
                                    "r" -> p.children({ x -> if (x == "t") p.children({ p.skipTag() }, { v += it }) else p.skipTag() })
                                    else -> p.skipTag()
                                }
                            })
                            else -> p.skipTag()
                        }
                    })
                    if (rowIdx < 0 || rowIdx > 20000 || col > 300) continue
                    val xf = xfs.getOrNull(s)
                    var numeric = false
                    val text = when (t) {
                        "s" -> v.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: v
                        "b" -> if (v == "1") "TRUE" else "FALSE"
                        "str", "inlineStr", "e" -> v
                        else -> {
                            val d = v.trim().toDoubleOrNull()
                            if (d == null) v else { numeric = true; formatNumber(d, xf?.numFmt ?: 0, customFmt, date1904) }
                        }
                    }
                    if (text.isEmpty() && xf == null) continue
                    val css = StringBuilder()
                    xf?.let { x ->
                        fonts.getOrNull(x.font)?.let { f ->
                            if (f.b) css.append("font-weight:bold;")
                            if (f.i) css.append("font-style:italic;")
                            if (f.u) css.append("text-decoration:underline;")
                            if (f.size != 11f) css.append("font-size:${fmt(f.size)}pt;")
                            f.color?.takeIf { it != "000000" }?.let { css.append("color:#$it;") }
                        }
                        fills.getOrNull(x.fill)?.let { css.append("background:#$it;") }
                        val h = x.hAlign ?: if (numeric) "right" else null
                        h?.let { if (it != "general") css.append("text-align:${if (it == "centerContinuous" || it == "distributed") "center" else if (it == "fill") "left" else it};") }
                        when (x.vAlign) { "top" -> css.append("vertical-align:top;"); "center" -> css.append("vertical-align:middle;") }
                        if (x.indent > 0) css.append("padding-${if (x.hAlign == "right") "right" else "left"}:${x.indent * 9 + 5}px;")
                        borders.getOrNull(x.border)?.takeIf { it.any }?.let { sides[rowIdx.toLong() * 1000 + col] = it }
                    }
                    if (xf?.hAlign == null && numeric) css.append("text-align:right;")
                    val code = if (numeric || fText != null && v.isNullOrEmpty()) fmtCode(xf?.numFmt ?: 0, customFmt).takeIf { it != "General" } else null
                    cells[rowIdx.toLong() * 1000 + col] = XCell(
                        text, css.toString(), numeric, xf?.wrap == true, xf?.let { borders.getOrNull(it.border)?.any } == true,
                        fText, fShared && fText == null, if (numeric || t == "b") v else null, code, fArray, t == "b",
                    )
                    if (text.isNotEmpty() || css.isNotEmpty() || fText != null) { if (rowIdx > maxR) maxR = rowIdx; if (col > maxC) maxC = col }
                }
                "mergeCell" -> {
                    val r = p.a("ref") ?: continue
                    val parts = r.split(':')
                    if (parts.size == 2) {
                        fun rc(s: String): IntArray {
                            val c = colIndex(s)
                            val row = s.dropWhile { it.isLetter() }.toIntOrNull()?.minus(1) ?: 0
                            return intArrayOf(row, c)
                        }
                        val a0 = rc(parts[0]); val a1 = rc(parts[1])
                        merges += intArrayOf(a0[0], a0[1], a1[0], a1[1])
                    }
                }
            }
        }
        if (maxR < 0) { maxR = 19; maxC = maxOf(maxC, 7) }
        // tahrirlash uchun Excel'dagidek bo'sh qator va ustunlar
        // juda katta varaqlar kesiladi — formula hisoblagichi kesilgan kataklarni bo'sh deb hisoblamasligi uchun belgilanadi
        val truncated = maxR + 30 > 5030 || maxC + 6 > 156
        maxR = minOf(maxR + 30, 5030)
        maxC = minOf(maxC + 6, 156)
        val covered = HashSet<Long>()
        val spanAt = HashMap<Long, IntArray>()
        for (m in merges) {
            if (m[0] > maxR || m[1] > maxC) continue
            spanAt[m[0].toLong() * 1000 + m[1]] = intArrayOf(m[2] - m[0] + 1, m[3] - m[1] + 1)
            for (r in m[0]..minOf(m[2], maxR)) for (c in m[1]..minOf(m[3], maxC)) if (r != m[0] || c != m[1]) covered += r.toLong() * 1000 + c
        }
        val sb = StringBuilder("<table class=\"x\"" + (if (truncated) " data-si=\"$si\" data-mr=\"$maxR\" data-mc=\"$maxC\"" else "") + (if (date1904) " data-d1904=\"1\"" else "") + (if (frozenR > 0 || frozenC > 0) " data-fr=\"$frozenR,$frozenC\"" else "") +
            " data-ps='{\"l\":${if (landscape) 1 else 0},\"p\":$paper,\"sc\":$scale,\"fit\":${if (fit) 1 else 0},\"fw\":$fitW,\"fh\":$fitH,\"gl\":${if (gridL) 1 else 0},\"hc\":${if (hCenter) 1 else 0}," +
            "\"m\":[${margins.joinToString(",") { fmt(it) }}],\"br\":[${rowBreaks.joinToString(",")}]}'" +
            (printArea?.let { " data-pa=\"${esc(it)}\"" } ?: "") + (printTitles?.let { " data-pt=\"$it\"" } ?: "") +
            (if (hdr.isNotBlank()) " data-ph=\"${esc(hdr)}\"" else "") + (if (ftr.isNotBlank()) " data-pf=\"${esc(ftr)}\"" else ""))
        // fayldagi kenglik (belgi soni) katak ichki hoshiyasini ham o'z ichiga oladi: px = w × 7
        val widths = IntArray(maxC + 1) { c -> ((colW[c] ?: if (defW > 0) defW else 9.14f) * 7).roundToInt() }
        sb.append(" style=\"width:${widths.sum() + 38}px\"><colgroup><col style=\"width:38px\">")
        for (w in widths) sb.append("<col style=\"width:${w}px\">")
        sb.append("</colgroup><tr><th class=\"r\"></th>")
        for (c in 0..maxC) sb.append("<th>${colName(c)}</th>")
        sb.append("</tr>")
        for (r in 0..maxR) {
            val h = if (r in hiddenRows) " style=\"display:none\"" else (rowH[r] ?: defH.takeIf { it > 0f })?.let { " style=\"height:${(it * 1.33f).roundToInt()}px\"" } ?: ""
            sb.append("<tr$h><th class=\"r\">${r + 1}</th>")
            for (c in 0..maxC) {
                val key = r.toLong() * 1000 + c
                if (key in covered) continue
                val cell = cells[key]
                val span = spanAt[key]
                val attrs = StringBuilder()
                if (span != null) {
                    if (span[0] > 1) attrs.append(" rowspan=\"${span[0]}\"")
                    if (span[1] > 1) attrs.append(" colspan=\"${span[1]}\"")
                }
                // sig'magan matn o'ngdagi bo'sh kataklarga chiqadi (Excel kabi)
                val spill = cell != null && !cell.wrap && span == null && cell.text.length > 3 && cell.f == null && cell.raw?.toDoubleOrNull() == null && !cell.css.contains("text-align") &&
                    c < maxC && (key + 1) !in covered && cells[key + 1]?.text.isNullOrEmpty()
                val cls = listOfNotNull(if (cell?.wrap == true) "w" else null, if (spill) "ov" else null)
                if (cls.isNotEmpty()) attrs.append(" class=\"${cls.joinToString(" ")}\"")
                // chegara: qo'shni katakning umumiy tomoni ham hisobga olinadi (birlashgan katakda chekkadagi kataklar)
                val r1 = r + (span?.get(0) ?: 1) - 1
                val c1 = c + (span?.get(1) ?: 1) - 1
                val bl = sides[key]?.l ?: sides[key - 1]?.r
                val bt = sides[key]?.t ?: if (r > 0) sides[key - 1000]?.b else null
                val br = sides[r.toLong() * 1000 + c1]?.r ?: sides[r.toLong() * 1000 + c1 + 1]?.l
                val bb = sides[r1.toLong() * 1000 + c]?.b ?: sides[(r1 + 1).toLong() * 1000 + c]?.t
                val bs = (bl?.let { "border-left:$it;" } ?: "") + (br?.let { "border-right:$it;" } ?: "") + (bt?.let { "border-top:$it;" } ?: "") + (bb?.let { "border-bottom:$it;" } ?: "")
                if (bs.isNotEmpty() || cell != null && cell.css.isNotEmpty()) attrs.append(" style=\"${cell?.css ?: ""}$bs\"")
                cell?.f?.let { attrs.append(" data-f=\"${esc(it.replace("_xlfn._xlws.", "").replace("_xlfn.", ""))}\"") }
                if (cell?.sharedF == true) attrs.append(" data-sf=\"1\"")
                if (cell?.arrayF == true) attrs.append(" data-fa=\"1\"")
                if (cell?.bool == true) attrs.append(" data-t=\"b\"")
                cell?.raw?.let { attrs.append(" data-v=\"${esc(it)}\"") }
                cell?.nfmt?.let { attrs.append(" data-nfmt=\"${esc(it)}\"") }
                sb.append("<td data-c=\"$si|${colName(c)}${r + 1}\"$attrs>${cell?.let { esc(it.text) } ?: ""}</td>")
            }
            sb.append("</tr>")
        }
        sb.append("</table>")
        return sb.toString()
    }

    private fun rawCells(b: ByteArray, shared: List<String>): Map<String, String> {
        val out = HashMap<String, String>()
        val p = parser(b)
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG || p.name != "c") continue
            val ref = p.a("r") ?: continue
            val t = p.a("t")
            val v = StringBuilder()
            p.children({ n -> if (n == "v") p.children({ p.skipTag() }, { v.append(it) }) else if (n == "is") p.children({ m -> if (m == "t") p.children({ p.skipTag() }, { v.append(it) }) else p.skipTag() }) else p.skipTag() })
            if (v.isNotEmpty()) out[ref] = if (t == "s") v.toString().trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: "" else v.toString()
        }
        return out
    }

    private fun String?.in72(def: Float): Float = (this?.toFloatOrNull() ?: def).coerceIn(0f, 4f) * 72

    /** Varaqdagi shakl yoki matn qutisi: to'ldirish, chegara va matni. */
    private fun sheetShape(p: XmlPullParser, theme: Map<String, String>): String {
        var fill: String? = null; var line: String? = null; var font: String? = null
        var noFill = false; var noLine = false; var round = false; var anchor = "flex-start"
        val text = StringBuilder()
        p.children({ n ->
            when (n.substringAfter(':')) {
                "spPr" -> p.children({ c ->
                    when (c) {
                        "a:solidFill" -> fill = p.readColor(theme, true)
                        "a:gradFill" -> fill = p.readGradient(theme, true).firstOrNull()
                        "a:noFill" -> { noFill = true; p.skipTag() }
                        "a:prstGeom" -> { round = p.a("prst") == "ellipse"; p.skipTag() }
                        "a:ln" -> p.children({ l -> if (l == "a:solidFill") line = p.readColor(theme) else { if (l == "a:noFill") noLine = true; p.skipTag() } })
                        else -> p.skipTag()
                    }
                })
                "style" -> p.children({ c ->
                    val idx = p.a("idx"); val col = p.readColor(theme)
                    when (c) { "a:fillRef" -> if (idx != "0" && fill == null) fill = col; "a:lnRef" -> if (idx != "0" && line == null) line = col; "a:fontRef" -> font = col }
                })
                "txBody" -> p.children({ c ->
                    when (c) {
                        "a:bodyPr" -> { anchor = when (p.a("anchor")) { "ctr" -> "center"; "b" -> "flex-end"; else -> "flex-start" }; p.skipTag() }
                        "a:p" -> text.append(plainBlocks(readPptPara(p, theme).html(FloatArray(9) { 11f }, null, null, font, 1f, false)))
                        else -> p.skipTag()
                    }
                })
                else -> p.skipTag()
            }
        })
        val f = if (noFill) null else fill; val l = if (noLine) null else line
        if (f == null && l == null && text.isEmpty()) return ""
        return "<div style=\"width:100%;height:100%;box-sizing:border-box;overflow:hidden;white-space:normal;padding:2pt 5pt;display:flex;flex-direction:column;justify-content:$anchor;${f?.let { "background:#$it;" } ?: ""}${l?.let { "border:1px solid #$it;" } ?: ""}${if (round) "border-radius:50%;" else ""}\">" +
            text.toString().replace("<p style=\"", "<p style=\"margin:0;") + "</div>"
    }

    /** Varaq ustidagi rasm va diagrammalar; joylashuvi (katak + siljish) JS tomonda hisoblanadi. */
    private fun xlsxDrawings(files: Map<String, ByteArray>, sheetPath: String, theme: Map<String, String>, values: (String) -> List<String>): String {
        val dp = rels(files, sheetPath).values.firstOrNull { it.contains("drawings/drawing") } ?: return ""
        val b = files[dp] ?: return ""
        val rl = rels(files, dp)
        val out = StringBuilder()
        val p = parser(b)
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG || p.name.substringAfter(':') !in setOf("twoCellAnchor", "oneCellAnchor", "absoluteAnchor")) continue
            val at = FloatArray(8) // from: c, cOff, r, rOff; to: c, cOff, r, rOff (px)
            var ex = 0f; var ey = 0f; var two = false
            var html = ""
            val depth = p.depth
            var side = 0
            while (true) {
                val ev = p.next()
                if (ev == XmlPullParser.END_DOCUMENT || ev == XmlPullParser.END_TAG && p.depth == depth) break
                if (ev != XmlPullParser.START_TAG) continue
                fun num(): Float { var t = ""; p.children({ p.skipTag() }, { t += it }); return t.trim().toFloatOrNull() ?: 0f }
                when (p.name.substringAfter(':')) {
                    "from" -> side = 0
                    "to" -> { side = 4; two = true }
                    "col" -> at[side] = num()
                    "colOff" -> at[side + 1] = num() / 9525f
                    "row" -> at[side + 2] = num()
                    "rowOff" -> at[side + 3] = num() / 9525f
                    "ext" -> if (p.depth == depth + 1 || ex == 0f) { ex = (p.a("cx")?.toFloatOrNull() ?: 0f) / 9525f; ey = (p.a("cy")?.toFloatOrNull() ?: 0f) / 9525f }
                    "Fallback" -> p.skipTag()
                    "sp" -> { val t = sheetShape(p, theme); if (html.isEmpty()) html = t }
                    "blip" -> if (html.isEmpty()) image(files, p.a("r:embed")?.let { rl[it] })?.let { html = "<img src=\"$it\">" }
                    "chart" -> if (html.isEmpty()) p.a("r:id")?.let { rl[it] }?.let { files[it] }?.let { c ->
                        val w = if (ex > 0) ex else maxOf(120f, (at[4] - at[0]) * 64 + at[5] - at[1])
                        val h = if (ey > 0) ey else maxOf(80f, (at[6] - at[2]) * 20 + at[7] - at[3])
                        html = try { ChartSvg.render(c, w * .75f, h * .75f, theme, values) } catch (_: Exception) { "" }
                    }
                }
            }
            if (html.isNotEmpty()) out.append("<div class=\"dw\" data-at=\"${at.joinToString(",") { fmt(it) }}\" data-ex=\"${if (two) "" else fmt(ex) + "," + fmt(ey)}\">$html</div>")
        }
        return out.toString()
    }

    /** Excel son formatlari: foiz, sana/vaqt, kasr xonalari, minglik ajratgich. */
    private fun fmtCode(id: Int, custom: Map<Int, String>): String = custom[id] ?: when (id) {
        1 -> "0"; 2 -> "0.00"; 3 -> "#,##0"; 4 -> "#,##0.00"; 9 -> "0%"; 10 -> "0.00%"; 11 -> "0.00E+00"
        14 -> "dd.mm.yyyy"; 15 -> "d-mmm-yy"; 16 -> "d-mmm"; 17 -> "mmm-yy"; 18 -> "h:mm AM/PM"; 19 -> "h:mm:ss AM/PM"
        20 -> "h:mm"; 21 -> "h:mm:ss"; 22 -> "dd.mm.yyyy h:mm"; 37, 38 -> "#,##0"; 39, 40 -> "#,##0.00"
        45 -> "mm:ss"; 46 -> "[h]:mm:ss"; 47 -> "mm:ss.0"; 49 -> "@"
        else -> "General"
    }

    private fun formatNumber(d: Double, id: Int, custom: Map<Int, String>, date1904: Boolean): String {
        val code = custom[id] ?: when (id) {
            1 -> "0"; 2 -> "0.00"; 3 -> "#,##0"; 4 -> "#,##0.00"; 9 -> "0%"; 10 -> "0.00%"; 11 -> "0.00E+00"
            14 -> "dd.mm.yyyy"; 15 -> "d-mmm-yy"; 16 -> "d-mmm"; 17 -> "mmm-yy"; 18 -> "h:mm AM/PM"; 19 -> "h:mm:ss AM/PM"
            20 -> "h:mm"; 21 -> "h:mm:ss"; 22 -> "dd.mm.yyyy h:mm"; 37, 38 -> "#,##0"; 39, 40 -> "#,##0.00"
            45 -> "mm:ss"; 46 -> "[h]:mm:ss"; 47 -> "mm:ss.0"; 49 -> "@"
            else -> "General"
        }
        val c = code.substringBefore(';').replace(Regex("\\[[^\\]]*\\]"), "").replace("\"", "").replace("\\", "")
        val lower = c.lowercase()
        val isDate = (lower.contains('y') || lower.contains('d') || (lower.contains('m') && (lower.contains('h') || lower.contains('s')))) && !lower.contains('0')
        if (isDate || lower.matches(Regex(".*[hs].*")) && !lower.contains('#') && !lower.contains('0')) {
            return try {
                val base = if (date1904) java.util.GregorianCalendar(1904, 0, 1) else java.util.GregorianCalendar(1899, 11, 30)
                val days = kotlin.math.floor(d).toInt()
                val secs = ((d - days) * 86400).roundToInt()
                base.add(java.util.Calendar.DAY_OF_MONTH, days)
                base.add(java.util.Calendar.SECOND, secs)
                val hasDate = lower.contains('y') || lower.contains('d')
                val hasTime = lower.contains('h') || lower.contains("ss")
                val pattern = (if (hasDate) "dd.MM.yyyy" else "") + (if (hasDate && hasTime) " " else "") + (if (hasTime) "HH:mm" + if (lower.contains("ss")) ":ss" else "" else "")
                java.text.SimpleDateFormat(pattern.ifEmpty { "dd.MM.yyyy" }, java.util.Locale.US).format(base.time)
            } catch (e: Exception) {
                d.toString()
            }
        }
        if (c.contains('%')) {
            val dec = c.substringAfter('.', "").count { it == '0' }
            return String.format(java.util.Locale.US, "%.${dec}f%%", d * 100)
        }
        if (c.contains('0') || c.contains('#')) {
            val dec = if (c.contains('.')) c.substringAfter('.').takeWhile { it == '0' || it == '#' }.count { it == '0' } else 0
            val grouped = c.contains(',')
            val f = java.text.DecimalFormat((if (grouped) "#,##0" else "0") + if (dec > 0) "." + "0".repeat(dec) else "",
                java.text.DecimalFormatSymbols(java.util.Locale.US).apply { groupingSeparator = ' ' })
            return f.format(d)
        }
        // General
        if (d == kotlin.math.floor(d) && kotlin.math.abs(d) < 1e15) return d.toLong().toString()
        val s = String.format(java.util.Locale.US, "%.10g", d).trimEnd('0').trimEnd('.')
        return if (s.contains('e')) d.toString() else s
    }

    // ---------------------------------------------------------------- PPTX

    private val schemeDefault = mapOf(
        "tx1" to "000000", "dk1" to "000000", "bg1" to "FFFFFF", "lt1" to "FFFFFF", "tx2" to "44546A", "dk2" to "44546A",
        "bg2" to "E7E6E6", "lt2" to "E7E6E6", "accent1" to "4472C4", "accent2" to "ED7D31", "accent3" to "A5A5A5",
        "accent4" to "FFC000", "accent5" to "5B9BD5", "accent6" to "70AD47", "hlink" to "0563C1",
    )

    private fun themeColors(files: Map<String, ByteArray>, themePath: String?): Map<String, String> {
        val out = HashMap(schemeDefault)
        val b = (themePath?.let { files[it] }) ?: files.keys.firstOrNull { it.startsWith("ppt/theme/theme") }?.let { files[it] } ?: return out
        val p = parser(b)
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "a:clrScheme") {
                p.children({ n ->
                    val key = n.removePrefix("a:")
                    p.children({ m ->
                        val v = if (m == "a:srgbClr") p.a("val") else if (m == "a:sysClr") p.a("lastClr") else null
                        if (v != null) out[key] = v
                        p.skipTag()
                    })
                })
                break
            }
        }
        themePath?.let { out["@theme"] = it }
        out["tx1"] = out["dk1"] ?: "000000"; out["bg1"] = out["lt1"] ?: "FFFFFF"
        out["tx2"] = out["dk2"] ?: "44546A"; out["bg2"] = out["lt2"] ?: "E7E6E6"
        return out
    }

    /** Mavzu ranglarini slayd ustasidagi jadval bo'yicha almashtiradi (to'q fonli mavzularda bg1=dk1, tx1=lt1). */
    private fun mapColors(th: Map<String, String>, b: ByteArray?, tag: String): Map<String, String> {
        if (b == null) return th
        val p = parser(b)
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG) continue
            if (p.name == "p:cSld") { p.skipTag(); continue }
            if (p.name != tag) continue
            val out = HashMap(th)
            for (k in listOf("bg1", "tx1", "bg2", "tx2", "accent1", "accent2", "accent3", "accent4", "accent5", "accent6", "hlink", "folHlink"))
                p.a(k)?.let { v -> th[v] }?.let { out[k] = it }
            return out
        }
        return th
    }

    /** Rang elementini (srgbClr, schemeClr, sysClr, prstClr) o'qiydi, lumMod/lumOff/shade/tint taxminiy. */
    private fun XmlPullParser.colorElement(theme: Map<String, String>, alpha: Boolean = false): String? {
        val n = name
        var col: String? = when (n) {
            "a:srgbClr" -> a("val")
            "a:schemeClr" -> theme[a("val") ?: ""]
            "a:sysClr" -> a("lastClr")
            "a:prstClr" -> when (a("val")) { "black" -> "000000"; "white" -> "FFFFFF"; "red" -> "FF0000"; "blue" -> "0000FF"; "green" -> "008000"; "yellow" -> "FFFF00"; "gray", "grey" -> "808080"; else -> null }
            else -> null
        }
        var lumMod = 1f; var lumOff = 0f; var shade = 1f; var tint = 1f; var al = 1f
        children({ m ->
            val v = (a("val")?.toFloatOrNull() ?: 100000f) / 100000f
            when (m) { "a:lumMod" -> lumMod = v; "a:lumOff" -> lumOff = v; "a:shade" -> shade = v; "a:tint" -> tint = v; "a:alpha" -> al = v }
            skipTag()
        })
        if (col != null && (lumMod != 1f || lumOff != 0f)) col = adjust(col, lumMod, lumOff)
        if (col != null && shade != 1f) col = adjust(col, shade, 0f)
        if (col != null && tint != 1f) col = adjust(col, tint, 1f - tint)
        if (alpha && col != null && col.length == 6 && al < 1f) col += String.format("%02X", (al.coerceIn(0f, 1f) * 255).roundToInt())
        return col
    }

    /** Joriy element (solidFill, fillRef, ...) ichidagi birinchi rangni o'qiydi. */
    private fun XmlPullParser.readColor(theme: Map<String, String>, alpha: Boolean = false): String? {
        var c: String? = null
        children({ n ->
            if (n == "a:srgbClr" || n == "a:schemeClr" || n == "a:sysClr" || n == "a:prstClr") { val v = colorElement(theme, alpha); if (c == null) c = v }
            else skipTag()
        })
        return c
    }

    private var gradAngle = 90f
    private var gradPath = false
    private var mathTheme: Map<String, String> = schemeDefault
    private var defAlign: String? = null
    private var lvlAlign: String? = null
    private val styleFills = HashMap<String, List<String>>()

    /** Mavzuning [idx]-to'ldirish uslubi (fillStyleLst), phClr o'rnida [col]: tekis rang yoki gradient. */
    private fun themeFill(files: Map<String, ByteArray>, theme: Map<String, String>, idx: Int, col: String): List<String> {
        val path = theme["@theme"] ?: return listOf(col)
        return styleFills.getOrPut("$path|$idx|$col") {
            var out = listOf(col)
            try {
                val th = theme + ("phClr" to col)
                val p = parser(files.getValue(path))
                while (p.next() != XmlPullParser.END_DOCUMENT) if (p.eventType == XmlPullParser.START_TAG && p.name == "a:fillStyleLst") {
                    var k = 0
                    p.children({ n ->
                        k++
                        if (k != idx) p.skipTag()
                        else if (n == "a:solidFill") p.readColor(th, true)?.let { out = listOf(it) }
                        else if (n == "a:gradFill") p.readGradient(th, true).takeIf { it.isNotEmpty() }?.let { out = it }
                        else p.skipTag()
                    })
                    break
                }
            } catch (_: Exception) {}
            out
        }
    }

    /** gradFill — to'xtash nuqtalari (joylashuv tartibida). */
    private fun XmlPullParser.readGradient(theme: Map<String, String>, alpha: Boolean = false): List<String> {
        val out = ArrayList<Pair<Float, String>>()
        children({ n ->
            if (n == "a:gsLst") children({ g -> if (g == "a:gs") { val pos = a("pos")?.toFloatOrNull() ?: 0f; readColor(theme, alpha)?.let { out += pos to it } } else skipTag() })
            else { if (n == "a:lin") gradAngle = (a("ang")?.toFloatOrNull() ?: 5400000f) / 60000f; if (n == "a:path") gradPath = true; skipTag() }
        })
        return out.sortedBy { it.first }.map { it.second }
    }

    private fun adjust(hex: String, mod: Float, off: Float): String {
        val v = hex.toIntOrNull(16) ?: return hex
        fun ch(x: Int) = ((x / 255f * mod + off).coerceIn(0f, 1f) * 255).roundToInt()
        return String.format("%02X%02X%02X", ch((v shr 16) and 255), ch((v shr 8) and 255), ch(v and 255))
    }

    private class Xfrm(var x: Float = 0f, var y: Float = 0f, var w: Float = 0f, var h: Float = 0f, var rot: Float = 0f) {
        var flipH = false
        var flipV = false
    }

    /** Joy egasining maket/master dagi joylashuvi va matn uslubi. */
    private class PhInfo(val xf: Xfrm) {
        val sizes = FloatArray(9)
        var anchor: String? = null
        var align: String? = null
        var color: String? = null
        var bold = false
    }

    /** Master'ning title/body/other uslublari (daraja bo'yicha shrift o'lchami, rang, belgi). */
    private class TxStyles {
        val title = FloatArray(9) { 44f }
        val body = floatArrayOf(28f, 24f, 20f, 18f, 18f, 18f, 18f, 18f, 18f)
        val other = FloatArray(9) { 18f }
        var titleColor: String? = null
        var bodyColor: String? = null
        val bodyBullet = BooleanArray(9) { true }
        var titleBold = false
        var titleCaps = false
        var titleAlign: String? = null
        var bodyAlign: String? = null
        var otherAlign: String? = null
    }

    private fun XmlPullParser.readLevelStyles(sizes: FloatArray, bullets: BooleanArray?, theme: Map<String, String>, color: Array<String?>?, bold: BooleanArray? = null, caps: BooleanArray? = null) {
        children({ n ->
            val m = Regex("a:lvl(\\d)pPr").matchEntire(n)
            if (m != null) {
                val lvl = m.groupValues[1].toInt() - 1
                var hasBullet: Boolean? = null
                if (lvl == 0) a("algn")?.let { al -> lvlAlign = when (al) { "ctr" -> "center"; "r" -> "right"; "just" -> "justify"; else -> "left" } }
                children({ c ->
                    when (c) {
                        "a:defRPr" -> {
                            a("sz")?.toFloatOrNull()?.let { if (lvl in 0..8) sizes[lvl] = it / 100f }
                            if (lvl == 0 && a("b") == "1") bold?.set(0, true)
                            if (lvl == 0 && a("cap") == "all") caps?.set(0, true)
                            children({ d -> if (d == "a:solidFill" && lvl == 0) { val v = readColor(theme); if (color != null && v != null) color[0] = v } else skipTag() })
                        }
                        "a:buNone" -> { hasBullet = false; skipTag() }
                        "a:buChar", "a:buAutoNum" -> { hasBullet = true; skipTag() }
                        else -> skipTag()
                    }
                })
                if (bullets != null && hasBullet != null && lvl in 0..8) bullets[lvl] = hasBullet!!
            } else skipTag()
        })
    }

    private fun masterStyles(b: ByteArray, theme: Map<String, String>): TxStyles {
        val st = TxStyles()
        val p = parser(b)
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "p:txStyles") {
                p.children({ n ->
                    when (n) {
                        "p:titleStyle" -> { val c = arrayOf<String?>(null); val bo = BooleanArray(1); val cp = BooleanArray(1); lvlAlign = null; p.readLevelStyles(st.title, null, theme, c, bo, cp); st.titleCaps = cp[0]; st.titleAlign = lvlAlign; st.titleColor = c[0]; st.titleBold = bo[0] }
                        "p:bodyStyle" -> { val c = arrayOf<String?>(null); lvlAlign = null; p.readLevelStyles(st.body, st.bodyBullet, theme, c); st.bodyAlign = lvlAlign; st.bodyColor = c[0] }
                        "p:otherStyle" -> { lvlAlign = null; p.readLevelStyles(st.other, null, theme, null); st.otherAlign = defAlign ?: lvlAlign }
                        else -> p.skipTag()
                    }
                })
                break
            }
        }
        return st
    }

    private class Ctx(
        val files: Map<String, ByteArray>,
        val rels: Map<String, String>,
        val theme: Map<String, String>,
        val ph: Map<String, PhInfo>,
        val styles: TxStyles,
    )

    fun pptx(input: InputStream, title: String): String {
        val files = readZip(input)
        var sw = 9144000f
        var sh = 5143500f
        val presRels = rels(files, "ppt/presentation.xml")
        val order = ArrayList<String>()
        files["ppt/presentation.xml"]?.let { b ->
            val p = parser(b)
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType != XmlPullParser.START_TAG) continue
                when (p.name) {
                    "p:sldSz" -> { sw = p.a("cx")?.toFloatOrNull() ?: sw; sh = p.a("cy")?.toFloatOrNull() ?: sh }
                    "p:defaultTextStyle" -> { lvlAlign = null; p.readLevelStyles(FloatArray(9), null, schemeDefault, null); defAlign = lvlAlign }
                    "p:sldId" -> p.a("r:id")?.let { presRels[it] }?.let { if (files.containsKey(it)) order += it }
                }
            }
        }
        if (order.isEmpty()) order += files.keys.filter { it.matches(Regex("ppt/slides/slide\\d+\\.xml")) }
            .sortedBy { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        if (order.isEmpty()) throw IllegalStateException("no slides")
        val W = sw / 12700f
        val H = sh / 12700f
        val body = StringBuilder()
        val thumbs = StringBuilder()
        val masterCache = HashMap<String, Triple<TxStyles, Map<String, String>, String?>>()
        val bgs = LinkedHashMap<String, String>()
        order.forEachIndexed { i, path ->
            val inner = StringBuilder()
            var bg = "#FFFFFF"
            var tx = "000000"
            try {
                part = "$i"
                val xml = tagXml(files.getValue(path), PPTX_TAGS)
                val slideRels = rels(files, path)
                val layoutPath = slideRels.values.firstOrNull { it.contains("slideLayouts/") }
                val layoutRels = layoutPath?.let { rels(files, it) } ?: emptyMap()
                val masterPath = layoutRels.values.firstOrNull { it.contains("slideMasters/") }
                val (masterSt, masterTheme, masterBg) = masterCache.getOrPut(masterPath ?: "") {
                    val themePath = masterPath?.let { rels(files, it).values.firstOrNull { v -> v.contains("theme/") } }
                    val th = mapColors(themeColors(files, themePath), masterPath?.let { files[it] }, "p:clrMap")
                    val st = masterPath?.let { files[it] }?.let { masterStyles(it, th) } ?: TxStyles()
                    Triple(st, th, slideBg(files, masterPath, masterPath?.let { files[it] }, th))
                }
                // maket va slayd rang jadvalini almashtirishi mumkin
                val theme = mapColors(mapColors(masterTheme, layoutPath?.let { files[it] }, "a:overrideClrMapping"), xml, "a:overrideClrMapping")
                val styles = if (theme === masterTheme) masterSt else masterPath?.let { files[it] }?.let { masterStyles(it, theme) } ?: masterSt
                tx = theme["tx1"] ?: "000000"
                mathTheme = theme
                val ph = HashMap<String, PhInfo>()
                layoutPath?.let { lp -> files[lp]?.let { collectPlaceholders(it, ph, theme) } }
                masterPath?.let { mp -> files[mp]?.let { b ->
                    val m = HashMap<String, PhInfo>()
                    collectPlaceholders(b, m, theme)
                    m.forEach { (k, v) ->
                        val cur = ph[k]
                        if (cur == null) ph[k] = v
                        else {
                            // maket joylashuv/uslubni bermasa — master'dan meros
                            if (cur.xf.w <= 0f) { cur.xf.x = v.xf.x; cur.xf.y = v.xf.y; cur.xf.w = v.xf.w; cur.xf.h = v.xf.h }
                            for (l in 0 until 9) if (cur.sizes[l] <= 0f) cur.sizes[l] = v.sizes[l]
                            if (cur.anchor == null) cur.anchor = v.anchor
                            if (cur.align == null) cur.align = v.align
                            if (cur.color == null) cur.color = v.color
                        }
                    }
                } }
                bg = slideBg(files, path, xml, theme) ?: slideBg(files, layoutPath, layoutPath?.let { files[it] }, theme) ?: masterBg ?: "#FFFFFF"
                // maket va master'dagi bezak shakllari (logo, chiziqlar) — joy egalarisiz
                val ctxSlide = Ctx(files, slideRels, theme, ph, styles)
                if (showMasterShapes(xml)) {
                    masterPath?.let { mp -> files[mp]?.let { renderShapes(parser(it), inner, Ctx(files, rels(files, mp), theme, ph, styles), decorOnly = true) } }
                    layoutPath?.let { lp -> files[lp]?.let { renderShapes(parser(it), inner, Ctx(files, layoutRels, theme, ph, styles), decorOnly = true) } }
                }
                renderShapes(parser(xml), inner, ctxSlide)
            } catch (e: Throwable) {
                inner.append("<div class=\"sp\" style=\"left:20pt;top:20pt;width:400pt;height:40pt;color:#888\">⚠</div>")
            }
            // fon rasmi ko'p slaydda takrorlanadi — bir marta yoziladi
            val bgClass = if (bg.length > 400) bgs.getOrPut(bg) { "bg${bgs.size}" } else null
            val bgCss = if (bgClass == null) "background:$bg" else ""
            body.append("<div class=\"slide-wrap\" id=\"s$i\"><div class=\"no\">${i + 1} / ${order.size}</div><div class=\"slide${bgClass?.let { " $it" } ?: ""}\" style=\"width:${fmt(W)}pt;height:${fmt(H)}pt;${if (tx != "000000") "color:#$tx;" else ""}$bgCss\">$inner</div></div>")
            thumbs.append("<button onclick=\"go($i)\">${i + 1}</button>")
        }
        return slidesPage(title, (if (bgs.isEmpty()) "" else "<style>" + bgs.entries.joinToString("") { ".${it.value}{background:${it.key}}" } + "</style>") + body.toString(), thumbs.toString(), order.size)
    }

    /** Slaydlar sahifasi (PPTX, PPT, ODP): ro'yxat, raqamlar paneli, namoyish rejimi, konspekt. */
    private fun slidesPage(title: String, body: String, thumbs: String, n: Int): String {
        val css = """
body{padding:10px 0 70px}
.slide-wrap{position:relative;margin:0 auto 16px;width:96%;box-shadow:0 3px 14px rgba(0,0,0,.22);border-radius:6px;overflow:hidden;background:#fff}
.slide{position:relative;transform-origin:0 0;overflow:hidden}
.no{position:absolute;right:8px;bottom:6px;z-index:99;font:12px sans-serif;color:#fff;background:rgba(0,0,0,.45);padding:2px 8px;border-radius:9px}
.sp{position:absolute;box-sizing:border-box;overflow:visible;display:flex;flex-direction:column}
.sp p{margin:0;line-height:1.12}
.sp img{width:100%;height:100%;object-fit:fill;display:block}
.ln{position:absolute;overflow:visible}
table.pt{border-collapse:collapse;width:100%;height:100%}
table.pt td{border:1px solid #fff;padding:4pt;font-size:12pt;vertical-align:top}
.bar{position:fixed;left:0;right:0;bottom:0;display:flex;gap:6px;overflow-x:auto;padding:8px 10px;background:rgba(20,22,30,.92);z-index:200}
.bar button{flex:0 0 auto;min-width:40px;height:34px;border:0;border-radius:10px;background:#2c3040;color:#fff;font:600 14px sans-serif}
.bar button.play{background:#1E6BFF;padding:0 14px}
body.show{background:#000;padding:0}
body.show .slide-wrap{display:none;margin:0;width:100%;border-radius:0;box-shadow:none}
body.show .slide-wrap.cur{display:block;position:fixed;top:50%;left:0;transform:translateY(-50%)}
body.show .bar{display:none}
@media print{.bar{display:none}}
body.mobile .slide-wrap,body.mobile .bar{display:none}
body.mobile #outline{display:block;padding:6px 4px}
.oc{background:#fff;border-radius:12px;margin:8px;padding:12px 16px;box-shadow:0 1px 6px rgba(0,0,0,.15);font-size:17px;line-height:1.45}
.oc p{margin:5px 0}
.on{font:700 12px sans-serif;color:#1E6BFF}
.qx{display:none;position:fixed;top:10px;right:10px;z-index:300;width:42px;height:42px;border-radius:21px;border:0;background:rgba(255,255,255,.18);color:#fff;font:600 20px sans-serif}
body.show .qx{display:block}
.bar button.tb{position:relative;padding:3px;min-width:0;height:auto;background:#2c3040}
.th{position:relative;width:104px;overflow:hidden;border-radius:4px;background:#fff}
.bar button.tb span{position:absolute;left:5px;bottom:4px;font:600 10px sans-serif;background:rgba(0,0,0,.55);color:#fff;border-radius:6px;padding:0 5px}
body.editing .sp.phe{outline:1px dashed #9aa3b5}
@media print{@page{size:A4 landscape;margin:0}body{padding:0;background:#fff}.slide-wrap{page-break-after:always;break-after:page;margin:0 auto!important;border-radius:0;box-shadow:none!important}.no,.qx,#outline{display:none!important}}
"""
        val script = """
var cur=0,n=$n;
function fit(){var w=document.querySelectorAll('.slide-wrap');for(var i=0;i<w.length;i++){var s=w[i].querySelector('.slide');
var cw=w[i].clientWidth||window.innerWidth;var k=cw/s.offsetWidth;s.style.transform='scale('+k+')';w[i].style.height=(s.offsetHeight*k)+'px'}}
function go(i){cur=Math.max(0,Math.min(n-1,i));var e=document.getElementById('s'+cur);if(document.body.classList.contains('show')){mark()}else{e.scrollIntoView({behavior:'smooth',block:'start'})}}
function mark(){var w=document.querySelectorAll('.slide-wrap');for(var i=0;i<w.length;i++)w[i].classList.toggle('cur',i==cur);fit()}
function play(){document.body.classList.add('show');mark()}
function stop(){document.body.classList.remove('show');fit();go(cur)}
var sx=0;document.addEventListener('touchstart',function(e){sx=e.touches[0].clientX},{passive:true});
document.addEventListener('touchend',function(e){if(!document.body.classList.contains('show'))return;var dx=e.changedTouches[0].clientX-sx;
if(dx<-40)go(cur+1);else if(dx>40)go(cur-1);else if(e.changedTouches[0].clientX>window.innerWidth/2)go(cur+1);else go(cur-1)});
window.addEventListener('resize',fit);fit();
function thumbs(){var w=document.querySelectorAll('.slide-wrap'),b=document.querySelectorAll('.bar button.tb');if(w.length>80)return;
for(var i=0;i<w.length&&i<b.length;i++){var s=w[i].querySelector('.slide'),c=s.cloneNode(true),k=104/s.offsetWidth;
c.removeAttribute('id');c.style.transform='scale('+k+')';c.style.position='absolute';c.style.left='0';c.style.top='0';c.style.pointerEvents='none';
var x=c.querySelectorAll('[data-p],[data-r],[data-s],[contenteditable]');for(var j=0;j<x.length;j++){x[j].removeAttribute('data-p');x[j].removeAttribute('data-r');x[j].removeAttribute('data-s');x[j].removeAttribute('contenteditable')}
var box=document.createElement('div');box.className='th';box.style.height=(s.offsetHeight*k)+'px';box.appendChild(c);
var n=document.createElement('span');n.textContent=i+1;b[i].textContent='';b[i].appendChild(box);b[i].appendChild(n)}}
setTimeout(thumbs,60);
var pw=0;function pre(){var w=document.querySelectorAll('.slide-wrap');for(var i=0;i<w.length;i++){w[i].style.width='1040px'}fit()}
function post(){var w=document.querySelectorAll('.slide-wrap');for(var i=0;i<w.length;i++){w[i].style.width=''}fit()}
window.addEventListener('beforeprint',pre);window.addEventListener('afterprint',post);
if(window.matchMedia)window.matchMedia('print').addListener(function(m){if(m.matches)pre();else post()});"""
        val bar = "<div class=\"bar\"><button class=\"play\" onclick=\"play()\">▶</button>${thumbs.replace("<button onclick", "<button class=\"tb\" onclick")}</div><button class=\"qx\" onclick=\"stop()\">✕</button>"
        return page(title, css, body + bar + "<div id=\"outline\"></div>", script, "pptx")
    }

    /** Slayd master shakllarini ko'rsatadimi (showMasterSp="0" bo'lsa yo'q). */
    private fun showMasterShapes(b: ByteArray): Boolean {
        val p = parser(b)
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "p:sld") return p.a("showMasterSp") != "0"
        }
        return true
    }

    /** Slayd foni CSS ko'rinishida: rang, gradient yoki rasm (slayd, maket, usta yoki mavzuning o'zidan). */
    private fun slideBg(files: Map<String, ByteArray>, path: String?, b: ByteArray?, theme: Map<String, String>): String? {
        val p = parser(b ?: return null)
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "p:bg") {
                var c: String? = null
                p.children({ n ->
                    if (n == "p:bgPr") p.children({ m ->
                        when (m) {
                            "a:solidFill" -> c = solidCss(p, theme)
                            "a:gradFill" -> c = gradCss(p, theme)
                            "a:blipFill" -> c = blipCss(p, files, path)
                            else -> p.skipTag()
                        }
                    })
                    else if (n == "p:bgRef") {
                        val idx = p.a("idx")?.toIntOrNull() ?: 0
                        val col = p.readColor(theme)
                        c = if (idx > 1000 && col != null) themeBg(files, theme, idx - 1000, col) ?: "#$col" else col?.let { "#$it" }
                    }
                    else p.skipTag()
                })
                return c
            }
            if (p.eventType == XmlPullParser.START_TAG && p.name == "p:spTree") return null
        }
        return null
    }

    private fun solidCss(p: XmlPullParser, th: Map<String, String>) = p.readColor(th)?.let { "#$it" }

    private fun gradCss(p: XmlPullParser, th: Map<String, String>): String? {
        gradAngle = 90f; gradPath = false
        val g = p.readGradient(th)
        if (g.isEmpty()) return null
        if (g.size == 1) return "#${g[0]}"
        return if (gradPath) "radial-gradient(circle," + g.joinToString(",") { "#$it" } + ")" else "linear-gradient(${fmt(gradAngle + 90f)}deg," + g.joinToString(",") { "#$it" } + ")"
    }

    private fun blipCss(p: XmlPullParser, files: Map<String, ByteArray>, path: String?): String? {
        var id: String? = null; var tile = false
        p.children({ c -> if (c == "a:blip") id = p.a("r:embed") else if (c == "a:tile") tile = true; p.skipTag() })
        val src = image(files, id?.let { rels(files, path ?: return null)[it] }) ?: return null
        return "url('$src') " + if (tile) "0 0/auto repeat" else "center/100% 100% no-repeat"
    }

    /** Mavzudagi fon uslubi (bgFillStyleLst). */
    private fun themeBg(files: Map<String, ByteArray>, theme: Map<String, String>, idx: Int, col: String): String? {
        val path = theme["@theme"] ?: return null
        try {
            val th = theme + ("phClr" to col)
            val p = parser(files[path] ?: return null)
            while (p.next() != XmlPullParser.END_DOCUMENT) if (p.eventType == XmlPullParser.START_TAG && p.name == "a:bgFillStyleLst") {
                var k = 0; var out: String? = null
                p.children({ n ->
                    k++
                    if (k != idx) p.skipTag()
                    else when (n) { "a:solidFill" -> out = solidCss(p, th); "a:gradFill" -> out = gradCss(p, th); "a:blipFill" -> out = blipCss(p, files, path); else -> p.skipTag() }
                })
                return out
            }
        } catch (_: Exception) {}
        return null
    }

    private fun collectPlaceholders(b: ByteArray, out: HashMap<String, PhInfo>, theme: Map<String, String>) {
        val p = parser(b)
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG || p.name != "p:sp") continue
            var key: String? = null
            var type = ""
            val info = PhInfo(Xfrm())
            p.children({ n ->
                when (n) {
                    "p:nvSpPr" -> p.children({ a1 ->
                        if (a1 == "p:nvPr") p.children({ a2 ->
                            if (a2 == "p:ph") { type = p.a("type") ?: "body"; key = type + ":" + (p.a("idx") ?: "") }
                            p.skipTag()
                        }) else p.skipTag()
                    })
                    "p:spPr" -> p.children({ c -> if (c == "a:xfrm") p.readXfrm(info.xf) else p.skipTag() })
                    "p:txBody" -> p.children({ c ->
                        when (c) {
                            "a:bodyPr" -> { info.anchor = p.a("anchor"); p.skipTag() }
                            "a:lstStyle" -> { val col = arrayOf<String?>(null); val bo = BooleanArray(1); lvlAlign = null; p.readLevelStyles(info.sizes, null, theme, col, bo); lvlAlign?.let { info.align = it }; info.color = col[0]; info.bold = bo[0] }
                            else -> p.skipTag()
                        }
                    })
                    else -> p.skipTag()
                }
            })
            val k = key ?: continue
            out.putIfAbsent(k, info)
            out.putIfAbsent(type, info)
            if (type == "ctrTitle") out.putIfAbsent("title", info)
            if (type == "title") out.putIfAbsent("ctrTitle", info)
            if (type == "subTitle" || type == "obj") out.putIfAbsent("body", info)
        }
    }

    private fun XmlPullParser.readXfrm(x: Xfrm, ch: Xfrm? = null) {
        a("rot")?.toFloatOrNull()?.let { x.rot = it / 60000f }
        x.flipH = a("flipH") == "1"
        x.flipV = a("flipV") == "1"
        children({ n ->
            when (n) {
                "a:off" -> { x.x = a("x")?.toFloatOrNull() ?: 0f; x.y = a("y")?.toFloatOrNull() ?: 0f }
                "a:ext" -> { x.w = a("cx")?.toFloatOrNull() ?: 0f; x.h = a("cy")?.toFloatOrNull() ?: 0f }
                "a:chOff" -> ch?.let { it.x = a("x")?.toFloatOrNull() ?: 0f; it.y = a("y")?.toFloatOrNull() ?: 0f }
                "a:chExt" -> ch?.let { it.w = a("cx")?.toFloatOrNull() ?: 0f; it.h = a("cy")?.toFloatOrNull() ?: 0f }
            }
            skipTag()
        })
    }

    /**
     * spTree (yoki guruh) ichidagi shakllarni chizadi. [map] — guruh koordinatalarini slayd
     * koordinatalariga o'tkazadi. [decorOnly] — master/maket'dan faqat bezak shakllari (joy egalarisiz).
     */
    private fun renderShapes(p: XmlPullParser, out: StringBuilder, ctx: Ctx, decorOnly: Boolean = false) {
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "p:spTree") {
                renderTree(p, out, ctx, { it }, decorOnly, 0)
                return
            }
        }
    }

    private fun renderTree(p: XmlPullParser, out: StringBuilder, ctx: Ctx, map: (Xfrm) -> Xfrm, decorOnly: Boolean, depth: Int) {
        p.children({ n -> renderElement(p, n, out, ctx, map, decorOnly, depth) })
    }

    private fun renderElement(p: XmlPullParser, n: String, out: StringBuilder, ctx: Ctx, map: (Xfrm) -> Xfrm, decorOnly: Boolean, depth: Int) {
        when (n) {
            "p:sp", "p:cxnSp" -> { val sid = if (depth == 0 && !decorOnly) p.eid() else null; out.append(renderShape(p, ctx, map, n == "p:cxnSp", decorOnly, sid)) }
            "p:pic" -> { val sid = if (depth == 0 && !decorOnly) p.eid() else null; out.append(renderPic(p, ctx, map, sid)) }
            "p:graphicFrame" -> out.append(if (decorOnly) { p.skipTag(); "" } else { val sid = if (depth == 0) p.eid() else null; renderFrame(p, ctx, map, sid) })
            "p:grpSp" -> {
                if (depth > 12) { p.skipTag(); return }
                val off = Xfrm(); val ch = Xfrm()
                var mapper: (Xfrm) -> Xfrm = map
                p.children({ c ->
                    if (c == "p:grpSpPr") {
                        p.children({ g -> if (g == "a:xfrm") p.readXfrm(off, ch) else p.skipTag() })
                        val sx = if (ch.w > 0) off.w / ch.w else 1f
                        val sy = if (ch.h > 0) off.h / ch.h else 1f
                        mapper = { r -> map(Xfrm(off.x + (r.x - ch.x) * sx, off.y + (r.y - ch.y) * sy, r.w * sx, r.h * sy, r.rot).also { it.flipH = r.flipH; it.flipV = r.flipV }) }
                    } else renderElement(p, c, out, ctx, mapper, decorOnly, depth + 1)
                })
            }
            // yangi xususiyatlar mc:Choice'da, eski mos variant — mc:Fallback'da
            "mc:AlternateContent" -> {
                var done = false
                p.children({ c ->
                    if ((c == "mc:Choice" || c == "mc:Fallback") && !done) {
                        val before = out.length
                        p.children({ cc -> renderElement(p, cc, out, ctx, map, decorOnly, depth + 1) })
                        if (out.length > before) done = true
                    } else p.skipTag()
                })
            }
            else -> p.skipTag()
        }
    }

    /** custGeom → `viewBox=".." ><path d=".."` (birinchi yo'l o'lchamida). */
    private fun XmlPullParser.readCustGeom(): String? {
        val d = StringBuilder()
        var w = 0f
        var h = 0f
        children({ n ->
            if (n == "a:pathLst") children({ pn ->
                if (pn == "a:path") {
                    if (w == 0f) { w = a("w")?.toFloatOrNull() ?: 0f; h = a("h")?.toFloatOrNull() ?: 0f }
                    children({ cmd ->
                        val pts = ArrayList<String>()
                        if (cmd == "a:close") { d.append("Z "); skipTag() }
                        else children({ pt -> if (pt == "a:pt") pts += "${a("x") ?: "0"} ${a("y") ?: "0"}"; skipTag() })
                        when (cmd) {
                            "a:moveTo" -> pts.firstOrNull()?.let { d.append("M $it ") }
                            "a:lnTo" -> pts.firstOrNull()?.let { d.append("L $it ") }
                            "a:cubicBezTo" -> if (pts.size == 3) d.append("C ${pts.joinToString(" ")} ")
                            "a:quadBezTo" -> if (pts.size == 2) d.append("Q ${pts.joinToString(" ")} ")
                        }
                    })
                } else skipTag()
            }) else skipTag()
        })
        if (d.isEmpty() || w <= 0f || h <= 0f) return null
        return "viewBox=\"0 0 ${fmt(w)} ${fmt(h)}\"><path d=\"$d\""
    }

    private fun pos(x: Xfrm): String {
        val tr = ArrayList<String>()
        if (x.rot != 0f) tr += "rotate(${fmt(x.rot)}deg)"
        if (x.flipH) tr += "scaleX(-1)"
        if (x.flipV) tr += "scaleY(-1)"
        return "left:${fmt(x.x / 12700f)}pt;top:${fmt(x.y / 12700f)}pt;width:${fmt(x.w / 12700f)}pt;height:${fmt(x.h / 12700f)}pt;" +
            if (tr.isNotEmpty()) "transform:${tr.joinToString(" ")};" else ""
    }

    private fun renderShape(p: XmlPullParser, ctx: Ctx, map: (Xfrm) -> Xfrm, connector: Boolean, decorOnly: Boolean, sid: String?): String {
        val theme = ctx.theme
        var xf: Xfrm? = null
        var ph: String? = null
        var phType = ""
        var fill: String? = null
        var grad: List<String>? = null
        var line: String? = null
        var lineW = 0.75f
        var noLine = false
        var geom = "rect"
        var imgFill: String? = null
        var anchor: String? = null
        val insets = floatArrayOf(7.2f, 3.6f, 7.2f, 3.6f)
        var txBox = false
        var styleFill: String? = null
        var styleGrad: List<String>? = null
        var styleFont: String? = null
        var styleLine: String? = null
        var noFill = false
        var fontScale = 1f
        var vert = false
        var custPath: String? = null
        var ang = 90f
        var round = 0.16667f
        val ownSizes = FloatArray(9)
        var ownColor: String? = null
        var ownAlign: String? = null
        val paras = ArrayList<PptPara>()
        p.children({ n ->
            when (n) {
                "p:nvSpPr", "p:nvCxnSpPr" -> p.children({ a1 ->
                    when (a1) {
                        "p:cNvSpPr" -> { txBox = p.a("txBox") == "1"; p.skipTag() }
                        "p:nvPr" -> p.children({ a2 ->
                            if (a2 == "p:ph") { phType = p.a("type") ?: "body"; ph = phType + ":" + (p.a("idx") ?: "") }
                            p.skipTag()
                        })
                        else -> p.skipTag()
                    }
                })
                "p:style" -> p.children({ c ->
                    when (c) {
                        "a:fillRef" -> { val idx = p.a("idx"); val col = p.readColor(theme); if (idx != "0" && col != null) { val f = themeFill(ctx.files, theme, idx?.toIntOrNull() ?: 1, col); if (f.size > 1) styleGrad = f else styleFill = f[0] } }
                        "a:lnRef" -> { val idx = p.a("idx"); val col = p.readColor(theme); if (idx != "0") styleLine = col }
                        "a:fontRef" -> styleFont = p.readColor(theme)
                        else -> p.skipTag()
                    }
                })
                "p:spPr" -> p.children({ c ->
                    when (c) {
                        "a:xfrm" -> { val x = Xfrm(); p.readXfrm(x); xf = x }
                        "a:solidFill" -> fill = p.readColor(theme, true)
                        "a:gradFill" -> { gradAngle = 90f; grad = p.readGradient(theme, true); ang = gradAngle }
                        "a:noFill" -> { noFill = true; p.skipTag() }
                        "a:prstGeom" -> { geom = p.a("prst") ?: "rect"
                            p.children({ v -> if (v == "a:avLst") p.children({ if (geom == "roundRect") p.a("fmla")?.removePrefix("val ")?.trim()?.toFloatOrNull()?.let { round = (it / 100000f).coerceIn(0f, .5f) }; p.skipTag() }) else p.skipTag() }) }
                        "a:custGeom" -> { geom = "cust"; custPath = p.readCustGeom() }
                        "a:ln" -> {
                            p.a("w")?.toFloatOrNull()?.let { lineW = maxOf(0.5f, it / 12700f) }
                            p.children({ l ->
                                when (l) {
                                    "a:solidFill" -> line = p.readColor(theme, true)
                                    "a:noFill" -> { noLine = true; p.skipTag() }
                                    else -> p.skipTag()
                                }
                            })
                        }
                        "a:blipFill" -> p.children({ bf -> if (bf == "a:blip") { imgFill = p.a("r:embed"); p.skipTag() } else p.skipTag() })
                        else -> p.skipTag()
                    }
                })
                "p:txBody" -> p.children({ c ->
                    when (c) {
                        "a:bodyPr" -> {
                            anchor = p.a("anchor") ?: anchor
                            vert = p.a("vert").let { it != null && it != "horz" }
                            p.a("lIns")?.toFloatOrNull()?.let { insets[0] = it / 12700f }
                            p.a("tIns")?.toFloatOrNull()?.let { insets[1] = it / 12700f }
                            p.a("rIns")?.toFloatOrNull()?.let { insets[2] = it / 12700f }
                            p.a("bIns")?.toFloatOrNull()?.let { insets[3] = it / 12700f }
                            p.children({ b ->
                                if (b == "a:normAutofit") p.a("fontScale")?.toFloatOrNull()?.let { fontScale = it / 100000f }
                                p.skipTag()
                            })
                        }
                        "a:lstStyle" -> { val c1 = arrayOf<String?>(null); lvlAlign = null; p.readLevelStyles(ownSizes, null, theme, c1); ownColor = c1[0]; ownAlign = lvlAlign }
                        "a:p" -> paras += readPptPara(p, theme)
                        else -> p.skipTag()
                    }
                })
                else -> p.skipTag()
            }
        })
        if (decorOnly && ph != null) return ""
        if (fill == null && grad == null && !noFill) grad = styleGrad
        val phInfo = ph?.let { ctx.ph[it] ?: ctx.ph[phType] }
        val box = xf ?: phInfo?.xf?.takeIf { it.w > 0 }?.let { Xfrm(it.x, it.y, it.w, it.h) } ?: return ""
        val m = map(box)
        val isLine = connector || geom.startsWith("line") || geom.contains("Connector")
        if (isLine) {
            val col = if (noLine) return "" else line ?: styleLine ?: "000000"
            val w = m.w / 12700f
            val h = m.h / 12700f
            val x1 = if (m.flipH) w else 0f
            val y1 = if (m.flipV) h else 0f
            val rot = if (m.rot != 0f) "transform:rotate(${fmt(m.rot)}deg);" else ""
            return "<svg class=\"ln\" style=\"left:${fmt(m.x / 12700f)}pt;top:${fmt(m.y / 12700f)}pt;width:${fmt(maxOf(w, 1f))}pt;height:${fmt(maxOf(h, 1f))}pt;$rot\" " +
                "viewBox=\"0 0 ${fmt(maxOf(w, 1f))} ${fmt(maxOf(h, 1f))}\"><line x1=\"${fmt(x1)}\" y1=\"${fmt(y1)}\" x2=\"${fmt(w - x1)}\" y2=\"${fmt(h - y1)}\" stroke=\"#$col\" stroke-width=\"${fmt(lineW)}\"/></svg>"
        }
        val isShape = ph == null && !txBox
        val cp = custPath
        if (geom == "cust" && cp != null && paras.all { it.runs.isEmpty() }) {
            val fillCol = if (noFill) "none" else (fill ?: grad?.firstOrNull() ?: styleFill)?.let { "#$it" } ?: "none"
            val strokeCol = if (noLine) "none" else (line ?: styleLine)?.let { "#$it" } ?: "none"
            if (fillCol == "none" && strokeCol == "none") return ""
            return "<svg class=\"ln\" style=\"${pos(m)}\" preserveAspectRatio=\"none\" $cp fill=\"$fillCol\" stroke=\"$strokeCol\" stroke-width=\"${fmt(lineW)}\" vector-effect=\"non-scaling-stroke\"/></svg>"
        }
        val st = StringBuilder(pos(m))
        val bgColor = if (noFill) null else fill ?: if (isShape && grad == null) styleFill else null
        when {
            bgColor != null -> st.append("background:#$bgColor;")
            grad != null && grad!!.isNotEmpty() && !noFill -> st.append("background:linear-gradient(${fmt(ang + 90f)}deg,${grad!!.joinToString(",") { "#$it" }}${if (grad!!.size == 1) ",#" + grad!![0] else ""});")
        }
        if (!noLine) (line ?: if (isShape && (bgColor != null || grad != null)) styleLine else null)?.let { st.append("border:${fmt(lineW)}pt solid #$it;") }
        when (geom) {
            "ellipse", "flowChartConnector" -> st.append("border-radius:50%;")
            "roundRect", "flowChartAlternateProcess" -> st.append("border-radius:${fmt(minOf(m.w, m.h) / 12700f * round)}pt;")
            "triangle" -> st.append("clip-path:polygon(50% 0,100% 100%,0 100%);")
            "rtTriangle" -> st.append("clip-path:polygon(0 0,100% 100%,0 100%);")
            "diamond", "flowChartDecision" -> st.append("clip-path:polygon(50% 0,100% 50%,50% 100%,0 50%);")
            "hexagon" -> st.append("clip-path:polygon(25% 0,75% 0,100% 50%,75% 100%,25% 100%,0 50%);")
            "rightArrow" -> st.append("clip-path:polygon(0 25%,65% 25%,65% 0,100% 50%,65% 100%,65% 75%,0 75%);")
            "leftArrow" -> st.append("clip-path:polygon(100% 25%,35% 25%,35% 0,0 50%,35% 100%,35% 75%,100% 75%);")
            "chevron" -> st.append("clip-path:polygon(0 0,75% 0,100% 50%,75% 100%,0 100%,25% 50%);")
            "homePlate" -> st.append("clip-path:polygon(0 0,80% 0,100% 50%,80% 100%,0 100%);")
            "parallelogram" -> st.append("clip-path:polygon(25% 0,100% 0,75% 100%,0 100%);")
            "pentagon" -> st.append("clip-path:polygon(50% 0,100% 38%,82% 100%,18% 100%,0 38%);")
        }
        st.append("padding:${fmt(insets[1])}pt ${fmt(insets[2])}pt ${fmt(insets[3])}pt ${fmt(insets[0])}pt;")
        // matn uslubi: slayd → maket joy egasi → master txStyles
        val styles = ctx.styles
        val levelSizes: FloatArray = when (phType) {
            "title", "ctrTitle" -> styles.title
            "body", "obj", "subTitle" -> styles.body
            "" -> styles.other
            else -> styles.other
        }
        val sizes = FloatArray(9) { lvl ->
            val fromPh = phInfo?.sizes?.get(lvl) ?: 0f
            when {
                ownSizes[lvl] > 0f -> ownSizes[lvl]
                fromPh > 0f -> fromPh
                phType == "subTitle" -> 20f
                phType in setOf("dt", "ftr", "sldNum") -> 12f
                else -> levelSizes[lvl]
            }
        }
        val defAlign = ownAlign ?: phInfo?.align ?: when {
            phType == "ctrTitle" || phType == "title" -> styles.titleAlign
            phType == "body" || phType == "obj" || phType == "subTitle" -> styles.bodyAlign
            else -> styles.otherAlign
        }
        val bullets = if (phType == "body" || phType == "obj") styles.bodyBullet else null
        val defColor = when {
            ownColor != null -> ownColor
            isShape && styleFont != null -> styleFont
            phInfo?.color != null -> phInfo.color
            phType == "title" || phType == "ctrTitle" -> styles.titleColor ?: theme["tx1"]
            phType == "body" || phType == "obj" || phType == "subTitle" -> styles.bodyColor ?: theme["tx1"]
            else -> theme["tx1"]
        }
        val bold = (phType == "title" || phType == "ctrTitle") && (styles.titleBold || phInfo?.bold == true)
        val text = StringBuilder()
        val caps = (phType == "title" || phType == "ctrTitle") && styles.titleCaps
        val nums = IntArray(9)
        for (pp in paras) {
            val l = pp.lvl.coerceIn(0, 8)
            if (pp.runs.isNotEmpty()) {
                if (pp.auto != null) { nums[l] = if (nums[l] == 0) pp.start else nums[l] + 1; pp.bullet = autoNum(pp.auto!!, nums[l]) } else nums[l] = 0
                for (k in l + 1..8) nums[k] = 0
            }
            text.append(pp.html(sizes, defAlign, bullets, defColor, fontScale, bold).let { h -> if (caps) h.replaceFirst("style=\"", "style=\"text-transform:uppercase;") else h })
        }
        val anc = anchor ?: phInfo?.anchor ?: if (phType == "title" || phType == "ctrTitle") "ctr" else "t"
        st.append("justify-content:${when (anc) { "ctr" -> "center"; "b" -> "flex-end"; else -> "flex-start" }};")
        if (vert) st.append("writing-mode:vertical-rl;")
        val img = imgFill?.let { image(ctx.files, ctx.rels[it]) }?.let { "<img src=\"$it\" style=\"position:absolute;inset:0\">" } ?: ""
        if (img.isEmpty() && text.isEmpty() && bgColor == null && grad == null && line == null) return ""
        val sa = sid?.let { " data-s=\"$it\"" } ?: ""
        val phe = if (ph != null && paras.all { it.runs.isEmpty() }) " phe" else ""
        // guruh ichidagi shakllar: surib bo'lmaydi, lekin matni tahrirlanadi
        val tx = if (sid == null && !decorOnly && paras.isNotEmpty()) " data-tx=\"1\"" else ""
        return "<div class=\"sp$phe\"$sa$tx style=\"$st\">$img$text</div>"
    }

    private class PptRun(val text: String, val css: String, val size: Float, val br: Boolean = false, val id: String? = null, val obj: Boolean = false) { var html: String? = null }

    /** PowerPoint raqamli ro'yxat belgisi: arabicPeriod → "1.", alphaLcParenR → "a)", romanUcPeriod → "I." */
    private fun autoNum(type: String, n: Int): String {
        val c = when {
            type.startsWith("alpha") -> { var x = n; val t = StringBuilder(); while (x > 0) { t.insert(0, 'A' + (x - 1) % 26); x = (x - 1) / 26 }; t.toString() }
            type.startsWith("roman") -> roman(n)
            else -> n.toString()
        }.let { if (type.contains("Lc")) it.lowercase() else it }
        return if (type.endsWith("ParenBoth")) "($c)" else if (type.endsWith("ParenR")) "$c)" else if (type.endsWith("Period")) "$c." else c
    }

    private inner class PptPara(val align: String?, var bullet: String?, val noBullet: Boolean, val lvl: Int, val defSz: Float, val runs: List<PptRun>, val spaceBefore: Float, val id: String?) {
        var auto: String? = null
        var start = 1
        var indent: Float? = null
        var marL: Float? = null
        fun html(sizes: FloatArray, defAlign: String?, bullets: BooleanArray?, defColor: String?, scale: Float, bold: Boolean): String {
            val base = (if (defSz > 0) defSz else sizes[lvl.coerceIn(0, 8)]) * scale
            val st = StringBuilder("font-size:${fmt(base)}pt;")
            (align ?: defAlign)?.let { st.append("text-align:$it;") }
            defColor?.let { st.append("color:#$it;") }
            if (bold) st.append("font-weight:bold;")
            if (spaceBefore > 0) st.append("margin-top:${fmt(spaceBefore * scale)}pt;")
            val pa = id?.let { " data-p=\"$it\"" } ?: ""
            if (runs.isEmpty()) return "<p$pa style=\"$st\"><br></p>"
            val b = when {
                noBullet -> null
                bullet != null -> bullet
                bullets != null && bullets[lvl.coerceIn(0, 8)] -> if (lvl == 0) "•" else "–"
                else -> null
            }
            if (b != null) st.append("padding-left:${18 + lvl * 20}pt;text-indent:-16pt;") else {
                val ml = marL ?: if (lvl > 0) lvl * 20f else 0f
                if (ml > 0) st.append("padding-left:${fmt(ml)}pt;")
                indent?.takeIf { it > 0 || ml > 0 }?.let { st.append("text-indent:${fmt(maxOf(it, -ml))}pt;") }
            }
            val body = runs.joinToString("") { r ->
                if (r.br) "<br>" else {
                    val css = r.css + if (r.size > 0) "font-size:${fmt(r.size * scale)}pt;" else ""
                    val ra = (r.id?.let { " data-r=\"$it\"" } ?: "") + if (r.obj && r.id != null) " data-obj=\"1\" contenteditable=\"false\"" else ""
                    if (css.isEmpty() && ra.isEmpty()) esc(r.text) else "<span$ra${if (css.isEmpty()) "" else " style=\"$css\""}>${r.html ?: esc(r.text)}</span>"
                }
            }
            return "<p$pa style=\"$st\">${if (b != null) "<span class=\"bul\" contenteditable=\"false\" style=\"display:inline-block;width:16pt;text-indent:0\">${esc(b)}</span>" else ""}$body</p>"
        }
    }

    private fun readPptPara(p: XmlPullParser, theme: Map<String, String>): PptPara {
        val pid = p.eid()
        var align: String? = null
        var bullet: String? = null
        var noBullet = false
        var auto: String? = null
        var start = 1
        var indent: Float? = null
        var marL: Float? = null
        var lvl = 0
        var defSz = 0f
        var spaceBefore = 0f
        val runs = ArrayList<PptRun>()
        p.children({ n ->
            when (n) {
                "a:pPr" -> {
                    align = when (p.a("algn")) { "ctr" -> "center"; "r" -> "right"; "just" -> "justify"; "l" -> "left"; else -> null }
                    lvl = p.a("lvl")?.toIntOrNull() ?: 0
                    indent = p.a("indent")?.toFloatOrNull()?.let { it / 12700f }
                    marL = p.a("marL")?.toFloatOrNull()?.let { it / 12700f }
                    p.children({ c ->
                        when (c) {
                            "a:buChar" -> { bullet = p.a("char"); p.skipTag() }
                            "a:buAutoNum" -> { bullet = "•"; auto = p.a("type") ?: "arabicPeriod"; start = p.a("startAt")?.toIntOrNull() ?: 1; p.skipTag() }
                            "a:buNone" -> { noBullet = true; p.skipTag() }
                            "a:defRPr" -> { p.a("sz")?.toFloatOrNull()?.let { defSz = it / 100f }; p.skipTag() }
                            "a:spcBef" -> p.children({ s -> if (s == "a:spcPts") p.a("val")?.toFloatOrNull()?.let { spaceBefore = it / 100f }; p.skipTag() })
                            else -> p.skipTag()
                        }
                    })
                }
                "a:r", "a:fld" -> {
                    val rid = p.eid()
                    val isFld = n == "a:fld"
                    var css = ""
                    var size = 0f
                    val t = StringBuilder()
                    p.children({ c ->
                        when (c) {
                            "a:rPr" -> {
                                val sb = StringBuilder()
                                p.a("sz")?.toFloatOrNull()?.let { size = it / 100f }
                                when (p.a("b")) { "1" -> sb.append("font-weight:bold;"); "0" -> sb.append("font-weight:normal;") }
                                if (p.a("i") == "1") sb.append("font-style:italic;")
                                if (p.a("u").let { it != null && it != "none" }) sb.append("text-decoration:underline;")
                                if (p.a("strike").let { it != null && it != "noStrike" }) sb.append("text-decoration:line-through;")
                                when (p.a("cap")) { "all" -> sb.append("text-transform:uppercase;"); "small" -> sb.append("font-variant:small-caps;") }
                                p.children({ x ->
                                    when (x) {
                                        "a:solidFill" -> p.readColor(theme)?.let { sb.append("color:#$it;") }
                                        "a:gradFill" -> p.readGradient(theme).firstOrNull()?.let { sb.append("color:#$it;") }
                                        "a:highlight" -> p.readColor(theme)?.let { sb.append("background:#$it;") }
                                        "a:latin" -> { p.a("typeface")?.takeIf { !it.startsWith("+") }?.let { sb.append("font-family:'$it',sans-serif;") }; p.skipTag() }
                                        else -> p.skipTag()
                                    }
                                })
                                css = sb.toString()
                            }
                            "a:t" -> p.children({ p.skipTag() }, { t.append(it) })
                            else -> p.skipTag()
                        }
                    })
                    runs += PptRun(t.toString(), css, size, id = rid, obj = isFld)
                }
                "a14:m" -> { val rid = p.eid(); val h = math(p); runs += PptRun("", "", 0f, id = rid, obj = true).also { it.html = h } }
                "a:br" -> { runs += PptRun("", "", 0f, br = true); p.skipTag() }
                "a:endParaRPr" -> { p.a("sz")?.toFloatOrNull()?.let { if (defSz == 0f && runs.isEmpty()) defSz = it / 100f }; p.skipTag() }
                else -> p.skipTag()
            }
        })
        return PptPara(align, bullet, noBullet, lvl, defSz, runs, spaceBefore, pid).also { it.auto = auto; it.start = start; it.indent = indent; it.marL = marL }
    }

    private fun renderPic(p: XmlPullParser, ctx: Ctx, map: (Xfrm) -> Xfrm, sid: String?): String {
        var rid: String? = null
        val xf = Xfrm()
        var crop: FloatArray? = null
        var ph: String? = null
        var phType = ""
        p.children({ n ->
            when (n) {
                "p:nvPicPr" -> p.children({ a1 ->
                    if (a1 == "p:nvPr") p.children({ a2 ->
                        if (a2 == "p:ph") { phType = p.a("type") ?: "pic"; ph = phType + ":" + (p.a("idx") ?: "") }
                        p.skipTag()
                    }) else p.skipTag()
                })
                "p:blipFill" -> p.children({ c ->
                    when (c) {
                        "a:blip" -> { rid = p.a("r:embed"); p.skipTag() }
                        "a:srcRect" -> {
                            val l = (p.a("l")?.toFloatOrNull() ?: 0f) / 100000f; val t = (p.a("t")?.toFloatOrNull() ?: 0f) / 100000f
                            val r = (p.a("r")?.toFloatOrNull() ?: 0f) / 100000f; val b = (p.a("b")?.toFloatOrNull() ?: 0f) / 100000f
                            if (l + t + r + b > 0f) crop = floatArrayOf(l, t, r, b)
                            p.skipTag()
                        }
                        else -> p.skipTag()
                    }
                })
                "p:spPr" -> p.children({ c -> if (c == "a:xfrm") p.readXfrm(xf) else p.skipTag() })
                else -> p.skipTag()
            }
        })
        val src = image(ctx.files, rid?.let { ctx.rels[it] }) ?: return ""
        // rasm joy egasida bo'lsa, o'lchami maket/master'dan olinadi
        if (xf.w <= 0f || xf.h <= 0f) {
            val info = ph?.let { ctx.ph[it] ?: ctx.ph[phType] } ?: return ""
            xf.x = info.xf.x; xf.y = info.xf.y; xf.w = info.xf.w; xf.h = info.xf.h
            if (xf.w <= 0f) return ""
        }
        val c = crop
        val img = if (c != null && c[0] + c[2] < 1f && c[1] + c[3] < 1f) {
            // kesilgan rasm: kattaroq qilib, ko'rinadigan qismini siljitamiz
            val sw = 1f / (1f - c[0] - c[2]); val sh = 1f / (1f - c[1] - c[3])
            "<img src=\"$src\" style=\"position:absolute;width:${fmt(sw * 100)}%;height:${fmt(sh * 100)}%;left:${fmt(-c[0] * sw * 100)}%;top:${fmt(-c[1] * sh * 100)}%;max-width:none\">"
        } else "<img src=\"$src\">"
        return "<div class=\"sp\"${sid?.let { " data-s=\"$it\"" } ?: ""} style=\"${pos(map(xf))}padding:0;overflow:hidden\">$img</div>"
    }

    private fun renderFrame(p: XmlPullParser, ctx: Ctx, map: (Xfrm) -> Xfrm, sid: String?): String {
        val theme = ctx.theme
        val xf = Xfrm()
        var chart: String? = null
        val colW = ArrayList<Float>()
        val spans = HashMap<Int, Int>() // qator*1000+ustun → gridSpan
        var cellSz = 0f
        val rows = ArrayList<List<Pair<String, String?>>>()
        val rowH = ArrayList<Float>()
        val vspans = HashMap<Int, Int>()
        val anchors = HashMap<Int, String>()
        var firstRow = false; var band = false; var styleId = ""
        p.children({ n ->
            when (n) {
                "p:xfrm" -> p.readXfrm(xf)
                "a:graphic" -> {
                    val depth = p.depth
                    var row: ArrayList<Pair<String, String?>>? = null
                    var cell: StringBuilder? = null
                    var cellFill: String? = null
                    while (true) {
                        val ev = p.next()
                        if (ev == XmlPullParser.END_DOCUMENT) break
                        if (ev == XmlPullParser.END_TAG && p.depth == depth) break
                        if (ev == XmlPullParser.START_TAG) when (p.name) {
                            "a:tr" -> { row = ArrayList(); rowH += (p.a("h")?.toFloatOrNull() ?: 0f) / 12700f }
                            "a:tblPr" -> { firstRow = p.a("firstRow") == "1"; band = p.a("bandRow") == "1" }
                            "a:tableStyleId" -> styleId = p.nextText().trim().uppercase()
                            "c:chart" -> if (chart == null) chart = p.a("r:id")
                            "a:gridCol" -> colW += p.a("w")?.toFloatOrNull() ?: 0f
                            "a:tc" -> {
                                if (p.a("hMerge") == "1" || p.a("vMerge") == "1") { p.skipTag(); continue }
                                p.a("rowSpan")?.toIntOrNull()?.let { if (it > 1) vspans[rows.size * 1000 + (row?.size ?: 0)] = it }
                                p.a("gridSpan")?.toIntOrNull()?.let { if (it > 1) spans[rows.size * 1000 + (row?.size ?: 0)] = it }
                                cell = StringBuilder(); cellFill = null
                            }
                            "a:p" -> cell?.let { cl ->
                                var al = ""; val t = StringBuilder()
                                p.children({ c ->
                                    when (c) {
                                        "a:pPr" -> { al = when (p.a("algn")) { "ctr" -> "center"; "r" -> "right"; "just" -> "justify"; else -> "" }; p.skipTag() }
                                        "a:r", "a:fld" -> {
                                            val css = StringBuilder(); val txt = StringBuilder()
                                            p.children({ x ->
                                                when (x) {
                                                    "a:rPr" -> {
                                                        val z = (p.a("sz")?.toFloatOrNull() ?: 0f) / 100f
                                                        if (z > 0) { if (cellSz == 0f) cellSz = z; if (z != cellSz) css.append("font-size:${fmt(z)}pt;") }
                                                        p.a("b")?.let { css.append(if (it == "1" || it == "true") "font-weight:bold;" else "font-weight:normal;") }
                                                        if (p.a("i").let { it == "1" || it == "true" }) css.append("font-style:italic;")
                                                        if (p.a("u").let { it != null && it != "none" }) css.append("text-decoration:underline;")
                                                        p.children({ f ->
                                                            when (f) {
                                                                "a:solidFill" -> p.readColor(theme)?.let { css.append("color:#$it;") }
                                                                "a:latin" -> { p.a("typeface")?.takeIf { !it.startsWith("+") }?.let { css.append("font-family:'${esc(it.replace("'", ""))}',sans-serif;") }; p.skipTag() }
                                                                else -> p.skipTag()
                                                            }
                                                        })
                                                    }
                                                    "a:t" -> p.children({ p.skipTag() }, { txt.append(it) })
                                                    else -> p.skipTag()
                                                }
                                            })
                                            t.append(if (css.isEmpty()) esc(txt.toString()) else "<span style=\"$css\">${esc(txt.toString())}</span>")
                                        }
                                        "a:br" -> { t.append("<br>"); p.skipTag() }
                                        "m:oMath", "m:oMathPara", "a14:m" -> t.append(math(p))
                                        else -> p.skipTag()
                                    }
                                })
                                cl.append("<div${if (al.isEmpty()) "" else " style=\"text-align:$al\""}>${t.ifEmpty { "<br>" }}</div>")
                            }
                            "a:tcPr" -> {
                                when (p.a("anchor")) { "ctr" -> "middle"; "b" -> "bottom"; else -> null }?.let { anchors[rows.size * 1000 + (row?.size ?: 0)] = it }
                                p.children({ c -> when (c) { "a:solidFill" -> cellFill = p.readColor(theme, true); "a:gradFill" -> cellFill = p.readGradient(theme, true).firstOrNull(); "a:noFill" -> { cellFill = "FFFFFF00"; p.skipTag() }; else -> p.skipTag() } })
                                // tcPr tugadi — END_TAG children ichida iste'mol qilindi
                            }
                        }
                        else if (ev == XmlPullParser.END_TAG) when (p.name) {
                            "a:tc" -> { cell?.let { row?.add(it.toString() to cellFill) }; cell = null }
                            "a:tr" -> { row?.let { rows += it }; row = null }
                        }
                    }
                }
                else -> p.skipTag()
            }
        })
        chart?.let { c -> ctx.rels[c]?.let { ctx.files[it] }?.let { b ->
            val m = map(xf)
            val svg = try { ChartSvg.render(b, m.w / 12700f, m.h / 12700f, theme) } catch (_: Exception) { "" }
            if (svg.isNotEmpty()) return "<div class=\"sp\"${sid?.let { " data-s=\"$it\"" } ?: ""} style=\"${pos(m)}padding:0\">$svg</div>"
        } }
        if (rows.isEmpty()) return ""
        val sb = StringBuilder("<div class=\"sp\"${sid?.let { " data-s=\"$it\"" } ?: ""} style=\"${pos(map(xf))}padding:0\"><table class=\"pt\"${if (cellSz > 0) " style=\"font-size:${fmt(cellSz)}pt\"" else ""}>")
        val accent = theme["accent1"] ?: "4472C4"
        val grid = styleId == "{5940675A-B579-460E-94D1-54222C63F5DA}"
        val plain = grid || styleId.isEmpty() || styleId == "{2D5ABB26-0587-4C30-8999-92F81FD0307C}"
        val tw = colW.sum()
        if (tw > 0) sb.append("<colgroup>").append(colW.joinToString("") { "<col style=\"width:${fmt(it / tw * 100)}%\">" }).append("</colgroup>")
        rows.forEachIndexed { i, r ->
            sb.append(if (rowH.getOrElse(i) { 0f } > 0) "<tr style=\"height:${fmt(rowH[i])}pt\">" else "<tr>")
            r.forEachIndexed { ci, (c, f) ->
                val key = i * 1000 + ci
                val sp = (spans[key]?.let { " colspan=\"$it\"" } ?: "") + (vspans[key]?.let { " rowspan=\"$it\"" } ?: "")
                val head = firstRow && i == 0
                // uslubsiz jadval (No Style) — fonsiz; aks holda odatdagi "Medium Style 2"
                val bg = f ?: if (plain) null else if (head) accent else if (band && (i - (if (firstRow) 1 else 0)) % 2 == 0) adjust(accent, .4f, .6f) else adjust(accent, .2f, .8f)
                val css = (bg?.let { "background:#$it;" } ?: "") + (if (head && !plain) "color:#${theme["bg1"] ?: "FFFFFF"};font-weight:bold;" else "") +
                    (if (grid) "border:1px solid;" else if (plain) "border:0;" else "") + (anchors[key]?.let { "vertical-align:$it;" } ?: "")
                sb.append("<td$sp style=\"$css\">$c</td>")
            }
            sb.append("</tr>")
        }
        sb.append("</table></div>")
        return sb.toString()
    }

    // ---------------------------------------------------------------- CSV

    fun csv(text: String, title: String): String {
        val sep = listOf(',', ';', '\t').maxByOrNull { c -> text.lineSequence().take(5).sumOf { l -> l.count { it == c } } } ?: ','
        val cells = HashMap<Long, String>()
        text.lineSequence().take(10000).forEachIndexed { i, line ->
            if (line.isNotEmpty()) parseCsvLine(line, sep).forEachIndexed { c, v -> if (c < 256) cells[i.toLong() * 1000 + c] = v }
        }
        return sheetsPage(title, listOf(title.substringBeforeLast('.') to gridTable(cells)))
    }

    private fun parseCsvLine(line: String, sep: Char): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var q = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                q && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                c == '"' -> q = !q
                c == sep && !q -> { out += sb.toString(); sb.setLength(0) }
                else -> sb.append(c)
            }
            i++
        }
        out += sb.toString()
        return out
    }

    // ---------------------------------------------------------------- universal kirish

    /** Formatga qarab HTML ko'rinish; PDF, matn va noma'lum formatlar uchun null. */
    fun render(fmt: Fmt, bytes: ByteArray, title: String): String? = when (fmt) {
        Fmt.DOCX -> docx(bytes.inputStream(), title)
        Fmt.XLSX -> xlsx(bytes.inputStream(), title)
        Fmt.PPTX -> pptx(bytes.inputStream(), title)
        Fmt.CSV -> csv(decodeText(bytes), title)
        Fmt.DOC -> legacyDoc(bytes, title)
        Fmt.XLS -> legacyXls(bytes, title)
        Fmt.PPT -> legacyPpt(bytes, title)
        Fmt.ODT -> odt(bytes, title)
        Fmt.ODS -> ods(bytes, title)
        Fmt.ODP -> odp(bytes, title)
        Fmt.RTF -> rtf(bytes, title)
        Fmt.EPUB -> epub(bytes, title)
        Fmt.HTML -> foreignHtml(bytes, title)
        Fmt.IMAGE -> imagePage(bytes, title)
        Fmt.TXT -> textDoc(decodeText(bytes), title)
        Fmt.ENCRYPTED -> throw EncryptedException()
        else -> null
    }

    /** Sahifalarga bo'linadigan oddiy hujjat (DOC, ODT, RTF). */
    private fun flowPage(title: String, body: String, pageW: Float = 595f, pageH: Float = 842f, margin: Float = 64f, extra: String = "", attrs: String = "", csp: Boolean = false): String {
        val css = pageCss(pageW, pageH, "${fmt(margin)}pt", 11f, "1.35") + """
p{margin:0 0 6pt}
h1{font-size:20pt;margin:12pt 0 6pt}h2{font-size:16pt;margin:10pt 0 5pt}h3,h4,h5,h6{font-size:13pt;margin:8pt 0 4pt}
table.t{border-collapse:collapse;margin:6pt 0;max-width:100%}
table.t td{border:1px solid #999;padding:3pt 5pt;vertical-align:top}
table.t td p{margin:0}
ul,ol{margin:0 0 6pt;padding-left:22pt}
$extra"""
        val m = fmt(margin)
        val pg = "{\"eo\":0,\"s\":[{\"w\":${fmt(pageW)},\"h\":${fmt(pageH)},\"mt\":$m,\"mr\":$m,\"mb\":$m,\"ml\":$m,\"hd\":36,\"fd\":36,\"ty\":\"n\",\"tp\":0,\"cols\":1,\"gap\":36,\"st\":-1,\"hf\":{}}]}"
        return page(title, css, "<div id=\"docwrap\"><div id=\"doc\"><div class=\"page\">$body</div></div></div>", "", "docx", " data-pg='$pg'$attrs", csp)
    }

    // ---------------------------------------------------------------- eski binar formatlar

    fun legacyDoc(bytes: ByteArray, title: String): String {
        val cfb = Cfb(bytes)
        val rich = try { LegacyReaders.docRich(cfb) } catch (e: LegacyReaders.EncryptedLegacy) { throw EncryptedException() } catch (_: Exception) { null }
        if (rich != null && rich.any { p -> p.runs.any { it.text.isNotBlank() } }) return flowPage(title, richDocHtml(rich))
        val paras = try { LegacyReaders.docParagraphs(cfb) } catch (e: LegacyReaders.EncryptedLegacy) { throw EncryptedException() }
        val sb = StringBuilder()
        fun para(raw: String) {
            val txt = raw.replace('\u000b', '\n').replace('\t', ' ')
            sb.append(if (txt.isBlank()) "<p><br></p>" else "<p>${esc(txt).replace("\n", "<br>")}</p>")
        }
        var i = 0
        while (i < paras.size) {
            val raw = paras[i]
            if (raw == "\u000c") { sb.append("<div class=\"pb\" data-brk=\"after\"></div>"); i++; continue }
            if (!raw.contains('\u0007')) { para(raw); i++; continue }
            // Jadval: Word'da qatorlar orasida paragraf belgisi yo'q, katak ichidagi paragraflar esa \r bilan
            // ajraladi — shuning uchun jadvalga tegishli bo'laklar birlashtiriladi
            val joined = StringBuilder(raw)
            i++
            while (i < paras.size && paras[i] != "\u000c" && paras[i].contains('\u0007')) {
                if (!joined.endsWith("\u0007")) joined.append('\u000b')
                joined.append(paras[i]); i++
            }
            val cut = joined.lastIndexOf("\u0007") + 1
            val tablePart = joined.substring(0, cut)
            val trailing = joined.substring(cut)
            val t = StringBuilder("<table class=\"t\">")
            for (rowText in tablePart.split("\u0007\u0007")) {
                val cells = rowText.split('\u0007').dropLastWhile { it.isEmpty() }
                if (cells.isEmpty()) continue
                t.append("<tr>")
                cells.forEach { c -> t.append("<td>").append(esc(c.trim('\u000b')).replace("\u000b", "<br>").ifEmpty { "<br>" }).append("</td>") }
                t.append("</tr>")
            }
            sb.append(t).append("</table>")
            // qator oxiridan keyingi matn — jadvaldan keyingi oddiy paragraf
            if (trailing.isNotEmpty()) para(trailing)
        }
        return flowPage(title, sb.toString())
    }

    /** Formatlangan DOC paragraflaridan HTML: sarlavhalar, tekislash, jadvallar (bo'sh kataklar ham). */
    private fun richDocHtml(paras: List<LegacyReaders.DocPara>): String {
        val sb = StringBuilder()
        var rows: StringBuilder? = null
        val cells = ArrayList<String>()
        val cell = StringBuilder()
        fun runsHtml(p: LegacyReaders.DocPara): String {
            val h = StringBuilder()
            for (r in p.runs) {
                val st = StringBuilder()
                if (r.bold) st.append("font-weight:bold;")
                if (r.italic) st.append("font-style:italic;")
                if (r.underline || r.strike) st.append("text-decoration:").append(listOfNotNull(if (r.underline) "underline" else null, if (r.strike) "line-through" else null).joinToString(" ")).append(';')
                if (r.halfPt in 2..400) st.append("font-size:").append(fmt(r.halfPt / 2f)).append("pt;")
                r.color?.let { st.append("color:#").append(it).append(';') }
                r.highlight?.let { st.append("background:#").append(it).append(';') }
                if (r.vert == 1) st.append("vertical-align:super;font-size:smaller;line-height:0;") else if (r.vert == 2) st.append("vertical-align:sub;font-size:smaller;line-height:0;")
                val t = esc(r.text).replace("\u000b", "<br>").replace("\t", "&emsp;")
                if (st.isEmpty()) h.append(t) else h.append("<span style=\"").append(st).append("\">").append(t).append("</span>")
            }
            return h.toString()
        }
        fun paraHtml(p: LegacyReaders.DocPara, inCell: Boolean): String {
            val inner = runsHtml(p).ifEmpty { "<br>" }
            val tag = if (!inCell && p.istd in 1..3) "h${p.istd}" else "p"
            val align = when (p.jc) { 1 -> "center"; 2 -> "right"; 3, 4, 5 -> "justify"; else -> null }
            return "<$tag" + (if (align != null) " style=\"text-align:$align\"" else "") + ">" + inner + "</$tag>"
        }
        fun closeTable() {
            if (cell.isNotEmpty()) { cells += cell.toString(); cell.setLength(0) }
            val r = rows ?: return
            if (cells.isNotEmpty()) { r.append("<tr>"); cells.forEach { r.append("<td>").append(it).append("</td>") }; r.append("</tr>"); cells.clear() }
            sb.append("<table class=\"t\">").append(r).append("</table>")
            rows = null
        }
        for (p in paras) {
            if (p.end == '\u000c') { closeTable(); sb.append("<div class=\"pb\" data-brk=\"after\"></div>"); continue }
            if (p.inTable) {
                val r = rows ?: StringBuilder().also { rows = it }
                if (p.rowEnd) {
                    if (cell.isNotEmpty()) { cells += cell.toString(); cell.setLength(0) }
                    r.append("<tr>"); cells.forEach { r.append("<td>").append(it).append("</td>") }; r.append("</tr>")
                    cells.clear()
                    continue
                }
                cell.append(paraHtml(p, true))
                if (p.end == '\u0007') { cells += cell.toString(); cell.setLength(0) }
                continue
            }
            closeTable()
            sb.append(paraHtml(p, false))
        }
        closeTable()
        return sb.toString()
    }

    fun legacyXls(bytes: ByteArray, title: String): String {
        val sheets = try { LegacyReaders.xlsSheets(Cfb(bytes)) } catch (e: LegacyReaders.EncryptedLegacy) { throw EncryptedException() }
        val parts = sheets.map { it.name to gridTable(it.cells) }
        return sheetsPage(title, parts.ifEmpty { listOf("Sheet1" to gridTable(emptyMap())) })
    }

    fun legacyPpt(bytes: ByteArray, title: String): String {
        val slides = try { LegacyReaders.pptSlides(Cfb(bytes)) } catch (e: LegacyReaders.EncryptedLegacy) { throw EncryptedException() }
        if (slides.isEmpty()) throw IllegalStateException("no slides")
        val body = StringBuilder()
        val thumbs = StringBuilder()
        slides.forEachIndexed { i, s ->
            val inner = StringBuilder()
            if (s.title.isNotBlank()) inner.append("<div class=\"sp\" style=\"left:36pt;top:24pt;width:648pt;height:96pt;padding:4pt 8pt;justify-content:center\">")
                .append("<p style=\"font-size:32pt;font-weight:bold;color:#1F2937\">${esc(s.title)}</p></div>")
            if (s.body.isNotEmpty()) {
                inner.append("<div class=\"sp\" style=\"left:48pt;top:136pt;width:624pt;height:370pt;padding:4pt 8pt;justify-content:flex-start;overflow:hidden\">")
                s.body.forEach { t ->
                    t.split('\n').forEachIndexed { k, line ->
                        if (line.isNotBlank()) inner.append("<p style=\"font-size:20pt;margin:0 0 6pt;color:#222\">${if (k == 0) "• " else ""}${esc(line)}</p>")
                    }
                }
                inner.append("</div>")
            }
            body.append("<div class=\"slide-wrap\" id=\"s$i\"><div class=\"no\">${i + 1} / ${slides.size}</div><div class=\"slide\" style=\"width:720pt;height:540pt;background:#FFFFFF\">$inner</div></div>")
            thumbs.append("<button onclick=\"go($i)\">${i + 1}</button>")
        }
        return slidesPage(title, body.toString(), thumbs.toString(), slides.size)
    }

    // ---------------------------------------------------------------- OpenDocument (ODT/ODS/ODP)

    private class Odf(val files: Map<String, ByteArray>) {
        val css = HashMap<String, String>()
        val parent = HashMap<String, String>()
        val numbered = HashSet<String>()
        fun style(name: String?): String {
            if (name == null) return ""
            val sb = StringBuilder()
            var n: String? = name
            var guard = 0
            val chain = ArrayList<String>()
            while (n != null && guard++ < 10) { chain += n; n = parent[n] }
            for (c in chain.asReversed()) css[c]?.let { sb.append(it) }
            return sb.toString()
        }
    }

    private fun odfLen(v: String?): Float? {
        val m = Regex("(-?[\\d.]+)\\s*(cm|mm|in|pt|pc|px)?").matchEntire(v?.trim() ?: return null) ?: return null
        val n = m.groupValues[1].toFloatOrNull() ?: return null
        return when (m.groupValues[2]) { "cm" -> n * 28.3465f; "mm" -> n * 2.83465f; "in" -> n * 72f; "pc" -> n * 12f; "px" -> n * 0.75f; else -> n }
    }

    private fun odfStyles(o: Odf, b: ByteArray?) {
        b ?: return
        val p = parser(b)
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG) continue
            when (p.name) {
                "style:style" -> {
                    val name = p.a("style:name") ?: continue
                    p.a("style:parent-style-name")?.let { o.parent[name] = it }
                    val sb = StringBuilder()
                    p.children({ n ->
                        when (n) {
                            "style:text-properties" -> {
                                if (p.a("fo:font-weight") == "bold") sb.append("font-weight:bold;")
                                if (p.a("fo:font-style") == "italic") sb.append("font-style:italic;")
                                val u = p.a("style:text-underline-style"); val s = p.a("style:text-line-through-style")
                                val dec = listOfNotNull(if (u != null && u != "none") "underline" else null, if (s != null && s != "none") "line-through" else null)
                                if (dec.isNotEmpty()) sb.append("text-decoration:${dec.joinToString(" ")};")
                                p.a("fo:color")?.let { sb.append("color:$it;") }
                                p.a("fo:font-size")?.let { v -> if (v.endsWith("%")) sb.append("font-size:$v;") else odfLen(v)?.let { sb.append("font-size:${fmt(it)}pt;") } }
                                p.a("fo:background-color")?.takeIf { it != "transparent" }?.let { sb.append("background:$it;") }
                                p.a("style:font-name")?.let { sb.append("font-family:'${it.replace("'", "")}',sans-serif;") }
                                if (p.a("fo:text-transform") == "uppercase") sb.append("text-transform:uppercase;")
                                p.skipTag()
                            }
                            "style:paragraph-properties" -> {
                                when (p.a("fo:text-align")) {
                                    "center" -> sb.append("text-align:center;"); "end", "right" -> sb.append("text-align:right;")
                                    "justify" -> sb.append("text-align:justify;"); "start", "left" -> sb.append("text-align:left;")
                                }
                                odfLen(p.a("fo:margin-top"))?.let { sb.append("margin-top:${fmt(it)}pt;") }
                                odfLen(p.a("fo:margin-bottom"))?.let { sb.append("margin-bottom:${fmt(it)}pt;") }
                                odfLen(p.a("fo:margin-left"))?.let { if (it != 0f) sb.append("margin-left:${fmt(it)}pt;") }
                                odfLen(p.a("fo:text-indent"))?.let { if (it != 0f) sb.append("text-indent:${fmt(it)}pt;") }
                                p.a("fo:background-color")?.takeIf { it != "transparent" }?.let { sb.append("background:$it;") }
                                p.skipTag()
                            }
                            "style:graphic-properties", "style:drawing-page-properties" -> {
                                if (p.a("draw:fill") == "solid") p.a("draw:fill-color")?.let { sb.append("background:$it;") }
                                if (p.a("draw:stroke").let { it != null && it != "none" }) p.a("svg:stroke-color")?.let { sb.append("border:1pt solid $it;") }
                                if (p.a("draw:textarea-vertical-align") == "middle") sb.append("justify-content:center;")
                                if (p.a("draw:textarea-vertical-align") == "bottom") sb.append("justify-content:flex-end;")
                                p.skipTag()
                            }
                            "style:table-cell-properties" -> {
                                p.a("fo:background-color")?.takeIf { it != "transparent" }?.let { sb.append("background:$it;") }
                                p.skipTag()
                            }
                            else -> p.skipTag()
                        }
                    })
                    o.css[name] = sb.toString()
                }
                "text:list-style" -> {
                    val name = p.a("style:name") ?: continue
                    p.children({ n -> if (n == "text:list-level-style-number" && p.a("text:level") == "1") o.numbered += name; p.skipTag() })
                }
            }
        }
    }

    /** Paragraf ichidagi matn va qatorli elementlar. */
    private fun odfInline(p: XmlPullParser, o: Odf, out: StringBuilder) {
        p.children({ n ->
            when (n) {
                "text:span" -> {
                    val st = o.style(p.a("text:style-name"))
                    out.append(if (st.isEmpty()) "<span>" else "<span style=\"$st\">")
                    odfInline(p, o, out)
                    out.append("</span>")
                }
                "text:a" -> { out.append("<a>"); odfInline(p, o, out); out.append("</a>") }
                "text:s" -> { val c = p.a("text:c")?.toIntOrNull() ?: 1; repeat(c.coerceIn(1, 200)) { out.append("&nbsp;") }; p.skipTag() }
                "text:tab" -> { out.append("<span style=\"display:inline-block;width:36pt\"></span>"); p.skipTag() }
                "text:line-break" -> { out.append("<br>"); p.skipTag() }
                "draw:frame" -> out.append(odfFrameImage(p, o))
                "text:note" -> p.children({ c -> if (c == "text:note-citation") { out.append("<sup>"); odfInline(p, o, out); out.append("</sup>") } else p.skipTag() })
                "office:annotation", "text:bookmark", "text:bookmark-start", "text:bookmark-end", "text:soft-page-break",
                "text:reference-mark", "text:alphabetical-index-mark" -> p.skipTag()
                else -> odfInline(p, o, out)
            }
        }, { out.append(esc(it)) })
    }

    private fun odfFrameImage(p: XmlPullParser, o: Odf): String {
        val w = odfLen(p.a("svg:width"))
        var src: String? = null
        val depth = p.depth
        while (true) {
            val ev = p.next()
            if (ev == XmlPullParser.END_DOCUMENT || (ev == XmlPullParser.END_TAG && p.depth == depth)) break
            if (ev == XmlPullParser.START_TAG && p.name == "draw:image" && src == null) src = p.a("xlink:href")?.let { image(o.files, it.removePrefix("./")) }
        }
        return src?.let { "<img src=\"$it\" style=\"${w?.let { v -> "width:${fmt(v)}pt;" } ?: ""}max-width:100%;height:auto;vertical-align:middle\">" } ?: ""
    }

    /** Blok elementlar (paragraf, sarlavha, ro'yxat, jadval, bo'lim). */
    private fun odfBlocks(p: XmlPullParser, o: Odf, out: StringBuilder, depth: Int = 0, defCss: String = "") {
        p.children({ n ->
            when (n) {
                "text:p", "text:h" -> {
                    val st = defCss + o.style(p.a("text:style-name"))
                    val tag = if (n == "text:h") "h${(p.a("text:outline-level")?.toIntOrNull() ?: 1).coerceIn(1, 6)}" else "p"
                    val inner = StringBuilder()
                    odfInline(p, o, inner)
                    out.append("<$tag${if (st.isEmpty()) "" else " style=\"$st\""}>").append(if (inner.isEmpty()) "<br>" else inner).append("</$tag>")
                }
                "text:list" -> {
                    if (depth > 20) { p.skipTag(); return@children }
                    val ol = p.a("text:style-name") in o.numbered
                    out.append(if (ol) "<ol>" else "<ul>")
                    p.children({ c ->
                        if (c == "text:list-item" || c == "text:list-header") { out.append("<li>"); odfBlocks(p, o, out, depth + 1, defCss); out.append("</li>") } else p.skipTag()
                    })
                    out.append(if (ol) "</ol>" else "</ul>")
                }
                "table:table" -> {
                    if (depth > 8) { p.skipTag(); return@children }
                    out.append("<div style=\"overflow-x:auto\"><table class=\"t\">")
                    fun rows() {
                        p.children({ r ->
                            when (r) {
                                "table:table-row" -> {
                                    out.append("<tr>")
                                    p.children({ c ->
                                        if (c == "table:table-cell") {
                                            val span = p.a("table:number-columns-spanned")?.toIntOrNull() ?: 1
                                            val st = o.style(p.a("table:style-name"))
                                            out.append("<td${if (span > 1) " colspan=\"$span\"" else ""}${if (st.isEmpty()) "" else " style=\"$st\""}>")
                                            odfBlocks(p, o, out, depth + 1)
                                            out.append("</td>")
                                        } else p.skipTag()
                                    })
                                    out.append("</tr>")
                                }
                                "table:table-header-rows", "table:table-rows", "table:table-row-group" -> rows()
                                else -> p.skipTag()
                            }
                        })
                    }
                    rows()
                    out.append("</table></div>")
                }
                "text:section", "text:index-body", "text:table-of-content", "text:alphabetical-index", "text:illustration-index",
                "text:table-index", "text:user-index", "text:bibliography", "draw:text-box" -> odfBlocks(p, o, out, depth + 1, defCss)
                "draw:frame" -> out.append(odfFrameImage(p, o))
                "text:soft-page-break" -> p.skipTag()
                else -> p.skipTag()
            }
        })
    }

    fun odt(bytes: ByteArray, title: String): String {
        val files = readZip(bytes.inputStream())
        val o = Odf(files)
        odfStyles(o, files["styles.xml"])
        odfStyles(o, files["content.xml"])
        var pageW = 595f
        var pageH = 842f
        var margin = 56f
        files["styles.xml"]?.let { b ->
            val p = parser(b)
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG && p.name == "style:page-layout-properties") {
                    odfLen(p.a("fo:page-width"))?.let { pageW = it }
                    odfLen(p.a("fo:page-height"))?.let { pageH = it }
                    odfLen(p.a("fo:margin-left"))?.let { margin = it }
                    break
                }
            }
        }
        val out = StringBuilder()
        val p = parser(files["content.xml"] ?: throw IllegalArgumentException("not odt"))
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType == XmlPullParser.START_TAG && p.name == "office:text") { odfBlocks(p, o, out); break }
        }
        if (pageW !in 100f..3000f) pageW = 595f
        if (pageH !in 100f..4000f) pageH = 842f
        return flowPage(title, out.toString(), pageW, pageH, margin.coerceIn(0f, pageW / 3))
    }

    /** Element ichidagi butun matn (qatorlar '\n' bilan). */
    private fun XmlPullParser.allText(): String {
        val sb = StringBuilder()
        children({ n ->
            when (n) {
                "text:s" -> { sb.append(" ".repeat((a("text:c")?.toIntOrNull() ?: 1).coerceIn(1, 100))); skipTag() }
                "text:line-break" -> { sb.append('\n'); skipTag() }
                "text:tab" -> { sb.append('\t'); skipTag() }
                "text:p", "text:h" -> { if (sb.isNotEmpty()) sb.append('\n'); sb.append(allText()) }
                "office:annotation" -> skipTag()
                else -> sb.append(allText())
            }
        }, { sb.append(it) })
        return sb.toString()
    }

    fun ods(bytes: ByteArray, title: String): String {
        val files = readZip(bytes.inputStream())
        val parts = ArrayList<Pair<String, String>>()
        val p = parser(files["content.xml"] ?: throw IllegalArgumentException("not ods"))
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG || p.name != "table:table") continue
            val name = p.a("table:name") ?: "Sheet${parts.size + 1}"
            val cells = HashMap<Long, String>()
            var row = 0
            fun rows() {
                p.children({ r ->
                    when (r) {
                        "table:table-row" -> {
                            val rep = (p.a("table:number-rows-repeated")?.toIntOrNull() ?: 1).coerceAtLeast(1)
                            var col = 0
                            val rowCells = HashMap<Int, String>()
                            p.children({ c ->
                                if (c == "table:table-cell" || c == "table:covered-table-cell") {
                                    val crep = (p.a("table:number-columns-repeated")?.toIntOrNull() ?: 1).coerceAtLeast(1)
                                    val value = p.a("office:value")
                                    val t = p.allText().ifEmpty { value ?: "" }
                                    if (t.isNotEmpty()) for (k in 0 until minOf(crep, 50)) if (col + k < 256) rowCells[col + k] = t
                                    col += crep
                                } else p.skipTag()
                            })
                            if (rowCells.isNotEmpty()) for (k in 0 until minOf(rep, 50)) if (row + k < 10000) rowCells.forEach { (c, v) -> cells[(row + k).toLong() * 1000 + c] = v }
                            row += rep
                        }
                        "table:table-header-rows", "table:table-rows", "table:table-row-group" -> rows()
                        else -> p.skipTag()
                    }
                })
            }
            rows()
            parts += name to gridTable(cells)
        }
        return sheetsPage(title, parts.ifEmpty { listOf("Sheet1" to gridTable(emptyMap())) })
    }

    fun odp(bytes: ByteArray, title: String): String {
        val files = readZip(bytes.inputStream())
        val o = Odf(files)
        odfStyles(o, files["styles.xml"])
        odfStyles(o, files["content.xml"])
        var W = 793.7f
        var H = 446.5f
        files["styles.xml"]?.let { b ->
            val p = parser(b)
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType == XmlPullParser.START_TAG && p.name == "style:page-layout-properties" && p.a("fo:page-width") != null) {
                    odfLen(p.a("fo:page-width"))?.let { W = it }
                    odfLen(p.a("fo:page-height"))?.let { H = it }
                    break
                }
            }
        }
        val body = StringBuilder()
        val thumbs = StringBuilder()
        var i = 0
        val p = parser(files["content.xml"] ?: throw IllegalArgumentException("not odp"))
        fun shapes(out: StringBuilder, depth: Int) {
            p.children({ n ->
                when (n) {
                    "draw:frame", "draw:custom-shape", "draw:rect", "draw:ellipse", "draw:text-box" -> {
                        val x = odfLen(p.a("svg:x")) ?: 0f; val y = odfLen(p.a("svg:y")) ?: 0f
                        val w = odfLen(p.a("svg:width")) ?: 100f; val h = odfLen(p.a("svg:height")) ?: 40f
                        val cls = p.a("presentation:class")
                        val st = o.style(p.a("presentation:style-name")) + o.style(p.a("draw:style-name"))
                        val def = when (cls) { "title" -> "font-size:36pt;"; "subtitle" -> "font-size:24pt;"; else -> "font-size:18pt;" }
                        val inner = StringBuilder()
                        p.children({ c ->
                            when (c) {
                                "draw:text-box" -> odfBlocks(p, o, inner, 1, def)
                                "draw:image" -> {
                                    val src = p.a("xlink:href")?.let { image(files, it.removePrefix("./")) }
                                    if (src != null && inner.isEmpty()) inner.append("<img src=\"$src\">")
                                    p.skipTag()
                                }
                                "text:p", "text:list" -> { val one = StringBuilder(); odfBlocksOne(p, o, one, c, def); inner.append(one) }
                                else -> p.skipTag()
                            }
                        })
                        val round = if (n == "draw:ellipse") "border-radius:50%;" else ""
                        if (inner.isNotEmpty() || st.contains("background") || st.contains("border")) out.append(
                            "<div class=\"sp\" style=\"left:${fmt(x)}pt;top:${fmt(y)}pt;width:${fmt(w)}pt;height:${fmt(h)}pt;padding:3pt 6pt;" +
                                (if (cls == "title") "justify-content:center;" else "") + "$round$st\">$inner</div>"
                        )
                    }
                    "draw:g" -> if (depth < 10) shapes(out, depth + 1) else p.skipTag()
                    else -> p.skipTag()
                }
            })
        }
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG || p.name != "draw:page") continue
            val bg = o.style(p.a("draw:style-name")).let { s -> Regex("background:([^;]+);").find(s)?.groupValues?.get(1) } ?: "#FFFFFF"
            val inner = StringBuilder()
            try { shapes(inner, 0) } catch (e: Exception) { }
            body.append("<div class=\"slide-wrap\" id=\"s$i\"><div class=\"no\">${i + 1} / #N#</div><div class=\"slide\" style=\"width:${fmt(W)}pt;height:${fmt(H)}pt;background:$bg\">$inner</div></div>")
            thumbs.append("<button onclick=\"go($i)\">${i + 1}</button>")
            i++
        }
        if (i == 0) throw IllegalStateException("no slides")
        return slidesPage(title, body.toString().replace("#N#", i.toString()), thumbs.toString(), i)
    }

    /** Joriy (text:p yoki text:list) elementni bitta blok sifatida chiqaradi. */
    private fun odfBlocksOne(p: XmlPullParser, o: Odf, out: StringBuilder, n: String, defCss: String) {
        if (n == "text:p") {
            val st = defCss + o.style(p.a("text:style-name"))
            val inner = StringBuilder()
            odfInline(p, o, inner)
            out.append("<p style=\"$st\">").append(if (inner.isEmpty()) "<br>" else inner).append("</p>")
        } else {
            out.append("<ul style=\"$defCss\">")
            p.children({ c -> if (c == "text:list-item") { out.append("<li>"); odfBlocks(p, o, out, 2, defCss); out.append("</li>") } else p.skipTag() })
            out.append("</ul>")
        }
    }

    // ---------------------------------------------------------------- RTF

    fun rtf(bytes: ByteArray, title: String): String = flowPage(title, Rtf(bytes, imageUri).html())

    private class Rtf(val b: ByteArray, val img: (ByteArray, String) -> String?) {
        class St(
            var bold: Boolean = false, var ital: Boolean = false, var ul: Boolean = false, var strike: Boolean = false,
            var fs: Int = 24, var cf: Int = 0, var hl: Int = 0, var font: Int = -1, var align: String? = null,
            var uc: Int = 1, var dest: Int = 0, var intbl: Boolean = false, var sup: Int = 0,
        ) {
            fun copy() = St(bold, ital, ul, strike, fs, cf, hl, font, align, uc, dest, intbl, sup)
        }

        private val fonts = HashMap<Int, Int>()
        private val colors = ArrayList<String?>()
        private var cr = -1; private var cg = -1; private var cb = -1
        private var defCp = "windows-1252"
        private var curFont = 0
        private val out = StringBuilder()
        private val para = StringBuilder()
        private var table: StringBuilder? = null
        private var row: StringBuilder? = null
        private var cell = StringBuilder()
        private var pict = java.io.ByteArrayOutputStream()
        private var pictKind: String? = null
        private var pictW = 0
        private var hexHi = -1

        // destinatsiyalar: 0 — oddiy matn, 1 — o'tkazib yuborish, 2 — shriftlar, 3 — ranglar, 4 — rasm
        private val skipDest = setOf(
            "stylesheet", "info", "header", "footer", "headerl", "headerr", "headerf", "footerl", "footerr", "footerf", "footnote",
            "fldinst", "themedata", "colorschememapping", "latentstyles", "datastore", "xmlnstbl", "listtable", "listoverridetable",
            "rsidtbl", "generator", "pgdsctbl", "mmathPr", "bkmkstart", "bkmkend", "nonshppict", "object", "annotation", "atnid",
            "atnauthor", "comment", "filetbl", "revtbl", "userprops", "docvar", "template", "ftnsep", "ftnsepc", "aftnsep", "pnseclvl",
            "listtext", "pntext", "pntxta", "pntxtb", "sp", "sn", "sv", "xe", "tc", "objdata", "wgrffmtfilter", "mhtmltag",
        )

        private fun cp(st: St): String {
            val cs = fonts[if (st.font >= 0) st.font else 0]
            return when (cs) {
                204 -> "windows-1251"; 238 -> "windows-1250"; 161 -> "windows-1253"; 162 -> "windows-1254"; 177 -> "windows-1255"
                178 -> "windows-1256"; 186 -> "windows-1257"; 163 -> "windows-1258"; 222 -> "windows-874"
                else -> defCp
            }
        }

        private fun color(i: Int) = colors.getOrNull(i)

        private fun css(st: St): String {
            val sb = StringBuilder()
            if (st.bold) sb.append("font-weight:bold;")
            if (st.ital) sb.append("font-style:italic;")
            val d = listOfNotNull(if (st.ul) "underline" else null, if (st.strike) "line-through" else null)
            if (d.isNotEmpty()) sb.append("text-decoration:${d.joinToString(" ")};")
            if (st.fs != 24 && st.fs > 0) sb.append("font-size:${st.fs / 2f}pt;")
            color(st.cf)?.let { sb.append("color:#$it;") }
            if (st.hl > 0) color(st.hl)?.let { sb.append("background:#$it;") }
            if (st.sup == 1) sb.append("vertical-align:super;font-size:smaller;line-height:0;") else if (st.sup == -1) sb.append("vertical-align:sub;font-size:smaller;line-height:0;")
            return sb.toString()
        }

        private fun text(st: St, s: String) {
            if (s.isEmpty()) return
            val c = css(st)
            val e = HtmlRenderer.escStatic(s)
            if (c.isEmpty()) para.append(e) else para.append("<span style=\"").append(c).append("\">").append(e).append("</span>")
        }

        private fun endPara(st: St) {
            val body = if (para.isEmpty()) "<br>" else para.toString()
            para.setLength(0)
            if (st.intbl) { if (cell.isNotEmpty()) cell.append("<br>"); cell.append(body); return }
            closeTable()
            out.append("<p${st.align?.let { " style=\"text-align:$it\"" } ?: ""}>").append(body).append("</p>")
        }

        private fun closeTable() {
            table?.let { t -> row?.let { if (it.isNotEmpty()) t.append("<tr>").append(it).append("</tr>") }; out.append(t).append("</table>") }
            table = null; row = null
        }

        fun html(): String {
            val stack = ArrayList<St>()
            var st = St()
            var i = 0
            val n = b.size
            val pending = java.io.ByteArrayOutputStream()
            var skipChars = 0
            fun flush() {
                if (pending.size() > 0) {
                    val s = try { String(pending.toByteArray(), charset(cp(st))) } catch (_: Exception) { String(pending.toByteArray(), Charsets.ISO_8859_1) }
                    pending.reset()
                    when (st.dest) {
                        0 -> text(st, s)
                        3 -> if (s.contains(';')) { s.forEach { ch -> if (ch == ';') { colors += if (cr < 0) null else String.format("%02X%02X%02X", cr, cg, cb); cr = -1; cg = -1; cb = -1 } } }
                    }
                }
            }
            fun byte(v: Int) {
                if (skipChars > 0) { skipChars--; return }
                when (st.dest) {
                    0, 3 -> pending.write(v)
                    4 -> {
                        val h = Character.digit(v, 16)
                        if (h >= 0) { if (hexHi < 0) hexHi = h else { pict.write(hexHi * 16 + h); hexHi = -1 } }
                    }
                }
            }
            var guard = 0
            while (i < n && guard++ < 50_000_000) {
                val c = b[i].toInt() and 0xFF
                when (c) {
                    '{'.code -> {
                        flush(); stack += st; st = st.copy(); i++
                        if (i + 1 < n && b[i].toInt() == '\\'.code && b[i + 1].toInt() == '*'.code) {
                            // e'tiborsiz qoldirsa bo'ladigan destinatsiya: noma'lum bo'lsa — o'tkazamiz
                            var j = i + 2
                            while (j < n && (b[j].toInt() == ' '.code || b[j].toInt() == '\r'.code || b[j].toInt() == '\n'.code)) j++
                            val w = StringBuilder()
                            if (j < n && b[j].toInt() == '\\'.code) { j++; while (j < n && Character.isLetter(b[j].toInt())) { w.append(b[j].toInt().toChar()); j++ } }
                            if (w.toString() !in setOf("shppict", "fldrslt")) st.dest = 1
                            i += 2
                        }
                    }
                    '}'.code -> {
                        flush()
                        if (st.dest == 4 && (stack.lastOrNull()?.dest ?: 0) != 4) {
                            val k = pictKind
                            if (k != null && pict.size() > 0) img(pict.toByteArray(), "p.$k")?.let { src ->
                                para.append("<img src=\"$src\"${if (pictW > 0) " style=\"width:${pictW / 20f}pt\"" else ""}>")
                            }
                            pict.reset(); pictKind = null; pictW = 0; hexHi = -1
                        }
                        st = if (stack.isNotEmpty()) stack.removeAt(stack.size - 1) else St()
                        i++
                    }
                    '\\'.code -> {
                        i++
                        if (i >= n) break
                        val c2 = b[i].toInt() and 0xFF
                        if (Character.isLetter(c2)) {
                            val w = StringBuilder()
                            while (i < n && Character.isLetter(b[i].toInt() and 0xFF) && w.length < 32) { w.append((b[i].toInt() and 0xFF).toChar()); i++ }
                            var param: Int? = null
                            if (i < n && (b[i].toInt() == '-'.code || Character.isDigit(b[i].toInt() and 0xFF))) {
                                val s0 = i
                                i++
                                while (i < n && Character.isDigit(b[i].toInt() and 0xFF) && i - s0 < 11) i++
                                param = String(b, s0, i - s0, Charsets.ISO_8859_1).toIntOrNull()
                            }
                            if (i < n && b[i].toInt() == ' '.code) i++
                            val word = w.toString()
                            if (word == "bin" && param != null) { i += param.coerceAtLeast(0); continue }
                            if (skipChars > 0 && st.dest == 0) { skipChars--; continue }
                            flush()
                            when (word) {
                                "ansicpg" -> param?.let { defCp = if (it == 0) defCp else "windows-$it" }
                                "fonttbl" -> st.dest = 2
                                "colortbl" -> { st.dest = 3; colors.clear() }
                                "pict" -> st.dest = 4
                                "pngblip" -> pictKind = "png"
                                "jpegblip" -> pictKind = "jpg"
                                "picwgoal" -> pictW = param ?: 0
                                "f" -> if (st.dest == 2) curFont = param ?: 0 else st.font = param ?: 0
                                "fcharset" -> if (st.dest == 2) fonts[curFont] = param ?: 0
                                "red" -> cr = param ?: 0
                                "green" -> cg = param ?: 0
                                "blue" -> cb = param ?: 0
                                "plain" -> { st.bold = false; st.ital = false; st.ul = false; st.strike = false; st.fs = 24; st.cf = 0; st.hl = 0; st.sup = 0 }
                                "b" -> st.bold = param != 0
                                "i" -> st.ital = param != 0
                                "ul" -> st.ul = param != 0
                                "uld", "uldb", "ulw", "ulwave", "uldash" -> st.ul = true
                                "ulnone" -> st.ul = false
                                "strike", "striked" -> st.strike = param != 0
                                "fs" -> st.fs = param ?: 24
                                "cf" -> st.cf = param ?: 0
                                "highlight", "cb", "chcbpat" -> st.hl = param ?: 0
                                "super" -> st.sup = 1
                                "sub" -> st.sup = -1
                                "nosupersub" -> st.sup = 0
                                "ql" -> st.align = null
                                "qc" -> st.align = "center"
                                "qr" -> st.align = "right"
                                "qj" -> st.align = "justify"
                                "pard" -> { st.align = null; st.intbl = false }
                                "intbl" -> st.intbl = true
                                "uc" -> st.uc = param ?: 1
                                "u" -> if (st.dest == 0) {
                                    var v = param ?: 0
                                    if (v < 0) v += 65536
                                    text(st, v.toChar().toString())
                                    skipChars = st.uc
                                }
                                "par", "sect" -> if (st.dest == 0) endPara(st)
                                "line" -> if (st.dest == 0) para.append("<br>")
                                "tab" -> if (st.dest == 0) para.append("<span style=\"display:inline-block;width:36pt\"></span>")
                                "page" -> if (st.dest == 0) { endPara(st); out.append("<div class=\"pb\" data-brk=\"after\"></div>") }
                                "cell", "nestcell" -> if (st.dest == 0) {
                                    if (para.isNotEmpty()) { if (cell.isNotEmpty()) cell.append("<br>"); cell.append(para); para.setLength(0) }
                                    if (table == null) table = StringBuilder("<table class=\"t\">")
                                    if (row == null) row = StringBuilder()
                                    row!!.append("<td>").append(cell).append("</td>")
                                    cell = StringBuilder()
                                }
                                "row", "nestrow" -> if (st.dest == 0) {
                                    if (table == null) table = StringBuilder("<table class=\"t\">")
                                    row?.let { table!!.append("<tr>").append(it).append("</tr>") }
                                    row = null
                                }
                                "emdash" -> text(st, "—")
                                "endash" -> text(st, "–")
                                "bullet" -> text(st, "•")
                                "lquote" -> text(st, "‘")
                                "rquote" -> text(st, "’")
                                "ldblquote" -> text(st, "“")
                                "rdblquote" -> text(st, "”")
                                else -> if (word in skipDest) st.dest = 1
                            }
                        } else {
                            i++
                            when (c2) {
                                '\''.code -> {
                                    if (i + 2 <= n) {
                                        val v = String(b, i, 2, Charsets.ISO_8859_1).toIntOrNull(16)
                                        i += 2
                                        if (v != null) byte(v)
                                    }
                                }
                                '\\'.code, '{'.code, '}'.code -> byte(c2)
                                '~'.code -> { flush(); if (st.dest == 0) text(st, "\u00a0") }
                                '_'.code -> { flush(); if (st.dest == 0) text(st, "‑") }
                                '\n'.code, '\r'.code -> { flush(); if (st.dest == 0) endPara(st) }
                                else -> {}
                            }
                        }
                    }
                    '\r'.code, '\n'.code -> i++
                    else -> { byte(c); i++ }
                }
            }
            flush()
            if (para.isNotEmpty()) endPara(st)
            closeTable()
            return out.toString()
        }
    }

    // ---------------------------------------------------------------- EPUB, HTML, rasm

    private fun sanitize(h: String): String = h
        .replace(Regex("(?is)<script\\b.*?</script\\s*>"), "")
        .replace(Regex("(?is)<(iframe|object|embed|frameset|frame|applet|form)\\b.*?(</\\1\\s*>|/?>)"), "")
        .replace(Regex("(?is)<(meta|base|link)\\b[^>]*>"), "")
        .replace(Regex("(?i)\\son[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)"), "")
        .replace(Regex("(?i)(href|src|xlink:href)\\s*=\\s*([\"'])\\s*(javascript|vbscript|data:text/html)[^\"']*\\2"), "$1=\"#\"")

    fun epub(bytes: ByteArray, title: String): String {
        val files = readZip(bytes.inputStream())
        val container = files["META-INF/container.xml"]?.let { String(it, Charsets.UTF_8) } ?: throw IllegalArgumentException("not epub")
        val opfPath = Regex("full-path\\s*=\\s*\"([^\"]+)\"").find(container)?.groupValues?.get(1) ?: throw IllegalArgumentException("no opf")
        val opfDir = opfPath.substringBeforeLast('/', "")
        val manifest = HashMap<String, String>()
        val spine = ArrayList<String>()
        val p = parser(files[opfPath] ?: throw IllegalArgumentException("no opf"))
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            if (p.eventType != XmlPullParser.START_TAG) continue
            when (p.name.substringAfter(':')) {
                "item" -> { val id = p.a("id"); val href = p.a("href"); if (id != null && href != null) manifest[id] = href }
                "itemref" -> p.a("idref")?.let { spine += it }
            }
        }
        val sb = StringBuilder()
        for (id in spine) {
            val href = manifest[id] ?: continue
            val path = resolve(opfDir, java.net.URLDecoder.decode(href.substringBefore('#'), "UTF-8"))
            val raw = files[path] ?: continue
            val html = decodeText(raw)
            var bodyHtml = Regex("(?is)<body[^>]*>(.*)</body>").find(html)?.groupValues?.get(1) ?: html
            bodyHtml = sanitize(bodyHtml)
            val dir = path.substringBeforeLast('/', "")
            bodyHtml = Regex("(?i)(src|xlink:href)\\s*=\\s*\"([^\"]+)\"").replace(bodyHtml) { m ->
                val target = m.groupValues[2]
                if (target.startsWith("data:") || target.startsWith("#")) m.value
                else image(files, resolve(dir, java.net.URLDecoder.decode(target, "UTF-8")))?.let { "${m.groupValues[1]}=\"$it\"" } ?: "${m.groupValues[1]}=\"\""
            }
            sb.append("<section data-brk=\"before\">").append(bodyHtml).append("</section>")
        }
        val css = """
.page{font-family:'Cambria','Noto Serif',serif}
.page p{text-align:justify}
body.mobile .page{font-size:17px!important;line-height:1.65}
.page a{color:inherit;text-decoration:none}
"""
        return flowPage(title, sb.toString(), margin = 60f, extra = css, attrs = " data-flat=\"1\"", csp = true)
    }

    /** Oddiy matn: har satr — xatboshi; A4 va mobil ko'rinish. */
    /** PDF'dan tiklangan bloklar ([uz.kitobskaner.pdf.PdfReflow]) — varaqli/mobil o'qish sahifasi. */
    fun reflowDoc(body: String, title: String): String =
        flowPage(title, body, extra = ".pn{font-size:8pt;color:#9AA0AB;text-align:center;border-top:1px dashed #D5D8DE;margin:10pt 0 8pt;padding-top:3pt}")

    fun textDoc(text: String, title: String): String {
        val sb = StringBuilder()
        for (l in text.split('\n')) { val t = l.trimEnd('\r'); sb.append("<p>").append(if (t.isEmpty()) "<br>" else esc(t).replace("\t", "&emsp;&emsp;").replace("  ", " &nbsp;")).append("</p>") }
        return flowPage(title, sb.toString(), extra = "p{margin:0}")
    }

    fun foreignHtml(bytes: ByteArray, title: String): String {
        val head = String(bytes, 0, minOf(bytes.size, 2048), Charsets.ISO_8859_1)
        val cs = Regex("(?i)charset\\s*=\\s*[\"']?([\\w-]+)").find(head)?.groupValues?.get(1)
        val text = cs?.let { c -> try { String(bytes, charset(c)) } catch (_: Exception) { null } } ?: decodeText(bytes)
        var h = sanitize(text)
        val vp = "<meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=8\"><style>img{max-width:100%;height:auto}</style>"
        val m = Regex("(?i)<head[^>]*>").find(h)
        h = if (m != null) h.substring(0, m.range.last + 1) + vp + h.substring(m.range.last + 1) else vp + h
        return h
    }

    fun imagePage(bytes: ByteArray, title: String): String {
        val src = imageUri(bytes, title) ?: throw IllegalArgumentException("image")
        val css = "body{background:#16181D}.iv{min-height:100vh;display:flex;align-items:center;justify-content:center}.iv img{max-width:100%;height:auto;display:block}"
        return page(title, css, "<div class=\"iv\"><img src=\"$src\"></div>", "", "image")
    }

    companion object {
        /** Shrift fayli (woff2) manbai: Android'da assets/office_fonts; bo'lmasa tizim shriftlari ishlatiladi. */
        @Volatile var fontData: ((String) -> ByteArray?)? = null
        private val officeFonts = listOf(
            "carlito" to listOf("Calibri", "Calibri Light", "Carlito"), "caladea" to listOf("Cambria", "Caladea"),
            "lserif" to listOf("Times New Roman", "Times New Roman CYR", "Liberation Serif"), "lsans" to listOf("Arial", "Helvetica", "Liberation Sans"),
            "lmono" to listOf("Courier New", "Liberation Mono"),
        )
        private val fontStyles = listOf("r" to "font-weight:400", "b" to "font-weight:700", "i" to "font-weight:400;font-style:italic", "z" to "font-weight:700;font-style:italic")

        /** Shriftning tabiiy satr balandligi (Word'dagi "1 qator"). */
        fun lineK(font: String?): Float = when (font?.lowercase()) {
            null, "calibri", "calibri light", "carlito" -> 1.22f
            "cambria", "caladea" -> 1.17f
            "courier new" -> 1.13f
            else -> 1.15f
        }

        private const val B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        private fun base64(b: ByteArray): String {
            val sb = StringBuilder(b.size * 4 / 3 + 4)
            var i = 0
            while (i < b.size) {
                val n = (b[i].toInt() and 255 shl 16) or ((b.getOrElse(i + 1) { 0 }.toInt() and 255) shl 8) or (b.getOrElse(i + 2) { 0 }.toInt() and 255)
                sb.append(B64[n shr 18 and 63]).append(B64[n shr 12 and 63]).append(if (i + 1 < b.size) B64[n shr 6 and 63] else '=').append(if (i + 2 < b.size) B64[n and 63] else '=')
                i += 3
            }
            return sb.toString()
        }

        val PPTX_TAGS = listOf("a:p", "a:r", "a:fld", "a14:m", "p:sp", "p:pic", "p:graphicFrame", "p:grpSp", "p:cxnSp")
        val DOCX_TAGS = listOf("w:p", "w:r", "w:tbl", "w:tr", "m:oMath", "m:oMathPara")

        fun escStatic(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

        /** Matn kodlashini aniqlaydi: BOM, UTF-8 (qat'iy), aks holda Windows-1251. */
        fun decodeText(b: ByteArray): String {
            if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) return String(b, 3, b.size - 3, Charsets.UTF_8)
            if (b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16LE)
            if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16BE)
            return try {
                Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(b)).toString()
            } catch (_: Exception) {
                String(b, charset("windows-1251"))
            }
        }

        fun fmt(f: Float): String {
            val r = (f * 10).roundToInt() / 10f
            return if (r == r.toInt().toFloat()) r.toInt().toString() else r.toString()
        }
    }
}
