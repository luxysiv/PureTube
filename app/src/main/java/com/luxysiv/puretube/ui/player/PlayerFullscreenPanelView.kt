package com.luxysiv.puretube.ui.player

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.text.TextUtils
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
import com.luxysiv.puretube.ui.design.PureDesign
import com.luxysiv.puretube.ui.views.dp
import com.luxysiv.puretube.ui.views.motionDuration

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
        alpha = PANEL_SCRIM_ALPHA
        isClickable = true
        setOnClickListener { onDismiss?.invoke() }
    }

    private val titleView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }

    private val subtitleView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface_variant))
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        visibility = View.GONE
    }

    private val divider = View(context).apply {
        setBackgroundColor(ContextCompat.getColor(context, R.color.pure_outline_variant))
    }

    private val closeButton = ImageButton(context).apply {
        val p = PureDesign.Player
        setImageResource(R.drawable.ic_close)
        contentDescription = context.getString(R.string.player_close)
        background = ContextCompat.getDrawable(context, R.drawable.bg_player_panel_close)
        layoutParams = LinearLayout.LayoutParams(
            context.dp(p.settingsItemHeight.toFloat()),
            context.dp(p.settingsItemHeight.toFloat())
        )
        val pad = context.dp(p.chromeInset.toFloat())
        setPadding(pad, pad, pad, pad)
        setOnClickListener { onDismiss?.invoke() }
    }

    private val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.bg_player_fullscreen_panel)
        elevation = context.dp(PureDesign.Space.lg.toFloat()).toFloat()
        isClickable = true
        clipToOutline = true
    }

    private val header = LinearLayout(context).apply {
        val p = PureDesign.Player
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(
            context.dp(PANEL_INSET_DP),
            context.dp(PureDesign.Space.lg.toFloat()),
            context.dp(p.chromeInset.toFloat()),
            context.dp(p.chromeInset.toFloat())
        )
    }

    /** Nơi [PlayerNativeView] dựng nội dung danh sách phát. */
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val inset = context.dp(PANEL_INSET_DP)
        setPadding(inset, 0, inset, context.dp(PureDesign.Space.md.toFloat()))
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
                topMargin = context.dp(2f)
            }
        )
        header.addView(
            titleColumn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(
            closeButton,
            LinearLayout.LayoutParams(
                context.dp(PureDesign.Player.settingsItemHeight.toFloat()),
                context.dp(PureDesign.Player.settingsItemHeight.toFloat())
            )
        )
        panel.addView(
            header,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        panel.addView(
            divider,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                context.dp(PureDesign.Space.divider.toFloat())
            ).apply {
                marginStart = context.dp(PANEL_INSET_DP)
                marginEnd = context.dp(PANEL_INSET_DP)
                bottomMargin = context.dp(PureDesign.Space.sm.toFloat())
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
        addView(
            panel,
            LayoutParams(context.dp(PANEL_INITIAL_WIDTH_DP), LayoutParams.MATCH_PARENT, Gravity.END)
        )
        updateWidth()
    }

    val isShowing: Boolean get() = visibility == View.VISIBLE

    /** Chế độ thanh playlist: một hàng thumbnail trong suốt thay cho HUD controls. */
    fun setPanelMode(isQueueStrip: Boolean) {
        queueStrip = isQueueStrip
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

    private fun panelMargin(): Int = context.dp(PureDesign.Player.chromeInset.toFloat())

    private fun computedPanelWidth(): Int {
        val metrics = resources.displayMetrics
        if (queueStrip || isPortrait) return metrics.widthPixels.coerceAtLeast(1)
        val margin = panelMargin()
        val maxWidth = context.dp(PANEL_MAX_WIDTH_DP)
        return minOf(maxWidth, (metrics.widthPixels * PANEL_WIDTH_FRACTION).toInt())
            .coerceAtLeast(context.dp(PANEL_MIN_WIDTH_DP))
            .coerceAtMost((metrics.widthPixels - margin * 2).coerceAtLeast(1))
    }

    private fun computedPanelHeight(): Int {
        val metrics = resources.displayMetrics
        if (queueStrip) {
            val headerHeight = measuredHeaderHeight(computedPanelWidth())
            val divider = if (divider.visibility == View.VISIBLE) {
                context.dp(PANEL_DIVIDER_SPACE_DP)
            } else {
                0
            }
            return (headerHeight + divider + queueStripContentHeight + content.paddingBottom)
                .coerceAtLeast(context.dp(PANEL_MIN_HEIGHT_DP))
        }
        if (isPortrait) {
            // Chỉ chiếm phần đáy để video vẫn lộ ra phía trên: đủ cho 2 hàng
            // thumbnail nhưng không phủ kín màn hình dọc.
            val desired = (metrics.heightPixels * PORTRAIT_HEIGHT_FRACTION).toInt()
            val min = context.dp(PORTRAIT_MIN_HEIGHT_DP)
            val max = (metrics.heightPixels - panelMargin()).coerceAtLeast(min)
            return desired.coerceIn(min, max)
        }
        val margin = panelMargin()
        return (metrics.heightPixels - margin * 2).coerceAtLeast(1)
    }

    /** Bề rộng vùng nội dung sau khi trừ padding hai bên của panel. */
    fun contentWidthPx(): Int =
        (computedPanelWidth() - content.paddingLeft - content.paddingRight).coerceAtLeast(1)

    /** Chiều cao khả dụng của nội dung sau header, đường phân cách và padding dưới. */
    fun contentHeightPx(): Int {
        if (queueStrip) return queueStripContentHeight
        val headerHeight = measuredHeaderHeight(computedPanelWidth())
        val dividerHeight = context.dp(PANEL_DIVIDER_SPACE_DP)
        return (computedPanelHeight() - headerHeight - dividerHeight - content.paddingBottom)
            .coerceAtLeast(1)
    }

    /** Tính lại kích thước khi xoay màn hình: dọc thì dính đáy, ngang thì nổi bên phải. */
    fun updateWidth() {
        val portrait = isPortrait
        val bottomDocked = queueStrip || portrait
        val transparent = queueStrip || portrait
        divider.visibility = if (queueStrip) View.GONE else View.VISIBLE

        val margin = panelMargin()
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
        panel.elevation = if (transparent) 0f else context.dp(PureDesign.Space.lg.toFloat()).toFloat()
        panel.clipToOutline = !transparent
        scrim.alpha = if (transparent) 0f else PANEL_SCRIM_ALPHA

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
        scrim.animate().alpha(if (queueStrip || isPortrait) 0f else PANEL_SCRIM_ALPHA)
            .setDuration(context.motionDuration(PANEL_FADE_MS)).start()
        panel.animate().cancel()
        panel.translationX = collapsedX
        panel.translationY = collapsedY
        panel.animate().translationX(0f).translationY(0f)
            .setDuration(context.motionDuration(PANEL_SLIDE_MS)).start()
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
            scrim.animate().alpha(0f).setDuration(context.motionDuration(PANEL_FADE_MS)).start()
            panel.animate().translationX(collapsedX).translationY(collapsedY)
                .setDuration(context.motionDuration(PANEL_FADE_MS))
                .withEndAction {
                    visibility = View.GONE
                    scrim.alpha = 0f
                }.start()
        }
    }

    private companion object {
        const val PANEL_SCRIM_ALPHA = 0.72f
        const val PANEL_INSET_DP = 20f
        const val PANEL_INITIAL_WIDTH_DP = 380f
        const val PANEL_MAX_WIDTH_DP = 420f
        const val PANEL_MIN_WIDTH_DP = 300f
        const val PANEL_MIN_HEIGHT_DP = 88f
        const val PANEL_DIVIDER_SPACE_DP = 9f
        const val PANEL_WIDTH_FRACTION = 0.42f
        const val PORTRAIT_HEIGHT_FRACTION = 0.46f
        const val PORTRAIT_MIN_HEIGHT_DP = 200f
        const val PANEL_FADE_MS = 180L
        const val PANEL_SLIDE_MS = 220L
    }
}
