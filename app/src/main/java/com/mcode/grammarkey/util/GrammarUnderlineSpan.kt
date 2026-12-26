package com.mcode.grammarkey.util

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.style.ReplacementSpan
import kotlin.math.min

/**
 * Draws a wavy underline under a range of text, the way a writing assistant marks
 * a suggestion. The text itself keeps its original colour.
 */
class GrammarUnderlineSpan(private val color: Int) : ReplacementSpan() {

    override fun getSize(
        paint: Paint,
        text: CharSequence,
        start: Int,
        end: Int,
        fm: Paint.FontMetricsInt?
    ): Int {
        return paint.measureText(text, start, end).toInt()
    }

    override fun draw(
        canvas: Canvas,
        text: CharSequence,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint
    ) {
        canvas.drawText(text, start, end, x, y.toFloat(), paint)

        val width = paint.measureText(text, start, end)
        if (width <= 0f) return

        val wave = 6f
        val amplitude = 2.5f
        val baseline = y + paint.descent() + 2f
        val path = Path()
        var px = x
        path.moveTo(px, baseline)
        while (px < x + width) {
            val next = min(px + wave, x + width)
            path.quadTo((px + next) / 2f, baseline + amplitude, next, baseline)
            px = next
        }

        val p = Paint(paint)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = color
        canvas.drawPath(path, p)
    }
}
