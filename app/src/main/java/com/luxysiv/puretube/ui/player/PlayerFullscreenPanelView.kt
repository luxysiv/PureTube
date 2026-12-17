package com.luxysiv.puretube.ui.player

import android.content.Context
import android.content.res.ColorStateList
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import com.luxysiv.puretube.R
import com.luxysiv.puretube.ui.views.dp

/**
 * Bảng điều khiển riêng cho trình phát toàn màn hình: panel phải từ bên phải,
 * nền mờ phía sau. Đây là View thường nằm trong cửa sổ player, KHÔNG phải
 * BottomSheetDialog dùng chung với sheet bình luận/mô tả của HUD.
 */
class PlayerFullscreenPanelView(context: Context) : FrameLayout(context) {

    var onDismiss: (() -> Unit)? = null

    private val scrim = View(context).apply {
        setBackgroundColor(ContextCompat.getColor(context, R.color.pure_player_scrim_panel))
        isClickable = true
        setOnClickListener { onDismiss?.invoke() }
    }

    private val titleView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
    }

    private val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.bg_player_sheet)
        elevation = context.dp(12f).toFloat()
        isClickable = true
    }

    private val header = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(16f).toInt(), context.dp(12f).toInt(), context.dp(8f).toInt(), context.dp(12f).toInt())
    }

    /** Nơi [PlayerNativeView] dựng nội dung cài đặt hoặc danh sách phát. */
    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(16f).toInt(), context.dp(8f).toInt(), context.dp(16f).toInt(), context.dp(24f).toInt())
    }

    private var collapsedTranslationX = 0f

    init {
        visibility = View.GONE
        addView(scrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        header.addView(
            titleView,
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
            ScrollView(context).apply {
                addView(
                    content,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                )
                isFillViewport = true
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        addView(panel, LayoutParams(context.dp(420f).toInt(), LayoutParams.MATCH_PARENT, Gravity.END))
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

    /** Tính lại chiều rộng khi xoay màn hình; landscape hẹp hơn để vẫn thấy video. */
    fun updateWidth() {
        val metrics = resources.displayMetrics
        val fraction = if (metrics.widthPixels > metrics.heightPixels) 0.45f else 0.92f
        val width = minOf(context.dp(420f).toInt(), (metrics.widthPixels * fraction).toInt())
            .coerceAtLeast(1)
        (panel.layoutParams as LayoutParams).apply {
            this.width = width
            gravity = Gravity.END
            panel.layoutParams = this
        }
        collapsedTranslationX = width.toFloat()
    }

    fun show(title: String, showHeader: Boolean = true) {
        titleView.text = title
        header.visibility = if (showHeader) View.VISIBLE else View.GONE
        updateWidth()
        visibility = View.VISIBLE
        alpha = 1f
        panel.animate().cancel()
        panel.translationX = collapsedTranslationX
        panel.animate().translationX(0f).setDuration(motionDuration(180L)).start()
    }

    fun hide(immediate: Boolean = false) {
        if (!isShowing) return
        panel.animate().cancel()
        if (immediate) {
            visibility = View.GONE
            panel.translationX = collapsedTranslationX
        } else {
            panel.animate().translationX(collapsedTranslationX).setDuration(motionDuration(160L))
                .withEndAction { visibility = View.GONE }.start()
        }
    }
}
