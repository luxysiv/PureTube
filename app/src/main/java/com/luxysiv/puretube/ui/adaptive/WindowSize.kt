package com.luxysiv.puretube.ui.adaptive

import com.luxysiv.puretube.ui.design.DesignWidthClass
import com.luxysiv.puretube.ui.design.designWidthClassFor
import com.luxysiv.puretube.ui.design.libraryColumnsFor
import com.luxysiv.puretube.ui.design.subscriptionColumnsFor
import com.luxysiv.puretube.ui.design.videoColumnsFor

/**
 * Bắc cầu tương thích: mọi breakpoint và số cột được định nghĩa duy nhất
 * trong [com.luxysiv.puretube.ui.design.PureDesign].
 */
enum class WindowWidthClass {
    Compact,
    Medium,
    Expanded;

    internal companion object {
        fun from(design: DesignWidthClass): WindowWidthClass = when (design) {
            DesignWidthClass.Compact -> Compact
            DesignWidthClass.Medium -> Medium
            DesignWidthClass.Expanded -> Expanded
        }
    }
}

internal fun windowWidthClassForWidth(widthDp: Int): WindowWidthClass =
    WindowWidthClass.from(designWidthClassFor(widthDp))

/** Lưới video chung: tối thiểu 310dp/ô, lề 24dp, gap 16dp. */
internal fun videoGridColumnsForWidth(widthDp: Int): Int = videoColumnsFor(widthDp)

/** Đăng ký: tối đa 3 cột trên màn hình rộng. */
internal fun subscriptionGridColumnsForWidth(widthDp: Int): Int = subscriptionColumnsFor(widthDp)

/** Library: 2 cột từ 720dp. */
internal fun libraryGridColumnsForWidth(widthDp: Int): Int = libraryColumnsFor(widthDp)

/** Settings: 1 cột nội dung; nhóm cài đặt tách sang pane phụ trên Expanded. */
internal fun settingsColumnsForWidth(widthDp: Int): Int =
    if (windowWidthClassForWidth(widthDp) == WindowWidthClass.Expanded) 2 else 1
