package com.example.player

import com.example.data.model.VideoItem

data class PurePlayerState(
    val currentVideo: VideoItem? = null,
    val isPlaying: Boolean = false,
    val currentTimeSeconds: Float = 0f,
    val durationSeconds: Float = 0f,
    val playbackSpeed: Float = 1.0f,
    val isFullscreen: Boolean = false,
    val isMuted: Boolean = false,
    val isBuffering: Boolean = false,
    val isBackgroundPlayEnabled: Boolean = false,
    val isAutoNextEnabled: Boolean = true,
    val sleepTimerMinutes: Int = 0,
    val isFavorite: Boolean = false,
    val isWatchLater: Boolean = false,
    val isControlsVisible: Boolean = true,
    val selectedQuality: String = "Tự động"
) {
    val progressFraction: Float
        get() = if (durationSeconds > 0) (currentTimeSeconds / durationSeconds).coerceIn(0f, 1f) else 0f

    val formattedCurrentTime: String
        get() = formatTime(currentTimeSeconds.toLong())

    val formattedDuration: String
        get() = formatTime(durationSeconds.toLong())

    companion object {
        fun formatTime(seconds: Long): String {
            if (seconds <= 0) return "00:00"
            val hrs = seconds / 3600
            val mins = (seconds % 3600) / 60
            val secs = seconds % 60
            return if (hrs > 0) {
                String.format("%d:%02d:%02d", hrs, mins, secs)
            } else {
                String.format("%02d:%02d", mins, secs)
            }
        }
    }
}
