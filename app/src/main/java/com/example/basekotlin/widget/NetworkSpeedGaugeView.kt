package com.example.basekotlin.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

class NetworkSpeedGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var progress: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x3D250058
        strokeCap = Paint.Cap.BUTT
    }

    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFAFAFA.toInt()
    }

    private val arcRect = RectF()
    private val rimRect = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val size = minOf(w, h).toFloat()
        if (size <= 0f) return

        val left = (w - size) / 2f
        val top = (h - size) / 2f
        val cx = left + size / 2f
        val cy = top + size / 2f
        val radius = size / 2f
        val scale = size / 360f

        arcRect.set(left, top, left + size, top + size)

        trackPaint.shader = RadialGradient(
            cx, cy, radius,
            intArrayOf(0x00FAFAFA, 0x00FAFAFA, 0xFFF46B15.toInt()),
            floatArrayOf(0f, 0.64f, 1f),
            Shader.TileMode.CLAMP
        )

        activePaint.shader = RadialGradient(
            cx, cy, radius,
            intArrayOf(0x00FAFAFA, 0x00FAFAFA, 0xFFF46B15.toInt(), 0xFFF46B15.toInt()),
            floatArrayOf(0f, 0.64f, 0.80f, 1f),
            Shader.TileMode.CLAMP
        )

        val rimStroke = 10.8f * scale
        rimPaint.strokeWidth = rimStroke
        val halfRim = rimStroke / 2f
        rimRect.set(left + halfRim, top + halfRim, left + size - halfRim, top + size - halfRim)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return

        val left = (width - size) / 2f
        val top = (height - size) / 2f
        val cx = left + size / 2f
        val cy = top + size / 2f
        val scale = size / 360f

        // 1. Base radial fade arc (270 degrees: bottom-left 135 deg to bottom-right 45 deg)
        canvas.drawArc(arcRect, START_ANGLE, SWEEP_ANGLE, true, trackPaint)

        // 2. Active filled orange wedge up to current progress
        if (progress > 0f) {
            canvas.drawArc(arcRect, START_ANGLE, progress * SWEEP_ANGLE, true, activePaint)
        }

        // 3. Outer rim overlay (#250058 at 24% opacity)
        canvas.drawArc(rimRect, START_ANGLE, SWEEP_ANGLE, false, rimPaint)

        // 4. Seven radial white divider ticks every 45 degrees from -135 to +135
        val tickLength = 61f * scale
        for (i in DIVIDER_ANGLES.indices) {
            val angle = DIVIDER_ANGLES[i]
            val tickWidth = if (angle % 90f == 0f) 4f * scale else 3.6f * scale
            val halfW = tickWidth / 2f
            canvas.save()
            canvas.rotate(angle, cx, cy)
            canvas.drawRect(cx - halfW, top, cx + halfW, top + tickLength, dividerPaint)
            canvas.restore()
        }
    }

    companion object {
        const val START_ANGLE = 135f
        const val SWEEP_ANGLE = 270f
        private val DIVIDER_ANGLES = floatArrayOf(-135f, -90f, -45f, 0f, 45f, 90f, 135f)
    }
}
