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
import com.luxysiv.puretube.ui.views.dp

/**
 * Thẻ nổi dùng cho mọi bước của cài đặt trình phát: danh sách cài đặt chính,
 * chọn chất lượng/tốc độ/phụ đề đều thế nội dung vào cùng một thẻ này.
 *
 * Thẻ bo cả bốn góc, tự co giãn theo nội dung (có scroll khi quá cao), có tay
 * nắm để kéo xuống ẩn. Kéo xuống thì đỉnh thẻ trượt xuống, chân đứng yên; nội
 * dung không bị nén mà chỉ bị che bớt từ phía trên.
 */
class PlayerSettingsCardView(context: Context) : FrameLayout(context) {

    /** Được gọi sau khi thẻ đã ẩn xong, để HUD biết có thể tự ẩn điều khiển lại. */
    var onDismiss: (() -> Unit)? = null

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
        setPadding(context.dp(8f), context.dp(4f), context.dp(8f), context.dp(8f))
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
        setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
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
        private var baseTop = 0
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
                    baseTop = card.top
                    baseWidth = card.width.takeIf { it > 0 } ?: cardMeasuredWidth()
                    // Khóa layout để tự điều khiển top/height (chân đứng yên).
                    applyCardBounds(baseWidth, fullHeight, baseTop)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - startY).coerceAtLeast(0f)
                    if (!dragging && dy > touchSlop) dragging = true
                    if (dragging) {
                        val collapsed = dy.toInt().coerceIn(0, fullHeight - 1)
                        val newHeight = (fullHeight - collapsed).coerceAtLeast(1)
                        applyCardBounds(baseWidth, newHeight, baseTop + collapsed)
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
                        restorePosition(fullHeight, baseTop, baseWidth)
                        if (!dragging) performClick()
                    }
                    dragging = false
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    restorePosition(fullHeight, baseTop, baseWidth)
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
            View(context).apply { setBackgroundResource(R.drawable.bg_sheet_handle) },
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
                leftMargin = context.dp(8f)
                rightMargin = context.dp(8f)
                bottomMargin = context.dp(8f)
            }
        )

        cardBody.addView(
            View(context).apply {
                setBackgroundColor(ContextCompat.getColor(context, R.color.pure_outline_variant))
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
        addView(card, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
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

    /** Tính lại kích thước khi xoay màn hình hoặc đổi chế độ hiển thị. */
    fun updateSize() {
        val metrics = resources.displayMetrics
        val margin = context.dp(16f)
        val width = (metrics.widthPixels - margin * 2)
            .coerceAtMost(context.dp(400f))
            .coerceAtLeast(1)
        scroll.maxHeightPx = (metrics.heightPixels * 0.82f).toInt()
            .coerceAtLeast(context.dp(200f))
        (card.layoutParams as LayoutParams).apply {
            this.width = width
            this.height = LayoutParams.WRAP_CONTENT
            gravity = Gravity.CENTER
            topMargin = 0
            leftMargin = 0
            rightMargin = 0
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
            val baseTop = card.top
            val baseWidth = card.width.takeIf { it > 0 } ?: cardMeasuredWidth()
            val startHeight = (fullHeight * 0.15f).toInt().coerceAtLeast(1)
            applyCardBounds(baseWidth, startHeight, baseTop + (fullHeight - startHeight))
            card.alpha = 1f
            animateCardHeight(fullHeight, baseTop, baseWidth, motionDuration(220L)) {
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
            val currentTop = card.top
            val baseTop = if (isLaidOutFixed()) baseTopFixed() else currentTop
            val baseWidth = card.width.takeIf { it > 0 } ?: cardMeasuredWidth()
            applyCardBounds(baseWidth, currentHeight, currentTop)
            scrim.animate().alpha(0f)
                .setDuration(motionDuration(200L))
                .setInterpolator(DecelerateInterpolator())
                .start()
            animateCardHeight(1, baseTop, baseWidth, motionDuration(200L)) {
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

    private fun restorePosition(fullHeight: Int, baseTop: Int, baseWidth: Int) {
        cancelHeightAnimation()
        scrim.animate().cancel()
        if (fullHeight <= 0) {
            resetCardLayout()
            return
        }
        animateCardHeight(fullHeight, baseTop, baseWidth, motionDuration(220L)) {
            if (!dismissing && isShowing) resetCardLayout()
        }
        scrim.animate().alpha(BaseScrimAlpha)
            .setDuration(motionDuration(180L))
            .start()
    }

    /** Cố định card theo top/height để thu nhỏ từ đỉnh mà không nén nội dung. */
    private fun applyCardBounds(width: Int, height: Int, topMargin: Int) {
        (card.layoutParams as LayoutParams).apply {
            this.width = width
            this.height = height.coerceAtLeast(1)
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            this.topMargin = topMargin
            leftMargin = 0
            rightMargin = 0
            card.layoutParams = this
        }
    }

    private fun resetCardLayout() {
        cancelHeightAnimation()
        (card.layoutParams as LayoutParams).apply {
            width = cardMeasuredWidth()
            height = LayoutParams.WRAP_CONTENT
            gravity = Gravity.CENTER
            topMargin = 0
            leftMargin = 0
            rightMargin = 0
            card.layoutParams = this
        }
        card.alpha = 1f
        card.translationY = 0f
        scroll.scrollTo(0, 0)
    }

    private fun animateCardHeight(
        targetHeight: Int,
        baseTop: Int,
        baseWidth: Int,
        duration: Long,
        endAction: (() -> Unit)? = null
    ) {
        cancelHeightAnimation()
        val startHeight = card.height.takeIf { it > 0 } ?: targetHeight
        val startTop = card.top
        val fullBottom = baseTop + (startTop - baseTop + startHeight)
        val endTop = fullBottom - targetHeight
        if (duration <= 0L) {
            applyCardBounds(baseWidth, targetHeight.coerceAtLeast(1), endTop)
            endAction?.invoke()
            return
        }
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedFraction
                val h = (startHeight + (targetHeight - startHeight) * t).toInt().coerceAtLeast(1)
                val top = (startTop + (endTop - startTop) * t).toInt()
                applyCardBounds(baseWidth, h, top)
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
        val metrics = resources.displayMetrics
        val margin = context.dp(16f)
        return (metrics.widthPixels - margin * 2)
            .coerceAtMost(context.dp(400f))
            .coerceAtLeast(1)
    }

    private fun isLaidOutFixed(): Boolean =
        (card.layoutParams as LayoutParams).gravity == (Gravity.TOP or Gravity.CENTER_HORIZONTAL) &&
            (card.layoutParams as LayoutParams).height != LayoutParams.WRAP_CONTENT

    private fun baseTopFixed(): Int = (card.layoutParams as LayoutParams).topMargin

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
        const val BaseScrimAlpha = 0.56f
    }
}
