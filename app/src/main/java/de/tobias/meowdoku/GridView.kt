package de.tobias.meowdoku

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/** Zeichnet das Raster, Katzen, ausgeschlossene Felder und Hinweis-Markierungen. */
class GridView(context: Context) : View(context) {
    var n = 0
    var reg: Array<IntArray> = arrayOf()
    var colors = IntArray(0)
    var cand: Array<BooleanArray>? = null      // null = keine Kreuze zeichnen
    var cats: List<Int> = emptyList()
    var focus: Set<Int> = emptySet()           // Tipp Stufe 1 (blau)
    var targetCat = -1                         // Tipp Stufe 2 (grün)
    var targetElim: Set<Int> = emptySet()      // Tipp Stufe 2 (rot)
    var onCellTap: ((Int, Int) -> Unit)? = null

    private val dp = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val catPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(45, 45, 55) }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val rect = RectF()
    private val path = Path()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, w)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (n <= 0) return
        val cs = width.toFloat() / n
        val gap = cs * 0.04f + 1f
        val catSet = cats.toHashSet()
        text.textSize = cs * 0.26f
        for (r in 0 until n) for (c in 0 until n) {
            val id = reg[r][c]
            fill.color = if (id >= 0 && id < colors.size) 0xFF000000.toInt() or colors[id] else Color.LTGRAY
            rect.set(c * cs + gap, r * cs + gap, (c + 1) * cs - gap, (r + 1) * cs - gap)
            canvas.drawRoundRect(rect, cs * 0.12f, cs * 0.12f, fill)
            val cell = r * n + c
            // Regionsbuchstabe oben links
            text.color = Color.argb(150, 0, 0, 0)
            canvas.drawText(('A' + id).toString(), rect.left + cs * 0.2f, rect.top + cs * 0.3f, text)
            val isCat = cell in catSet
            if (isCat) {
                drawCat(canvas, rect.centerX(), rect.centerY() + cs * 0.06f, cs)
            } else if (cand != null && !cand!![r][c]) {
                stroke.color = Color.argb(150, 70, 70, 70)
                stroke.strokeWidth = 2f * dp
                val d = cs * 0.16f
                canvas.drawLine(rect.centerX() - d, rect.centerY() - d, rect.centerX() + d, rect.centerY() + d, stroke)
                canvas.drawLine(rect.centerX() - d, rect.centerY() + d, rect.centerX() + d, rect.centerY() - d, stroke)
            }
            // Hinweis-Markierungen
            if (cell in focus) {
                stroke.color = Color.rgb(25, 118, 210)
                stroke.strokeWidth = 3f * dp
                canvas.drawRoundRect(rect, cs * 0.12f, cs * 0.12f, stroke)
            }
            if (cell in targetElim) {
                stroke.color = Color.rgb(211, 47, 47)
                stroke.strokeWidth = 4f * dp
                canvas.drawRoundRect(rect, cs * 0.12f, cs * 0.12f, stroke)
            }
            if (cell == targetCat) {
                stroke.color = Color.rgb(46, 160, 67)
                stroke.strokeWidth = 5f * dp
                canvas.drawRoundRect(rect, cs * 0.12f, cs * 0.12f, stroke)
            }
        }
    }

    private fun drawCat(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        canvas.drawCircle(cx, cy, s * 0.24f, catPaint)
        path.reset()
        path.moveTo(cx - s * 0.24f, cy - s * 0.02f)
        path.lineTo(cx - s * 0.22f, cy - s * 0.32f)
        path.lineTo(cx - s * 0.04f, cy - s * 0.18f)
        path.close()
        path.moveTo(cx + s * 0.24f, cy - s * 0.02f)
        path.lineTo(cx + s * 0.22f, cy - s * 0.32f)
        path.lineTo(cx + s * 0.04f, cy - s * 0.18f)
        path.close()
        canvas.drawPath(path, catPaint)
        canvas.drawCircle(cx - s * 0.09f, cy - s * 0.02f, s * 0.04f, eyePaint)
        canvas.drawCircle(cx + s * 0.09f, cy - s * 0.02f, s * 0.04f, eyePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (n <= 0) return false
        when (event.action) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                val cs = width.toFloat() / n
                val c = (event.x / cs).toInt()
                val r = (event.y / cs).toInt()
                if (r in 0 until n && c in 0 until n) {
                    performClick()
                    onCellTap?.invoke(r, c)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
