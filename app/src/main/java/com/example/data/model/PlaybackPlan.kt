package com.example.data.model

/**
 * Một ứng viên nguồn phát mà trình phát có thể thử: DASH (MPD), HLS (live/VOD)
 * hoặc progressive MP4 (video+audio trong một file).
 */
data class PlaybackSource(
    val uri: String,
    val mimeType: String? = null
)

/**
 * Kế hoạch phát cho một video, do NewPipe Extractor trích xuất được.
 *
 * [candidates] sắp xếp theo thứ tự ưu tiên; trình phát ExoPlayer thử lần lượt,
 * khi tất cả đều lỗi thì quay về trình phát WebView (nhúng YouTube) như cũ.
 */
data class PlaybackPlan(
    val candidates: List<PlaybackSource>,
    val isLive: Boolean = false
)
