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

/** Lớp chiều cao: chỉ dùng cho player/HUD, không dùng để quyết định số cột feed. */
enum class WindowHeightClass {
    Compact,
    Medium,
    Expanded
}

internal fun windowWidthClassForWidth(widthDp: Int): WindowWidthClass = when {
    widthDp < 600 -> WindowWidthClass.Compact
    widthDp < 840 -> WindowWidthClass.Medium
    else -> WindowWidthClass.Expanded
}

internal fun windowHeightClassForHeight(heightDp: Int): WindowHeightClass = when {
    heightDp < 480 -> WindowHeightClass.Compact
    heightDp < 900 -> WindowHeightClass.Medium
    else -> WindowHeightClass.Expanded
}

/** Lưới video chung: 1 / 2 / 3 / 4 cột theo §4.2. */
internal fun videoGridColumnsForWidth(widthDp: Int): Int = when {
    widthDp < 600 -> 1
    widthDp < 900 -> 2
    widthDp < 1240 -> 3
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
