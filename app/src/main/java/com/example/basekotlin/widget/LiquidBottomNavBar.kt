package com.example.basekotlin.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.content.ContextCompat
import com.example.basekotlin.R
import com.example.basekotlin.util.DevicePerformanceUtils
import com.example.liquidglass.GlassMaterial
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class LiquidBottomNavBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    // Lớp nền kính Union biến hình kế thừa GlassCard
    private val unionGlassView: UnionMorphGlassView

    // 3 icon trạng thái chưa chọn nằm trên thân thanh nav
    private val inactiveIconViews: Array<ImageView>

    // Nút tròn kính 72dp trượt theo tab đang chọn (dùng GlassCard có tiết lưu chụp nền khi cuộn)
    private val activeGlassCircle: ActiveCircleGlassView

    // Lớp quầng sáng phát ra từ icon đang chọn (blur 10dp trên API 31+, radial glow trên API 29-30)
    private val activeGlowFallbackView: GlowCircleView
    private val activeIconBlurView: ImageView
    private val activeIconView: ImageView

    private val activeIconResIds = intArrayOf(
        R.drawable.ic_nav_playlist_active,
        R.drawable.ic_nav_home_active,
        R.drawable.ic_nav_settings_active
    )

    private val inactiveIconResIds = intArrayOf(
        R.drawable.ic_nav_playlist_inactive,
        R.drawable.ic_nav_home_inactive,
        R.drawable.ic_nav_settings_inactive
    )

    private val contentDescResIds = intArrayOf(
        R.string.nav_playlist,
        R.string.nav_cinemix,
        R.string.settings
    )

    /** Chỉ số tab đang chọn theo thứ tự hiển thị: 0 = Playlist, 1 = Home, 2 = Settings */
    var selectedIndex: Int = TAB_HOME
        private set

    /** Callback khi người dùng chọn tab mới */
    var onTabSelectedListener: ((position: Int) -> Unit)? = null

    private var currentBulgeCenterX: Float = -1f
    private var animatingTargetX: Float = -1f
    private var displayedActiveIconIndex: Int = TAB_HOME
    private var slideAnimator: ValueAnimator? = null
    private var customBackdropSource: View? = null

    // Trạng thái thao tác chạm & kéo trượt
    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop
    private var touchDownX: Float = 0f
    private var isDragging: Boolean = false

    private val density: Float = resources.displayMetrics.density
    private val insetPx: Float = INSET_DP * density

    init {
        clipChildren = false
        clipToPadding = false
        isClickable = true
        isFocusable = true

        // 1. Tạo lớp nền kính Union (GlassCard preset DARK_REGULAR)
        unionGlassView = UnionMorphGlassView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        addView(unionGlassView)

        // 2. Tạo 3 icon trạng thái chưa chọn (30dp x 30dp)
        val inactiveSizePx = dpToPx(INACTIVE_ICON_DP)
        inactiveIconViews = Array(TAB_COUNT) { index ->
            ImageView(context).apply {
                layoutParams = LayoutParams(inactiveSizePx, inactiveSizePx).apply {
                    gravity = Gravity.TOP or Gravity.START
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageResource(inactiveIconResIds[index])
                contentDescription = context.getString(contentDescResIds[index])
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            }.also { addView(it) }
        }

        // 3. Tạo nút tròn kính 72dp đang chọn (GlassCard preset DARK_DEEP = rgba(0,0,0,0.7) đúng Figma)
        val circleSizePx = dpToPx(ACTIVE_CIRCLE_DP)
        activeGlassCircle = ActiveCircleGlassView(context).apply {
            layoutParams = LayoutParams(circleSizePx, circleSizePx).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            applyPreset(GlassCard.Preset.DARK_DEEP)
            cornerRadius = resources.getDimension(R.dimen.glass_radius_pill)
            // Tắt vòng lặp invalidate 60fps khi đứng yên; kính vẫn tự cập nhật khi cuộn (OnScrollChangedListener) & chuyển tab
            enableDynamicBackground = false
            enablePressEffect = false
            enableShadow = false
            clipChildren = true
            clipToPadding = true
        }

        // Lớp hào quang mềm phía sau icon active
        activeGlowFallbackView = GlowCircleView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        activeGlassCircle.addView(activeGlowFallbackView)

        val activeIconSizePx = dpToPx(ACTIVE_ICON_DP)
        // Lớp nhân bản icon làm mờ 10dp đúng Figma (chỉ kích hoạt trên API 31+)
        activeIconBlurView = ImageView(context).apply {
            layoutParams = LayoutParams(activeIconSizePx, activeIconSizePx, Gravity.CENTER)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val blurPx = dpToPxF(ACTIVE_ICON_GLOW_BLUR_DP)
                setRenderEffect(RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.DECAL))
                alpha = 0.85f
            } else {
                visibility = View.GONE
            }
        }
        activeGlassCircle.addView(activeIconBlurView)

        // Lớp icon active sắc nét nằm trên cùng
        activeIconView = ImageView(context).apply {
            layoutParams = LayoutParams(activeIconSizePx, activeIconSizePx, Gravity.CENTER)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        activeGlassCircle.addView(activeIconView)

        addView(activeGlassCircle)
        applyActiveIconDrawable(selectedIndex)
    }

    /** Chặn toàn bộ touch ở ViewGroup cha để các GlassCard con không nuốt sự kiện bấm tab */
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    /** Gắn nguồn nền cụ thể nếu muốn chỉ định vùng backdrop cho cả 2 lớp kính */
    fun setBackdropSourceView(view: View?) {
        customBackdropSource = view
        syncBackdropSource()
    }

    /** Chụp lại nền phía sau cho cả 2 lớp kính khi nội dung phía sau thay đổi mà không cuộn */
    fun refreshBackdrop() {
        post {
            unionGlassView.invalidateImmediate()
            activeGlassCircle.invalidateImmediate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncBackdropSource()
    }

    private fun syncBackdropSource() {
        // Lấy View cha trực tiếp của LiquidBottomNavBar (chứa bg_main + view_pager)
        // để cả 2 lớp kính chụp được nội dung thật phía sau thay vì chụp FrameLayout rỗng
        val source = customBackdropSource ?: (parent as? View)
        unionGlassView.backdropSource = source
        activeGlassCircle.backdropSource = source
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val defaultW = dpToPx(FIGMA_WIDTH_DP + INSET_DP * 2f)
        val defaultH = dpToPx(FIGMA_HEIGHT_DP + INSET_DP * 2f)
        val measuredW = resolveSize(defaultW, widthMeasureSpec)
        val measuredH = resolveSize(defaultH, heightMeasureSpec)
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(measuredW, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(measuredH, MeasureSpec.EXACTLY)
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val w = (right - left).toFloat()
        val h = (bottom - top).toFloat()
        if (w <= 0f || h <= 0f) return

        val centerY = h / 2f
        val inactiveHalf = dpToPxF(INACTIVE_ICON_DP) / 2f

        // Căn vị trí 3 icon chưa chọn theo đúng 3 tâm tab Figma (44dp, 125dp, 206dp)
        for (i in 0 until TAB_COUNT) {
            val cx = tabCenterX(i, w)
            inactiveIconViews[i].translationX = cx - inactiveHalf
            inactiveIconViews[i].translationY = centerY - inactiveHalf
        }

        if (currentBulgeCenterX < 0f) {
            currentBulgeCenterX = tabCenterX(selectedIndex, w)
        }
        applyVisualState(currentBulgeCenterX)
    }

    /**
     * Chọn tab theo vị trí hiển thị (0 = Playlist, 1 = Home, 2 = Settings).
     * Truyền notifyListener = false khi đồng bộ từ ViewPager2 để tránh lặp callback.
     */
    fun selectTab(index: Int, animate: Boolean = true, notifyListener: Boolean = true) {
        val targetIndex = index.coerceIn(0, TAB_COUNT - 1)
        val changed = targetIndex != selectedIndex
        selectedIndex = targetIndex

        if (width <= 0) {
            currentBulgeCenterX = -1f
            applyActiveIconDrawable(targetIndex)
            if (notifyListener && changed) onTabSelectedListener?.invoke(targetIndex)
            return
        }

        val targetX = tabCenterX(targetIndex, width.toFloat())
        if (!animate) {
            slideAnimator?.cancel()
            animatingTargetX = targetX
            currentBulgeCenterX = targetX
            applyActiveIconDrawable(targetIndex)
            applyVisualState(targetX)
            if (notifyListener && changed) onTabSelectedListener?.invoke(targetIndex)
            return
        }

        // Bỏ qua nếu đang chạy đúng animation tới targetX (tránh giật khi ViewPager2 gọi ngược lại)
        if (slideAnimator?.isRunning == true && abs(animatingTargetX - targetX) < 0.5f) {
            if (notifyListener && changed) onTabSelectedListener?.invoke(targetIndex)
            return
        }

        animateBulgeTo(targetX, targetIndex)
        if (notifyListener && changed) {
            onTabSelectedListener?.invoke(targetIndex)
        }
    }

    private fun animateBulgeTo(targetX: Float, targetIndex: Int) {
        slideAnimator?.cancel()
        animatingTargetX = targetX
        val startX = if (currentBulgeCenterX >= 0f) currentBulgeCenterX else targetX
        if (abs(targetX - startX) < 0.5f) {
            currentBulgeCenterX = targetX
            applyActiveIconDrawable(targetIndex)
            applyVisualState(targetX)
            return
        }

        slideAnimator = ValueAnimator.ofFloat(startX, targetX).apply {
            duration = SLIDE_DURATION_MS
            interpolator = SMOOTH_INTERPOLATOR
            addUpdateListener { anim ->
                val cx = anim.animatedValue as Float
                currentBulgeCenterX = cx
                applyVisualState(cx)
            }
            start()
        }
    }

    private fun applyVisualState(cx: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val minCx = tabCenterX(TAB_PLAYLIST, w)
        val maxCx = tabCenterX(TAB_SETTINGS, w)
        val clampedCx = cx.coerceIn(minCx, maxCx)

        // 1. Cập nhật hình học kính Union theo tọa độ tâm phình hiện tại
        unionGlassView.updateBulgeCenter(clampedCx, insetPx)

        // 2. Di chuyển nút tròn kính 72dp đồng tâm với chỗ phình
        val circleRadius = activeGlassCircle.width / 2f
        val centerY = h / 2f
        activeGlassCircle.translationX = clampedCx - circleRadius
        activeGlassCircle.translationY = centerY - circleRadius
        activeGlassCircle.invalidateImmediate()

        // 3. Tìm tab gần tâm kính nhất để đổi icon active mượt mà khi lướt qua điểm giữa
        val nearestTab = nearestTabIndex(clampedCx, w)
        if (nearestTab != displayedActiveIconIndex) {
            applyActiveIconDrawable(nearestTab)
        }

        // Hiệu ứng thu phóng & mờ nhẹ icon active ở điểm chuyển giao giữa 2 tab
        val tabStep = tabCenterX(TAB_HOME, w) - tabCenterX(TAB_PLAYLIST, w)
        val distToNearest = abs(clampedCx - tabCenterX(nearestTab, w))
        val activeFocus = (1f - (distToNearest / (tabStep * 0.5f)).coerceIn(0f, 1f))
        val activeScale = 0.80f + 0.20f * activeFocus
        activeIconView.scaleX = activeScale
        activeIconView.scaleY = activeScale
        activeIconView.alpha = 0.35f + 0.65f * activeFocus
        activeIconBlurView.scaleX = activeScale
        activeIconBlurView.scaleY = activeScale
        activeIconBlurView.alpha = 0.85f * activeFocus
        activeGlowFallbackView.alpha = activeFocus

        // 4. Ẩn dần icon chưa chọn khi nút kính tròn trượt đè lên
        val fadeRadius = dpToPxF(36f)
        for (i in 0 until TAB_COUNT) {
            val dist = abs(clampedCx - tabCenterX(i, w))
            val visibilityRatio = ((dist - dpToPxF(14f)) / fadeRadius).coerceIn(0f, 1f)
            inactiveIconViews[i].alpha = visibilityRatio
            val scale = 0.78f + 0.22f * visibilityRatio
            inactiveIconViews[i].scaleX = scale
            inactiveIconViews[i].scaleY = scale
        }
    }

    private fun applyActiveIconDrawable(tabIndex: Int) {
        displayedActiveIconIndex = tabIndex
        val resId = activeIconResIds[tabIndex]
        activeIconView.setImageResource(resId)
        activeIconBlurView.setImageResource(resId)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val w = width.toFloat()
        if (w <= 0f) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.x
                isDragging = false
                parent?.requestDisallowInterceptTouchEvent(true)
                animateActiveCirclePress(true)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isDragging && abs(event.x - touchDownX) > touchSlop) {
                    isDragging = true
                    slideAnimator?.cancel()
                }
                if (isDragging) {
                    val minCx = tabCenterX(TAB_PLAYLIST, w)
                    val maxCx = tabCenterX(TAB_SETTINGS, w)
                    currentBulgeCenterX = event.x.coerceIn(minCx, maxCx)
                    applyVisualState(currentBulgeCenterX)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                animateActiveCirclePress(false)
                val targetTab = if (isDragging) {
                    nearestTabIndex(currentBulgeCenterX, w)
                } else {
                    tabIndexAtX(event.x, w)
                }
                isDragging = false
                val targetX = tabCenterX(targetTab, w)
                val changed = targetTab != selectedIndex
                selectedIndex = targetTab
                animateBulgeTo(targetX, targetTab)
                if (changed) {
                    onTabSelectedListener?.invoke(targetTab)
                }
                performClick()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                animateActiveCirclePress(false)
                isDragging = false
                animateBulgeTo(tabCenterX(selectedIndex, w), selectedIndex)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun animateActiveCirclePress(pressed: Boolean) {
        val targetScale = if (pressed) 0.94f else 1f
        activeGlassCircle.animate()
            .scaleX(targetScale)
            .scaleY(targetScale)
            .setDuration(120L)
            .start()
    }

    private fun tabCenterX(index: Int, totalWidth: Float): Float {
        val contentWidth = totalWidth - insetPx * 2f
        val ratio = when (index) {
            TAB_PLAYLIST -> FIGMA_TAB0_CX / FIGMA_WIDTH_DP
            TAB_HOME -> FIGMA_TAB1_CX / FIGMA_WIDTH_DP
            else -> FIGMA_TAB2_CX / FIGMA_WIDTH_DP
        }
        return insetPx + contentWidth * ratio
    }

    private fun nearestTabIndex(x: Float, totalWidth: Float): Int {
        var bestIndex = 0
        var minDist = Float.MAX_VALUE
        for (i in 0 until TAB_COUNT) {
            val d = abs(x - tabCenterX(i, totalWidth))
            if (d < minDist) {
                minDist = d
                bestIndex = i
            }
        }
        return bestIndex
    }

    private fun tabIndexAtX(x: Float, totalWidth: Float): Int {
        val contentWidth = totalWidth - insetPx * 2f
        val localX = (x - insetPx).coerceIn(0f, contentWidth)
        return ((localX / contentWidth) * TAB_COUNT).toInt().coerceIn(0, TAB_COUNT - 1)
    }

    override fun onDetachedFromWindow() {
        slideAnimator?.cancel()
        slideAnimator = null
        unionGlassView.backdropSource = null
        activeGlassCircle.backdropSource = null
        super.onDetachedFromWindow()
    }

    private fun dpToPx(dp: Float): Int = (dp * density + 0.5f).toInt()
    private fun dpToPxF(dp: Float): Float = dp * density

    /**
     * Nút tròn kính 72dp kế thừa GlassCard có tiết lưu tần suất chụp nền khi cuộn nhanh
     * trên máy trung bình yếu (~30fps khi cuộn, 60fps khi chuyển tab, 0fps khi đứng yên).
     */
    private class ActiveCircleGlassView(context: Context) : GlassCard(context) {
        private val minBackdropRefreshNs: Long =
            if (DevicePerformanceUtils.isLowOrMidTierDevice(context)) LOW_TIER_REFRESH_NS else HIGH_TIER_REFRESH_NS
        private var lastInvalidateNs: Long = 0L
        private var isDirectUpdate: Boolean = false
        private var trailingScheduled: Boolean = false

        private val trailingRefreshRunnable = Runnable {
            trailingScheduled = false
            invalidateImmediate()
        }

        fun invalidateImmediate() {
            if (trailingScheduled) {
                removeCallbacks(trailingRefreshRunnable)
                trailingScheduled = false
            }
            isDirectUpdate = true
            lastInvalidateNs = System.nanoTime()
            super.invalidate()
            isDirectUpdate = false
        }

        override fun invalidate() {
            if (isDirectUpdate) {
                super.invalidate()
                return
            }
            val now = System.nanoTime()
            if (now - lastInvalidateNs < minBackdropRefreshNs) {
                if (!trailingScheduled) {
                    trailingScheduled = true
                    postDelayed(trailingRefreshRunnable, TRAILING_REFRESH_MS)
                }
                return
            }
            lastInvalidateNs = now
            super.invalidate()
        }

        override fun onDetachedFromWindow() {
            removeCallbacks(trailingRefreshRunnable)
            trailingScheduled = false
            super.onDetachedFromWindow()
        }
    }

    /**
     * Lớp nền kính Union kế thừa trực tiếp GlassCard chuẩn dự án:
     * - API 33+: Dùng GPU AGSL SDF Smooth-Min (setPrimaryShape + setSecondaryShape) cho kính thật.
     * - API 29-32: Cắt Canvas theo Path Figma Bezier rồi vẽ hiệu ứng GlassCard + viền sáng.
     */
    private class UnionMorphGlassView(context: Context) : GlassCard(context) {

        private val primaryRect = RectF()
        private val secondaryRect = RectF()
        private val fallbackUnionPath = Path()
        private val leftCapRect = RectF()
        private val rightCapRect = RectF()
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }

        private val minBackdropRefreshNs: Long =
            if (DevicePerformanceUtils.isLowOrMidTierDevice(context)) LOW_TIER_REFRESH_NS else HIGH_TIER_REFRESH_NS
        private var lastInvalidateNs: Long = 0L
        private var isDirectUpdate: Boolean = false
        private var trailingScheduled: Boolean = false

        private val trailingRefreshRunnable = Runnable {
            trailingScheduled = false
            invalidateImmediate()
        }

        private var bulgeCenterX: Float = -1f
        private var contentInset: Float = 0f

        init {
            // Dùng preset DARK_CLEAR của GlassCard kết hợp chất liệu REGULAR
            // để làm mờ nền sống phía sau mà vẫn giữ độ trong suốt khúc xạ thật
            applyPreset(Preset.DARK_CLEAR)
            material = GlassMaterial.REGULAR
            // Tắt vòng lặp 60fps khi đứng yên; vẫn cập nhật sống qua OnScrollChangedListener & chuyển tab
            enableDynamicBackground = false
            enablePressEffect = false
            enableShadow = false
            cornerRadius = 30f * resources.displayMetrics.density
            rimPaint.strokeWidth = 1.1f * resources.displayMetrics.density
        }

        // Không tiêu thụ touch để View cha (LiquidBottomNavBar) xử lý bấm/kéo tab
        override fun onTouchEvent(event: MotionEvent): Boolean = false

        fun invalidateImmediate() {
            if (trailingScheduled) {
                removeCallbacks(trailingRefreshRunnable)
                trailingScheduled = false
            }
            isDirectUpdate = true
            lastInvalidateNs = System.nanoTime()
            super.invalidate()
            isDirectUpdate = false
        }

        override fun invalidate() {
            if (isDirectUpdate) {
                super.invalidate()
                return
            }
            val now = System.nanoTime()
            if (now - lastInvalidateNs < minBackdropRefreshNs) {
                if (!trailingScheduled) {
                    trailingScheduled = true
                    postDelayed(trailingRefreshRunnable, TRAILING_REFRESH_MS)
                }
                return
            }
            lastInvalidateNs = now
            super.invalidate()
        }

        override fun onDetachedFromWindow() {
            removeCallbacks(trailingRefreshRunnable)
            trailingScheduled = false
            super.onDetachedFromWindow()
        }

        fun updateBulgeCenter(cx: Float, insetPx: Float) {
            bulgeCenterX = cx
            contentInset = insetPx
            syncUnionGeometry()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w > 0 && h > 0) {
                rimPaint.shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    intArrayOf(
                        ContextCompat.getColor(context, R.color.nav_rim_highlight_top),
                        ContextCompat.getColor(context, R.color.nav_rim_highlight_mid),
                        ContextCompat.getColor(context, R.color.nav_rim_highlight_bottom)
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                syncUnionGeometry()
            }
        }

        private fun syncUnionGeometry() {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f || bulgeCenterX < 0f) return

            val contentW = w - contentInset * 2f
            val contentH = h - contentInset * 2f
            val scale = contentH / FIGMA_HEIGHT_DP
            val centerY = h / 2f

            val pillRadius = FIGMA_PILL_RADIUS_DP * scale
            val bulgeRadius = FIGMA_BULGE_RADIUS_DP * scale
            val blendSmoothing = FIGMA_SDF_BLEND_DP * scale

            // 1. Khối chính: Thanh pill ngang (0..250, 14..74, R=30)
            primaryRect.set(
                contentInset,
                centerY - pillRadius,
                contentInset + contentW,
                centerY + pillRadius
            )
            // 2. Khối phụ: Hình tròn phình (cx-44..cx+44, 0..88, R=44)
            secondaryRect.set(
                bulgeCenterX - bulgeRadius,
                centerY - bulgeRadius,
                bulgeCenterX + bulgeRadius,
                centerY + bulgeRadius
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // AGSL GPU Smooth-Min tạo hình Union + khúc xạ + viền phản quang thật trong 1 pass (60fps khi chuyển tab)
                if (trailingScheduled) {
                    removeCallbacks(trailingRefreshRunnable)
                    trailingScheduled = false
                }
                isDirectUpdate = true
                setPrimaryShape(primaryRect, pillRadius)
                setSecondaryShape(secondaryRect, bulgeRadius, blendSmoothing)
                lastInvalidateNs = System.nanoTime()
                isDirectUpdate = false
            } else {
                buildFallbackUnionPath(
                    left = contentInset,
                    right = contentInset + contentW,
                    centerY = centerY,
                    pillRadius = pillRadius,
                    bulgeRadius = bulgeRadius,
                    cx = bulgeCenterX,
                    scale = scale
                )
                invalidateImmediate()
            }
        }

        override fun draw(canvas: Canvas) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU || fallbackUnionPath.isEmpty) {
                super.draw(canvas)
                return
            }

            // Fallback API 29-32: cắt đúng đường bao Union trước khi vẽ lớp kính blur thật
            val saveCount = canvas.save()
            canvas.clipPath(fallbackUnionPath)
            super.draw(canvas)
            canvas.restoreToCount(saveCount)

            // Vẽ viền phản quang mảnh dọc theo đường bao Union
            canvas.drawPath(fallbackUnionPath, rimPaint)
        }

        private fun buildFallbackUnionPath(
            left: Float,
            right: Float,
            centerY: Float,
            pillRadius: Float,
            bulgeRadius: Float,
            cx: Float,
            scale: Float
        ) {
            val topBase = centerY - pillRadius
            val bottomBase = centerY + pillRadius
            val shoulder = FIGMA_SHOULDER_DP * scale

            val cx0 = left + bulgeRadius
            val cx1 = (left + right) / 2f
            val cx2 = right - bulgeRadius

            val leftMorph = if (cx < cx1) ((cx1 - cx) / (cx1 - cx0)).coerceIn(0f, 1f) else 0f
            val rightMorph = if (cx > cx1) ((cx - cx1) / (cx2 - cx1)).coerceIn(0f, 1f) else 0f

            val leftCapCx = (left + pillRadius) + (cx - (left + pillRadius)) * leftMorph
            val leftCapR = pillRadius + (bulgeRadius - pillRadius) * leftMorph
            val rightCapCx = (right - pillRadius) + (cx - (right - pillRadius)) * rightMorph
            val rightCapR = pillRadius + (bulgeRadius - pillRadius) * rightMorph

            val startX = max(leftCapCx, cx - shoulder)
            val endX = min(rightCapCx, cx + shoulder)

            fallbackUnionPath.reset()
            leftCapRect.set(
                leftCapCx - leftCapR,
                centerY - leftCapR,
                leftCapCx + leftCapR,
                centerY + leftCapR
            )
            fallbackUnionPath.arcTo(leftCapRect, 90f, 180f, false)

            // Mép trên trái -> đỉnh phình
            if (startX > leftCapCx + 0.5f) {
                fallbackUnionPath.lineTo(startX, topBase)
                fallbackUnionPath.cubicTo(
                    startX + (cx - startX) * 0.45f, topBase,
                    cx - (cx - startX) * 0.45f, centerY - bulgeRadius,
                    cx, centerY - bulgeRadius
                )
            } else {
                fallbackUnionPath.lineTo(cx, centerY - bulgeRadius)
            }

            // Đỉnh phình -> mép trên phải
            if (endX < rightCapCx - 0.5f) {
                fallbackUnionPath.cubicTo(
                    cx + (endX - cx) * 0.45f, centerY - bulgeRadius,
                    endX - (endX - cx) * 0.45f, topBase,
                    endX, topBase
                )
                fallbackUnionPath.lineTo(rightCapCx, topBase)
            } else {
                fallbackUnionPath.lineTo(rightCapCx, centerY - rightCapR)
            }

            rightCapRect.set(
                rightCapCx - rightCapR,
                centerY - rightCapR,
                rightCapCx + rightCapR,
                centerY + rightCapR
            )
            fallbackUnionPath.arcTo(rightCapRect, 270f, 180f, false)

            // Mép dưới phải -> đáy phình
            if (endX < rightCapCx - 0.5f) {
                fallbackUnionPath.lineTo(endX, bottomBase)
                fallbackUnionPath.cubicTo(
                    endX - (endX - cx) * 0.45f, bottomBase,
                    cx + (endX - cx) * 0.45f, centerY + bulgeRadius,
                    cx, centerY + bulgeRadius
                )
            } else {
                fallbackUnionPath.lineTo(cx, centerY + bulgeRadius)
            }

            // Đáy phình -> mép dưới trái
            if (startX > leftCapCx + 0.5f) {
                fallbackUnionPath.cubicTo(
                    cx - (cx - startX) * 0.45f, centerY + bulgeRadius,
                    startX + (cx - startX) * 0.45f, bottomBase,
                    startX, bottomBase
                )
                fallbackUnionPath.lineTo(leftCapCx, bottomBase)
            } else {
                fallbackUnionPath.lineTo(leftCapCx, centerY + leftCapR)
            }
            fallbackUnionPath.close()
        }
    }

    /** Vầng hào quang cam-đỏ dịu phía sau icon đang chọn */
    private class GlowCircleView(context: Context) : View(context) {
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val centerColor = ContextCompat.getColor(context, R.color.nav_glow_center)
        private val midColor = ContextCompat.getColor(context, R.color.nav_glow_mid)
        private val endColor = ContextCompat.getColor(context, R.color.nav_glow_end)

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w > 0 && h > 0) {
                val r = min(w, h) * 0.46f
                glowPaint.shader = RadialGradient(
                    w / 2f, h / 2f, r,
                    intArrayOf(centerColor, midColor, endColor),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        }

        override fun onDraw(canvas: Canvas) {
            if (width <= 0 || height <= 0) return
            val r = min(width, height) * 0.46f
            canvas.drawCircle(width / 2f, height / 2f, r, glowPaint)
        }
    }

    companion object {
        const val TAB_PLAYLIST = 0
        const val TAB_HOME = 1
        const val TAB_SETTINGS = 2
        private const val TAB_COUNT = 3

        // Tỷ lệ chính xác theo Figma 9:10976 (250dp x 88dp)
        private const val FIGMA_WIDTH_DP = 250f
        private const val FIGMA_HEIGHT_DP = 88f
        private const val FIGMA_PILL_RADIUS_DP = 30f
        private const val FIGMA_BULGE_RADIUS_DP = 44f
        private const val FIGMA_SHOULDER_DP = 40.88f
        private const val FIGMA_SDF_BLEND_DP = 7.0f
        private const val FIGMA_TAB0_CX = 44f
        private const val FIGMA_TAB1_CX = 125f
        private const val FIGMA_TAB2_CX = 206f

        private const val INSET_DP = 2f
        private const val ACTIVE_CIRCLE_DP = 72f
        private const val ACTIVE_ICON_DP = 38f
        private const val INACTIVE_ICON_DP = 30f
        private const val ACTIVE_ICON_GLOW_BLUR_DP = 10f

        private const val SLIDE_DURATION_MS = 340L
        private const val LOW_TIER_REFRESH_NS = 32_000_000L
        private const val HIGH_TIER_REFRESH_NS = 16_000_000L
        private const val TRAILING_REFRESH_MS = 36L
        private val SMOOTH_INTERPOLATOR = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    }
}


