package com.ankidrive.app.equation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ReplacementSpan
import com.ankidrive.app.anki.DisplayText
import com.ankidrive.app.anki.math.Equation
import com.ankidrive.app.anki.math.EquationLines
import com.ankidrive.app.log.EventLog
import io.ratex.RaTeXEngine
import io.ratex.RaTeXFontLoader
import io.ratex.RaTeXRenderer
import kotlin.math.ceil

/** Draws equations with RaTeX, which works offline and without a WebView, also with the screen off. */
object EquationDrawing {

    private const val LOG_TAG = "EquationDrawing"
    private const val ART_SIZE = 800
    private const val ART_MARGIN = 48f
    private const val ART_LINE_GAP = 0.6f
    private const val MAX_ART_FONT = 120f
    private const val MAX_LINES = 5
    private const val ART_BACKGROUND = 0xFF15181C.toInt()

    /** Null if RaTeX cannot draw [latex]; callers then keep the one-line text. */
    private fun renderer(context: Context, latex: String, isDisplay: Boolean, fontPx: Float, color: Int): RaTeXRenderer? =
        try {
            RaTeXFontLoader.ensureLoaded(context.applicationContext)
            val layout = RaTeXEngine.parseBlocking(latex, isDisplay, color)
            RaTeXRenderer(layout, fontPx) { RaTeXFontLoader.getTypeface(it) }
                .takeIf { it.widthPx >= 1f && it.totalHeightPx >= 1f }
        } catch (t: Throwable) {
            // Throwable: a missing native library is an Error, and must not stop the session.
            // Not the message: it can hold the equation, and the log must not hold card text.
            EventLog.warn(context, LOG_TAG, "Cannot draw equation: ${t.javaClass.simpleName}")
            null
        }

    /** The card text with each equation drawn in its place, not wider than [maxWidth] pixels. */
    fun styled(context: Context, display: DisplayText, textPx: Float, color: Int, maxWidth: Int): CharSequence {
        if (display.equations.isEmpty()) return display.text
        val styled = SpannableString(display.text)
        for (placed in display.equations) {
            val latex = placed.equation.latex
            var drawn = renderer(context, latex, placed.equation.isDisplay, textPx * PHONE_SCALE, color) ?: continue
            if (maxWidth > 0 && drawn.widthPx > maxWidth) {
                drawn = RaTeXRenderer(drawn.displayList, drawn.fontSize * maxWidth / drawn.widthPx * 0.99f) { RaTeXFontLoader.getTypeface(it) }
            }
            styled.setSpan(EquationSpan(drawn), placed.start, placed.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return styled
    }

    /**
     * A square picture of [equations] for the car screen, or null if none can be drawn. Long
     * equations go on more than one line, because the car shows the picture small.
     */
    fun artwork(context: Context, equations: List<Equation>): Bitmap? {
        val space = ART_SIZE - 2 * ART_MARGIN
        var best: List<RaTeXRenderer> = emptyList()
        var bestFont = 0f
        for (lineCount in 1..MAX_LINES) {
            val lines = equations.flatMap { EquationLines.split(it.latex, lineCount) }.take(MAX_LINES)
            val drawn = lines.map { renderer(context, it, isDisplay = true, fontPx = 1f, color = Color.WHITE) ?: return@map null }
            if (drawn.any { it == null }) {
                // One bad equation must not hide the others, but parts of one are useless alone.
                if (lineCount > 1) continue
            }
            val good = drawn.filterNotNull()
            if (good.isEmpty()) return null
            // Sizes from the layout: at 1 px the renderer adds a whole pixel of bleed.
            val width = good.maxOf { it.displayList.width }.toFloat()
            val height = good.sumOf { it.displayList.height + it.displayList.depth }.toFloat() + ART_LINE_GAP * (good.size - 1)
            val font = minOf(space / width, space / height, MAX_ART_FONT)
            if (font > bestFont * 1.05f) {
                best = good
                bestFont = font
            }
        }

        val scaled = best.map { line -> RaTeXRenderer(line.displayList, bestFont) { RaTeXFontLoader.getTypeface(it) } }
        val bitmap = Bitmap.createBitmap(ART_SIZE, ART_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(ART_BACKGROUND)
        val gap = ART_LINE_GAP * bestFont
        var y = (ART_SIZE - scaled.sumOf { it.totalHeightPx.toDouble() }.toFloat() - gap * (scaled.size - 1)) / 2
        for (line in scaled) {
            canvas.save()
            canvas.translate((ART_SIZE - line.widthPx) / 2, y)
            line.draw(canvas)
            canvas.restore()
            y += line.totalHeightPx + gap
        }
        return bitmap
    }

    private const val PHONE_SCALE = 1.15f
}

/** Draws an equation instead of the one-line text that it covers. */
private class EquationSpan(private val equation: RaTeXRenderer) : ReplacementSpan() {

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        fm?.let {
            // Grow the line where the equation needs it, but never make it lower than normal text.
            it.ascent = minOf(it.ascent, -ceil(equation.heightPx).toInt() - PADDING)
            it.descent = maxOf(it.descent, ceil(equation.depthPx).toInt() + PADDING)
            it.top = it.ascent
            it.bottom = it.descent
        }
        return ceil(equation.widthPx).toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        canvas.save()
        canvas.translate(x, y - equation.heightPx)
        equation.draw(canvas)
        canvas.restore()
    }

    private companion object {
        const val PADDING = 4
    }
}
