package com.luxysiv.puretube.ui.views

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.window.layout.WindowMetricsCalculator
import androidx.core.content.ContextCompat
import com.luxysiv.puretube.R
import kotlin.math.roundToInt

/** Đổi dp sang px. */
internal fun Context.dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

/**
 * Chiều rộng cửa sổ hiện tại tính bằng dp. Ưu tiên window metrics của Activity
 * (đúng trong split-screen/fold), fallback về configuration cho preview/tooling.
 */
internal fun View.currentWindowWidthDp(): Int {
    var ctx = context
    while (ctx is ContextWrapper && ctx !is Activity) ctx = ctx.baseContext
    if (ctx is Activity) {
        val bounds = WindowMetricsCalculator.getOrCreate()
            .computeCurrentWindowMetrics(ctx).bounds
        return (bounds.width() / resources.displayMetrics.density).roundToInt()
    }
    return resources.configuration.screenWidthDp
}

/** Giữ nguyên fontFamily tuỳ biến khi bật hoặc tắt chữ đậm. */
internal fun TextView.applyBold(bold: Boolean) {
    setTypeface(typeface, if (bold) Typeface.BOLD else Typeface.NORMAL)
}

/** Áp dụng nền thẻ bo góc 16dp, viền mảnh, ripple và padding chuẩn (§2.4). */
internal fun View.applyCardSurface(paddingDp: Float = 12f) {
    setBackgroundResource(R.drawable.bg_video_card)
    clipToOutline = true
    val typedValue = TypedValue()
    if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, typedValue, true)) {
        if (typedValue.resourceId != 0) {
            foreground = ContextCompat.getDrawable(context, typedValue.resourceId)
        }
    }
    val pad = context.dp(paddingDp)
    setPadding(pad, pad, pad, pad)
}
