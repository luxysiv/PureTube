package com.luxysiv.puretube.ui.player

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.luxysiv.puretube.R
import com.luxysiv.puretube.ui.design.PureDesign
import com.luxysiv.puretube.ui.views.dp

/**
 * Thẻ nổi dùng cho mọi bước của cài đặt trình phát: danh sách cài đặt chính,
 * chọn chất lượng/tốc độ/phụ đề đều thế nội dung vào cùng một thẻ này.
 *
 * Neo phải/dưới đúng `.ytp-delhi-modern .ytp-settings-menu` (`right 12px`,
 * `bottom 72px + 6px`), bo 12px, nền tối mờ `rgba(0,0,0,.6)`, nội dung tối đa
 * 250px và hàng 48px. Có tay nắm để kéo xuống ẩn: kéo xuống thì đỉnh thẻ trượt
 * xuống, chân đứng yên; nội dung không bị nén mà chỉ bị che bớt từ phía trên.
 */
class PlayerSettingsCardView(context: Context) : FrameLayout(context) {

    /** Được gọi sau khi thẻ đã ẩn xong, để HUD biết có thể tự ẩn điều khiển lại. */
    var onDismiss: (() -> Unit)? = null

    private var compact = false
    private var mobileVariant = false
    private var rightInsetPx = 0
    private var bottomInsetPx = 0

    private val scrim = View(context).apply {
        setBackgroundColor(ContextCompat.getColor(context, R.color.pure_player_scrim_panel))
        alpha = 0f
        isClickable = true
        setOnClickListener { requestDismiss() }
    }

    /** Nơi [PlayerNativeView] dựng nội dung (danh sách hoặc lựa chọn chi tiết). */
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        // `.ytp-delhi-modern .ytp-settings-menu .ytp-panel-menu { padding: 8px }`
        val pad = context.dp(PureDesign.Player.settingsPopupPadding.toFloat())
        setPadding(pad, context.dp(4f), pad, pad)
    }

    private val scroll = MaxHeightScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        clipToPadding = false
        addView(
            content,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )
    }

    /**
     * Vỏ card bo góc; chiều cao bị thay đổi khi kéo để "thu nhỏ" từ đỉnh.
     * Nội dung bên trong được neo đáy để không bị nén, chỉ bị che từ trên.
     */
    private val card = FrameLayout(context).apply {
        setBackgroundResource(R.drawable.bg_player_settings_card)
        elevation = context.dp(16f).toFloat()
        isClickable = true
        clipToOutline = false
        clipChildren = true
        clipToPadding = true
    }

    private val cardBody = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
    }

    private val titleView = TextView(context).apply {
        id = R.id.player_settings_title
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(ContextCompat.getColor(context, R.color.pure_player_on_scrim))
    }

    /**
     * Tay nắm bo tròn. Kéo xuống thì card thu nhỏ theo chiều kéo: đỉnh trượt
     * xuống, chân đứng yên. Nội dung không nén (neo đáy, chỉ bị clip từ trên).
     */
    private val dragHandle = object : LinearLayout(context) {
        // Dùng rawY: tọa độ màn hình ổn định khi card đang đổi kích thước.
        private var startY = 0f
        private var dragging = false
        private var fullHeight = 0
        private var baseWidth = 0
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

        init {
            id = R.id.player_settings_drag_handle
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            contentDescription = context.getString(R.string.player_settings_drag_hint)
            setPadding(context.dp(12f), context.dp(6f), context.dp(12f), context.dp(4f))
            setOnClickListener { requestDismiss() }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.rawY
                    dragging = false
                    cancelHeightAnimation()
                    scrim.animate().cancel()
                    fullHeight = card.height.takeIf { it > 0 } ?: context.dp(240f)
                    baseWidth = card.width.takeIf { it > 0 } ?: cardMeasuredWidth()
                    // Khóa layout để tự điều khiển chiều cao (chân đứng yên).
                    applyCardBounds(baseWidth, fullHeight)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - startY).coerceAtLeast(0f)
                    if (!dragging && dy > touchSlop) dragging = true
                    if (dragging) {
                        val collapsed = dy.toInt().coerceIn(0, fullHeight - 1)
                        val newHeight = (fullHeight - collapsed).coerceAtLeast(1)
                        applyCardBounds(baseWidth, newHeight)
                        val fade = (collapsed.toFloat() / dismissFadeDistance()).coerceIn(0f, 1f)
                        scrim.alpha = (BaseScrimAlpha * (1f - fade)).coerceIn(0f, BaseScrimAlpha)
                    }
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    val dy = (event.rawY - startY).coerceAtLeast(0f)
                    if (dragging && dy >= dismissDistance(fullHeight)) {
                        requestDismiss(fromCollapse = dy)
                    } else {
                        restorePosition(fullHeight, baseWidth)
                        if (!dragging) performClick()
                    }
                    dragging = false
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    restorePosition(fullHeight, baseWidth)
                    dragging = false
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    private inner class MaxHeightScrollView(context: Context) : ScrollView(context) {
        var maxHeightPx = Int.MAX_VALUE

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val available = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                maxHeightPx
            } else {
                minOf(MeasureSpec.getSize(heightMeasureSpec), maxHeightPx)
            }
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST))
        }
    }

    init {
        id = R.id.player_settings_card
        visibility = View.GONE
        addView(scrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        dragHandle.addView(
            View(context).apply { alpha = 0f },
            LinearLayout.LayoutParams(0, 1, 1f)
        )
        dragHandle.addView(
            View(context).apply {
                setBackgroundColor(ContextCompat.getColor(context, R.color.pure_player_on_scrim_tertiary))
            },
            LinearLayout.LayoutParams(context.dp(36f), context.dp(4f))
        )
        dragHandle.addView(
            View(context).apply { alpha = 0f },
            LinearLayout.LayoutParams(0, 1, 1f)
        )
        cardBody.addView(
            dragHandle,
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )

        cardBody.addView(
            titleView,
            LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT
            ).apply {
                val pad = context.dp(PureDesign.Player.settingsPopupPadding.toFloat())
                leftMargin = pad
                rightMargin = pad
                bottomMargin = pad
            }
        )

        cardBody.addView(
            View(context).apply {
                setBackgroundColor(ContextCompat.getColor(context, R.color.pure_player_on_scrim_tertiary))
                alpha = 0.35f
            },
            LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT,
                context.dp(1f)
            ).apply {
                leftMargin = context.dp(20f)
                rightMargin = context.dp(20f)
            }
        )

        cardBody.addView(
            scroll,
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )

        // Neo đáy: khi card bị thu nhỏ từ đỉnh, nội dung giữ nguyên kích thước
        // và trượt/ẩn từ phía trên (không bị nén).
        card.addView(
            cardBody,
            FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )
        addView(
            card,
            LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT,
                cardGravity()
            )
        )
        updateSize()
    }

    /** Đang hiện (hoặc đang trượt đi thì coi như đã ẩn để không mở chồng). */
    val isShowing: Boolean get() = visibility == View.VISIBLE && !dismissing

    private var dismissing = false

    /** Đổi tiêu đề và toàn bộ nội dung của cùng một thẻ. */
    fun setContent(title: String, build: (LinearLayout) -> Unit) {
        titleView.text = title
        content.removeAllViews()
        build(content)
    }

    /** Đổi chế độ HUD (full 72dp / compact 64dp) để neo menu sát thanh tua. */
    fun setCompactMode(value: Boolean) {
        if (compact == value) return
        compact = value
        updateSize()
    }

    /**
     * HUD mobile có dải dưới `bottom 30px; height 44px` thay cho chrome 72dp
     * của PC Delhi: đẩy chân menu lên trên dải time/fullscreen.
     */
    fun setMobileVariant(value: Boolean) {
        if (mobileVariant == value) return
        mobileVariant = value
        updateSize()
    }

    /** Inset hệ thống của HUD, để menu không đè lên gesture/cutout. */
    fun setHudInsets(right: Int, bottom: Int) {
        if (rightInsetPx == right && bottomInsetPx == bottom) return
        rightInsetPx = right
        bottomInsetPx = bottom
        updateSize()
    }

    private fun cardGravity(): Int = Gravity.BOTTOM or Gravity.END

    private fun menuRightMargin(): Int =
        rightInsetPx + context.dp(PureDesign.Player.settingsMenuRight.toFloat())

    private fun menuBottomMargin(): Int {
        val p = PureDesign.Player
        if (mobileVariant) {
            return bottomInsetPx + context.dp(
                (p.mobileBottomInset + p.mobileBottomHeight + PureDesign.Space.sm).toFloat()
            )
        }
        val chrome = if (compact) p.chromeBottomCompact else p.chromeBottomFull
        return bottomInsetPx + context.dp((chrome + p.progressHeight).toFloat())
    }

    /** Tính lại kích thước khi xoay màn hình hoặc đổi chế độ hiển thị. */
    fun updateSize() {
        val width = cardMeasuredWidth()
        val hostHeight = (parent as? View)?.height?.takeIf { it > 0 }
            ?: resources.displayMetrics.heightPixels
        scroll.maxHeightPx = (hostHeight - menuBottomMargin() - context.dp(8f))
            .coerceAtLeast(context.dp(120f))
        (card.layoutParams as LayoutParams).apply {
            this.width = width
            this.height = LayoutParams.WRAP_CONTENT
            gravity = cardGravity()
            topMargin = 0
            leftMargin = 0
            rightMargin = menuRightMargin()
            bottomMargin = menuBottomMargin()
            card.layoutParams = this
        }
    }

    fun show() {
        updateSize()
        resetCardLayout()
        dismissing = false
        visibility = View.VISIBLE
        cancelHeightAnimation()
        scrim.animate().cancel()
        card.alpha = 0f
        scrim.alpha = 0f
        scrim.animate().alpha(BaseScrimAlpha).setDuration(motionDuration(180L)).start()
        // Hiện lên: lộ dần từ trên xuống, chân card đứng yên.
        card.post {
            if (visibility != View.VISIBLE) return@post
            val fullHeight = card.height.takeIf { it > 0 } ?: run { card.alpha = 1f; return@post }
            val baseWidth = card.width.takeIf { it > 0 } ?: cardMeasuredWidth()
            val startHeight = (fullHeight * 0.15f).toInt().coerceAtLeast(1)
            applyCardBounds(baseWidth, startHeight)
            card.alpha = 1f
            animateCardHeight(fullHeight, baseWidth, motionDuration(220L)) {
                // Trả về layout tự nhiên để nội dung mới có thể tự đo chiều cao.
                if (!dismissing && isShowing) resetCardLayout()
            }
        }
    }

    /** Ẩn thẻ. [notify] dùng khi người dùng tự ẩn để báo HUD cập nhật trạng thái. */
    fun hide(immediate: Boolean = false, notify: Boolean = false, fromCollapse: Float = 0f) {
        if (!isShowing) {
            if (notify && !dismissing) onDismiss?.invoke()
            return
        }
        cancelHeightAnimation()
        scrim.animate().cancel()
        if (immediate) {
            finishHide()
            if (notify) onDismiss?.invoke()
        } else {
            dismissing = true
            val currentHeight = card.height.takeIf { it > 0 } ?: context.dp(240f)
            val baseWidth = card.width.takeIf { it > 0 } ?: cardMeasuredWidth()
            applyCardBounds(baseWidth, currentHeight)
            scrim.animate().alpha(0f)
                .setDuration(motionDuration(200L))
                .setInterpolator(DecelerateInterpolator())
                .start()
            animateCardHeight(1, baseWidth, motionDuration(200L)) {
                finishHide()
                if (notify) onDismiss?.invoke()
            }
        }
    }

    private fun requestDismiss(fromCollapse: Float = 0f) =
        hide(immediate = false, notify = true, fromCollapse = fromCollapse)

    private fun finishHide() {
        dismissing = false
        visibility = View.GONE
        card.translationY = 0f
        card.alpha = 1f
        card.scaleX = 1f
        card.scaleY = 1f
        scrim.alpha = 0f
        resetCardLayout()
    }

    private fun restorePosition(fullHeight: Int, baseWidth: Int) {
        cancelHeightAnimation()
        scrim.animate().cancel()
        if (fullHeight <= 0) {
            resetCardLayout()
            return
        }
        animateCardHeight(fullHeight, baseWidth, motionDuration(220L)) {
            if (!dismissing && isShowing) resetCardLayout()
        }
        scrim.animate().alpha(BaseScrimAlpha)
            .setDuration(motionDuration(180L))
            .start()
    }

    /** Neo phải/dưới: thu nhỏ chiều cao làm đỉnh trượt xuống, chân đứng yên. */
    private fun applyCardBounds(width: Int, height: Int) {
        (card.layoutParams as LayoutParams).apply {
            this.width = width
            this.height = height.coerceAtLeast(1)
            gravity = cardGravity()
            topMargin = 0
            leftMargin = 0
            rightMargin = menuRightMargin()
            bottomMargin = menuBottomMargin()
            card.layoutParams = this
        }
    }

    private fun resetCardLayout() {
        cancelHeightAnimation()
        (card.layoutParams as LayoutParams).apply {
            width = cardMeasuredWidth()
            height = LayoutParams.WRAP_CONTENT
            gravity = cardGravity()
            topMargin = 0
            leftMargin = 0
            rightMargin = menuRightMargin()
            bottomMargin = menuBottomMargin()
            card.layoutParams = this
        }
        card.alpha = 1f
        card.translationY = 0f
        scroll.scrollTo(0, 0)
    }

    private fun animateCardHeight(
        targetHeight: Int,
        baseWidth: Int,
        duration: Long,
        endAction: (() -> Unit)? = null
    ) {
        cancelHeightAnimation()
        val startHeight = card.height.takeIf { it > 0 } ?: targetHeight
        if (duration <= 0L) {
            applyCardBounds(baseWidth, targetHeight.coerceAtLeast(1))
            endAction?.invoke()
            return
        }
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedFraction
                val h = (startHeight + (targetHeight - startHeight) * t).toInt().coerceAtLeast(1)
                applyCardBounds(baseWidth, h)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (card.getTag(R.id.player_settings_drag_handle) === this) {
                        card.setTag(R.id.player_settings_drag_handle, null)
                    }
                    endAction?.invoke()
                }

                override fun onAnimationCancel(animation: Animator) {
                    if (card.getTag(R.id.player_settings_drag_handle) === this) {
                        card.setTag(R.id.player_settings_drag_handle, null)
                    }
                }
            })
        }
        card.setTag(R.id.player_settings_drag_handle, animator)
        animator.start()
    }

    private fun cancelHeightAnimation() {
        (card.getTag(R.id.player_settings_drag_handle) as? ValueAnimator)?.cancel()
        card.setTag(R.id.player_settings_drag_handle, null)
        card.animate().cancel()
    }

    private fun cardMeasuredWidth(): Int {
        val p = PureDesign.Player
        val right = menuRightMargin()
        val maxWidth = context.dp(p.settingsMenuWidth.toFloat())
        val hostWidth = (parent as? View)?.width?.takeIf { it > 0 }
            ?: resources.displayMetrics.widthPixels
        return (hostWidth - right - context.dp(12f))
            .coerceAtMost(maxWidth)
            .coerceAtLeast(1)
    }

    private fun cardHeight(): Int = card.height.takeIf { it > 0 } ?: context.dp(240f)

    private fun dismissDistance(fullHeight: Int = cardHeight()): Float =
        (fullHeight * 0.28f).coerceIn(context.dp(56f).toFloat(), context.dp(140f).toFloat())

    private fun dismissFadeDistance(): Float = (cardHeight() * 0.45f).coerceAtLeast(context.dp(96f).toFloat())

    private fun motionDuration(baseMs: Long): Long {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        return if (scale <= 0f) 0L else (baseMs * scale).toLong()
    }

    private companion object {
        // YouTube không có màn mờ toàn màn hình khi mở menu cài đặt; chỉ giữ
        // lớp nền mỏng để vẫn bấm ngoài để đóng được.
        const val BaseScrimAlpha = 0.18f
    }
}
