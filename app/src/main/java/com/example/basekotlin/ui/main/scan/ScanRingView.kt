package com.example.basekotlin.ui.main.scan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

class ScanRingView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    View(context, attrs) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0xffCDCDCD.toInt()
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0xffF46B15.toInt()
    }
    private val bounds = RectF()
    var sweep: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 360f); invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        val stroke = size * .05f
        track.strokeWidth = stroke
        arc.strokeWidth = stroke
        val left = (width - size) / 2f
        val top = (height - size) / 2f
        bounds.set(
            left + stroke / 2f,
            top + stroke / 2f,
            left + size - stroke / 2f,
            top + size - stroke / 2f
        )
        canvas.drawOval(bounds, track)
        if (sweep > 0f) canvas.drawArc(bounds, -90f, sweep, false, arc)
    }
}
