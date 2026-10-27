package com.example.ui.player

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

/**
 * Cầu nối JavaScript -> Android.
 *
 * Trang nhúng (IFrame API) và trang xem thật đều báo sự kiện qua:
 *   window.PureTube.onEvent(type, value)
 *
 * Các type:
 *  - "time"     value = "currentTime|duration" (giây)
 *  - "state"    value = trạng thái trình phát YouTube (1 playing, 2 paused, 3 buffering, 0 ended)
 *  - "ready"    trình phát đã sẵn sàng
 *  - "fallback" đã chuyển sang trang xem thật
 *  - "timeout"  trình phát nhúng không sẵn sàng kịp
 *  - "error"    trình phát báo lỗi (video không cho nhúng, lỗi mã nguồn...)
 *
 * @JavascriptInterface được gọi từ luồng JS nên luôn đẩy về luồng main.
 */
class PureTubeJsBridge(
    private val listener: (type: String, value: String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onEvent(type: String?, value: String?) {
        val safeType = type ?: return
        val safeValue = value ?: ""
        mainHandler.post { listener(safeType, safeValue) }
    }
}
