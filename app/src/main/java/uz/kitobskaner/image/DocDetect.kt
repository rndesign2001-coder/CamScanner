package uz.kitobskaner.image

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Suratdagi varaqni topish. Yorug'lik chegarasiga emas, varaq QIRRALARIGA tayanadi:
 *
 *  1. Matn "yopish" (max → min filtr) bilan o'chiriladi — faqat yirik shakllar qoladi.
 *  2. Qirralardan uzun to'g'ri chiziqlar topiladi (Hough), har nuqta faqat o'z yo'nalishiga ovoz beradi.
 *  3. Chiziqlardan to'rtburchaklar tuzilib, har tomoni qirra bilan qanchalik tasdiqlangani
 *     va ichi tashqarisidan yorug'roq ekani bo'yicha baholanadi. Barmoq yoki soya bir tomonning
 *     bir qismini to'ssa ham qolgan qismi yetarli.
 *  4. Tomonlar kattaroq tasvirda aniqlashtiriladi.
 *
 * Android sinflariga bog'liq emas; kamera kadri uchun ham shu ishlatiladi.
 */
object DocDetect {

    /** [quad] — chap-yuqori, o'ng-yuqori, o'ng-past, chap-past (x, y) 0..1 nisbatda; [score] 0..1. */
    class Result(val quad: FloatArray, val score: Float)

    /** Bir yoki uch kanalli tasvir (har kanal 0..255). */
    class Planes(val w: Int, val h: Int, val ch: Array<FloatArray>)

    private class Line(val nx: Float, val ny: Float, val rho: Float, val votes: Float, val border: Boolean = false)

    private const val SIDE = 256
    private const val PER = 18
    private const val FINE = 900

    fun fromArgb(px: IntArray, w: Int, h: Int): Planes {
        val r = FloatArray(w * h); val g = FloatArray(w * h); val b = FloatArray(w * h)
        for (i in 0 until w * h) { val c = px[i]; r[i] = (c shr 16 and 255).toFloat(); g[i] = (c shr 8 and 255).toFloat(); b[i] = (c and 255).toFloat() }
        return Planes(w, h, arrayOf(r, g, b))
    }

    fun find(src: Planes, refine: Boolean = true): Result? {
        val p = shrink(src, SIDE)
        val w = p.w; val h = p.h
        if (w < 40 || h < 40) return null
        val clean = Array(p.ch.size) { blur(close(p.ch[it], w, h, 2), w, h) }
        val gx = FloatArray(w * h); val gy = FloatArray(w * h); val mag = FloatArray(w * h)
        gradients(clean, w, h, gx, gy, mag)
        val lum = FloatArray(w * h) { i -> var s = 0f; for (c in clean) s += c[i]; s / clean.size }

        // mahalliy kontrast: chegara butun rasm bo'yicha emas, kuchli qirralarga nisbatan
        val sorted = mag.copyOf().also { it.sort() }
        val strong = max(6f, min(18f, sorted[(sorted.size * .96f).toInt()] * .4f))
        val weak = max(3f, strong * .35f)

        val lines = hough(gx, gy, mag, w, h, weak, strong)
        val hor = lines.filter { abs(it.ny) >= abs(it.nx) }.sortedByDescending { it.votes }.take(PER) +
            listOf(Line(0f, 1f, 0f, 0f, true), Line(0f, 1f, h - 1f, 0f, true))
        val ver = lines.filter { abs(it.nx) > abs(it.ny) }.sortedByDescending { it.votes }.take(PER) +
            listOf(Line(1f, 0f, 0f, 0f, true), Line(1f, 0f, w - 1f, 0f, true))

        val f = Field(gx, gy, mag, lum, w, h, strong)
        var best: FloatArray? = null; var bestS = 0f; var bestL = emptyArray<Line>()
        val cx = w / 2f; val cy = h / 2f
        fun yAt(l: Line, x: Float) = (l.rho - l.nx * x) / l.ny
        fun xAt(l: Line, y: Float) = (l.rho - l.ny * y) / l.nx
        for (a in hor) for (b in hor) {
            if (yAt(b, cx) - yAt(a, cx) < h * .22f) continue
            for (c in ver) for (d in ver) {
                if (xAt(d, cy) - xAt(c, cy) < w * .22f) continue
                val borders = listOf(a, b, c, d).count { it.border }
                if (borders > 2) continue
                val q = FloatArray(8)
                if (!cross(a, c, q, 0) || !cross(a, d, q, 1) || !cross(b, d, q, 2) || !cross(b, c, q, 3)) continue
                if (!plausible(q, w, h)) continue
                val edge = booleanArrayOf(a.border, d.border, b.border, c.border)
                var s = score(q, edge, f, bestS)
                if (s > bestS) s *= extension(q, edge, f)
                if (s > bestS) { bestS = s; best = q; bestL = arrayOf(a, d, b, c) }
            }
        }
        var q = best ?: return null
        if (bestS < MIN_SCORE) return null
        repeat(2) { outer(q, bestL, bestS, hor, ver, f)?.let { (n, l) -> q = n; bestL = l } }
        neighbour(q, bestL, hor, ver, f)?.let { q = it }
        if (refine && max(src.w, src.h) > SIDE * 1.5f) q = refine(src, q, w, h)
        for (i in 0 until 8) q[i] = (q[i] / if (i % 2 == 0) w - 1 else h - 1).coerceIn(0f, 1f)
        return Result(q, min(1f, bestS))
    }

    private const val MIN_SCORE = .49f
    private const val OUTER = .82f

    private fun cross(a: Line, b: Line, q: FloatArray, k: Int): Boolean {
        val d = a.nx * b.ny - b.nx * a.ny
        if (abs(d) < .3f) return false
        q[2 * k] = (a.rho * b.ny - b.rho * a.ny) / d
        q[2 * k + 1] = (a.nx * b.rho - b.nx * a.rho) / d
        return true
    }

    private fun plausible(q: FloatArray, w: Int, h: Int): Boolean {
        for (i in 0 until 4) {
            if (q[2 * i] < -w * .03f || q[2 * i] > w * 1.03f || q[2 * i + 1] < -h * .03f || q[2 * i + 1] > h * 1.03f) return false
            val a = (i + 3) % 4; val c = (i + 1) % 4
            val x1 = q[2 * a] - q[2 * i]; val y1 = q[2 * a + 1] - q[2 * i + 1]
            val x2 = q[2 * c] - q[2 * i]; val y2 = q[2 * c + 1] - q[2 * i + 1]
            val l = hypot(x1, y1) * hypot(x2, y2)
            // burchaklar 55–125°, aylanish yo'nalishi to'g'ri
            if (l < 1f || abs((x1 * x2 + y1 * y2) / l) > .57f || x2 * y1 - y2 * x1 <= 0) return false
        }
        fun len(a: Int, b: Int) = hypot(q[2 * a] - q[2 * b], q[2 * a + 1] - q[2 * b + 1])
        fun near(a: Float, b: Float) = min(a, b) > .5f * max(a, b)
        return near(len(0, 1), len(3, 2)) && near(len(0, 3), len(1, 2)) && area(q) > w * h * .1f
    }

    private fun area(q: FloatArray): Float {
        var s = 0f
        for (i in 0 until 4) { val j = (i + 1) % 4; s += q[2 * i] * q[2 * j + 1] - q[2 * j] * q[2 * i + 1] }
        return abs(s) / 2
    }

    private class Field(val gx: FloatArray, val gy: FloatArray, val mag: FloatArray, val lum: FloatArray, val w: Int, val h: Int, val strong: Float)

    /** (x, y) atrofida [nx], [ny] tomonga yorug'lashadigan qirra kuchi 0..1. */
    private fun Field.edge(x: Float, y: Float, nx: Float, ny: Float): Float {
        var m = 0f
        for (o in -2..2) {
            val g = (y + ny * o).roundToInt() * w + (x + nx * o).roundToInt()
            val along = gx[g] * nx + gy[g] * ny
            if (along > .82f * mag[g] && along > m) m = along
        }
        return min(1f, m / strong)
    }

    private fun Field.lumAt(x: Float, y: Float) = lum[y.roundToInt().coerceIn(0, h - 1) * w + x.roundToInt().coerceIn(0, w - 1)]

    /** Bitta tomon qirra bilan qanchalik tasdiqlangan (0..1). */
    private fun Field.side(q: FloatArray, i: Int, needDark: Boolean = true): Float {
        val j = (i + 1) % 4
        val x0 = q[2 * i]; val y0 = q[2 * i + 1]; val x1 = q[2 * j]; val y1 = q[2 * j + 1]
        val len = hypot(x1 - x0, y1 - y0)
        // soat mili bo'yicha aylanganda ichki tomon normali
        val nx = -(y1 - y0) / len; val ny = (x1 - x0) / len
        val n = max(12, (len / 4).toInt())
        var ok = 0f; var dark = 0f; var head = 0f; var tail = 0f; val part = n / 5
        for (k in 0 until n) {
            val t = (k + .5f) / n
            val x = x0 + (x1 - x0) * t; val y = y0 + (y1 - y0) * t
            if (x < 3 || y < 3 || x > w - 4 || y > h - 4) { ok += .4f; dark += .5f; if (k < part) head += .4f else if (k >= n - part) tail += .4f; continue }
            val e = edge(x, y, nx, ny)
            ok += e
            if (k < part) head += e else if (k >= n - part) tail += e
            // tashqarisi qorong'iroq yoki (ochiq kitobda) chiziqning o'zi soyali bukilish
            val a = lumAt(x + nx * 5, y + ny * 5); val b = min(lumAt(x - nx * 7, y - ny * 7), lumAt(x - nx * 3, y - ny * 3))
            if (a > b + max(3f, a * .03f)) dark++
        }
        // uchi bo'shliqqa chiqib ketgan chiziq — haqiqiy burchakdan o'tib ketgan
        val end = if (min(head, tail) < part * .2f) .75f else 1f
        return end * ok / n * if (needDark) .5f + .5f * dark / n else 1f
    }

    /** Tomonlar: yuqori, o'ng, past, chap. */
    private fun score(q: FloatArray, border: BooleanArray, f: Field, toBeat: Float): Float {
        val areaK = .78f + .22f * sqrt(min(1f, area(q) / (f.w * f.h)))
        var sum = 0f; var worst = 1f; var real = 0
        for (i in 0 until 4) {
            val s = if (border[i]) .3f else f.side(q, i).also { real++; if (it < worst) worst = it }
            sum += s
            if (worst < .3f) return 0f
            // qolgan tomonlar ideal bo'lsa ham yetmaydi
            if (areaK * (.65f * (sum + (3 - i)) / 4 + .35f * worst) <= toBeat) return 0f
        }
        // ikki qarama-qarshi tomoni kadrdan chiqqan "varaq" ko'pincha to'liq kadrli hujjat ichidagi yo'lak
        val opposite = border[0] && border[2] || border[1] && border[3]
        if (real < 4 && worst < if (opposite) .8f else .5f) return 0f
        return areaK * (.65f * sum / 4 + .35f * worst)
    }

    /** Yon tomonlar burchakdan nariga ham davom etsa, bu tomon varaq ichidagi chiziq (soya, rasm) — jarima. */
    private fun extension(q: FloatArray, border: BooleanArray, f: Field): Float {
        var k = 1f
        for (i in 0 until 4) if (!border[i] && beyond(q, i, f) > .6f) k *= .62f
        return k
    }

    /** [i]-tomondan tashqarida ikki yon chiziq qanchalik davom etadi (ikkalasining kichigi). */
    private fun beyond(q: FloatArray, i: Int, f: Field): Float {
        fun ext(from: Int, corner: Int, clockwise: Boolean): Float {
            val dx0 = q[2 * corner] - q[2 * from]; val dy0 = q[2 * corner + 1] - q[2 * from + 1]
            val l = hypot(dx0, dy0); val dx = dx0 / l; val dy = dy0 / l
            val nx = if (clockwise) -dy else dy; val ny = if (clockwise) dx else -dx
            var s = 0f; var n = 0
            for (d in 5..36 step 2) {
                val x = q[2 * corner] + dx * d; val y = q[2 * corner + 1] + dy * d
                if (x < 4 || y < 4 || x > f.w - 5 || y > f.h - 5) break
                s += min(1f, 2 * f.edge(x, y, nx, ny)); n++ // soyadagi qirra xiraroq
            }
            return if (n < 5) -1f else s / n
        }
        val j = (i + 1) % 4
        // i−1 tomoni (i−1 → i) davomi va i+1 tomoni (j → j+1) teskari davomi
        val a = ext((i + 3) % 4, i, true); val b = ext((j + 1) % 4, j, false)
        return if (a < 0) b else if (b < 0) a else min(a, b) // kadr chetida o'lchab bo'lmasa — ikkinchisi
    }

    /** Soya chizig'i ko'pincha varaq chetidan ham keskin: tashqariroqda deyarli shunday tasdiqlangan chet bo'lsa — o'sha. */
    private fun outer(q: FloatArray, l: Array<Line>, best: Float, hor: List<Line>, ver: List<Line>, f: Field): Pair<FloatArray, Array<Line>>? {
        var out: Pair<FloatArray, Array<Line>>? = null; var bs = best * OUTER
        val a0 = area(q)
        for (i in 0 until 4) if (beyond(q, i, f) > .45f) for (c in if (i % 2 == 0) hor else ver) {
            if (c.border || c === l[i]) continue
            val t = l.copyOf(); t[i] = c
            val n = FloatArray(8)
            if (!cross(t[0], t[3], n, 0) || !cross(t[0], t[1], n, 1) || !cross(t[2], t[1], n, 2) || !cross(t[2], t[3], n, 3)) continue
            if (!plausible(n, f.w, f.h) || area(n) < a0 * 1.06f) continue
            // haqiqatan tashqarida: ikkala burchak ham avvalgi tomondan narida
            val j = (i + 1) % 4
            val x0 = q[2 * i]; val y0 = q[2 * i + 1]; val ex = q[2 * j] - x0; val ey = q[2 * j + 1] - y0
            fun outside(k: Int) = ex * (n[2 * k + 1] - y0) - ey * (n[2 * k] - x0) < 0
            if (!outside(i) || !outside(j)) continue
            val s = score(n, BooleanArray(4) { t[it].border }, f, bs)
            if (s > bs) { bs = s; out = n to t }
        }
        return out
    }

    /**
     * Ochiq kitob: qo'shni bet kadr chetida kesilgan bo'lsa, u tashlab yuboriladi va varaq
     * kitob o'rtasidagi soya chizig'idan kesiladi.
     */
    private fun neighbour(q: FloatArray, l: Array<Line>, hor: List<Line>, ver: List<Line>, f: Field): FloatArray? {
        var out: FloatArray? = null; var bs = .5f
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            val lim = if (i % 2 == 0) f.h else f.w
            fun out01(c: Int): Boolean { val v = q[2 * c + if (i % 2 == 0) 1 else 0]; return if (i == 1 || i == 2) v > lim * .965f else v < lim * .035f }
            if (!l[i].border && !(out01(i) && out01(j))) continue
            for (c in if (i % 2 == 0) hor else ver) {
                if (c.border || c === l[i]) continue
                val t = l.copyOf(); t[i] = c
                val n = FloatArray(8)
                if (!cross(t[0], t[3], n, 0) || !cross(t[0], t[1], n, 1) || !cross(t[2], t[1], n, 2) || !cross(t[2], t[3], n, 3)) continue
                if (!plausible(n, f.w, f.h)) continue
                val part = area(n) / area(q)
                if (part < .5f || part > .97f) continue
                val s = f.side(n, i, false)
                if (s < bs || beyond(n, i, f) < .5f) continue
                // chiziqdan nari yana qog'oz (soya emas): yorug'lik qaytib ko'tariladi
                var ridge = 0; val m = 24
                for (k in 0 until m) {
                    val u = (k + .5f) / m
                    val x = n[2 * i] + (n[2 * j] - n[2 * i]) * u; val y = n[2 * i + 1] + (n[2 * j + 1] - n[2 * i + 1]) * u
                    val len = hypot(n[2 * j] - n[2 * i], n[2 * j + 1] - n[2 * i + 1])
                    val nx = -(n[2 * j + 1] - n[2 * i + 1]) / len; val ny = (n[2 * j] - n[2 * i]) / len
                    var lo = 999f; for (o in -4..4) lo = min(lo, f.lumAt(x + nx * o, y + ny * o))
                    var hi = 0f; for (o in 4..14) hi = max(hi, f.lumAt(x - nx * o, y - ny * o))
                    val inn = f.lumAt(x + nx * 12, y + ny * 12)
                    if (hi > lo * 1.08f + 3 && inn > lo * 1.08f + 3 && hi > inn * .6f) ridge++
                }
                if (ridge < m * .6f) continue
                bs = s; out = n
            }
        }
        return out
    }

    private fun hough(gx: FloatArray, gy: FloatArray, mag: FloatArray, w: Int, h: Int, weak: Float, strong: Float): List<Line> {
        val nt = 120 // 1.5°
        val diag = hypot(w.toFloat(), h.toFloat())
        val nr = (2 * diag).toInt() + 3
        val acc = FloatArray(nt * nr)
        val cs = FloatArray(nt) { cos(it * PI / nt).toFloat() }
        val sn = FloatArray(nt) { sin(it * PI / nt).toFloat() }
        for (y in 2 until h - 2) for (x in 2 until w - 2) {
            val i = y * w + x
            val m = mag[i]
            if (m < weak) continue
            // ingichkalash: gradient bo'yicha mahalliy maksimum
            val ux = gx[i] / m; val uy = gy[i] / m
            val dx = ux.roundToInt(); val dy = uy.roundToInt()
            if (mag[i + dy * w + dx] > m || mag[i - dy * w - dx] >= m) continue
            var th = kotlin.math.atan2(uy, ux); if (th < 0) th += PI.toFloat()
            val t0 = (th / PI * nt).roundToInt()
            val v = min(1f, m / strong)
            for (dt in -4..4) {
                val t = ((t0 + dt) % nt + nt) % nt
                val r = (x * cs[t] + y * sn[t] + diag).roundToInt()
                acc[t * nr + r] += v
            }
        }
        val out = ArrayList<Line>()
        val minVotes = min(w, h) * .12f
        // yotiq va tik chiziqlar alohida: daftar chiziqlari varaq chetlarini siqib chiqarmasin
        for (vertical in listOf(false, true)) repeat(PER) {
            var bi = -1; var bv = minVotes
            for (t in 0 until nt) {
                if ((t < nt / 4 || t >= nt * 3 / 4) != vertical) continue
                for (i in t * nr until (t + 1) * nr) if (acc[i] > bv) { bv = acc[i]; bi = i }
            }
            if (bi < 0) return@repeat
            val t = bi / nr; val r = bi % nr
            out += Line(cs[t], sn[t], r - diag, bv)
            for (dt in -5..5) for (dr in -4..4) {
                var tt = t + dt; var rr = r + dr
                if (tt < 0) { tt += nt; rr = (2 * diag).roundToInt() - rr } else if (tt >= nt) { tt -= nt; rr = (2 * diag).roundToInt() - rr }
                if (rr in 0 until nr) acc[tt * nr + rr] = 0f
            }
        }
        return out
    }

    /** Har tomonni kattaroq tasvirda ±2 (kichik) piksel atrofida qirra cho'qqisiga moslab, to'g'ri chiziq o'tkazadi. */
    private fun refine(src: Planes, q0: FloatArray, sw: Int, sh: Int): FloatArray {
        val p = shrink(src, FINE)
        val w = p.w; val h = p.h
        val k = (w - 1f) / (sw - 1f); val ky = (h - 1f) / (sh - 1f)
        val q = FloatArray(8) { q0[it] * if (it % 2 == 0) k else ky }
        val r = (2.5f * k).toInt().coerceAtLeast(3)
        val lines = ArrayList<Line>()
        fun at(x: Float, y: Float, c: FloatArray): Float = c[y.roundToInt().coerceIn(0, h - 1) * w + x.roundToInt().coerceIn(0, w - 1)]
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            val x0 = q[2 * i]; val y0 = q[2 * i + 1]; val x1 = q[2 * j]; val y1 = q[2 * j + 1]
            val len = hypot(x1 - x0, y1 - y0)
            val tx = (x1 - x0) / len; val ty = (y1 - y0) / len
            val nx = -ty; val ny = tx
            val old = Line(nx, ny, nx * x0 + ny * y0, 0f)
            val ts = ArrayList<Float>(); val os = ArrayList<Float>()
            val n = 70
            for (s in 0 until n) {
                val t = len * (.04f + .92f * s / (n - 1))
                val x = x0 + tx * t; val y = y0 + ty * t
                if (x < 2 || y < 2 || x > w - 3 || y > h - 3) continue
                var bo = 0; var bv = 5f
                for (o in -r..r) {
                    var v = 0f
                    for (c in p.ch) {
                        var d = 0f
                        for (e in -1..1) {
                            val bx = x + nx * o + tx * e * 2; val by = y + ny * o + ty * e * 2
                            d += at(bx + nx * 2, by + ny * 2, c) + at(bx + nx, by + ny, c) - at(bx - nx, by - ny, c) - at(bx - nx * 2, by - ny * 2, c)
                        }
                        v = max(v, d / 6)
                    }
                    v -= abs(o) * .15f
                    if (v > bv) { bv = v; bo = o }
                }
                if (bv > 5f) { ts += t; os += bo.toFloat() }
            }
            // tashlandiqlarga chidamli to'g'ri chiziq: o = a + b·t (RANSAC'ga o'xshash to'liq saralash)
            var ba = 0f; var bb = 0f; var bc = 0
            for (u in ts.indices step 2) for (v in ts.indices.reversed() step 2) {
                if (ts[v] - ts[u] < len * .3f) break
                val b = (os[v] - os[u]) / (ts[v] - ts[u]); val a = os[u] - b * ts[u]
                var c = 0
                for (z in ts.indices) if (abs(os[z] - a - b * ts[z]) < 1.6f) c++
                if (c > bc) { bc = c; ba = a; bb = b }
            }
            if (bc < 14) { lines += old; continue }
            var s0 = 0f; var s1 = 0f; var s2 = 0f; var o0 = 0f; var o1 = 0f
            for (z in ts.indices) if (abs(os[z] - ba - bb * ts[z]) < 1.6f) { s0++; s1 += ts[z]; s2 += ts[z] * ts[z]; o0 += os[z]; o1 += os[z] * ts[z] }
            val det = s0 * s2 - s1 * s1
            val b = if (abs(det) > 1f) (s0 * o1 - s1 * o0) / det else bb
            val a = (o0 - b * s1) / s0
            val ax = x0 + nx * a; val ay = y0 + ny * a
            val dx = tx + nx * b; val dy = ty + ny * b; val l = hypot(dx, dy)
            val mx = -dy / l; val my = dx / l
            lines += Line(mx, my, mx * ax + my * ay, 0f)
        }
        val out = FloatArray(8)
        val ok = cross(lines[0], lines[3], out, 0) && cross(lines[0], lines[1], out, 1) && cross(lines[2], lines[1], out, 2) && cross(lines[2], lines[3], out, 3)
        if (!ok) return q0
        for (i in 0 until 8) { out[i] /= if (i % 2 == 0) k else ky; if (abs(out[i] - q0[i]) > SIDE * .06f) return q0 }
        return out
    }

    private fun gradients(ch: Array<FloatArray>, w: Int, h: Int, gx: FloatArray, gy: FloatArray, mag: FloatArray) {
        for (c in ch) for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val a = c[i - w - 1]; val b = c[i - w]; val d = c[i - w + 1]; val e = c[i - 1]; val f = c[i + 1]
            val g = c[i + w - 1]; val k = c[i + w]; val l = c[i + w + 1]
            val dx = (d + 2 * f + l - a - 2 * e - g) / 4; val dy = (g + 2 * k + l - a - 2 * b - d) / 4
            val m = sqrt(dx * dx + dy * dy)
            if (m > mag[i]) { mag[i] = m; gx[i] = dx; gy[i] = dy }
        }
    }

    /** Maydon bo'yicha o'rtachalab kichraytirish. */
    fun shrink(p: Planes, side: Int): Planes {
        val k = max(p.w, p.h).toFloat() / side
        if (k <= 1f) return p
        val w = (p.w / k).roundToInt().coerceAtLeast(1); val h = (p.h / k).roundToInt().coerceAtLeast(1)
        val xs = IntArray(w + 1) { (it.toLong() * p.w / w).toInt() }
        return Planes(w, h, Array(p.ch.size) { ci ->
            val c = p.ch[ci]; val o = FloatArray(w * h)
            for (y in 0 until h) {
                val y0 = (y.toLong() * p.h / h).toInt(); val y1 = max(y0 + 1, ((y + 1L) * p.h / h).toInt())
                for (x in 0 until w) {
                    val x1 = max(xs[x] + 1, xs[x + 1])
                    var s = 0f
                    for (yy in y0 until y1) { val base = yy * p.w; for (xx in xs[x] until x1) s += c[base + xx] }
                    o[y * w + x] = s / ((y1 - y0) * (x1 - xs[x]))
                }
            }
            o
        })
    }

    private fun close(a: FloatArray, w: Int, h: Int, r: Int) = extreme(extreme(a, w, h, r, true), w, h, r, false)

    private fun extreme(a: FloatArray, w: Int, h: Int, r: Int, mx: Boolean): FloatArray {
        val t = FloatArray(a.size); val o = FloatArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            var v = a[y * w + x]
            for (d in max(0, x - r)..min(w - 1, x + r)) { val z = a[y * w + d]; if (if (mx) z > v else z < v) v = z }
            t[y * w + x] = v
        }
        for (y in 0 until h) for (x in 0 until w) {
            var v = t[y * w + x]
            for (d in max(0, y - r)..min(h - 1, y + r)) { val z = t[d * w + x]; if (if (mx) z > v else z < v) v = z }
            o[y * w + x] = v
        }
        return o
    }

    private fun blur(a: FloatArray, w: Int, h: Int): FloatArray {
        val t = a.copyOf(); val o = a.copyOf()
        for (y in 0 until h) for (x in 1 until w - 1) t[y * w + x] = (a[y * w + x - 1] + 2 * a[y * w + x] + a[y * w + x + 1]) / 4
        for (y in 1 until h - 1) for (x in 0 until w) o[y * w + x] = (t[(y - 1) * w + x] + 2 * t[y * w + x] + t[(y + 1) * w + x]) / 4
        return o
    }
}
