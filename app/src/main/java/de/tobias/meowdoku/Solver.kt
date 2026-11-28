package de.tobias.meowdoku

import kotlin.math.abs

/** Ergebnis der Suche. solutions: je Lösung die Spalte pro Zeile. */
class SolveResult(val solutions: List<IntArray>, val timedOut: Boolean, val valid: Boolean)

object Solver {

    /** Gültig = n Regionen mit IDs 0..n-1, jede kommt vor. */
    fun validate(n: Int, reg: Array<IntArray>): Boolean {
        val seen = BooleanArray(n)
        for (r in 0 until n) for (c in 0 until n) {
            val g = reg[r][c]
            if (g < 0 || g >= n) return false
            seen[g] = true
        }
        return seen.all { it }
    }

    fun solve(n: Int, reg: Array<IntArray>, limit: Int = 2, maxNodes: Long = 3_000_000L): SolveResult {
        if (!validate(n, reg)) return SolveResult(emptyList(), false, false)
        val sols = ArrayList<IntArray>()
        val cols = IntArray(n) { -1 }
        var usedCols = 0
        var usedRegs = 0
        var nodes = 0L
        var timedOut = false

        fun rec(r: Int) {
            if (timedOut || sols.size >= limit) return
            if (r == n) {
                sols.add(cols.copyOf())
                return
            }
            for (c in 0 until n) {
                if (((usedCols shr c) and 1) == 1) continue
                val g = reg[r][c]
                if (((usedRegs shr g) and 1) == 1) continue
                if (r > 0 && abs(cols[r - 1] - c) <= 1) continue
                nodes++
                if (nodes > maxNodes) {
                    timedOut = true
                    return
                }
                cols[r] = c
                usedCols = usedCols or (1 shl c)
                usedRegs = usedRegs or (1 shl g)
                rec(r + 1)
                usedCols = usedCols and (1 shl c).inv()
                usedRegs = usedRegs and (1 shl g).inv()
                cols[r] = -1
                if (timedOut || sols.size >= limit) return
            }
        }
        rec(0)
        return SolveResult(sols, timedOut, true)
    }
}
