package com.example.basekotlin.ui.main

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

class NavBarDrawable(barColor: Int, dotColor: Int) : Drawable() {
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barColor }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor }
    private val bar = Path()
    private val notch = Path()

    var notchCenterX = 0f
        set(value) { field = value; invalidateSelf() }

    override fun draw(canvas: Canvas) {
        val width = bounds.width().toFloat()
        if (width <= 0f) return
        val height = bounds.height().toFloat()
        val scale = width / 304f
        val radius = 24f * scale
        val center = notchCenterX.takeIf { it > 0f } ?: 44f * scale

        bar.apply {
            rewind()
            addRoundRect(0f, 0f, width, height, radius, radius, Path.Direction.CW)
        }
        notch.apply {
            rewind()
            moveTo(center - 19f * scale, -1f)
            quadTo(center - 15f * scale, 0f, center - 11f * scale, 4f * scale)
            lineTo(center - 4f * scale, 11f * scale)
            quadTo(center, 15f * scale, center + 4f * scale, 11f * scale)
            lineTo(center + 11f * scale, 4f * scale)
            quadTo(center + 15f * scale, 0f, center + 19f * scale, -1f)
            close()
        }
        bar.op(notch, Path.Op.DIFFERENCE)

        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.drawPath(bar, barPaint)
        canvas.drawCircle(center, 4f * scale, 4f * scale, dotPaint)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {
        barPaint.alpha = alpha
        dotPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        barPaint.colorFilter = colorFilter
        dotPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
