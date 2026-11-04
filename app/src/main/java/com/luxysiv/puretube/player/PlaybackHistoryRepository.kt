package com.luxysiv.puretube.player

import com.luxysiv.puretube.data.database.VideoDao
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.model.parseDurationSeconds

/** Kết quả ghi nhận lúc bắt đầu phát: vị trí resume + cờ thư viện. */
data class HistoryStart(
    val resumeSeconds: Long,
    val isFavorite: Boolean,
    val isWatchLater: Boolean
)

/**
 * Ghi lịch sử/tiến độ và tính vị trí resume.
 *
 * Tách khỏi ViewModel để ticker/history vẫn chạy khi UI đã chết.
 */
class PlaybackHistoryRepository(
    private val videoDao: VideoDao,
    private val resumeEnabled: () -> Boolean
) {

    suspend fun onStarted(video: VideoItem, applyResume: Boolean = true): HistoryStart {
        val existing = videoDao.getVideoById(video.id)
        val durationSeconds = parseDurationSeconds(video.duration).toLong()
        val savedProgress = existing?.watchProgressSeconds ?: 0L
        val resumeSeconds = if (
            applyResume &&
            resumeEnabled() &&
            savedProgress > 5L &&
            (durationSeconds <= 0L || savedProgress < durationSeconds - 5L)
        ) {
            savedProgress
        } else {
            0L
        }

        // Giữ nguyên tiến độ cũ thay vì ghi đè 0 khi bắt đầu xem lại.
        videoDao.insertOrUpdate(
            VideoEntity.fromVideoItem(
                item = video,
                isFavorite = existing?.isFavorite ?: false,
                isWatchLater = existing?.isWatchLater ?: false,
                lastWatchedTimestamp = System.currentTimeMillis(),
                progress = resumeSeconds,
                favoriteAddedAt = existing?.favoriteAddedAt ?: 0L,
                watchLaterAddedAt = existing?.watchLaterAddedAt ?: 0L
            )
        )
        return HistoryStart(
            resumeSeconds = resumeSeconds,
            isFavorite = existing?.isFavorite ?: false,
            isWatchLater = existing?.isWatchLater ?: false
        )
    }

    suspend fun saveProgress(videoId: String, positionMs: Long) {
        // Bỏ qua vị trí quá nhỏ: tránh ghi đè tiến độ cũ bằng 0 khi vừa chuyển
        // bài hoặc vừa mở video rồi thoát ngay.
        if (videoId.isBlank() || positionMs < MIN_PROGRESS_SAVE_MS) return
        videoDao.updateWatchHistory(
            videoId = videoId,
            timestamp = System.currentTimeMillis(),
            progress = positionMs / 1000L
        )
    }

    suspend fun flush(videoId: String?, positionMs: Long) {
        val id = videoId ?: return
        saveProgress(id, positionMs)
    }

    private companion object {
        const val MIN_PROGRESS_SAVE_MS = 1_000L
    }
}
