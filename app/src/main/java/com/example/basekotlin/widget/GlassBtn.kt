package com.example.basekotlin.widget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.annotation.FontRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.example.basekotlin.R
import com.example.basekotlin.data.listener.TapListener
import com.example.basekotlin.databinding.ViewGlassBtnBinding

class GlassBtn @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : GlassCard(context, attrs, defStyleAttr) {

    private var isBindingReady = false
    private val binding = ViewGlassBtnBinding.inflate(LayoutInflater.from(context), this)
    val textView: TextView get() = binding.tvTitle
    val startIconView: ImageView get() = binding.ivIconStart
    val endIconView: ImageView get() = binding.ivIconEnd

    private var autoTextColor = true
    private var autoIconTint = true
    private var isIconTintEnabled = true
    private var iconPaddingPx = resources.getDimensionPixelSize(R.dimen.glass_btn_icon_padding)
    private var pressEffectBeforeDisable = true

    override fun isPressEnabledByDefault(): Boolean = true

    var text: CharSequence?
        get() = binding.tvTitle.text
        set(value) {
            binding.tvTitle.text = value
            binding.tvTitle.isVisible = !value.isNullOrEmpty()
            updateContentSpacing()
        }

    var isLoading: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            binding.llContent.visibility = if (value) View.INVISIBLE else View.VISIBLE
            binding.pbLoading.isVisible = value
            isClickable = !value && isEnabled
            enablePressEffect = !value && isEnabled && pressEffectBeforeDisable
        }

    init {
        isBindingReady = true
        isClickable = true
        isFocusable = true
        pressEffectBeforeDisable = enablePressEffect
        if (minimumHeight == 0) minimumHeight = resources.getDimensionPixelSize(R.dimen.glass_btn_min_height)
        attrs?.let { parseButtonAttributes(context, it) }
        applyDefaultPaddingIfNeeded()
        applyAdaptiveForeground(isOverLightBackground)
        updateDisabledAppearance(isEnabled)
    }

    private fun parseButtonAttributes(context: Context, attrs: AttributeSet) {
        context.obtainStyledAttributes(attrs, R.styleable.GlassBtn).apply {
            try {
                getText(R.styleable.GlassBtn_android_text)?.let { text = it }
                getDimensionPixelSize(R.styleable.GlassBtn_android_textSize, 0).takeIf { it > 0 }
                    ?.let { binding.tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, it.toFloat()) }
                if (hasValue(R.styleable.GlassBtn_android_textColor)) {
                    setTextColor(getColor(R.styleable.GlassBtn_android_textColor, Color.WHITE))
                }
                getResourceId(R.styleable.GlassBtn_android_fontFamily, 0).takeIf { it != 0 }
                    ?.let(::setFontFamily)
                binding.tvTitle.isAllCaps = getBoolean(R.styleable.GlassBtn_glassBtnTextAllCaps, false)
                setIconSizePx(getDimensionPixelSize(
                    R.styleable.GlassBtn_glassBtnIconSize,
                    resources.getDimensionPixelSize(R.dimen.glass_btn_icon_size)
                ))
                iconPaddingPx = getDimensionPixelSize(
                    R.styleable.GlassBtn_glassBtnIconPadding,
                    iconPaddingPx
                )
                isIconTintEnabled = getBoolean(R.styleable.GlassBtn_glassBtnIconTintEnabled, true)
                getDrawable(R.styleable.GlassBtn_glassBtnIconStart)?.let(::setStartIcon)
                getDrawable(R.styleable.GlassBtn_glassBtnIconEnd)?.let(::setEndIcon)
                if (hasValue(R.styleable.GlassBtn_glassBtnIconTint)) {
                    setIconTint(getColor(R.styleable.GlassBtn_glassBtnIconTint, Color.WHITE))
                }
                if (hasValue(R.styleable.GlassBtn_android_enabled)) {
                    isEnabled = getBoolean(R.styleable.GlassBtn_android_enabled, true)
                }
            } finally {
                recycle()
            }
        }
    }

    private fun applyDefaultPaddingIfNeeded() {
        val hasPadding = paddingLeft != 0 || paddingTop != 0 || paddingRight != 0 || paddingBottom != 0
        if (hasPadding) return
        val horizontal = resources.getDimensionPixelSize(
            if (binding.tvTitle.isVisible) R.dimen.glass_btn_padding_horizontal
            else R.dimen.glass_btn_icon_only_padding
        )
        val vertical = resources.getDimensionPixelSize(
            if (binding.tvTitle.isVisible) R.dimen.glass_btn_padding_vertical
            else R.dimen.glass_btn_icon_only_padding
        )
        setPaddingRelative(horizontal, vertical, horizontal, vertical)
    }

    fun setText(@StringRes resId: Int) { text = context.getString(resId) }
    fun setFontFamily(@FontRes fontResId: Int) { binding.tvTitle.typeface = ResourcesCompat.getFont(context, fontResId) }
    fun setTextColor(@ColorInt color: Int) {
        autoTextColor = false
        binding.tvTitle.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        binding.tvTitle.setTextColor(color)
        binding.pbLoading.indeterminateTintList = ColorStateList.valueOf(color)
    }
    fun setStartIcon(@DrawableRes resId: Int?) = setStartIcon(resId?.let { ContextCompat.getDrawable(context, it) })
    fun setStartIcon(drawable: Drawable?) {
        binding.ivIconStart.setImageDrawable(drawable)
        binding.ivIconStart.isVisible = drawable != null
        updateContentSpacing()
    }
    fun setEndIcon(@DrawableRes resId: Int?) = setEndIcon(resId?.let { ContextCompat.getDrawable(context, it) })
    fun setEndIcon(drawable: Drawable?) {
        binding.ivIconEnd.setImageDrawable(drawable)
        binding.ivIconEnd.isVisible = drawable != null
        updateContentSpacing()
    }
    fun setIconSizePx(sizePx: Int) {
        binding.ivIconStart.updateLayoutParams<LinearLayout.LayoutParams> { width = sizePx; height = sizePx }
        binding.ivIconEnd.updateLayoutParams<LinearLayout.LayoutParams> { width = sizePx; height = sizePx }
    }
    fun setIconTint(@ColorInt color: Int) {
        autoIconTint = false
        isIconTintEnabled = true
        val tint = ColorStateList.valueOf(color)
        binding.ivIconStart.imageTintList = tint
        binding.ivIconEnd.imageTintList = tint
    }
    fun setIconTintEnabled(enabled: Boolean) {
        isIconTintEnabled = enabled
        if (!enabled) {
            binding.ivIconStart.imageTintList = null
            binding.ivIconEnd.imageTintList = null
        } else if (autoIconTint) applyAdaptiveForeground(isOverLightBackground)
    }
    fun setOnSafeClickListener(action: (View) -> Unit) {
        setOnClickListener(object : TapListener() {
            override fun onTap(v: View?) { if (!isLoading && v != null) action(v) }
        })
    }

    override fun setEnabled(enabled: Boolean) {
        if (isEnabled && !enabled) pressEffectBeforeDisable = enablePressEffect
        super.setEnabled(enabled)
        updateDisabledAppearance(enabled)
    }

    private fun updateDisabledAppearance(enabled: Boolean) {
        alpha = if (enabled) 1f else 0.5f
        isClickable = enabled && !isLoading
        enablePressEffect = enabled && !isLoading && pressEffectBeforeDisable
    }

    private fun updateContentSpacing() {
        val hasText = binding.tvTitle.isVisible
        binding.ivIconStart.updateLayoutParams<LinearLayout.LayoutParams> {
            marginEnd = if (binding.ivIconStart.isVisible && (hasText || binding.ivIconEnd.isVisible)) iconPaddingPx else 0
        }
        binding.ivIconEnd.updateLayoutParams<LinearLayout.LayoutParams> {
            marginStart = if (binding.ivIconEnd.isVisible && hasText) iconPaddingPx else 0
        }
    }

    override fun onAppearanceChanged(isOverLight: Boolean) {
        super.onAppearanceChanged(isOverLight)
        if (isBindingReady) applyAdaptiveForeground(isOverLight)
    }

    private fun applyAdaptiveForeground(isOverLight: Boolean) {
        val color = ContextCompat.getColor(
            context,
            if (isOverLight) R.color.glass_btn_text_over_light else R.color.glass_btn_text_over_dark
        )
        if (autoTextColor) {
            binding.tvTitle.setTextColor(color)
            if (isOverLight) binding.tvTitle.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            else binding.tvTitle.setShadowLayer(6f, 0f, 2f, ContextCompat.getColor(context, R.color.glass_btn_text_shadow))
            binding.pbLoading.indeterminateTintList = ColorStateList.valueOf(color)
        }
        if (autoIconTint && isIconTintEnabled) {
            val tint = ColorStateList.valueOf(color)
            binding.ivIconStart.imageTintList = tint
            binding.ivIconEnd.imageTintList = tint
        }
    }
}
