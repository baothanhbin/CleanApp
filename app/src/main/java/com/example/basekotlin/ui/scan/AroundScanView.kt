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
import android.view.animation.LinearInterpolator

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
    private var sweepAnimator: ValueAnimator? = null
    private var scanning = false
    private var finishRequested = false
    private var onScanFinished: (() -> Unit)? = null
    private var displaySweep = 0f
    private var requestedSweep = 0f
    var rotatingBorder = false

    var sweep: Float
        get() = requestedSweep
        set(value) {
            val target = value.coerceIn(0f, 360f)
            if (target == requestedSweep) return
            requestedSweep = target
            if (scanning) return
            if (target == 360f && displaySweep < 360f) {
                post { if (!scanning && requestedSweep == 360f) animateSweepTo(360f) }
            } else {
                sweepAnimator?.cancel()
                sweepAnimator = null
                displaySweep = target
                invalidate()
            }
        }

    fun startScan() {
        if (scanning) return
        sweepAnimator?.cancel()
        sweepAnimator = null
        scanAnimator?.cancel()
        scanning = true
        finishRequested = false
        onScanFinished = null
        displaySweep = 0f
        invalidate()
        scanAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1800L
            if (rotatingBorder) interpolator = LinearInterpolator()
            repeatCount = if (rotatingBorder) 0 else ValueAnimator.INFINITE
            addUpdateListener {
                displaySweep = it.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationRepeat(animation: Animator) {
                    if (finishRequested) completeScan()
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (rotatingBorder && finishRequested && scanAnimator === animation) completeScan()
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
        if (rotatingBorder && sweep != 360f) animateSweepTo(sweep)
        onScanFinished?.invoke()
        onScanFinished = null
    }

    fun animateSweepTo(value: Float) {
        val target = value.coerceIn(0f, 360f)
        if (scanning) {
            requestedSweep = target
            return
        }
        sweepAnimator?.cancel()
        val startSweep = displaySweep
        requestedSweep = target
        sweepAnimator = ValueAnimator.ofFloat(startSweep, target).apply {
            duration = (kotlin.math.abs(target - startSweep) * 2f).toLong().coerceIn(180L, 720L)
            addUpdateListener {
                displaySweep = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stopScan() {
        sweepAnimator?.cancel()
        sweepAnimator = null
        scanAnimator?.cancel()
        scanAnimator = null
        scanning = false
        finishRequested = false
        onScanFinished = null
        displaySweep = sweep
        invalidate()
    }

    fun setSweepImmediately(value: Float) {
        val target = value.coerceIn(0f, 360f)
        sweepAnimator?.cancel()
        sweepAnimator = null
        scanAnimator?.cancel()
        scanAnimator = null
        scanning = false
        finishRequested = false
        onScanFinished = null
        requestedSweep = target
        displaySweep = target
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
        if (displaySweep > 0f) {
            canvas.drawArc(bounds, -90f, displaySweep, false, arc)
        }
    }

    override fun onDetachedFromWindow() {
        stopScan()
        super.onDetachedFromWindow()
    }
}
