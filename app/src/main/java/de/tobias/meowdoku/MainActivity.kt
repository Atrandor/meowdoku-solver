package de.tobias.meowdoku

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var grid: GridView
    private lateinit var status: TextView
    private lateinit var nLabel: TextView
    private lateinit var hintBtn: Button

    private var pixels: IntArray? = null
    private var pw = 0
    private var ph = 0

    private var n = 0
    private var reg: Array<IntArray> = arrayOf()
    private var colors = IntArray(0)
    private var solveRes: SolveResult? = null
    private var logic: Logic? = null
    private var pending: Step? = null
    private var stage = 0

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        // Zeile 1: Screenshot laden, N-/N+
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val loadBtn = Button(this).apply { text = "Screenshot laden"; setOnClickListener { pickImage() } }
        val minus = Button(this).apply { text = "−"; setOnClickListener { changeN(-1) } }
        nLabel = TextView(this).apply { text = "N: –"; textSize = 16f; gravity = Gravity.CENTER }
        val plus = Button(this).apply { text = "+"; setOnClickListener { changeN(1) } }
        top.addView(loadBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(minus, LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT))
        top.addView(nLabel, LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT))
        top.addView(plus, LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(top)

        grid = GridView(this)
        grid.onCellTap = { r, c -> cycleRegion(r, c) }
        root.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
        })

        status = TextView(this).apply {
            textSize = 15f
            minLines = 4
            text = "Lade einen Meowdoku-Screenshot (oder teile ihn direkt an diese App)."
        }
        root.addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
        })

        val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hintBtn = Button(this).apply { text = "Tipp"; setOnClickListener { onHint() } }
        val solveBtn = Button(this).apply { text = "Lösen"; setOnClickListener { onSolveAll() } }
        val resetBtn = Button(this).apply { text = "Neu starten"; setOnClickListener { rebuild(); status.text = "Zurückgesetzt." } }
        bottom.addView(hintBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bottom.addView(solveBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bottom.addView(resetBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(bottom)

        val hintInfo = TextView(this).apply {
            textSize = 12f
            text = "Tipp: Raster-Feld antippen wechselt dessen Region (falls eine Farbe falsch erkannt wurde). " +
                "Mit − / + lässt sich die Rastergröße korrigieren."
        }
        root.addView(hintInfo, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
        })

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)

        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIntent(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND && i.type?.startsWith("image/") == true) {
            val uri = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (uri != null) loadUri(uri)
        }
    }

    // ---------- Bild laden & erkennen ----------

    @Suppress("DEPRECATION")
    private fun pickImage() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(i, 1)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode == RESULT_OK) {
            data?.data?.let { loadUri(it) }
        }
    }

    private fun loadUri(uri: Uri) {
        status.text = "Lade Bild …"
        thread {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / sample > 2000) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                if (bmp == null) {
                    runOnUiThread { status.text = "Das Bild konnte nicht gelesen werden." }
                    return@thread
                }
                val w = bmp.width
                val h = bmp.height
                val px = IntArray(w * h)
                bmp.getPixels(px, 0, w, 0, 0, w, h)
                runOnUiThread {
                    pixels = px
                    pw = w
                    ph = h
                    runDetect(0)
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Fehler beim Laden: ${e.message}" }
            }
        }
    }

    private fun runDetect(forceN: Int) {
        val px = pixels
        if (px == null) {
            status.text = "Bitte zuerst einen Screenshot laden."
            return
        }
        status.text = "Erkenne Raster …"
        val w = pw
        val h = ph
        thread {
            val res = try { GridDetector.detect(px, w, h, forceN) } catch (e: Exception) { null }
            runOnUiThread {
                if (res == null) {
                    status.text = "Spielfeld nicht gefunden. Ist das Raster auf dem Screenshot gut sichtbar?"
                } else {
                    setPuzzle(res)
                }
            }
        }
    }

    private fun setPuzzle(res: DetectResult) {
        n = res.n
        reg = res.reg
        colors = res.colors
        nLabel.text = "N: $n"
        grid.n = n
        grid.reg = reg
        grid.colors = colors
        rebuild()
        val sr = solveRes
        if (sr == null || !sr.valid) {
            status.text = "Raster ${n}×$n erkannt, aber ${res.clusters} Farbgruppen statt $n. " +
                "Bitte N mit − / + prüfen oder falsche Felder antippen, um die Region zu ändern."
            return
        }
        status.text = when {
            sr.timedOut -> "Raster ${n}×$n erkannt. Die Lösungssuche war zu aufwendig – bitte Farben prüfen."
            sr.solutions.isEmpty() ->
                "Raster ${n}×$n erkannt, aber keine Lösung. Vermutlich wurden zwei ähnliche Farben als eine erkannt – Felder antippen und Region ändern."
            sr.solutions.size > 1 ->
                "Raster ${n}×$n erkannt. Achtung: mehrere Lösungen – vermutlich stimmt eine Farbe nicht. Tipp / Lösen funktionieren trotzdem."
            else -> "Raster ${n}×$n erkannt, eindeutig lösbar. „Tipp“ für Hinweise, „Lösen“ für die komplette Lösung."
        }
    }

    private fun changeN(delta: Int) {
        if (pixels == null) {
            status.text = "Bitte zuerst einen Screenshot laden."
            return
        }
        val base = if (n == 0) 8 else n
        runDetect((base + delta).coerceIn(4, 16))
    }

    // ---------- Bearbeiten ----------

    private fun cycleRegion(r: Int, c: Int) {
        if (n == 0) return
        val mod = maxOf(n, colors.size)
        reg[r][c] = (reg[r][c] + 1) % mod
        rebuild()
        val sr = solveRes
        status.text = if (sr != null && sr.valid && sr.solutions.isNotEmpty())
            "Region geändert – das Raster ist jetzt lösbar."
        else
            "Region geändert."
    }

    /** Baut Solver und Hinweis-Logik für den aktuellen Stand neu auf. */
    private fun rebuild() {
        pending = null
        stage = 0
        hintBtn.text = "Tipp"
        grid.focus = emptySet()
        grid.targetCat = -1
        grid.targetElim = emptySet()
        grid.cats = emptyList()
        if (n == 0) return
        val sr = Solver.solve(n, reg)
        solveRes = sr
        logic = if (sr.valid) Logic(n, reg, sr.solutions.firstOrNull()) else null
        grid.cand = logic?.cand
        grid.invalidate()
    }

    // ---------- Tipps & Lösung ----------

    private fun onHint() {
        val lg = logic
        if (lg == null) {
            status.text = "Das Raster ist noch nicht gültig (Regionen/Farben prüfen) oder es ist noch kein Screenshot geladen."
            return
        }
        var st = pending
        if (st == null) {
            st = lg.nextStep()
            pending = st
            stage = 0
        }
        if (st.kind == Kind.DONE || st.kind == Kind.ERROR) {
            status.text = st.explain
            grid.focus = st.focus.toSet()
            pending = null
            stage = 0
            hintBtn.text = "Tipp"
            grid.invalidate()
            return
        }
        stage++
        when (stage) {
            1 -> {
                grid.focus = st.focus.toSet()
                grid.targetCat = -1
                grid.targetElim = emptySet()
                status.text = st.hint
                hintBtn.text = "Mehr Hilfe"
            }
            2 -> {
                grid.targetCat = st.cat
                grid.targetElim = st.elim.toSet()
                status.text = st.explain
                hintBtn.text = "Anwenden"
            }
            else -> {
                lg.apply(st)
                grid.focus = emptySet()
                grid.targetCat = -1
                grid.targetElim = emptySet()
                grid.cats = lg.cats.toList()
                grid.cand = lg.cand
                pending = null
                stage = 0
                hintBtn.text = "Tipp"
                status.text = if (lg.cats.size == n) "Geschafft – alle Katzen sind gesetzt!"
                else if (st.cat >= 0) "Katze gesetzt. Nochmal „Tipp“ für den nächsten Schritt."
                else "Felder ausgeschlossen. Nochmal „Tipp“ für den nächsten Schritt."
            }
        }
        grid.invalidate()
    }

    private fun onSolveAll() {
        val sr = solveRes
        if (sr == null || !sr.valid || sr.solutions.isEmpty()) {
            status.text = "Keine Lösung verfügbar – bitte Raster/Farben prüfen."
            return
        }
        val sol = sr.solutions[0]
        pending = null
        stage = 0
        hintBtn.text = "Tipp"
        grid.focus = emptySet()
        grid.targetCat = -1
        grid.targetElim = emptySet()
        grid.cand = null
        grid.cats = (0 until n).map { it * n + sol[it] }
        grid.invalidate()
        status.text = if (sr.solutions.size > 1) "Eine mögliche Lösung (es gibt mehrere – prüfe die Farben)." else "Komplette Lösung angezeigt."
    }
}
