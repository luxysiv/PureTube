package com.luxysiv.puretube.player

import com.luxysiv.puretube.data.model.VideoItem

/**
 * Trạng thái "cấu trúc" của trình phát (video nào, đang phát hay dừng, cờ tính năng...).
 *
 * Thời gian phát được tách riêng sang [PlaybackPosition] để không làm recompose
 * toàn bộ màn hình mỗi 500 ms.
 */
data class PurePlayerState(
    val currentVideo: VideoItem? = null,
    val isPlaying: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val isFullscreen: Boolean = false,
    val isBuffering: Boolean = false,
    val isBackgroundPlayEnabled: Boolean = false,
    val isAutoNextEnabled: Boolean = true,
    val isAutoPiPEnabled: Boolean = true,
    val isResumeEnabled: Boolean = true,
    val isSponsorBlockEnabled: Boolean = true,
    val sleepTimerMinutes: Int = 0,
    val isFavorite: Boolean = false,
    val isWatchLater: Boolean = false,
    val selectedQuality: String = "Tự động",
    val availableQualities: List<Int> = emptyList(),
    /** Đang bật phụ đề (nhớ qua các video/phiên). */
    val captionsEnabled: Boolean = false,
    /** Ngôn ngữ phụ đề đã chọn; rỗng = track mặc định/ngôn ngữ thiết bị. */
    val captionLanguageTag: String = "",
    /** Mất mạng: hiện "Đang chờ mạng" và tự thử lại khi kết nối trở lại. */
    val isWaitingForNetwork: Boolean = false
)

/** Tiến độ phát, cập nhật 2 lần/giây và chỉ được collect ở player/mini player. */
data class PlaybackPosition(
    val currentSeconds: Float = 0f,
    val durationSeconds: Float = 0f,
    val bufferedFraction: Float = 0f
) {
    val progressFraction: Float
        get() = if (durationSeconds > 0f) {
            (currentSeconds / durationSeconds).coerceIn(0f, 1f)
        } else {
            0f
        }

    val formattedCurrentTime: String
        get() = formatTime(currentSeconds.toLong())

    val formattedDuration: String
        get() = formatTime(durationSeconds.toLong())

    companion object {
        fun formatTime(seconds: Long): String {
            if (seconds <= 0) return "00:00"
            val hrs = seconds / 3600
            val mins = (seconds % 3600) / 60
            val secs = seconds % 60
            return if (hrs > 0) {
                String.format(java.util.Locale.US, "%d:%02d:%02d", hrs, mins, secs)
            } else {
                String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
            }
        }
    }
}
