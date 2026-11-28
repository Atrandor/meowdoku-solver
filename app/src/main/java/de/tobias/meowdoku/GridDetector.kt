package de.tobias.meowdoku

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** n = Rastergröße, reg = Region je Zelle, colors = RGB je Region, clusters = erkannte Farbgruppen, box = x0,y0,x1,y1 */
class DetectResult(
    val n: Int,
    val reg: Array<IntArray>,
    val colors: IntArray,
    val clusters: Int,
    val box: IntArray
)

/** Erkennt Raster und Regionsfarben aus ARGB-Pixeln (reines Kotlin, ohne Android-Abhängigkeit). */
object GridDetector {

    private fun isColored(p: Int): Boolean {
        val r = (p shr 16) and 255
        val g = (p shr 8) and 255
        val b = p and 255
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        return mx >= 90 && (mx - mn) * 100 >= 12 * mx
    }

    fun detect(px: IntArray, w: Int, h: Int, forceN: Int = 0): DetectResult? {
        val box = findBox(px, w, h) ?: return null
        if (box[2] - box[0] < 60 || box[3] - box[1] < 60) return null
        if (forceN in 4..16) return analyze(px, w, h, box, forceN)
        // Kandidaten nach Linien-Score sortieren; der erste, dessen Farbgruppenzahl == n passt, gewinnt
        val cands = rankN(px, w, box)
        var fallback: DetectResult? = null
        val best = cands.first().second
        for ((n, sc) in cands) {
            if (sc < best * 0.5f) break
            val res = analyze(px, w, h, box, n)
            if (fallback == null) fallback = res
            if (res.clusters == n) return res
        }
        return fallback
    }

    private fun analyze(px: IntArray, w: Int, h: Int, box: IntArray, n: Int): DetectResult {
        val x0 = box[0]; val y0 = box[1]; val x1 = box[2]; val y1 = box[3]
        val bw = x1 - x0
        val bh = y1 - y0
        val cw = bw.toFloat() / n
        val ch = bh.toFloat() / n

        // Zellfarben: 4 kleine Proben nahe den Zellecken (Katzen/Kreuze in der Mitte stören so nicht)
        val cellRgb = IntArray(n * n)
        val offs = floatArrayOf(0.22f, 0.78f)
        val rad = max(1, (min(cw, ch) * 0.06f).toInt())
        val rs = ArrayList<Int>(); val gs = ArrayList<Int>(); val bs = ArrayList<Int>()
        for (r in 0 until n) for (c in 0 until n) {
            rs.clear(); gs.clear(); bs.clear()
            for (oy in offs) for (ox in offs) {
                val cx = (x0 + (c + ox) * cw).toInt()
                val cy = (y0 + (r + oy) * ch).toInt()
                for (dy in -rad..rad) for (dx in -rad..rad) {
                    val x = (cx + dx).coerceIn(0, w - 1)
                    val y = (cy + dy).coerceIn(0, h - 1)
                    val p = px[y * w + x]
                    rs.add((p shr 16) and 255); gs.add((p shr 8) and 255); bs.add(p and 255)
                }
            }
            rs.sort(); gs.sort(); bs.sort()
            val m = rs.size / 2
            cellRgb[r * n + c] = (rs[m] shl 16) or (gs[m] shl 8) or bs[m]
        }

        // Clustern: Schwelle suchen, bei der genau n Farbgruppen entstehen
        val cells = n * n
        val goodT = ArrayList<Int>()
        var bestT = 20
        var bestDiff = Int.MAX_VALUE
        var t = 4
        while (t <= 80) {
            val k = countClusters(cellRgb, cells, t)
            if (k == n) goodT.add(t)
            val d = abs(k - n)
            if (d < bestDiff) { bestDiff = d; bestT = t }
            t += 2
        }
        val useT = if (goodT.isNotEmpty()) goodT[goodT.size / 2] else bestT

        val parent = IntArray(cells) { it }
        fun find(a: Int): Int { var x = a; while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }; return x }
        val t2 = useT * useT
        for (i in 0 until cells) for (j in i + 1 until cells) {
            if (dist2(cellRgb[i], cellRgb[j]) < t2) {
                val a = find(i); val b = find(j)
                if (a != b) parent[a] = b
            }
        }
        val idOf = HashMap<Int, Int>()
        val reg = Array(n) { IntArray(n) }
        for (i in 0 until cells) {
            val root = find(i)
            val id = idOf.getOrPut(root) { idOf.size }
            reg[i / n][i % n] = id
        }
        val k = idOf.size
        val colors = IntArray(max(k, n))
        val sumR = LongArray(colors.size); val sumG = LongArray(colors.size); val sumB = LongArray(colors.size)
        val cnt = IntArray(colors.size)
        for (i in 0 until cells) {
            val id = reg[i / n][i % n]
            sumR[id] += ((cellRgb[i] shr 16) and 255).toLong()
            sumG[id] += ((cellRgb[i] shr 8) and 255).toLong()
            sumB[id] += (cellRgb[i] and 255).toLong()
            cnt[id]++
        }
        for (id in colors.indices) {
            colors[id] = if (cnt[id] > 0)
                ((sumR[id] / cnt[id]).toInt() shl 16) or ((sumG[id] / cnt[id]).toInt() shl 8) or (sumB[id] / cnt[id]).toInt()
            else 0xBBBBBB
        }
        return DetectResult(n, reg, colors, k, box)
    }

    private fun dist2(a: Int, b: Int): Int {
        val dr = ((a shr 16) and 255) - ((b shr 16) and 255)
        val dg = ((a shr 8) and 255) - ((b shr 8) and 255)
        val db = (a and 255) - (b and 255)
        return dr * dr + dg * dg + db * db
    }

    private fun countClusters(rgb: IntArray, cells: Int, t: Int): Int {
        val parent = IntArray(cells) { it }
        fun find(a: Int): Int { var x = a; while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }; return x }
        val t2 = t * t
        var comps = cells
        for (i in 0 until cells) for (j in i + 1 until cells) {
            if (dist2(rgb[i], rgb[j]) < t2) {
                val a = find(i); val b = find(j)
                if (a != b) { parent[a] = b; comps-- }
            }
        }
        return comps
    }

    /** Größte farbige Fläche = Spielfeld. */
    private fun findBox(px: IntArray, w: Int, h: Int): IntArray? {
        val b = max(2, w / 270)
        val bw = w / b
        val bh = h / b
        if (bw < 10 || bh < 10) return null
        val col = BooleanArray(bw * bh)
        for (by in 0 until bh) for (bx in 0 until bw) {
            var cnt = 0
            for (dy in 0 until b) for (dx in 0 until b) {
                if (isColored(px[(by * b + dy) * w + bx * b + dx])) cnt++
            }
            col[by * bw + bx] = cnt * 2 > b * b
        }
        // Dilatation (Linien zwischen Zellen überbrücken)
        val rad = 2
        val dil = BooleanArray(bw * bh)
        for (by in 0 until bh) for (bx in 0 until bw) if (col[by * bw + bx]) {
            for (dy in -rad..rad) for (dx in -rad..rad) {
                val x = bx + dx; val y = by + dy
                if (x in 0 until bw && y in 0 until bh) dil[y * bw + x] = true
            }
        }
        val label = IntArray(bw * bh)
        val stack = IntArray(bw * bh)
        var best = 0; var bestCount = 0; var next = 0
        for (s in 0 until bw * bh) {
            if (!dil[s] || label[s] != 0) continue
            next++
            var sp = 0
            stack[sp++] = s
            label[s] = next
            var count = 0
            while (sp > 0) {
                val cur = stack[--sp]
                if (col[cur]) count++
                val cx = cur % bw; val cy = cur / bw
                if (cx > 0 && dil[cur - 1] && label[cur - 1] == 0) { label[cur - 1] = next; stack[sp++] = cur - 1 }
                if (cx < bw - 1 && dil[cur + 1] && label[cur + 1] == 0) { label[cur + 1] = next; stack[sp++] = cur + 1 }
                if (cy > 0 && dil[cur - bw] && label[cur - bw] == 0) { label[cur - bw] = next; stack[sp++] = cur - bw }
                if (cy < bh - 1 && dil[cur + bw] && label[cur + bw] == 0) { label[cur + bw] = next; stack[sp++] = cur + bw }
            }
            if (count > bestCount) { bestCount = count; best = next }
        }
        if (bestCount < 25) return null
        var minX = bw; var minY = bh; var maxX = -1; var maxY = -1
        for (i in 0 until bw * bh) if (col[i] && label[i] == best) {
            val x = i % bw; val y = i / bw
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
        }
        var x0 = minX * b; var x1 = (maxX + 1) * b
        var y0 = minY * b; var y1 = (maxY + 1) * b

        // Pixelgenaue Kanten: Spalten/Zeilen mit genug farbigen Pixeln
        val m = 3 * b
        fun colFrac(x: Int): Float {
            if (x < 0 || x >= w) return 0f
            var c = 0; var t = 0
            var y = y0
            while (y < y1) { if (isColored(px[y * w + x])) c++; t++; y += 2 }
            return if (t == 0) 0f else c.toFloat() / t
        }
        fun rowFrac(y: Int): Float {
            if (y < 0 || y >= h) return 0f
            var c = 0; var t = 0
            var x = x0
            while (x < x1) { if (isColored(px[y * w + x])) c++; t++; x += 2 }
            return if (t == 0) 0f else c.toFloat() / t
        }
        val nx0 = (x0 - m..x0 + m).firstOrNull { colFrac(it) > 0.35f } ?: x0
        val nx1 = (x1 + m downTo x1 - m).firstOrNull { colFrac(it) > 0.35f }?.plus(1) ?: x1
        val ny0 = (y0 - m..y0 + m).firstOrNull { rowFrac(it) > 0.35f } ?: y0
        val ny1 = (y1 + m downTo y1 - m).firstOrNull { rowFrac(it) > 0.35f }?.plus(1) ?: y1
        x0 = nx0.coerceIn(0, w - 1); x1 = nx1.coerceIn(x0 + 1, w)
        y0 = ny0.coerceIn(0, h - 1); y1 = ny1.coerceIn(y0 + 1, h)
        return intArrayOf(x0, y0, x1, y1)
    }

    private fun profile(px: IntArray, w: Int, box: IntArray, vertical: Boolean): FloatArray {
        val x0 = box[0]; val y0 = box[1]; val x1 = box[2]; val y1 = box[3]
        val len = if (vertical) x1 - x0 else y1 - y0
        val p = FloatArray(len)
        fun d(a: Int, b: Int): Int =
            abs(((a shr 16) and 255) - ((b shr 16) and 255)) +
                abs(((a shr 8) and 255) - ((b shr 8) and 255)) +
                abs((a and 255) - (b and 255))
        if (vertical) {
            for (i in 1 until len - 1) {
                var s = 0L
                var y = y0
                while (y < y1) { s += d(px[y * w + x0 + i - 1], px[y * w + x0 + i + 1]); y += 2 }
                p[i] = s.toFloat() / ((y1 - y0) / 2 + 1)
            }
        } else {
            for (i in 1 until len - 1) {
                var s = 0L
                var x = x0
                while (x < x1) { s += d(px[(y0 + i - 1) * w + x], px[(y0 + i + 1) * w + x]); x += 2 }
                p[i] = s.toFloat() / ((x1 - x0) / 2 + 1)
            }
        }
        return p
    }

    private fun winMax(p: FloatArray, pos: Int, rad: Int): Float {
        var m = 0f
        for (i in pos - rad..pos + rad) if (i in p.indices && p[i] > m) m = p[i]
        return m
    }

    private fun axisScore(p: FloatArray, n: Int): Float {
        val len = p.size
        val s = len.toFloat() / n
        val rad = max(2, (s * 0.07f).roundToInt())
        var bsum = 0f
        for (k in 1 until n) bsum += winMax(p, (k * s).roundToInt(), rad)
        val bmean = bsum / (n - 1)
        val inner = ArrayList<Float>()
        for (k in 0 until n) for (off in floatArrayOf(0.3f, 0.5f, 0.7f)) inner.add(winMax(p, ((k + off) * s).roundToInt(), rad))
        inner.sort()
        val imed = inner[(inner.size * 3) / 4]
        val eps = 0.1f * (p.sum() / len) + 0.001f
        return bmean / (imed + eps)
    }

    private fun rankN(px: IntArray, w: Int, box: IntArray): List<Pair<Int, Float>> {
        val pv = profile(px, w, box, true)
        val ph = profile(px, w, box, false)
        val list = ArrayList<Pair<Int, Float>>()
        for (n in 4..16) list.add(n to (axisScore(pv, n) + axisScore(ph, n)))
        list.sortByDescending { it.second }
        return list
    }
}
