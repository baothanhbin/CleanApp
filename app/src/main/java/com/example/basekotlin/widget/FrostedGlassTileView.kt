package com.example.basekotlin.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import kotlin.math.max

/**
 * Custom translucent frosted glass container for Tools hero tiles.
 * Blurs the designated backdrop view behind the card and overlays a
 * soft frosted tint + specular glass rim matching Figma 5:9107.
 */
class FrostedGlassTileView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val density = context.resources.displayMetrics.density
    private var cornerRadiusPx = 24f * density
    private var blurRadiusPx = 14f * density

    private val clipPath = Path()
    private val boundsRect = RectF()
    private val strokeRect = RectF()

    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(105, 253, 248, 255) // ~41% frosted translucent glass
    }
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private var backdropSource: View? = null
    private var blurNode: RenderNode? = null
    private var blurEffect: RenderEffect? = null
    private var lastBlurDx = Float.NaN
    private var lastBlurDy = Float.NaN
    private var lastBlurW = -1
    private var lastBlurH = -1
    private var fallbackBitmap: Bitmap? = null
    private var fallbackDirty = true

    private val selfLoc = IntArray(2)
    private val srcLoc = IntArray(2)

    init {
        setWillNotDraw(false)
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
            }
        }
    }

    fun setBackdropSource(source: View) {
        backdropSource = source
        fallbackDirty = true
        invalidate()
    }

    fun refreshBackdrop() {
        fallbackDirty = true
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        boundsRect.set(0f, 0f, w.toFloat(), h.toFloat())
        val halfStroke = borderPaint.strokeWidth / 2f
        strokeRect.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke)
        clipPath.reset()
        clipPath.addRoundRect(boundsRect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)

        glossPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(
                Color.argb(60, 255, 255, 255),
                Color.argb(14, 255, 255, 255),
                Color.argb(0, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        borderPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(
                Color.argb(220, 255, 255, 255),
                Color.argb(120, 255, 255, 255),
                Color.argb(70, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        fallbackDirty = true
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return

        val save = canvas.save()
        canvas.clipPath(clipPath)

        drawBlurredBackdrop(canvas)
        canvas.drawRoundRect(boundsRect, cornerRadiusPx, cornerRadiusPx, tintPaint)
        canvas.drawRoundRect(boundsRect, cornerRadiusPx, cornerRadiusPx, glossPaint)

        canvas.restoreToCount(save)
        canvas.drawRoundRect(strokeRect, cornerRadiusPx, cornerRadiusPx, borderPaint)
    }

    private fun drawBlurredBackdrop(canvas: Canvas) {
        val source = backdropSource ?: return
        if (source.width <= 0 || source.height <= 0) return

        getLocationInWindow(selfLoc)
        source.getLocationInWindow(srcLoc)
        val dx = (srcLoc[0] - selfLoc[0]).toFloat()
        val dy = (srcLoc[1] - selfLoc[1]).toFloat()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canvas.isHardwareAccelerated) {
            val existing = blurNode
            val node = existing ?: RenderNode("FrostedGlassTileBlur").also { created ->
                val effect = blurEffect ?: RenderEffect.createBlurEffect(
                    blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP
                ).also { blurEffect = it }
                created.setRenderEffect(effect)
                blurNode = created
            }
            val needsRecord = existing == null ||
                fallbackDirty ||
                !node.hasDisplayList() ||
                dx != lastBlurDx ||
                dy != lastBlurDy ||
                width != lastBlurW ||
                height != lastBlurH
            if (needsRecord) {
                node.setPosition(0, 0, width, height)
                val rec = node.beginRecording()
                rec.translate(dx, dy)
                source.draw(rec)
                node.endRecording()
                lastBlurDx = dx
                lastBlurDy = dy
                lastBlurW = width
                lastBlurH = height
                fallbackDirty = false
            }
            canvas.drawRenderNode(node)
        } else {
            // Downscaled software frost fallback for API < 31
            if (fallbackDirty || fallbackBitmap == null) {
                val scale = 0.12f
                val bw = max(1, (width * scale).toInt())
                val bh = max(1, (height * scale).toInt())
                val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                c.scale(scale, scale)
                c.translate(dx, dy)
                source.draw(c)
                fallbackBitmap?.recycle()
                fallbackBitmap = bmp
                fallbackDirty = false
            }
            fallbackBitmap?.let { bmp ->
                canvas.drawBitmap(bmp, null, boundsRect, bitmapPaint)
            }
        }
    }

    override fun onDetachedFromWindow() {
        fallbackBitmap?.recycle()
        fallbackBitmap = null
        blurNode = null
        blurEffect = null
        lastBlurDx = Float.NaN
        lastBlurDy = Float.NaN
        lastBlurW = -1
        lastBlurH = -1
        super.onDetachedFromWindow()
    }
}
