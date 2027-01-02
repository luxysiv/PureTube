package com.luxysiv.puretube.ui.views

import android.animation.AnimatorInflater
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.window.layout.WindowMetricsCalculator
import com.luxysiv.puretube.R
import kotlin.math.roundToInt

/** Đổi dp sang px, làm tròn thống nhất với hệ bộ đếm của Android. */
internal fun Context.dp(value: Float): Int =
    (value * resources.displayMetrics.density).roundToInt()

/** Thời lượng animation thực tế theo tỉ lệ ANIMATOR_DURATION_SCALE của hệ thống. */
internal fun Context.motionDuration(baseMs: Long): Long {
    val scale = Settings.Global.getFloat(
        contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    )
    return if (scale <= 0f) 0L else (baseMs * scale).roundToInt().toLong()
}

/** Lấy chuỗi tài nguyên từ context của view (dùng chung cho HUD và trang xem). */
internal fun View.getString(id: Int, vararg args: Any): String = context.getString(id, *args)

/**
 * Chiều rộng thực của pane nội dung tính bằng dp (đã trừ rail/drawer/hinge).
 * Khi view chưa đo xong, fallback về window metrics của Activity rồi configuration.
 */
internal fun View.currentContentWidthDp(): Int {
    if (width > 0) return (width / resources.displayMetrics.density).roundToInt()
    var ctx = context
    while (ctx is ContextWrapper && ctx !is Activity) ctx = ctx.baseContext
    if (ctx is Activity) {
        val bounds = WindowMetricsCalculator.getOrCreate()
            .computeCurrentWindowMetrics(ctx).bounds
        return (bounds.width() / resources.displayMetrics.density).roundToInt()
    }
    return resources.configuration.screenWidthDp
}

/**
 * Đổi trọng số chữ mà không reset fontFamily/variation settings (Plus Jakarta Sans).
 * Trên Android 7 trở xuống dùng synthetic bold như cũ.
 */
internal fun TextView.applyBold(bold: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        setFontVariationSettings(if (bold) "'wght' 700" else "'wght' 500")
    } else {
        setTypeface(typeface, if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
    }
}

/**
 * Bề mặt mục feed kiểu m.youtube rich-item: phẳng, không viền/nền card riêng.
 * Bố cục bên trong tự quyết định padding để thumbnail có thể full-bleed.
 */
internal fun View.applyCardSurface(paddingDp: Float = 0f) {
    background = null
    clipToOutline = false
    val typedValue = TypedValue()
    if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, typedValue, true)) {
        if (typedValue.resourceId != 0) {
            foreground = ContextCompat.getDrawable(context, typedValue.resourceId)
        }
    }
    val pad = context.dp(paddingDp)
    setPadding(pad, pad, pad, pad)
    if (stateListAnimator == null) {
        try {
            stateListAnimator = AnimatorInflater.loadStateListAnimator(context, R.animator.press_scale)
        } catch (_: Exception) {
        }
    }
}
