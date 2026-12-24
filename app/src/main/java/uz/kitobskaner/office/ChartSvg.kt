package uz.kitobskaner.office

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Office diagrammalarini (DrawingML chart: ustun, tasma, chiziq, soha, doira, halqa, nuqta) SVG qilib chizadi.
 * Qiymatlar faylda saqlangan keshdan (c:strCache / c:numCache) olinadi.
 */
object ChartSvg {
    private class Series(var name: String = "", var color: String? = null) {
        var cats = ArrayList<String>()
        var vals = ArrayList<Double?>()
        val points = HashMap<Int, String>()
        var kind = ""
        val refs = HashMap<Char, String>()
        val sizes = ArrayList<Double?>()
        var group: Group? = null
        var labels: Boolean? = null
        var labelFmt: String? = null
        var marker: Boolean? = null
        var markerSize = 5.0
        var markerColor: String? = null
        var noLine = false
        var width = 1.8
        var dash = false
    }

    /** Bitta turdagi qatorlar guruhi (barChart, lineChart...) va u bog'langan o'qlar. */
    private class Group { val axes = ArrayList<String>(); var labels = false; var labelFmt: String? = null; var gap = 43.0; var lines = true }

    private class Axis(val type: String) {
        var id = ""; var min: Double? = null; var max: Double? = null; var unit: Double? = null
        var hidden = false; var pos = ""; var grid = false; var reversed = false; var fmt: String? = null; var color = "#666"
    }

    /** Grafik maydoni (nisbiy: x, y, kenglik, balandlik) va o'qlar. */
    private class Plot(val axes: List<Axis>, val layout: DoubleArray?) {
        fun of(s: Series, value: Boolean): Axis? {
            val a = axes.filter { it.id in (s.group?.axes ?: emptyList<String>()) }
            return if (a.size == 2 && a.all { it.type == "valAx" }) a.firstOrNull { (it.pos == "b" || it.pos == "t") != value } else a.firstOrNull { (it.type == "valAx") == value }
        }
    }

    private val accents = listOf("accent1", "accent2", "accent3", "accent4", "accent5", "accent6")

    fun render(xml: ByteArray, wPt: Float, hPt: Float, theme: Map<String, String>, values: (String) -> List<String> = { emptyList() }): String {
        val p = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); setInput(xml.inputStream(), null) }
        val series = ArrayList<Series>()
        val path = ArrayList<String>()
        var barDir = "col"
        var grouping = "clustered"
        var title = StringBuilder()
        var autoTitle = true
        var legend = false
        var kind = ""
        var cur: Series? = null
        var idx = -1
        val textStack = StringBuilder()
        val axisList = ArrayList<Axis>()
        var axis: Axis? = null
        var group: Group? = null
        var layout: DoubleArray? = null
        var inner = false
        var clear = false
        var legendColor = "#444"
        while (true) {
            when (p.next()) {
                XmlPullParser.END_DOCUMENT -> break
                XmlPullParser.START_TAG -> {
                    val n = p.name.substringAfter(':')
                    val v = p.getAttributeValue(null, "val")
                    path += n
                    textStack.setLength(0)
                    when (n) {
                        "barChart", "bar3DChart", "lineChart", "line3DChart", "pieChart", "pie3DChart", "doughnutChart", "areaChart", "area3DChart", "scatterChart", "bubbleChart", "radarChart", "ofPieChart" ->
                            { kind = n.replace("3D", "").replace("ofPie", "pie").removeSuffix("Chart"); group = Group() }
                        "valAx", "catAx", "dateAx", "serAx" -> axis = Axis(n).also { axisList += it }
                        "axId" -> if (axis != null) axis!!.id = v ?: "" else v?.let { group?.axes?.add(it) }
                        "min" -> axis?.min = v?.toDoubleOrNull()
                        "max" -> axis?.max = v?.toDoubleOrNull()
                        "majorUnit" -> axis?.unit = v?.toDoubleOrNull()?.takeIf { it > 0 }
                        "delete" -> axis?.hidden = v != "0" && v != "false"
                        "axPos" -> axis?.pos = v ?: ""
                        "orientation" -> axis?.reversed = v == "maxMin"
                        "majorGridlines" -> axis?.grid = true
                        "scatterStyle" -> group?.lines = v != "marker" && v != "none"
                        "gapWidth" -> group?.gap = v?.toDoubleOrNull() ?: 43.0
                        "layoutTarget" -> if (path.getOrNull(path.size - 4) == "plotArea") inner = v == "inner"
                        "x", "y", "w", "h" -> if (path.size > 3 && path[path.size - 2] == "manualLayout" && path[path.size - 4] == "plotArea") {
                            val l = layout ?: DoubleArray(4) { -1.0 }.also { layout = it }
                            v?.toDoubleOrNull()?.let { l["xywh".indexOf(n)] = it }
                        }
                        "numFmt" -> { val c = p.getAttributeValue(null, "formatCode")
                            if (path.contains("dLbls")) { if (!path.contains("dLbl")) { val sr = cur; if (sr != null) sr.labelFmt = c else group?.labelFmt = c } }
                            else if (p.getAttributeValue(null, "sourceLinked") != "1") axis?.fmt = c }
                        "showVal" -> if (path.contains("dLbls") && !path.contains("dLbl")) { val sr = cur; if (sr != null) sr.labels = v != "0" else group?.labels = v != "0" }
                        "symbol" -> if (!path.contains("dPt")) cur?.marker = v != "none"
                        "size" -> if (path.contains("marker") && !path.contains("dPt")) v?.toDoubleOrNull()?.let { cur?.markerSize = it }
                        "ln" -> if (path.contains("ser") && !path.contains("marker") && !path.contains("dPt") && !path.contains("dLbls")) p.getAttributeValue(null, "w")?.toDoubleOrNull()?.let { cur?.width = (it / 12700).coerceIn(.5, 8.0) }
                        "prstDash" -> if (!path.contains("marker") && !path.contains("dPt") && !path.contains("dLbls")) cur?.dash = v != null && v != "solid"
                        "noFill" -> { if (path.size == 3 && path[1] == "spPr") clear = true
                            if (path.contains("ln") && !path.contains("marker") && !path.contains("dPt") && !path.contains("dLbls") && !path.contains("errBars")) cur?.noLine = true }
                        "barDir" -> barDir = v ?: "col"
                        "grouping" -> if (kind == "bar" || kind == "area" || kind == "line") { if (kind != "line") grouping = v ?: grouping }
                        "autoTitleDeleted" -> autoTitle = v != "1"
                        "legend" -> legend = true
                        "ser" -> { cur = Series().also { it.kind = kind; it.group = group; series += it }; idx = -1 }
                        "idx" -> if (path.contains("dPt")) idx = v?.toIntOrNull() ?: -1
                        "pt" -> idx = p.getAttributeValue(null, "idx")?.toIntOrNull() ?: -1
                        "srgbClr", "schemeClr" -> {
                            val c = if (n == "srgbClr") v else theme[v ?: ""]
                            val ser = cur
                            if (c != null && ser == null && path.contains("txPr")) { if (path.contains("legend")) legendColor = "#$c" else axis?.color = "#$c" }
                            if (ser != null && c != null && path.contains("marker") && !path.contains("dPt") && ser.markerColor == null) ser.markerColor = c
                            if (ser != null && c != null && path.contains("spPr") && !path.contains("marker") && !path.contains("dLbls") && !path.contains("errBars")) {
                                if (path.contains("dPt")) { if (!path.contains("ln")) ser.points.putIfAbsent(idx, c) }
                                else if (ser.color == null || (ser.kind != "line" && ser.kind != "scatter" && !path.contains("ln") && ser.points[-9] == null)) {
                                    ser.color = c
                                    if (!path.contains("ln")) ser.points[-9] = c
                                }
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> textStack.append(p.text)
                XmlPullParser.END_TAG -> {
                    val n = p.name.substringAfter(':')
                    val ser = cur
                    if (n == "v" && ser != null) {
                        val t = textStack.toString()
                        when {
                            path.contains("tx") -> ser.name = t
                            path.contains("cat") || path.contains("xVal") -> if (idx in 0..5000 && !(path.contains("lvl") && ser.cats.getOrNull(idx)?.isNotEmpty() == true)) { while (ser.cats.size <= idx) ser.cats += ""; ser.cats[idx] = t }
                            path.contains("bubbleSize") -> if (idx in 0..5000) { while (ser.sizes.size <= idx) ser.sizes += null; ser.sizes[idx] = t.toDoubleOrNull() }
                            path.contains("val") || path.contains("yVal") -> if (idx in 0..5000) { while (ser.vals.size <= idx) ser.vals += null; ser.vals[idx] = t.toDoubleOrNull() }
                        }
                    }
                    if (n == "f" && ser != null) (if (path.contains("tx")) 't' else if (path.contains("cat") || path.contains("xVal")) 'c' else if (path.contains("val") || path.contains("yVal")) 'v' else null)?.let { ser.refs[it] = textStack.toString() }
                    if (n == "t" && path.contains("title") && !path.contains("valAx") && !path.contains("catAx") && !path.contains("dateAx")) title.append(textStack)
                    if (n == "ser") cur = null
                    if (n == "valAx" || n == "catAx" || n == "dateAx" || n == "serAx") axis = null
                    if (path.isNotEmpty()) path.removeAt(path.size - 1)
                    textStack.setLength(0)
                }
            }
        }
        for (s in series) {
            if (s.vals.isEmpty()) s.refs['v']?.let { r -> values(r).forEach { s.vals += it.toDoubleOrNull() } }
            if (s.cats.isEmpty()) s.refs['c']?.let { s.cats.addAll(values(it)) }
            if (s.name.isEmpty()) s.refs['t']?.let { s.name = values(it).firstOrNull() ?: "" }
        }
        if (series.none { s -> s.vals.any { it != null } }) return ""
        val w = (if (wPt > 20) wPt else 420f).toDouble()
        val h = (if (hPt > 20) hPt else 260f).toDouble()
        series.forEachIndexed { i, s -> if (s.color == null) s.color = theme[accents[i % 6]] ?: "4472C4" }
        if (title.isEmpty() && autoTitle && series.size == 1) title.append(series[0].name)
        val sb = StringBuilder("<svg class=\"chart\" xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ${f(w)} ${f(h)}\" style=\"width:${f(w)}pt;max-width:100%;height:auto;vertical-align:middle${if (clear) "" else ";background:#fff"}\" font-family=\"sans-serif\" font-size=\"9\">")
        var top = 8.0
        if (title.isNotEmpty()) { sb.append(txt(w / 2, 17.0, title.toString().take(90), "middle", 12, "#333")); top = 28.0 }
        val round = series.any { it.kind == "pie" || it.kind == "doughnut" }
        val names = if (round) series[0].vals.indices.map { series[0].cats.getOrNull(it)?.ifEmpty { null } ?: "${it + 1}" } else series.map { it.name }
        fun ptColor(i: Int) = series[0].points[i] ?: theme[accents[i % 6]] ?: "4472C4"
        var bottom = h - 6
        if (legend && names.any { it.isNotEmpty() }) {
            // afsona pastda, qatorlarga bo'linadi
            val rows = ArrayList<ArrayList<Pair<Int, Double>>>()
            var x = 0.0
            rows += ArrayList<Pair<Int, Double>>()
            names.forEachIndexed { i, nm ->
                val nw = min(nm.length, 28) * 4.9 + 20
                if (x + nw > w - 16 && rows.last().isNotEmpty() && rows.size < 4) { rows += ArrayList<Pair<Int, Double>>(); x = 0.0 }
                rows.last() += i to nw; x += nw
            }
            bottom -= rows.size * 13
            rows.forEachIndexed { r, row ->
                var lx = (w - row.sumOf { it.second }) / 2
                val y = bottom + r * 13 + 10
                for ((i, nw) in row) {
                    val c = if (round) ptColor(i) else series[i].color
                    sb.append("<rect x=\"${f(lx)}\" y=\"${f(y - 7)}\" width=\"8\" height=\"8\" fill=\"#$c\"/>").append(txt(lx + 11, y, names[i].take(28), "start", 9, legendColor))
                    lx += nw
                }
            }
            bottom -= 4
        }
        if (round) pie(sb, series[0], w, top, bottom, ::ptColor) else axes(sb, series, w, h, top, bottom, barDir == "bar", grouping, Plot(axisList, layout?.takeIf { inner && it.all { x -> x >= 0 } && it[2] > .05 && it[3] > .05 }?.let { doubleArrayOf(it[0] * w, it[1] * h, it[2] * w, it[3] * h) }))
        return sb.append("</svg>").toString()
    }

    private fun pie(sb: StringBuilder, s: Series, w: Double, top: Double, bottom: Double, color: (Int) -> String) {
        val total = s.vals.sumOf { abs(it ?: 0.0) }
        if (total <= 0) return
        val r = min(w, bottom - top) / 2 - 6
        val cx = w / 2
        val cy = (top + bottom) / 2
        val hole = if (s.kind == "doughnut") r * 0.55 else 0.0
        var a = -PI / 2
        s.vals.forEachIndexed { i, v0 ->
            val v = abs(v0 ?: 0.0)
            if (v <= 0) return@forEachIndexed
            val da = min(v / total * 2 * PI, 2 * PI - 1e-4)
            val x0 = cx + r * cos(a); val y0 = cy + r * sin(a)
            val x1 = cx + r * cos(a + da); val y1 = cy + r * sin(a + da)
            val big = if (da > PI) 1 else 0
            val d = if (hole > 0) {
                val ix0 = cx + hole * cos(a); val iy0 = cy + hole * sin(a); val ix1 = cx + hole * cos(a + da); val iy1 = cy + hole * sin(a + da)
                "M${f(x0)} ${f(y0)}A${f(r)} ${f(r)} 0 $big 1 ${f(x1)} ${f(y1)}L${f(ix1)} ${f(iy1)}A${f(hole)} ${f(hole)} 0 $big 0 ${f(ix0)} ${f(iy0)}Z"
            } else "M${f(cx)} ${f(cy)}L${f(x0)} ${f(y0)}A${f(r)} ${f(r)} 0 $big 1 ${f(x1)} ${f(y1)}Z"
            sb.append("<path d=\"$d\" fill=\"#${color(i)}\" stroke=\"#fff\" stroke-width=\"1\"/>")
            if (da > 0.25) {
                val m = a + da / 2
                val lr = if (hole > 0) (r + hole) / 2 else r * 0.68
                sb.append(txt(cx + lr * cos(m), cy + lr * sin(m) + 3, "${(v / total * 100).let { Math.round(it) }}%", "middle", 9, "#fff"))
            }
            a += da
        }
    }

    private fun axes(sb: StringBuilder, series: List<Series>, w: Double, h: Double, top0: Double, bottom0: Double, horizontal: Boolean, grouping: String, plot: Plot) {
        val n = series.maxOf { it.vals.size }
        if (n == 0) return
        val scatter = series.all { it.kind == "scatter" || it.kind == "bubble" } && series.all { s -> s.cats.isNotEmpty() && s.cats.all { it.isEmpty() || it.toDoubleOrNull() != null } }
        val stacked = grouping.contains("tacked")
        val percent = grouping == "percentStacked"
        val bars = series.filter { it.kind == "bar" }
        val stackSet = series.filter { it.kind == "bar" || it.kind == "area" }
        fun total(i: Int) = stackSet.sumOf { abs(it.vals.getOrNull(i) ?: 0.0) }.let { if (it == 0.0) 1.0 else it }
        fun raw(s: Series, i: Int): Double? = s.vals.getOrNull(i)?.let { if (percent && s in stackSet) it / total(i) * 100 else it }
        val main = plot.of(series[0], true)
        val catAxis = plot.of(series[0], false)
        // ikkinchi qiymat o'qidagi qatorlar (masalan, Pareto chizig'i) asosiy o'q oralig'iga keltiriladi
        val second = series.filter { s -> plot.of(s, true).let { it != null && main != null && it !== main } }
        fun value(s: Series, i: Int): Double? = raw(s, i)
        var lo = 0.0
        var hi = 0.0
        for (i in 0 until n) {
            if (stacked) {
                var pos = 0.0; var neg = 0.0
                for (s in stackSet) value(s, i)?.let { if (it >= 0) pos += it else neg += it }
                hi = max(hi, pos); lo = min(lo, neg)
            }
            for (s in series) if (s !in second && (!stacked || s !in stackSet)) value(s, i)?.let { hi = max(hi, it); lo = min(lo, it) }
        }
        if (bars.isEmpty() && !stacked) {
            val all = (series - second.toSet()).flatMap { it.vals.filterNotNull() }
            val mn = all.minOrNull() ?: 0.0
            if (mn > 0 && mn > hi * 0.8) lo = mn - (hi - mn) * 0.2
        }
        if (hi == lo) hi = lo + 1
        val fixLo = main?.min?.let { if (percent && main.max.let { m -> m == null || m <= 1.0 }) it * 100 else it }
        val fixHi = main?.max?.let { if (percent && it <= 1.0) it * 100 else it }
        if (fixLo != null && fixLo < (fixHi ?: hi)) lo = fixLo
        if (fixHi != null && fixHi > lo) hi = fixHi
        val step = main?.unit?.let { if (percent && it < 1) it * 100 else it }?.takeIf { (hi - lo) / it in 1.0..30.0 } ?: nice((hi - lo) / 5)
        if (fixLo == null) lo = floor(lo / step + 1e-9) * step
        if (fixHi == null) hi = if (percent) 100.0 else -floor(-hi / step + 1e-9) * step
        var lo2 = 0.0; var hi2 = 1.0
        if (second.isNotEmpty()) {
            val ax = plot.of(second[0], true); val v2 = second.flatMap { it.vals.filterNotNull() }
            val mx = v2.maxOrNull() ?: 1.0; val mn = v2.minOrNull() ?: 0.0
            val st2 = nice((mx - min(0.0, mn)) / 5)
            lo2 = ax?.min ?: (floor(min(0.0, mn) / st2) * st2); hi2 = ax?.max ?: (-floor(-mx / st2) * st2)
            if (hi2 <= lo2) hi2 = lo2 + 1
        }
        fun scaled(s: Series, v: Double) = if (s in second) lo + (v - lo2) / (hi2 - lo2) * (hi - lo) else v
        val ticks = generateSequence(lo) { it + step }.takeWhile { it <= hi + step * 1e-6 }.toList()
        val cats = (0 until n).map { i -> series.firstNotNullOfOrNull { it.cats.getOrNull(i)?.ifEmpty { null } } ?: "${i + 1}" }
        fun tick(v: Double) = if (percent) num(v) + "%" else fmt(v, main?.fmt)
        val valHidden = main?.hidden == true
        val catHidden = catAxis?.hidden == true
        val valColor = main?.color ?: "#666"; val catColor = catAxis?.color ?: "#444"
        val valW = if (valHidden) 6.0 else ticks.maxOf { num(it).length } * 5.0 + 8
        val box = plot.layout
        val left = if (box != null) box[0] else if (horizontal) if (catHidden) 6.0 else min(w * 0.35, cats.maxOf { min(it.length, 22) } * 4.8 + 10) else valW
        val right = if (box != null) min(w, box[0] + box[2]) else w - if (second.isNotEmpty()) 28 else 10
        val bottom = if (box != null) min(h, box[1] + box[3]) else bottom0 - if (if (horizontal) valHidden else catHidden) 4 else 16
        val top = if (box != null) box[1] else top0
        if (bottom - top < 20 || right - left < 20) return
        fun vx(v: Double) = left + (v - lo) / (hi - lo) * (right - left)
        fun vy(v: Double) = bottom - (v - lo) / (hi - lo) * (bottom - top)
        for (t in ticks) {
            val grid = main == null || main.grid
            if (horizontal) {
                if (grid) sb.append(line(vx(t), top, vx(t), bottom, "#E2E4E9"))
                if (!valHidden) sb.append(txt(vx(t), bottom + 11, tick(t), "middle", 8, valColor))
            } else {
                if (grid) sb.append(line(left, vy(t), right, vy(t), "#E2E4E9"))
                if (!valHidden) sb.append(txt(left - 4, vy(t) + 3, tick(t), "end", 8, valColor))
            }
        }
        if (second.isNotEmpty() && !horizontal && plot.of(second[0], true)?.hidden != true) for (k in 0..5) {
            val v = lo2 + (hi2 - lo2) * k / 5
            sb.append(txt(right + 3, bottom - (bottom - top) * k / 5 + 3, fmt(v, plot.of(second[0], true)?.fmt), "start", 8, valColor))
        }
        val span = if (horizontal) bottom - top else right - left
        val slot = span / n
        var xLo = 0.0; var xHi = 1.0
        if (scatter) {
            val xs = series.flatMap { s -> s.cats.mapNotNull { it.toDoubleOrNull() } }
            xLo = xs.minOrNull() ?: 0.0; xHi = xs.maxOrNull() ?: 1.0
            if (xHi == xLo) xHi = xLo + 1
            val xs2 = nice((xHi - xLo) / 6); xLo = floor(xLo / xs2) * xs2; xHi = -floor(-xHi / xs2) * xs2
            catAxis?.min?.let { if (it < xHi) xLo = it }; catAxis?.max?.let { if (it > xLo) xHi = it }
            var t = xLo
            val xs3 = catAxis?.unit?.takeIf { (xHi - xLo) / it in 1.0..30.0 } ?: nice((xHi - xLo) / 6)
            while (!catHidden && t <= xHi + xs3 * 1e-6) { sb.append(txt(left + (t - xLo) / (xHi - xLo) * (right - left), bottom + 11, fmt(t, catAxis?.fmt), "middle", 8, catColor)); t += xs3 }
        } else if (!catHidden) {
            val every = if (horizontal) max(1, Math.ceil(10 / slot).toInt()) else max(1, Math.ceil(cats.maxOf { min(it.length, 14) } * 4.6 / slot).toInt())
            for (i in 0 until n step every) {
                if (horizontal) sb.append(txt(left - 4, (if (catAxis?.reversed == true) top + slot * (i + 0.5) else bottom - slot * (i + 0.5)) + 3, cats[i].take(22), "end", 8, catColor))
                else sb.append(txt(left + slot * (i + 0.5), bottom + 11, cats[i].take(14), "middle", 8, catColor))
            }
        }
        // sohalar, ustunlar, so'ng chiziqlar
        val basePos = DoubleArray(n)
        val baseNeg = DoubleArray(n)
        for (s in series.filter { it.kind == "area" }) {
            val up = StringBuilder(); val down = ArrayList<String>()
            for (i in 0 until n) {
                val v = value(s, i) ?: 0.0
                val b = if (stacked) basePos[i] else max(lo, 0.0)
                val x = left + slot * (i + 0.5)
                up.append(if (i == 0) "M" else "L").append("${f(x)} ${f(vy(b + if (stacked) v else v - b))}")
                down.add(0, "L${f(x)} ${f(vy(b))}")
                if (stacked) basePos[i] += v
            }
            sb.append("<path d=\"$up${down.joinToString("")}Z\" fill=\"#${s.color}\" fill-opacity=\"${if (stacked) "1" else ".6"}\"/>")
        }
        val group = slot * (bars.size.coerceAtLeast(1).let { k -> val c = if (stacked) 1 else k; c / (c + (bars.firstOrNull()?.group?.gap ?: 43.0) / 100) }).coerceIn(.1, 1.0)
        val each = if (stacked) group else group / max(1, bars.size)
        val lab = StringBuilder()
        fun shows(s: Series) = s.labels ?: (s.group?.labels == true)
        fun label(s: Series, v: Double) = if (percent) num(Math.round(v).toDouble()) + "%" else fmt(v, s.labelFmt ?: s.group?.labelFmt)
        // o'q chegarasidan chiqqan qismi ko'rinmaydi
        sb.append("<svg x=\"${f(left - 3)}\" y=\"${f(top - 3)}\" width=\"${f(right - left + 6)}\" height=\"${f(bottom - top + 6)}\" viewBox=\"${f(left - 3)} ${f(top - 3)} ${f(right - left + 6)} ${f(bottom - top + 6)}\" overflow=\"hidden\">")
        bars.forEachIndexed { k, s ->
            for (i in 0 until n) {
                val v = value(s, i) ?: continue
                val b = if (!stacked) min(max(lo, 0.0), hi) else if (v >= 0) basePos[i] else baseNeg[i]
                val e = if (stacked) b + v else v
                if (stacked) { if (v >= 0) basePos[i] += v else baseNeg[i] += v }
                val off = slot * i + (slot - group) / 2 + if (stacked) 0.0 else each * k
                val c = s.points[i] ?: s.color
                if (horizontal) {
                    val a0 = min(vx(b), vx(e)); val a1 = max(vx(b), vx(e))
                    sb.append("<rect x=\"${f(a0)}\" y=\"${f(if (catAxis?.reversed == true) top + off else bottom - off - each)}\" width=\"${f(max(0.3, a1 - a0))}\" height=\"${f(max(0.5, each * 0.94))}\" fill=\"#$c\"/>")
                    val cy = (if (catAxis?.reversed == true) top + off else bottom - off - each) + each / 2 + 3
                    if (shows(s) && v != 0.0) lab.append(if (stacked) txt((a0 + a1) / 2, cy, label(s, v), "middle", 8, "#fff") else txt(if (v < 0) a0 - 3 else a1 + 3, cy, label(s, v), if (v < 0) "end" else "start", 8, "#444"))
                } else {
                    val a0 = min(vy(b), vy(e)); val a1 = max(vy(b), vy(e))
                    sb.append("<rect x=\"${f(left + off)}\" y=\"${f(a0)}\" width=\"${f(max(0.5, each * 0.94))}\" height=\"${f(max(0.3, a1 - a0))}\" fill=\"#$c\"/>")
                    if (shows(s) && v != 0.0) lab.append(txt(left + off + each / 2, if (stacked) (a0 + a1) / 2 + 3 else if (v < 0) a1 + 9 else a0 - 3, label(s, v), "middle", 8, if (stacked) "#fff" else "#444"))
                }
            }
        }
        val maxSize = series.flatMap { it.sizes.filterNotNull() }.maxOfOrNull { abs(it) }?.takeIf { it > 0 } ?: 1.0
        for (s in series.filter { it.kind != "bar" && it.kind != "area" }) {
            val d = StringBuilder()
            var pen = false
            val dots = StringBuilder()
            val bubble = s.kind == "bubble"
            val dotsOn = s.marker ?: (scatter || s.vals.size <= 60)
            val mc = s.markerColor ?: s.color
            for (i in s.vals.indices) {
                val v = value(s, i)?.let { scaled(s, it) }
                val x = if (scatter) s.cats.getOrNull(i)?.toDoubleOrNull()?.let { left + (it - xLo) / (xHi - xLo) * (right - left) } else left + slot * (i + 0.5)
                if (v == null || x == null) { pen = false; continue }
                d.append(if (pen) "L" else "M").append("${f(x)} ${f(vy(v))}"); pen = true
                if (bubble) {
                    val rad = kotlin.math.sqrt(abs(s.sizes.getOrNull(i) ?: maxSize) / maxSize) * min(right - left, bottom - top) / 8
                    dots.append("<circle cx=\"${f(x)}\" cy=\"${f(vy(v))}\" r=\"${f(max(1.5, rad))}\" fill=\"#${s.points[i] ?: s.color}\" fill-opacity=\".75\"/>")
                } else if (dotsOn) dots.append("<circle cx=\"${f(x)}\" cy=\"${f(vy(v))}\" r=\"${f((s.markerSize / 2).coerceIn(1.2, 6.0))}\" fill=\"#${s.points[i] ?: mc}\"/>")
                if (shows(s)) lab.append(txt(x, vy(v) - 5, label(s, s.vals[i] ?: 0.0), "middle", 8, "#444"))
            }
            if (!s.noLine && !bubble && (!scatter || s.group?.lines != false)) sb.append("<path d=\"$d\" fill=\"none\" stroke=\"#${s.color}\" stroke-width=\"${f(s.width)}\"${if (s.dash) " stroke-dasharray=\"5 3\"" else ""} stroke-linejoin=\"round\"/>")
            sb.append(dots)
        }
        sb.append("</svg>").append(lab)
        if (catHidden && valHidden) return
        if (horizontal) sb.append(line(vx(min(hi, max(lo, 0.0))), top, vx(min(hi, max(lo, 0.0))), bottom, "#9AA0AC")) else sb.append(line(left, vy(max(lo, min(0.0, hi))), right, vy(max(lo, min(0.0, hi))), "#9AA0AC"))
    }

    private fun nice(x: Double): Double {
        if (x <= 0 || x.isNaN() || x.isInfinite()) return 1.0
        val e = 10.0.pow(floor(log10(x)))
        val m = x / e
        return e * when { m <= 1.0 -> 1.0; m <= 2.0 -> 2.0; m <= 2.5 -> 2.5; m <= 5.0 -> 5.0; else -> 10.0 }
    }

    private fun num(v: Double): String = when {
        abs(v) >= 1e9 -> String.format(Locale.US, "%.1fG", v / 1e9).replace(".0G", "G")
        abs(v) >= 1e6 -> String.format(Locale.US, "%.1fM", v / 1e6).replace(".0M", "M")
        abs(v - Math.round(v)) < 1e-9 * max(1.0, abs(v)) -> Math.round(v).toString()
        else -> String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
    }

    private val simple = Regex("[#0,]*0(?:\\.(0+))?(%?)")

    /** Oddiy son formatlari (0.0, #,##0, 0%); murakkablari umumiy ko'rinishda. */
    private fun fmt(v: Double, code: String?): String {
        val m = code?.substringBefore(';')?.let { simple.matchEntire(it) } ?: return num(v)
        val pc = m.groupValues[2] == "%"
        return String.format(Locale.US, (if (code.contains(',')) "%,." else "%.") + m.groupValues[1].length + "f", if (pc) v * 100 else v).replace(',', ' ') + if (pc) "%" else ""
    }

    private fun f(v: Double): String = String.format(Locale.US, "%.1f", v).removeSuffix(".0")
    private fun line(x0: Double, y0: Double, x1: Double, y1: Double, c: String) = "<path d=\"M${f(x0)} ${f(y0)}L${f(x1)} ${f(y1)}\" stroke=\"$c\" stroke-width=\".7\"/>"
    private fun txt(x: Double, y: Double, t: String, anchor: String, size: Int, c: String) =
        "<text x=\"${f(x)}\" y=\"${f(y)}\" text-anchor=\"$anchor\" font-size=\"$size\" fill=\"$c\">${HtmlRenderer.escStatic(t)}</text>"
}
