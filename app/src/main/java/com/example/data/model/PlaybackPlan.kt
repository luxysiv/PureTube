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
 * [candidates] sắp xếp theo thứ tự ưu tiên; trình phát ExoPlayer thử lần lượt
 * (DASH → HLS → progressive), hết ứng viên thì báo lỗi cho người dùng.
 */
data class PlaybackPlan(
    val candidates: List<PlaybackSource>,
    val isLive: Boolean = false
)

/**
 * Dữ liệu phục vụ phát một video, lấy trong CÙNG một lần gọi extractor:
 * kế hoạch phát + danh sách video liên quan thật (để phát tiếp / gợi ý).
 */
data class PlaybackData(
    val plan: PlaybackPlan?,
    val related: List<VideoItem> = emptyList()
)
