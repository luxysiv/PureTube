package com.luxysiv.puretube.data.model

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
 *
 * [qualities] là danh sách chiều cao video thật (720, 1080...) để UI cho chọn
 * chất lượng; rỗng nghĩa là chỉ có "Tự động".
 */
data class PlaybackPlan(
    val candidates: List<PlaybackSource>,
    val isLive: Boolean = false,
    val qualities: List<Int> = emptyList()
)

/**
 * Dữ liệu phục vụ phát một video, lấy trong CÙNG một lần gọi extractor:
 * kế hoạch phát + danh sách video liên quan thật (để phát tiếp / gợi ý)
 * + thông tin chi tiết (mô tả đầy đủ, lượt xem/thích...) cho trang xem.
 */
data class PlaybackData(
    val plan: PlaybackPlan?,
    val related: List<VideoItem> = emptyList(),
    val details: VideoDetails? = null
)
