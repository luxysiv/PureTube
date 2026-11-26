package com.luxysiv.puretube.ui.adaptive

/**
 * View nội dung trang có thể tính lại cột/lề khi cửa sổ đổi kích thước
 * (xoay, split-screen, gập/mở) mà không recreate Activity (§4.5).
 */
interface LayoutMetricsAwareView {
    fun onWindowWidthChanged(widthDp: Int)
}
