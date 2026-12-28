package com.luxysiv.puretube.ui.views

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.luxysiv.puretube.R
import com.luxysiv.puretube.ui.design.PureDesign

/**
 * Một cách gắn chip duy nhất cho mọi màn hình (Trang chủ, Thư viện, Tìm kiếm,
 * Đăng ký, bình luận): cùng nền, cùng màu chữ, cùng trọng số, cùng khoảng cách.
 */
internal fun View.bindChipSurface(selected: Boolean) {
    setBackgroundResource(if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip)
}

internal fun TextView.bindChipText(selected: Boolean) {
    setTextColor(
        ContextCompat.getColor(
            context,
            if (selected) R.color.pure_surface else R.color.pure_on_surface
        )
    )
    applyBold(selected)
}

internal fun TextView.bindPureChip(selected: Boolean) {
    bindChipSurface(selected)
    bindChipText(selected)
}

/** Khoảng cách giữa các chip: 8dp ở mọi danh sách. */
internal fun View.applyChipSpacing() {
    (layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
        params.marginEnd = context.dp(PureDesign.Space.sm.toFloat())
        layoutParams = params
    }
}
