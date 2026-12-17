package com.luxysiv.puretube.ui.player

import android.content.Context
import android.content.res.ColorStateList
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import com.luxysiv.puretube.R
import com.luxysiv.puretube.ui.views.dp
import kotlin.math.abs

/**
 * Thẻ cài đặt nổi, dùng chung cho chế độ nhúng lẫn toàn màn hình.
 *
 * Khác với BottomSheetDialog của bình luận/mô tả: thẻ này bo cả bốn góc, nổi ở
 * giữa màn hình và có tay nắm ở đầu để kéo xuống ẩn (chạm nhẹ cũng ẩn). Nó là
 * View thường nằm trong cửa sổ player, tách hoàn toàn khỏi thanh playlist
 * fullscreen [PlayerFullscreenPanelView].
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

    /** Nơi [PlayerNativeView] dựng các hàng cài đặt. */
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(20f), context.dp(4f), context.dp(20f), context.dp(12f))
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

    private val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.bg_player_settings_card)
        elevation = context.dp(16f).toFloat()
        isClickable = true
        clipToOutline = true
    }

    /** Tay nắm bo tròn: kéo xuống mới ẩn, chạm nhẹ thì cũng ẩn. */
    private val dragHandle = object : LinearLayout(context) {
        private var startY = 0f
        private var dragging = false
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

        init {
            id = R.id.player_settings_drag_handle
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            contentDescription = context.getString(R.string.player_settings_drag_hint)
            setPadding(context.dp(12f), context.dp(10f), context.dp(12f), context.dp(6f))
            setOnClickListener { requestDismiss() }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.y
                    dragging = false
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && abs(event.y - startY) > touchSlop) dragging = true
                    if (dragging) {
                        val dy = (event.y - startY).coerceAtLeast(0f)
                        card.translationY = dy
                        scrim.alpha = (BaseScrimAlpha * (1f - dy / dismissDistance())).coerceIn(0f, BaseScrimAlpha)
                    }
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    val dy = (event.y - startY).coerceAtLeast(0f)
                    if (dragging && dy >= dismissDistance()) {
                        requestDismiss()
                    } else {
                        restorePosition()
                        if (!dragging) performClick()
                    }
                    dragging = false
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    restorePosition()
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
        dragHandle.addView(
            ImageView(context).apply {
                setImageResource(R.drawable.ic_expand_more)
                ImageViewCompat.setImageTintList(
                    this,
                    ColorStateList.valueOf(ContextCompat.getColor(context, R.color.pure_on_surface_variant))
                )
                contentDescription = null
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LinearLayout.LayoutParams(context.dp(20f), context.dp(20f)).apply {
                marginStart = context.dp(8f)
            }
        )
        card.addView(
            dragHandle,
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )

        card.addView(
            TextView(context).apply {
                text = context.getString(R.string.player_settings)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
            },
            LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = context.dp(20f)
                rightMargin = context.dp(20f)
                bottomMargin = context.dp(8f)
            }
        )

        card.addView(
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

        card.addView(
            scroll,
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
        addView(card, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        updateSize()
    }

    /** Đang hiện (hoặc đang trượt đi thì coi như đã ẩn để không mở chồng). */
    val isShowing: Boolean get() = visibility == View.VISIBLE && !dismissing

    private var dismissing = false

    /** Tính lại kích thước khi xoay màn hình hoặc đổi chế độ hiển thị. */
    fun updateSize() {
        val metrics = resources.displayMetrics
        val margin = context.dp(16f).toInt()
        val width = (metrics.widthPixels - margin * 2)
            .coerceAtMost(context.dp(400f).toInt())
            .coerceAtLeast(1)
        scroll.maxHeightPx = (metrics.heightPixels * 0.82f).toInt()
            .coerceAtLeast(context.dp(200f).toInt())
        (card.layoutParams as LayoutParams).apply {
            this.width = width
            this.height = LayoutParams.WRAP_CONTENT
            gravity = Gravity.CENTER
            card.layoutParams = this
        }
    }

    fun show() {
        updateSize()
        dismissing = false
        visibility = View.VISIBLE
        card.animate().cancel()
        scrim.animate().cancel()
        card.translationY = context.dp(24f).toFloat()
        card.alpha = 0.9f
        scrim.alpha = 0f
        scrim.animate().alpha(BaseScrimAlpha).setDuration(motionDuration(180L)).start()
        card.animate().translationY(0f).alpha(1f)
            .setDuration(motionDuration(220L)).start()
    }

    /** Ẩn thẻ. [notify] dùng khi người dùng tự ẩn để báo HUD cập nhật trạng thái. */
    fun hide(immediate: Boolean = false, notify: Boolean = false) {
        if (!isShowing) {
            if (notify && !dismissing) onDismiss?.invoke()
            return
        }
        card.animate().cancel()
        scrim.animate().cancel()
        if (immediate) {
            finishHide()
            if (notify) onDismiss?.invoke()
        } else {
            dismissing = true
            scrim.animate().alpha(0f).setDuration(motionDuration(160L)).start()
            card.animate()
                .translationY((card.height + context.dp(24f)).toFloat())
                .alpha(0f)
                .setDuration(motionDuration(200L))
                .withEndAction {
                    finishHide()
                    if (notify) onDismiss?.invoke()
                }
                .start()
        }
    }

    private fun requestDismiss() = hide(immediate = false, notify = true)

    private fun finishHide() {
        dismissing = false
        visibility = View.GONE
        card.translationY = 0f
        card.alpha = 1f
        scrim.alpha = 0f
    }

    private fun restorePosition() {
        card.animate().cancel()
        scrim.animate().cancel()
        card.animate().translationY(0f).setDuration(motionDuration(160L)).start()
        scrim.animate().alpha(BaseScrimAlpha).setDuration(motionDuration(160L)).start()
    }

    private fun dismissDistance(): Float {
        val height = card.height.takeIf { it > 0 } ?: context.dp(240f)
        return (height * 0.3f).coerceIn(context.dp(72f).toFloat(), context.dp(150f).toFloat())
    }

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
