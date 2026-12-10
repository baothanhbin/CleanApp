package com.example.basekotlin.ui.main

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/** Shape and moving marker of the four-tab bar from the reference app. */
class NavBarDrawable(barColor: Int, dotColor: Int) : Drawable() {
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barColor }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor }
    private val path = Path()
    var notchCenterX: Float = 0f
        set(value) { field = value; invalidateSelf() }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0) return
        val s = b.width() / 304f
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val r = 24f * s
        val cx = if (notchCenterX > 0f) notchCenterX else 44f * s
        val nh = 19.3137f * s
        path.reset()
        path.moveTo(r, 0f)
        path.lineTo(cx - nh, 0f)
        path.cubicTo(cx - nh + 2.1216f * s, 0f, cx - nh + 4.1565f * s, .8429f * s, cx - nh + 5.6567f * s, 2.3432f * s)
        path.lineTo(cx - 5.6568f * s, 10.3432f * s)
        path.cubicTo(cx - 2.5327f * s, 13.4673f * s, cx + 2.5327f * s, 13.4673f * s, cx + 5.6569f * s, 10.3431f * s)
        path.lineTo(cx + nh - 5.6568f * s, 2.3431f * s)
        path.cubicTo(cx + nh - 4.1566f * s, .8429f * s, cx + nh - 2.1217f * s, 0f, cx + nh, 0f)
        path.lineTo(w - r, 0f)
        path.quadTo(w, 0f, w, r)
        path.lineTo(w, h - r)
        path.quadTo(w, h, w - r, h)
        path.lineTo(r, h)
        path.quadTo(0f, h, 0f, h - r)
        path.lineTo(0f, r)
        path.quadTo(0f, 0f, r, 0f)
        path.close()
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.drawPath(path, barPaint)
        canvas.drawCircle(cx, 4f * s, 4f * s, dotPaint)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { barPaint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { barPaint.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Deprecated in Java") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
