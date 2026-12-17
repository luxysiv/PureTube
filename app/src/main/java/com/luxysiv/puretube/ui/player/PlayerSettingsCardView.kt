package com.luxysiv.puretube.ui.player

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
import kotlin.math.abs

/**
 * Thẻ nổi dùng cho mọi bước của cài đặt trình phát: danh sách cài đặt chính,
 * chọn chất lượng/tốc độ/phụ đề đều thế nội dung vào cùng một thẻ này.
 *
 * Thẻ bo cả bốn góc, tự co giãn theo nội dung (có scroll khi quá cao), có tay
 * nắm để kéo xuống ẩn. Kéo/ẩn thì thẻ thu nhỏ dần về chính cạnh dưới của nó rồi
 * biến mất — không dùng mũi tên. View thường này nằm trong cửa sổ player, tách
 * hoàn toàn khỏi thanh playlist fullscreen [PlayerFullscreenPanelView].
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
        // clipToOutline khi thẻ đang scale khiến outline bo góc được tính lại
        // mỗi frame — bỏ đi để chuyển động mượt hơn.
        clipToOutline = false
        pivotX = (context.dp(200f) / 2f).toFloat()
    }

    private val titleView = TextView(context).apply {
        id = R.id.player_settings_title
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
    }

    /**
     * Tay nắm bo tròn, không có mũi tên. Kéo xuống thì card co dần từ đỉnh về
     * phía chân — chân card đứng yên, đỉnh đi xuống theo đúng quãng ngón tay.
     */
    private val dragHandle = object : LinearLayout(context) {
        // Dùng rawY: tọa độ màn hình không đổi khi card scale, còn event.y thì
        // bị đổi theo ma trận view -> vừa co vừa giật.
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
                    startY = event.rawY
                    dragging = false
                    card.animate().cancel()
                    scrim.animate().cancel()
                    // Pivot ở chân card: scaleY làm đỉnh đi xuống, chân đứng yên.
                    card.pivotY = cardHeight().toFloat()
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && abs(event.rawY - startY) > touchSlop) dragging = true
                    if (dragging) {
                        val dy = (event.rawY - startY).coerceAtLeast(0f)
                        card.scaleY = (1f - dy / cardHeight()).coerceIn(0f, 1f)
                    }
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    val dy = (event.rawY - startY).coerceAtLeast(0f)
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
        card.addView(
            dragHandle,
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )

        card.addView(
            titleView,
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

    /** Đổi tiêu đề và toàn bộ nội dung của cùng một thẻ. */
    fun setContent(title: String, build: (LinearLayout) -> Unit) {
        titleView.text = title
        content.removeAllViews()
        build(content)
    }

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
        card.pivotX = width / 2f
    }

    fun show() {
        updateSize()
        dismissing = false
        visibility = View.VISIBLE
        card.animate().cancel()
        scrim.animate().cancel()
        card.post { card.pivotY = card.height.toFloat() }
        card.scaleY = 0.92f
        card.alpha = 0f
        scrim.alpha = 0f
        scrim.animate().alpha(BaseScrimAlpha).setDuration(motionDuration(180L)).start()
        // Hiện lên cũng mở từ chân card, nhất quán với cử chỉ kéo xuống.
        card.animate().scaleY(1f).alpha(1f)
            .setDuration(motionDuration(220L))
            .setInterpolator(DecelerateInterpolator())
            .start()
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
            scrim.animate().alpha(0f)
                .setDuration(motionDuration(200L))
                .setInterpolator(DecelerateInterpolator())
                .start()
            // Tiếp tục co từ chân card theo quãng đã kéo cho tới khi scaleY = 0.
            card.pivotY = cardHeight().toFloat()
            val remaining = (260L * card.scaleY).toLong().coerceAtLeast(80L)
            card.animate()
                .scaleY(0f)
                .alpha(0f)
                .setDuration(motionDuration(remaining))
                .setInterpolator(DecelerateInterpolator())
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
        card.scaleX = 1f
        card.scaleY = 1f
        scrim.alpha = 0f
    }

    private fun restorePosition() {
        card.animate().cancel()
        scrim.animate().cancel()
        // Bỏ tay trước ngưỡng: card bật lại đúng chiều cao cũ, chân vẫn đứng yên.
        card.animate().scaleY(1f).alpha(1f)
            .setDuration(motionDuration(220L))
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun cardHeight(): Int = card.height.takeIf { it > 0 } ?: context.dp(240f)

    private fun dismissDistance(): Float =
        (cardHeight() * 0.35f).coerceIn(context.dp(64f).toFloat(), context.dp(160f).toFloat())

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
