package com.example.basekotlin.ui.scan

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

class AroundScanView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xffCDCDCD.toInt()
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xffF46B15.toInt()
    }
    private val bounds = RectF()
    private var scanAnimator: ValueAnimator? = null
    private var scanning = false
    private var finishRequested = false
    private var onScanFinished: (() -> Unit)? = null
    private var displaySweep = 0f

    var sweep: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 360f)
            if (!scanning) {
                displaySweep = field
                invalidate()
            }
        }

    fun startScan() {
        if (scanning) return
        scanAnimator?.cancel()
        scanning = true
        finishRequested = false
        onScanFinished = null
        displaySweep = 0f
        invalidate()
        scanAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1800L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                displaySweep = it.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationRepeat(animation: Animator) {
                    if (finishRequested) completeScan()
                }
            })
            start()
        }
    }

    fun finishScan(onFinished: (() -> Unit)? = null) {
        if (!scanning) {
            sweep = 360f
            onFinished?.invoke()
            return
        }
        onScanFinished = onFinished
        finishRequested = true
        if (scanAnimator?.isRunning != true) completeScan()
    }

    private fun completeScan() {
        scanAnimator?.cancel()
        scanAnimator = null
        scanning = false
        finishRequested = false
        displaySweep = 360f
        invalidate()
        onScanFinished?.invoke()
        onScanFinished = null
    }

    fun stopScan() {
        scanAnimator?.cancel()
        scanAnimator = null
        scanning = false
        finishRequested = false
        onScanFinished = null
        displaySweep = sweep
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        val stroke = size * .05f
        track.strokeWidth = stroke
        arc.strokeWidth = stroke
        val left = (width - size) / 2f + stroke / 2f
        val top = (height - size) / 2f + stroke / 2f
        bounds.set(left, top, left + size - stroke, top + size - stroke)
        canvas.drawOval(bounds, track)
        if (displaySweep > 0f) canvas.drawArc(bounds, -90f, displaySweep, false, arc)
    }

    override fun onDetachedFromWindow() {
        stopScan()
        super.onDetachedFromWindow()
    }
}
