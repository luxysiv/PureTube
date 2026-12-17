package com.luxysiv.puretube.ui.player

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import com.luxysiv.puretube.R
import com.luxysiv.puretube.ui.views.dp

/**
 * Thanh playlist riêng của trình phát toàn màn hình. Cài đặt không dùng view
 * này mà dùng [PlayerSettingsCardView] — hai lớp tách biệt hoàn toàn.
 *
 * - Landscape: thanh nổi bên phải, có scrim mờ phía sau.
 * - Portrait: thanh nằm sát đáy màn hình, nền trong suốt để lộ khung hình,
 *   nội dung cuộn ngang; scrim chỉ còn dùng để bắt thao tác chạm bên ngoài.
 *
 * Đây là View thường nằm trong cửa sổ player, KHÔNG phải BottomSheetDialog.
 */
class PlayerFullscreenPanelView(context: Context) : FrameLayout(context) {

    var onDismiss: (() -> Unit)? = null

    private val scrim = View(context).apply {
        setBackgroundColor(ContextCompat.getColor(context, R.color.pure_player_scrim_panel))
        alpha = 0.72f
        isClickable = true
        setOnClickListener { onDismiss?.invoke() }
    }

    private val titleView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    private val subtitleView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface_variant))
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        visibility = View.GONE
    }

    private val divider = View(context).apply {
        setBackgroundColor(ContextCompat.getColor(context, R.color.pure_outline_variant))
    }

    private val closeButton = ImageButton(context).apply {
        setImageResource(R.drawable.ic_close)
        contentDescription = context.getString(R.string.player_close)
        background = ContextCompat.getDrawable(context, R.drawable.bg_player_panel_close)
        layoutParams = LinearLayout.LayoutParams(context.dp(48f), context.dp(48f))
        setPadding(context.dp(12f), context.dp(12f), context.dp(12f), context.dp(12f))
        setOnClickListener { onDismiss?.invoke() }
    }

    private val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.bg_player_fullscreen_panel)
        elevation = context.dp(16f).toFloat()
        isClickable = true
        clipToOutline = true
    }

    private val header = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(
            context.dp(20f).toInt(),
            context.dp(16f).toInt(),
            context.dp(12f).toInt(),
            context.dp(12f).toInt()
        )
    }

    /** Nơi [PlayerNativeView] dựng nội dung cài đặt hoặc danh sách phát. */
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(20f).toInt(), 0, context.dp(20f).toInt(), context.dp(12f).toInt())
    }

    private var collapsedX = 0f
    private var collapsedY = 0f

    private var queueStrip = false
    private var queueStripContentHeight = 0

    private val isPortrait: Boolean
        get() = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    init {
        visibility = View.GONE
        addView(scrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val titleColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleColumn.addView(
            titleView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        titleColumn.addView(
            subtitleView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(2f).toInt()
            }
        )
        header.addView(
            titleColumn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(
            closeButton,
            LinearLayout.LayoutParams(context.dp(48f), context.dp(48f))
        )
        panel.addView(
            header,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        panel.addView(
            divider,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dp(1f).toInt()).apply {
                marginStart = context.dp(20f).toInt()
                marginEnd = context.dp(20f).toInt()
                bottomMargin = context.dp(8f).toInt()
            }
        )
        panel.addView(
            ScrollView(context).apply {
                addView(
                    content,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                )
                isFillViewport = false
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                clipToPadding = false
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        addView(panel, LayoutParams(context.dp(380f).toInt(), LayoutParams.MATCH_PARENT, Gravity.END))
        updateWidth()
    }

    val isShowing: Boolean get() = visibility == View.VISIBLE

    private fun motionDuration(baseMs: Long): Long {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        return if (scale <= 0f) 0L else (baseMs * scale).toLong()
    }

    /** Chế độ thanh playlist: một hàng thumbnail trong suốt thay cho HUD controls. */
    fun setPanelMode(isQueueStrip: Boolean, contentHeightPx: Int = 0) {
        queueStrip = isQueueStrip
        queueStripContentHeight = contentHeightPx.coerceAtLeast(1)
    }

    /** Chiều cao của hàng thumbnail, được tính cùng lúc dựng grid. */
    fun setQueueStripContentHeight(contentHeightPx: Int) {
        queueStripContentHeight = contentHeightPx.coerceAtLeast(1)
    }

    private fun measuredHeaderHeight(panelWidth: Int): Int {
        if (header.visibility != View.VISIBLE) return 0
        if (header.height > 0) return header.height
        header.measure(
            MeasureSpec.makeMeasureSpec(panelWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        return header.measuredHeight
    }

    private fun computedPanelWidth(): Int {
        val metrics = resources.displayMetrics
        if (queueStrip || isPortrait) return metrics.widthPixels.coerceAtLeast(1)
        val margin = context.dp(12f).toInt()
        val fraction = 0.42f
        val maxWidth = context.dp(420f).toInt()
        return minOf(maxWidth, (metrics.widthPixels * fraction).toInt())
            .coerceAtLeast(context.dp(300f).toInt())
            .coerceAtMost((metrics.widthPixels - margin * 2).coerceAtLeast(1))
    }

    private fun computedPanelHeight(): Int {
        val metrics = resources.displayMetrics
        if (queueStrip) {
            val headerHeight = measuredHeaderHeight(computedPanelWidth())
            val divider = if (divider.visibility == View.VISIBLE) {
                context.dp(9f).toInt()
            } else {
                0
            }
            return (headerHeight + divider + queueStripContentHeight + content.paddingBottom)
                .coerceAtLeast(context.dp(88f))
        }
        if (isPortrait) {
            // Chỉ chiếm phần đáy để video vẫn lộ ra phía trên: đủ cho 2 hàng
            // thumbnail nhưng không phủ kín màn hình dọc.
            val desired = (metrics.heightPixels * 0.46f).toInt()
            val min = context.dp(200f)
            val max = (metrics.heightPixels - context.dp(12f).toInt()).coerceAtLeast(min)
            return desired.coerceIn(min, max)
        }
        val margin = context.dp(12f).toInt()
        return (metrics.heightPixels - margin * 2).coerceAtLeast(1)
    }

    /** Bề rộng vùng nội dung sau khi trừ padding hai bên của panel. */
    fun contentWidthPx(): Int =
        (computedPanelWidth() - content.paddingLeft - content.paddingRight).coerceAtLeast(1)

    /** Chiều cao khả dụng của nội dung sau header, đường phân cách và padding dưới. */
    fun contentHeightPx(): Int {
        if (queueStrip) return queueStripContentHeight
        val headerHeight = measuredHeaderHeight(computedPanelWidth())
        val dividerHeight = context.dp(9f).toInt()
        return (computedPanelHeight() - headerHeight - dividerHeight - content.paddingBottom)
            .coerceAtLeast(1)
    }

    /** Tính lại kích thước khi xoay màn hình: dọc thì dính đáy, ngang thì nổi bên phải. */
    fun updateWidth() {
        val portrait = isPortrait
        val bottomDocked = queueStrip || portrait
        val transparent = queueStrip || portrait
        divider.visibility = if (queueStrip) View.GONE else View.VISIBLE

        val margin = context.dp(12f).toInt()
        val width = computedPanelWidth()
        val height = computedPanelHeight()
        (panel.layoutParams as LayoutParams).apply {
            this.width = width
            this.height = height
            gravity = if (bottomDocked) {
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            } else {
                Gravity.END or Gravity.CENTER_VERTICAL
            }
            marginStart = 0
            marginEnd = if (bottomDocked) 0 else margin
            topMargin = if (bottomDocked) 0 else margin
            bottomMargin = if (bottomDocked) 0 else margin
            panel.layoutParams = this
        }

        // Playlist là thanh trong suốt; panel cài đặt chỉ trong suốt ở dọc.
        panel.background = if (transparent) {
            null
        } else {
            ContextCompat.getDrawable(context, R.drawable.bg_player_fullscreen_panel)
        }
        panel.elevation = if (transparent) 0f else context.dp(16f).toFloat()
        panel.clipToOutline = !transparent
        scrim.alpha = if (transparent) 0f else 0.72f

        val foreground = ContextCompat.getColor(
            context,
            if (transparent) R.color.pure_player_on_scrim else R.color.pure_on_surface
        )
        titleView.setTextColor(foreground)
        subtitleView.setTextColor(
            ContextCompat.getColor(
                context,
                if (transparent) R.color.pure_player_on_scrim else R.color.pure_on_surface_variant
            )
        )
        val shadowColor = ContextCompat.getColor(context, R.color.pure_player_scrim_panel)
        val shadowRadius = if (transparent) 3f else 0f
        titleView.setShadowLayer(shadowRadius, 0f, 1f, shadowColor)
        subtitleView.setShadowLayer(shadowRadius, 0f, 1f, shadowColor)
        ImageViewCompat.setImageTintList(
            closeButton,
            ColorStateList.valueOf(
                ContextCompat.getColor(
                    context,
                    if (transparent) R.color.pure_player_on_scrim else R.color.pure_on_surface_variant
                )
            )
        )
        divider.setBackgroundColor(
            ContextCompat.getColor(
                context,
                if (transparent) R.color.pure_player_on_scrim else R.color.pure_outline_variant
            )
        )
        divider.alpha = if (transparent) 0.3f else 1f

        collapsedX = if (bottomDocked) 0f else (width + margin).toFloat()
        collapsedY = if (bottomDocked) height.toFloat() else 0f
    }

    fun setHeader(title: String, subtitle: String? = null) {
        titleView.text = title
        subtitleView.text = subtitle
        subtitleView.visibility = if (subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    fun show(title: String, subtitle: String? = null, showHeader: Boolean = true) {
        setHeader(title, subtitle)
        header.visibility = if (showHeader) View.VISIBLE else View.GONE
        updateWidth()
        visibility = View.VISIBLE
        alpha = 1f
        scrim.alpha = 0f
        scrim.animate().cancel()
        scrim.animate().alpha(if (queueStrip || isPortrait) 0f else 0.72f)
            .setDuration(motionDuration(180L)).start()
        panel.animate().cancel()
        panel.translationX = collapsedX
        panel.translationY = collapsedY
        panel.animate().translationX(0f).translationY(0f)
            .setDuration(motionDuration(220L)).start()
    }

    fun hide(immediate: Boolean = false) {
        if (!isShowing) return
        panel.animate().cancel()
        scrim.animate().cancel()
        if (immediate) {
            visibility = View.GONE
            panel.translationX = collapsedX
            panel.translationY = collapsedY
            scrim.alpha = 0f
        } else {
            scrim.animate().alpha(0f).setDuration(motionDuration(160L)).start()
            panel.animate().translationX(collapsedX).translationY(collapsedY)
                .setDuration(motionDuration(180L))
                .withEndAction {
                    visibility = View.GONE
                    scrim.alpha = 0f
                }.start()
        }
    }
}
