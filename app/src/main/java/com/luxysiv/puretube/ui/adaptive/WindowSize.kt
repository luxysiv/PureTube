package com.luxysiv.puretube.ui.adaptive

/**
 * Ba lớp kích thước theo Material 3 window size class:
 * - Compact  (< 600dp)  : điện thoại dọc.
 * - Medium   (600–839dp): điện thoại ngang, tablet nhỏ, foldable.
 * - Expanded (>= 840dp) : tablet lớn, desktop mode.
 */
enum class WindowWidthClass {
    Compact,
    Medium,
    Expanded
}

internal fun windowWidthClassForWidth(widthDp: Int): WindowWidthClass = when {
    widthDp < 600 -> WindowWidthClass.Compact
    widthDp < 840 -> WindowWidthClass.Medium
    else -> WindowWidthClass.Expanded
}

/**
 * Lưới video chung. Trên màn hình rộng bám `ytd-rich-grid-renderer` của
 * YouTube desktop: tối thiểu 310dp/ô, lề 24dp, khoảng cách ô 16dp
 * (2 cột từ ~1010dp, 3 cột từ ~1336dp, 4 cột trở lên).
 */
internal fun videoGridColumnsForWidth(widthDp: Int): Int = when {
    widthDp < 600 -> 1
    widthDp < 1010 -> 2
    widthDp < 1336 -> 3
    else -> 4
}

/** Đăng ký: tối đa 3 cột trên Expanded theo §4.3. */
internal fun subscriptionGridColumnsForWidth(widthDp: Int): Int = when {
    widthDp < 600 -> 1
    widthDp < 900 -> 2
    else -> 3
}

/** Library: 2 cột từ 720dp, ngược lại 1 cột (ngoại lệ đã quyết định §4.2). */
internal fun libraryGridColumnsForWidth(widthDp: Int): Int = if (widthDp >= 720) 2 else 1

/** Settings: 2 cột chỉ khi Expanded (ngoại lệ đã quyết định §4.2). */
internal fun settingsColumnsForWidth(widthDp: Int): Int =
    if (windowWidthClassForWidth(widthDp) == WindowWidthClass.Expanded) 2 else 1
