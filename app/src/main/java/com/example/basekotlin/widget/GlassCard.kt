package com.example.basekotlin.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import com.example.basekotlin.R
import com.example.basekotlin.util.DevicePerformanceUtils
import com.example.liquidglass.ChromaticAberrationEffect
import com.example.liquidglass.GlassMaterial
import com.example.liquidglass.LiquidGlassView

open class GlassCard @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LiquidGlassView(context, attrs, defStyleAttr) {

    enum class Preset(val value: Int) {
        DARK_REGULAR(0), DARK_CLEAR(1), DARK_DEEP(2), TINTED(3);

        companion object {
            fun fromValue(value: Int) = entries.firstOrNull { it.value == value } ?: DARK_REGULAR
        }
    }

    protected open fun isPressEnabledByDefault(): Boolean = false

    private val hiddenSiblingGlassViews = ArrayList<View>(4)
    private val lightweightFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val lightweightBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
        color = ContextCompat.getColor(context, R.color.border_glass_light)
    }
    private val lightweightRect = RectF()

    var isLightweightGlassMode: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value) {
                enableDynamicBackground = false
                enableAdaptiveTint = false
                enableSensorHighlight = false
                enableShadow = false
                backdropSource = null
            }
            invalidate()
        }

    init {
        collectFrameStats = false
        enableDynamicBackground = true
        enablePressEffect = isPressEnabledByDefault()
        pressScale = DEFAULT_PRESS_SCALE

        if (!hasAppAttr(attrs, ATTR_BEVEL_WIDTH)) {
            bevelWidth = resources.getDimension(R.dimen.glass_bevel_default)
        }
        if (!hasAppAttr(attrs, ATTR_REFRACTION_HEIGHT)) {
            refractionHeight = resources.getDimension(R.dimen.glass_refraction_default)
        }
        if (!hasAppAttr(attrs, ATTR_DISPERSION_STRENGTH)) {
            dispersionStrength = DEFAULT_DISPERSION_STRENGTH
        }
        edgeHighlightOpacity = DEFAULT_EDGE_HIGHLIGHT_OPACITY
        applyHardwareTierTuning(context)
        parseContainerAttributes(context, attrs)
    }

    override fun onDraw(canvas: Canvas) {
        if (isLightweightGlassMode) {
            drawLightweightGlass(canvas)
            return
        }
        val backdropRoot = (backdropSource ?: (parent as? View)) as? ViewGroup
        if (backdropRoot == null) {
            super.onDraw(canvas)
            return
        }
        hiddenSiblingGlassViews.clear()
        hideOtherGlassViews(backdropRoot, this, hiddenSiblingGlassViews)
        try {
            super.onDraw(canvas)
        } finally {
            hiddenSiblingGlassViews.forEach { it.setTransitionVisibility(View.VISIBLE) }
            hiddenSiblingGlassViews.clear()
        }
    }

    private fun drawLightweightGlass(canvas: Canvas) {
        val viewWidth = width.toFloat()
        val viewHeight = height.toFloat()
        if (viewWidth <= 0f || viewHeight <= 0f) return
        val halfStroke = lightweightBorderPaint.strokeWidth * 0.5f
        val radius = cornerRadius.coerceAtMost(minOf(viewWidth, viewHeight) * 0.5f)
        lightweightRect.set(halfStroke, halfStroke, viewWidth - halfStroke, viewHeight - halfStroke)
        lightweightFillPaint.color = if (glassTint != Color.TRANSPARENT) glassTint else {
            ContextCompat.getColor(context, R.color.glass_tint_dark_regular)
        }
        canvas.drawRoundRect(lightweightRect, radius, radius, lightweightFillPaint)
        canvas.drawRoundRect(lightweightRect, radius, radius, lightweightBorderPaint)
    }

    private fun hideOtherGlassViews(root: ViewGroup, self: View, hidden: MutableList<View>) {
        for (index in 0 until root.childCount) {
            val child = root.getChildAt(index)
            if (child === self) continue
            if (child is LiquidGlassView) {
                if (isAncestorOf(child, self)) {
                    hideOtherGlassViews(child, self, hidden)
                } else if (child.visibility == View.VISIBLE && canCycleWithSelf(child, self)) {
                    child.setTransitionVisibility(View.INVISIBLE)
                    hidden.add(child)
                }
            } else if (child is ViewGroup) {
                hideOtherGlassViews(child, self, hidden)
            }
        }
    }

    private fun canCycleWithSelf(other: LiquidGlassView, self: View): Boolean {
        val otherBackdrop = other.backdropSource ?: (other.parent as? View) ?: return false
        return otherBackdrop === self || isAncestorOf(otherBackdrop, self)
    }

    private fun isAncestorOf(candidate: View, target: View): Boolean {
        var current = target.parent
        while (current is View) {
            if (current === candidate) return true
            current = current.parent
        }
        return false
    }

    private fun applyHardwareTierTuning(context: Context) {
        enableOptimizedCapture = true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            downsampleScale = LOW_END_DOWNSAMPLE_SCALE
            highQualityBlur = false
            aberrationDownsample = LOW_END_EFFECT_DOWNSAMPLE
            dispersionDownsample = LOW_END_EFFECT_DOWNSAMPLE
            aberrationUseBilinearInterpolation = false
            chromaticAberrationMode = ChromaticAberrationEffect.PerformanceMode.AUTO
        } else if (DevicePerformanceUtils.isLowOrMidTierDevice(context)) {
            downsampleScale = MID_TIER_DOWNSAMPLE_SCALE
            highQualityBlur = false
        }
    }

    private fun parseContainerAttributes(context: Context, attrs: AttributeSet?) {
        val defaultPress = isPressEnabledByDefault()
        if (attrs == null) {
            if (glassTint == Color.TRANSPARENT) applyPreset(Preset.DARK_REGULAR)
            return
        }
        context.obtainStyledAttributes(attrs, R.styleable.GlassCard).apply {
            try {
                if (hasValue(R.styleable.GlassCard_glassPreset)) {
                    applyPreset(Preset.fromValue(getInt(R.styleable.GlassCard_glassPreset, 0)))
                } else if (!hasAppAttr(attrs, ATTR_GLASS_TINT) && !hasAppAttr(attrs, ATTR_GLASS_MATERIAL)) {
                    applyPreset(Preset.DARK_REGULAR)
                }
                enableDynamicBackground = getBoolean(
                    R.styleable.GlassCard_glassDynamicBackground,
                    true
                )
                enablePressEffect = getBoolean(
                    R.styleable.GlassCard_glassPressEnabled,
                    defaultPress
                )
                pressScale = getFloat(
                    R.styleable.GlassCard_glassPressScale,
                    DEFAULT_PRESS_SCALE
                )
            } finally {
                recycle()
            }
        }
    }

    fun applyPreset(preset: Preset) {
        when (preset) {
            Preset.DARK_REGULAR -> {
                material = GlassMaterial.REGULAR
                glassTint = ContextCompat.getColor(context, R.color.glass_tint_dark_regular)
            }
            Preset.DARK_CLEAR -> {
                material = GlassMaterial.CLEAR
                glassTint = ContextCompat.getColor(context, R.color.glass_tint_dark_clear)
            }
            Preset.DARK_DEEP -> {
                material = GlassMaterial.REGULAR
                glassTint = ContextCompat.getColor(context, R.color.glass_tint_dark_deep)
            }
            Preset.TINTED -> {
                material = GlassMaterial.REGULAR
                glassTint = ContextCompat.getColor(context, R.color.glass_tint_primary)
            }
        }
    }

    private fun hasAppAttr(attrs: AttributeSet?, name: String): Boolean =
        attrs?.getAttributeValue(RES_AUTO_NAMESPACE, name) != null

    companion object {
        private const val RES_AUTO_NAMESPACE = "http://schemas.android.com/apk/res-auto"
        private const val ATTR_BEVEL_WIDTH = "bevelWidth"
        private const val ATTR_REFRACTION_HEIGHT = "refractionHeight"
        private const val ATTR_DISPERSION_STRENGTH = "dispersionStrength"
        private const val ATTR_GLASS_TINT = "glassTint"
        private const val ATTR_GLASS_MATERIAL = "glassMaterial"
        private const val DEFAULT_PRESS_SCALE = 0.94f
        private const val DEFAULT_DISPERSION_STRENGTH = 0.08f
        private const val DEFAULT_EDGE_HIGHLIGHT_OPACITY = 75f
        private const val LOW_END_DOWNSAMPLE_SCALE = 4
        private const val MID_TIER_DOWNSAMPLE_SCALE = 3
        private const val LOW_END_EFFECT_DOWNSAMPLE = 0.25f
    }
}
