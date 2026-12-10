package com.example.basekotlin.view

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.graphics.toColorInt
import com.example.basekotlin.R

class GlassyCardView @JvmOverloads constructor(
    contextVpn: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : ConstraintLayout(contextVpn, attrs, defStyleAttr) {

    private var cornerRadius = 20f.dp(contextVpn)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var glassBackground = "#80001619".toColorInt()
    private var glassEnabled = true
    private var glassBorderEnabled = true
    private var backdropBlurRadius = 20f.dp(contextVpn)
    private var backdropSource: View? = null
    private var backdropDrawable: Drawable? = null

    init {
        setWillNotDraw(false)
        // Đọc các attr từ XML
        contextVpn.obtainStyledAttributes(attrs, R.styleable.GlassyCardView).apply {
            cornerRadius = getDimension(
                R.styleable.GlassyCardView_cornerRadius, 20f.dp(contextVpn)
            )
            glassBackground = getColor(
                R.styleable.GlassyCardView_glassBackground, "#80001619".toColorInt()
            )
            recycle() // ← bắt buộc
        }
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, cornerRadius)
            }
        }
    }

    @SuppressLint("DrawAllocation")
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!glassEnabled) return

        val w = width.toFloat()
        val h = height.toFloat()
        val halfStroke = 0.5f.dp(context)
        val rect = RectF(halfStroke, halfStroke, w - halfStroke, h - halfStroke)

        // Vẽ đúng vùng background nằm phía sau card trước khi phủ màu kính.
        drawBackdrop(canvas)

        // Lớp teal đen bán trong suốt lấy màu/texture từ backdrop vừa vẽ.
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = glassBackground
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint)

        // Ánh sáng nhẹ ở mép trên giống Glassy Nav trong mẫu.
        paint.shader = LinearGradient(
            0f, 0f, 0f, h, intArrayOf(
                Color.argb(13, 210, 243, 243),
                Color.argb(4, 210, 243, 243),
                Color.argb(0, 255, 255, 255)
            ), floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint)

        if (!glassBorderEnabled) return

        // Mỗi cạnh có một gradient riêng như GlassyCardView ban đầu.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f.dp(context)

        // Cạnh trên: sáng bên trái, dịu dần về bên phải.
        paint.shader = LinearGradient(
            cornerRadius, halfStroke, w - cornerRadius, halfStroke, intArrayOf(
                Color.argb(170, 220, 255, 255),
                Color.argb(155, 220, 255, 255),
                Color.argb(8, 220, 255, 255)
            ), floatArrayOf(0f, 0.78f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawLine(cornerRadius, halfStroke, w - cornerRadius, halfStroke, paint)

        // Cạnh dưới: nhẹ bên trái và sáng dần về bên phải.
        paint.shader = LinearGradient(
            cornerRadius, h - halfStroke, w - cornerRadius, h - halfStroke, intArrayOf(
                Color.argb(8, 220, 255, 255),
                Color.argb(90, 220, 255, 255),
                Color.argb(135, 220, 255, 255)
            ), floatArrayOf(0f, 0.22f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawLine(cornerRadius, h - halfStroke, w - cornerRadius, h - halfStroke, paint)

        // Cạnh trái: sáng ở phía trên, mờ dần xuống dưới.
        paint.shader = LinearGradient(
            halfStroke,
            cornerRadius,
            halfStroke,
            h - cornerRadius,
            Color.argb(170, 220, 255, 255),
            Color.argb(8, 220, 255, 255),
            Shader.TileMode.CLAMP
        )
        canvas.drawLine(halfStroke, cornerRadius, halfStroke, h - cornerRadius, paint)

        // Cạnh phải: dịu ở phía trên và rõ hơn một chút ở phía dưới.
        paint.shader = LinearGradient(
            w - halfStroke,
            cornerRadius,
            w - halfStroke,
            h - cornerRadius,
            Color.argb(8, 220, 255, 255),
            Color.argb(135, 220, 255, 255),
            Shader.TileMode.CLAMP
        )
        canvas.drawLine(w - halfStroke, cornerRadius, w - halfStroke, h - cornerRadius, paint)

        // Các cung dùng cùng độ dày và alpha với cạnh liền kề để không bị nổi bật.
        paint.shader = null
        paint.strokeWidth = 1f.dp(context)
        paint.color = Color.argb(75, 220, 255, 255)
        canvas.drawArc(
            RectF(halfStroke, halfStroke, cornerRadius * 2, cornerRadius * 2),
            180f,
            90f,
            false,
            paint
        )
        paint.color = Color.argb(8, 220, 255, 255)
        canvas.drawArc(
            RectF(w - cornerRadius * 2, halfStroke, w - halfStroke, cornerRadius * 2),
            270f,
            90f,
            false,
            paint
        )
        paint.color = Color.argb(60, 220, 255, 255)
        canvas.drawArc(
            RectF(w - cornerRadius * 2, h - cornerRadius * 2, w - halfStroke, h - halfStroke),
            0f,
            90f,
            false,
            paint
        )
        paint.color = Color.argb(8, 220, 255, 255)
        canvas.drawArc(
            RectF(halfStroke, h - cornerRadius * 2, cornerRadius * 2, h - halfStroke),
            90f,
            90f,
            false,
            paint
        )
    }

    fun setGlassBackground(color: Int) {
        glassBackground = color
        invalidate()
    }

    fun setGlassEnabled(enabled: Boolean) {
        glassEnabled = enabled
        invalidate()
    }

    fun setGlassBorderEnabled(enabled: Boolean) {
        glassBorderEnabled = enabled
        invalidate()
    }

    override fun hasOverlappingRendering(): Boolean = false

    private fun drawBackdrop(canvas: Canvas) {
        if (backdropSource == null || backdropDrawable == null) {
            var ancestor = parent as? View
            while (ancestor != null && ancestor.background == null) {
                ancestor = ancestor.parent as? View
            }
            val sourceBackground = ancestor?.background ?: return
            backdropSource = ancestor
            backdropDrawable = sourceBackground.constantState?.newDrawable(resources)?.mutate()
        }

        val source = backdropSource ?: return
        val drawable = backdropDrawable ?: return
        if (source.width <= 0 || source.height <= 0) return

        val cardLocation = IntArray(2)
        val sourceLocation = IntArray(2)
        getLocationOnScreen(cardLocation)
        source.getLocationOnScreen(sourceLocation)

        drawable.setBounds(0, 0, source.width, source.height)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated) {
            val renderNode = RenderNode("GlassyCardBackdrop").apply {
                setPosition(0, 0, width, height)
                setRenderEffect(
                    RenderEffect.createBlurEffect(
                        backdropBlurRadius, backdropBlurRadius, Shader.TileMode.CLAMP
                    )
                )
            }
            val recordingCanvas = renderNode.beginRecording()
            recordingCanvas.translate(
                (sourceLocation[0] - cardLocation[0]).toFloat(),
                (sourceLocation[1] - cardLocation[1]).toFloat()
            )
            drawable.draw(recordingCanvas)
            renderNode.endRecording()
            canvas.drawRenderNode(renderNode)
        } else {
            val saveCount = canvas.save()
            canvas.translate(
                (sourceLocation[0] - cardLocation[0]).toFloat(),
                (sourceLocation[1] - cardLocation[1]).toFloat()
            )
            drawable.draw(canvas)
            canvas.restoreToCount(saveCount)
        }
    }

    private fun Float.dp(ctx: Context) = this * ctx.resources.displayMetrics.density
}
