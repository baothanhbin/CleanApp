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
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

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
    private var blurRadiusPx = 8f * density
    private val backdropBaseColor = Color.rgb(250, 249, 251)

    private val clipPath = Path()
    private val boundsRect = RectF()
    private val strokeRect = RectF()
    private val fallbackDestRect = RectF()

    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(158, 253, 248, 255) // ~62% #FDF8FF matching Figma #FDF8FFA3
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
    private var lastSrcW = -1
    private var lastSrcH = -1
    private var fallbackBitmap: Bitmap? = null
    private var fallbackDirty = true

    private val selfLoc = IntArray(2)
    private val srcLoc = IntArray(2)

    private val sourceLayoutListener =
        View.OnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (l != oldL || t != oldT || r != oldR || b != oldB) {
                refreshBackdrop()
            }
        }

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
        if (backdropSource === source) {
            refreshBackdrop()
            return
        }
        backdropSource?.removeOnLayoutChangeListener(sourceLayoutListener)
        backdropSource = source
        source.addOnLayoutChangeListener(sourceLayoutListener)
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
                Color.argb(72, 255, 255, 255),
                Color.argb(18, 255, 255, 255),
                Color.argb(0, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        borderPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(
                Color.argb(235, 255, 255, 255),
                Color.argb(135, 255, 255, 255),
                Color.argb(85, 255, 255, 255)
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
        val pad = ceil(blurRadiusPx * 2f).toInt()
        val paddedW = width + pad * 2
        val paddedH = height + pad * 2

        val geometryChanged = dx != lastBlurDx ||
            dy != lastBlurDy ||
            width != lastBlurW ||
            height != lastBlurH ||
            source.width != lastSrcW ||
            source.height != lastSrcH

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
                geometryChanged
            if (needsRecord) {
                node.setPosition(0, 0, paddedW, paddedH)
                val rec = node.beginRecording(paddedW, paddedH)
                rec.drawColor(backdropBaseColor)
                rec.translate(dx + pad, dy + pad)
                source.draw(rec)
                node.endRecording()
                updateLastGeometry(dx, dy, source)
                fallbackDirty = false
            }
            val blurSave = canvas.save()
            canvas.translate(-pad.toFloat(), -pad.toFloat())
            canvas.drawRenderNode(node)
            canvas.restoreToCount(blurSave)
        } else {
            // Downscaled software frost fallback with fast box blur for API < 31
            if (fallbackDirty || fallbackBitmap == null || geometryChanged) {
                val scale = 0.25f
                val bw = max(1, (paddedW * scale).toInt())
                val bh = max(1, (paddedH * scale).toInt())
                val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                c.drawColor(backdropBaseColor)
                c.scale(bw.toFloat() / paddedW, bh.toFloat() / paddedH)
                c.translate(dx + pad, dy + pad)
                source.draw(c)
                val boxRadius = max(1, (blurRadiusPx * scale).toInt())
                boxBlur(bmp, boxRadius, passes = 2)
                fallbackBitmap?.recycle()
                fallbackBitmap = bmp
                updateLastGeometry(dx, dy, source)
                fallbackDirty = false
            }
            fallbackBitmap?.let { bmp ->
                fallbackDestRect.set(
                    -pad.toFloat(),
                    -pad.toFloat(),
                    width + pad.toFloat(),
                    height + pad.toFloat()
                )
                canvas.drawBitmap(bmp, null, fallbackDestRect, bitmapPaint)
            }
        }
    }

    private fun updateLastGeometry(dx: Float, dy: Float, source: View) {
        lastBlurDx = dx
        lastBlurDy = dy
        lastBlurW = width
        lastBlurH = height
        lastSrcW = source.width
        lastSrcH = source.height
    }

    private fun boxBlur(bitmap: Bitmap, radius: Int, passes: Int) {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 1 || h <= 1 || radius <= 0) return
        val pixels = IntArray(w * h)
        val temp = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val div = radius * 2 + 1

        repeat(passes) {
            // Horizontal pass
            for (y in 0 until h) {
                val rowOffset = y * w
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -radius..radius) {
                    val c = pixels[rowOffset + i.coerceIn(0, w - 1)]
                    rSum += (c shr 16) and 0xFF
                    gSum += (c shr 8) and 0xFF
                    bSum += c and 0xFF
                }
                for (x in 0 until w) {
                    temp[rowOffset + x] = (0xFF shl 24) or
                        ((rSum / div) shl 16) or
                        ((gSum / div) shl 8) or
                        (bSum / div)
                    val removeC = pixels[rowOffset + max(0, x - radius)]
                    val addC = pixels[rowOffset + min(w - 1, x + radius + 1)]
                    rSum += ((addC shr 16) and 0xFF) - ((removeC shr 16) and 0xFF)
                    gSum += ((addC shr 8) and 0xFF) - ((removeC shr 8) and 0xFF)
                    bSum += (addC and 0xFF) - (removeC and 0xFF)
                }
            }
            // Vertical pass
            for (x in 0 until w) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -radius..radius) {
                    val c = temp[i.coerceIn(0, h - 1) * w + x]
                    rSum += (c shr 16) and 0xFF
                    gSum += (c shr 8) and 0xFF
                    bSum += c and 0xFF
                }
                for (y in 0 until h) {
                    pixels[y * w + x] = (0xFF shl 24) or
                        ((rSum / div) shl 16) or
                        ((gSum / div) shl 8) or
                        (bSum / div)
                    val removeC = temp[max(0, y - radius) * w + x]
                    val addC = temp[min(h - 1, y + radius + 1) * w + x]
                    rSum += ((addC shr 16) and 0xFF) - ((removeC shr 16) and 0xFF)
                    gSum += ((addC shr 8) and 0xFF) - ((removeC shr 8) and 0xFF)
                    bSum += (addC and 0xFF) - (removeC and 0xFF)
                }
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    override fun onDetachedFromWindow() {
        backdropSource?.removeOnLayoutChangeListener(sourceLayoutListener)
        fallbackBitmap?.recycle()
        fallbackBitmap = null
        blurNode = null
        blurEffect = null
        lastBlurDx = Float.NaN
        lastBlurDy = Float.NaN
        lastBlurW = -1
        lastBlurH = -1
        lastSrcW = -1
        lastSrcH = -1
        super.onDetachedFromWindow()
    }
}
