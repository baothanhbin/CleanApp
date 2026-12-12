package com.example.basekotlin.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import androidx.core.content.ContextCompat
import com.example.basekotlin.R
import com.example.liquidglass.GlassMaterial
import com.example.liquidglass.LiquidGlassView

/** Static light frost card without backdrop capture. */
open class GlassCard @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LiquidGlassView(context, attrs, defStyleAttr) {

    enum class Preset(val value: Int) { LIGHT_FROST(4) }

    protected open fun isPressEnabledByDefault(): Boolean = false

    private val frostPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val topShadePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val topHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 1.2f
    }
    private val topPath = Path()
    private val bounds = RectF()

    init {
        collectFrameStats = false
        enableDynamicBackground = false
        enableAdaptiveTint = false
        enableSensorHighlight = false
        enableShadow = false
        enablePressEffect = isPressEnabledByDefault()
        pressScale = 0.94f
        applyPreset(Preset.LIGHT_FROST)
        attrs?.let {
            context.obtainStyledAttributes(it, R.styleable.GlassCard).apply {
                try {
                    enablePressEffect = getBoolean(
                        R.styleable.GlassCard_glassPressEnabled,
                        isPressEnabledByDefault()
                    )
                    pressScale = getFloat(R.styleable.GlassCard_glassPressScale, 0.94f)
                } finally {
                    recycle()
                }
            }
        }
    }

    fun applyPreset(preset: Preset) {
        material = GlassMaterial.CLEAR
        glassTint = ContextCompat.getColor(context, R.color.glass_tint_light_frost)
        enableDynamicBackground = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        bounds.set(0f, 0f, width.toFloat(), height.toFloat())
        val radius = cornerRadius.coerceAtMost(minOf(width, height) / 2f)
        canvas.drawRoundRect(bounds, radius, radius, frostPaint)
        canvas.drawRoundRect(bounds, radius, radius, glowPaint)
        canvas.drawRoundRect(bounds, radius, radius, topShadePaint)

        val inset = topHighlightPaint.strokeWidth / 2f
        topPath.reset()
        topPath.moveTo(inset, radius)
        topPath.quadTo(inset, inset, radius, inset)
        topPath.lineTo(width - radius, inset)
        topPath.quadTo(width - inset, inset, width - inset, radius)
        canvas.drawPath(topPath, topHighlightPaint)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        frostPaint.shader = LinearGradient(
            0f, h.toFloat(), w.toFloat(), 0f,
            intArrayOf(0xF8F7F6F8.toInt(), 0xF8FAF9FB.toInt(), 0xF8FCFBFD.toInt()),
            floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
        )
        glowPaint.shader = RadialGradient(
            w * 0.76f, h * 0.28f, minOf(w, h) * 0.7f,
            intArrayOf(0x70FFFFFF, 0x28FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        val highlightDepth = cornerRadius.coerceAtLeast(resources.displayMetrics.density)
        topShadePaint.shader = LinearGradient(
            0f, 0f, 0f, highlightDepth * 0.65f,
            0x119A989D, 0x009A989D, Shader.TileMode.CLAMP
        )
        topHighlightPaint.shader = LinearGradient(
            0f, 0f, 0f, highlightDepth,
            0xD0FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP
        )
    }
}
