package de.tobias.meowdoku

import kotlin.math.abs

enum class Kind { CAT, ELIM, GUESS, ERROR, DONE }

/**
 * Ein Lösungsschritt. Zellen sind als Zeile*n+Spalte kodiert.
 * focus = Bereich für Tipp-Stufe 1, hint = vager Text, explain = Erklärung (Stufe 2),
 * cat = zu setzende Katze, elim = Felder, die wegfallen.
 */
class Step(
    val kind: Kind,
    val focus: List<Int>,
    val hint: String,
    val explain: String,
    val cat: Int = -1,
    val elim: List<Int> = emptyList()
)

/** Menschliche Lösungslogik: findet jeweils den nächsten einfachsten Schritt. */
class Logic(val n: Int, val reg: Array<IntArray>, private val solution: IntArray?) {
    val cand = Array(n) { BooleanArray(n) { true } }
    val cats = ArrayList<Int>()
    private val rowDone = BooleanArray(n)
    private val colDone = BooleanArray(n)
    private val regDone = BooleanArray(n)
    private val regCells: Array<List<Int>> = Array(n) { g ->
        val l = ArrayList<Int>()
        for (r in 0 until n) for (c in 0 until n) if (reg[r][c] == g) l.add(r * n + c)
        l
    }

    private fun regName(g: Int) = "Region " + ('A' + g)
    private fun rowName(r: Int) = "Zeile ${r + 1}"
    private fun colName(c: Int) = "Spalte ${c + 1}"
    private fun cellName(cell: Int) = "${rowName(cell / n)}, ${colName(cell % n)}"
    private fun rowCells(r: Int) = (0 until n).map { r * n + it }
    private fun colCells(c: Int) = (0 until n).map { it * n + c }

    private fun join(l: List<String>): String =
        if (l.size <= 1) l.joinToString("") else l.dropLast(1).joinToString(", ") + " und " + l.last()

    private fun place(cell: Int) {
        val r = cell / n
        val c = cell % n
        val g = reg[r][c]
        cats.add(cell)
        rowDone[r] = true
        colDone[c] = true
        regDone[g] = true
        for (r2 in 0 until n) for (c2 in 0 until n) {
            if (r2 == r || c2 == c || reg[r2][c2] == g || (abs(r2 - r) <= 1 && abs(c2 - c) <= 1)) {
                cand[r2][c2] = false
            }
        }
    }

    fun apply(step: Step) {
        when (step.kind) {
            Kind.CAT, Kind.GUESS -> if (step.cat >= 0) place(step.cat)
            Kind.ELIM -> for (cell in step.elim) cand[cell / n][cell % n] = false
            else -> {}
        }
    }

    private fun combos(items: List<Int>, k: Int, action: (List<Int>) -> Boolean): Boolean {
        val chosen = ArrayList<Int>()
        fun rec(start: Int): Boolean {
            if (chosen.size == k) return action(chosen.toList())
            for (i in start until items.size) {
                chosen.add(items[i])
                if (rec(i + 1)) return true
                chosen.removeAt(chosen.size - 1)
            }
            return false
        }
        return rec(0)
    }

    fun nextStep(): Step {
        if (cats.size == n) return Step(Kind.DONE, emptyList(), "", "Alle Katzen sind gesetzt – das Rätsel ist gelöst!")

        val regC = Array(n) { ArrayList<Int>() }
        val rowC = Array(n) { ArrayList<Int>() }
        val colC = Array(n) { ArrayList<Int>() }
        for (r in 0 until n) for (c in 0 until n) if (cand[r][c]) {
            val cell = r * n + c
            regC[reg[r][c]].add(cell)
            rowC[r].add(cell)
            colC[c].add(cell)
        }

        // 0) Widerspruch?
        for (g in 0 until n) if (!regDone[g] && regC[g].isEmpty())
            return Step(Kind.ERROR, regCells[g], "", "${regName(g)} hat kein mögliches Feld mehr – Raster oder Farben stimmen vermutlich nicht.")
        for (r in 0 until n) if (!rowDone[r] && rowC[r].isEmpty())
            return Step(Kind.ERROR, rowCells(r), "", "${rowName(r)} hat kein mögliches Feld mehr – Raster oder Farben stimmen vermutlich nicht.")
        for (c in 0 until n) if (!colDone[c] && colC[c].isEmpty())
            return Step(Kind.ERROR, colCells(c), "", "${colName(c)} hat kein mögliches Feld mehr – Raster oder Farben stimmen vermutlich nicht.")

        // 1) Einzelfelder
        for (g in 0 until n) if (!regDone[g] && regC[g].size == 1) {
            val cell = regC[g][0]
            return Step(Kind.CAT, regCells[g], "Schau dir ${regName(g)} genauer an.",
                "In ${regName(g)} ist nur noch ein Feld möglich: ${cellName(cell)}. Dort sitzt die Katze.", cat = cell)
        }
        for (r in 0 until n) if (!rowDone[r] && rowC[r].size == 1) {
            val cell = rowC[r][0]
            return Step(Kind.CAT, rowCells(r), "Schau dir ${rowName(r)} genauer an.",
                "In ${rowName(r)} ist nur noch ein Feld möglich: ${colName(cell % n)}. Dort sitzt die Katze.", cat = cell)
        }
        for (c in 0 until n) if (!colDone[c] && colC[c].size == 1) {
            val cell = colC[c][0]
            return Step(Kind.CAT, colCells(c), "Schau dir ${colName(c)} genauer an.",
                "In ${colName(c)} ist nur noch ein Feld möglich: ${rowName(cell / n)}. Dort sitzt die Katze.", cat = cell)
        }

        val undoneRegs = (0 until n).filter { !regDone[it] }
        val undoneRows = (0 until n).filter { !rowDone[it] }
        val undoneCols = (0 until n).filter { !colDone[it] }

        // 2) k Einheiten sind auf genau k andere Einheiten beschränkt
        for (k in 1..4) {
            if (k >= undoneRegs.size) break
            var found: Step? = null

            // (a) k Regionen liegen nur in k Zeilen / (b) nur in k Spalten
            for (byRow in listOf(true, false)) {
                if (found != null) break
                combos(undoneRegs, k) { gs ->
                    val lines = HashSet<Int>()
                    for (g in gs) for (cell in regC[g]) lines.add(if (byRow) cell / n else cell % n)
                    if (lines.size != k) return@combos false
                    val elim = ArrayList<Int>()
                    for (l in lines) for (cell in (if (byRow) rowC[l] else colC[l])) {
                        if (reg[cell / n][cell % n] !in gs) elim.add(cell)
                    }
                    if (elim.isEmpty()) return@combos false
                    val sorted = lines.sorted()
                    val lineText = join(sorted.map { if (byRow) rowName(it) else colName(it) })
                    val unit = if (byRow) "Zeile" else "Spalte"
                    val regText = join(gs.map { regName(it) })
                    val explain = if (k == 1)
                        "${regText} hat alle möglichen Felder nur in $lineText. Die Katze von ${regText} sitzt also in diesem Bereich – alle anderen Felder in $lineText entfallen."
                    else
                        "$regText haben alle möglichen Felder nur in $lineText. Pro $unit gibt es genau eine Katze, also gehören diese ${unit}n komplett diesen Regionen – alle anderen Felder dort entfallen."
                    val focus = gs.flatMap { regCells[it] }
                    found = Step(Kind.ELIM, focus, "Schau dir $regText genauer an.", explain, elim = elim)
                    true
                }
            }
            if (found != null) return found!!

            // (c) k Zeilen enthalten nur k Regionen / (d) k Spalten ebenso
            for (byRow in listOf(true, false)) {
                if (found != null) break
                val units = if (byRow) undoneRows else undoneCols
                combos(units, k) { ls ->
                    val gs = HashSet<Int>()
                    for (l in ls) for (cell in (if (byRow) rowC[l] else colC[l])) gs.add(reg[cell / n][cell % n])
                    if (gs.size != k) return@combos false
                    val elim = ArrayList<Int>()
                    for (g in gs) for (cell in regC[g]) {
                        val line = if (byRow) cell / n else cell % n
                        if (line !in ls) elim.add(cell)
                    }
                    if (elim.isEmpty()) return@combos false
                    val lineText = join(ls.map { if (byRow) rowName(it) else colName(it) })
                    val regText = join(gs.sorted().map { regName(it) })
                    val explain = if (k == 1)
                        "In $lineText sind nur Felder von $regText möglich. Die Katze von $regText sitzt also dort – ihre übrigen Felder entfallen."
                    else
                        "In $lineText sind nur Felder von $regText möglich. Diese Regionen haben ihre Katzen also in diesen Bereichen – ihre übrigen Felder entfallen."
                    val focus = ls.flatMap { if (byRow) rowCells(it) else colCells(it) }
                    found = Step(Kind.ELIM, focus, "Schau dir $lineText genauer an.", explain, elim = elim)
                    true
                }
            }
            if (found != null) return found!!
        }

        // 3) Vorausschau: Katze hier würde einer anderen Einheit alle Felder nehmen
        // Einheiten-IDs: 0..n-1 Regionen, n..2n-1 Zeilen, 2n..3n-1 Spalten
        val starved = IntArray(n * n) { -1 }
        for (r in 0 until n) for (c in 0 until n) if (cand[r][c]) {
            val g = reg[r][c]
            val cr = IntArray(n)
            val cc = IntArray(n)
            val cg = IntArray(n)
            for (r2 in 0 until n) for (c2 in 0 until n) if (cand[r2][c2]) {
                val g2 = reg[r2][c2]
                if (r2 == r || c2 == c || g2 == g || (abs(r2 - r) <= 1 && abs(c2 - c) <= 1)) continue
                cr[r2]++; cc[c2]++; cg[g2]++
            }
            var s = -1
            for (x in 0 until n) if (s < 0 && !regDone[x] && x != g && cg[x] == 0) s = x
            for (x in 0 until n) if (s < 0 && !rowDone[x] && x != r && cr[x] == 0) s = n + x
            for (x in 0 until n) if (s < 0 && !colDone[x] && x != c && cc[x] == 0) s = 2 * n + x
            starved[r * n + c] = s
        }
        val first = starved.indexOfFirst { it >= 0 }
        if (first >= 0) {
            val u = starved[first]
            val elim = (0 until n * n).filter { starved[it] == u }
            val (name, focus) = when {
                u < n -> regName(u) to regCells[u]
                u < 2 * n -> rowName(u - n) to rowCells(u - n)
                else -> colName(u - 2 * n) to colCells(u - 2 * n)
            }
            return Step(Kind.ELIM, focus, "Schau dir $name genauer an.",
                "Würde in einem der markierten Felder eine Katze sitzen, bliebe für $name kein mögliches Feld mehr übrig. Diese Felder entfallen.",
                elim = elim)
        }

        // 4) Logik reicht nicht – Lösung aus der Suche verwenden
        if (solution == null)
            return Step(Kind.ERROR, emptyList(), "", "Für dieses Raster gibt es keine Lösung – bitte Farben und Rastergröße prüfen.")
        var bestRow = -1
        for (r in undoneRows) if (bestRow < 0 || rowC[r].size < rowC[bestRow].size) bestRow = r
        val cell = bestRow * n + solution[bestRow]
        return Step(Kind.GUESS, rowCells(bestRow), "Reine Logik reicht hier nicht mehr – schau auf ${rowName(bestRow)}.",
            "Mit einfachen Regeln geht es hier nicht weiter. Laut Lösung sitzt die Katze in ${cellName(cell)} (hier hilft nur Ausprobieren).",
            cat = cell)
    }
}
