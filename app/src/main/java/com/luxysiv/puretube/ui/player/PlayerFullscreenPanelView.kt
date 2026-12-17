package com.luxysiv.puretube.ui.player

import android.content.Context
import android.content.res.ColorStateList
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
 * Bảng điều khiển nổi cho trình phát toàn màn hình: panel bên phải, nền mờ phía sau.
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

    private var collapsedTranslationX = 0f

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
        header.addView(ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            contentDescription = context.getString(R.string.player_close)
            ImageViewCompat.setImageTintList(
                this,
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.pure_on_surface_variant))
            )
            background = ContextCompat.getDrawable(context, R.drawable.bg_player_panel_close)
            layoutParams = LinearLayout.LayoutParams(context.dp(48f), context.dp(48f))
            setPadding(context.dp(12f), context.dp(12f), context.dp(12f), context.dp(12f))
            setOnClickListener { onDismiss?.invoke() }
        })
        panel.addView(
            header,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        panel.addView(
            View(context).apply {
                setBackgroundColor(ContextCompat.getColor(context, R.color.pure_outline_variant))
            },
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

    private fun computedPanelWidth(): Int {
        val metrics = resources.displayMetrics
        val margin = context.dp(12f).toInt()
        val isLandscape = metrics.widthPixels > metrics.heightPixels
        val fraction = if (isLandscape) 0.42f else 0.90f
        val maxWidth = if (isLandscape) context.dp(420f).toInt() else context.dp(520f).toInt()
        return minOf(maxWidth, (metrics.widthPixels * fraction).toInt())
            .coerceAtLeast(context.dp(300f).toInt())
            .coerceAtMost((metrics.widthPixels - margin * 2).coerceAtLeast(1))
    }

    private fun computedPanelHeight(): Int {
        val margin = context.dp(12f).toInt()
        return (resources.displayMetrics.heightPixels - margin * 2).coerceAtLeast(1)
    }

    /** Bề rộng vùng nội dung sau khi trừ padding hai bên của panel. */
    fun contentWidthPx(): Int =
        (computedPanelWidth() - content.paddingLeft - content.paddingRight).coerceAtLeast(1)

    /** Chiều cao khả dụng của nội dung sau header, đường phân cách và padding dưới. */
    fun contentHeightPx(): Int {
        val panelWidth = computedPanelWidth()
        val headerHeight = if (header.visibility == View.VISIBLE) {
            if (header.height > 0) {
                header.height
            } else {
                header.measure(
                    MeasureSpec.makeMeasureSpec(panelWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                )
                header.measuredHeight
            }
        } else {
            0
        }
        val dividerHeight = context.dp(9f).toInt()
        return (computedPanelHeight() - headerHeight - dividerHeight - content.paddingBottom)
            .coerceAtLeast(1)
    }

    /** Tính lại kích thước khi xoay màn hình; panel nổi cách mép để vẫn thấy video. */
    fun updateWidth() {
        val margin = context.dp(12f).toInt()
        val width = computedPanelWidth()
        val height = computedPanelHeight()
        (panel.layoutParams as LayoutParams).apply {
            this.width = width
            this.height = height
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            marginEnd = margin
            topMargin = margin
            bottomMargin = margin
            panel.layoutParams = this
        }
        collapsedTranslationX = (width + margin).toFloat()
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
        scrim.animate().alpha(0.72f).setDuration(motionDuration(180L)).start()
        panel.animate().cancel()
        panel.translationX = collapsedTranslationX
        panel.animate().translationX(0f).setDuration(motionDuration(220L)).start()
    }

    fun hide(immediate: Boolean = false) {
        if (!isShowing) return
        panel.animate().cancel()
        scrim.animate().cancel()
        if (immediate) {
            visibility = View.GONE
            panel.translationX = collapsedTranslationX
            scrim.alpha = 0f
        } else {
            scrim.animate().alpha(0f).setDuration(motionDuration(160L)).start()
            panel.animate().translationX(collapsedTranslationX).setDuration(motionDuration(180L))
                .withEndAction {
                    visibility = View.GONE
                    scrim.alpha = 0f
                }.start()
        }
    }
}
