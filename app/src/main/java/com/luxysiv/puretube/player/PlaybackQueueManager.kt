@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.luxysiv.puretube.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.luxysiv.puretube.data.model.VideoItem

/**
 * Quản lý "cửa sổ playlist" của ExoPlayer: `[previous, current, next]`.
 *
 * Không quyết định bài kế về mặt logic (việc đó thuộc [PlaybackQueue]); lớp này
 * chỉ giữ playlist native đúng với quyết định đó, prefetch trước 1 bài và thay
 * candidate khi stream lỗi.
 */
class PlaybackQueueManager(
    private val engine: PlaybackEngine,
    private val resolver: PlaybackResolver
) {

    private val player: Player get() = engine.player
    private val resolvedById = mutableMapOf<String, ResolvedMedia>()

    fun videoFor(mediaId: String?): VideoItem? =
        mediaId?.let { resolvedById[it]?.video }

    fun resolvedFor(mediaId: String?): ResolvedMedia? =
        mediaId?.let { resolvedById[it] }

    fun currentMediaId(): String? = player.currentMediaItem?.mediaId

    /**
     * Nạp bài hiện tại. Chỉ dùng khi đổi bài chủ động (không dùng khi đang phát
     * và chuyển bài native).
     */
    fun loadCurrent(
        resolved: ResolvedMedia,
        startPositionMs: Long,
        previous: ResolvedMedia? = null,
        includePrevious: Boolean = true,
        autoPlay: Boolean = true
    ) {
        val currentItem = resolver.buildMediaItem(
            resolved.video,
            resolved.plan,
            resolved.candidateIndex
        ) ?: return
        resolvedById[resolved.video.id] = resolved

        val items = ArrayList<MediaItem>(2)
        if (includePrevious &&
            previous != null &&
            previous.video.id != resolved.video.id
        ) {
            resolver.buildMediaItem(
                previous.video,
                previous.plan,
                previous.candidateIndex
            )?.let {
                resolvedById[previous.video.id] = previous
                items += it
            }
        }
        items += currentItem

        player.setMediaItems(items, items.lastIndex, startPositionMs.coerceAtLeast(0L))
        player.prepare()
        if (autoPlay) player.play()
    }

    /** Thêm bài kế tiếp vào cuối playlist nếu chưa có. */
    fun prefetchNext(next: ResolvedMedia?) {
        if (next == null) {
            removeNext()
            return
        }
        if (player.mediaItemCount == 0) return
        val currentIndex = player.currentMediaItemIndex
        if (currentIndex < 0) return

        val existing = if (currentIndex + 1 < player.mediaItemCount) {
            player.getMediaItemAt(currentIndex + 1)
        } else {
            null
        }
        if (existing?.mediaId == next.video.id) {
            resolvedById[next.video.id] = next
            return
        }

        removeNext()
        val item = resolver.buildMediaItem(next.video, next.plan, next.candidateIndex)
            ?: return
        resolvedById[next.video.id] = next
        player.addMediaItem(item)
    }

    /** Bỏ mọi item sau current (dùng khi không còn bài kế hoặc khi queue đổi). */
    fun removeNext() {
        if (player.mediaItemCount == 0) return
        val currentIndex = player.currentMediaItemIndex
        if (currentIndex < 0) return
        while (player.mediaItemCount > currentIndex + 1) {
            player.removeMediaItem(player.mediaItemCount - 1)
        }
    }

    /**
     * Giữ đúng cửa sổ 3 bài sau khi chuyển bài: bỏ item cũ trước previous và
     * mọi item thừa sau current. Không gọi setMediaItems để tránh gián đoạn.
     */
    fun updateWindow() {
        if (player.mediaItemCount == 0) return
        while (player.currentMediaItemIndex > 1) {
            player.removeMediaItem(0)
        }
        while (player.mediaItemCount > player.currentMediaItemIndex + 1) {
            player.removeMediaItem(player.mediaItemCount - 1)
        }
    }

    fun hasNext(videoId: String): Boolean {
        val currentIndex = player.currentMediaItemIndex
        if (currentIndex < 0 || currentIndex + 1 >= player.mediaItemCount) return false
        return player.getMediaItemAt(currentIndex + 1).mediaId == videoId
    }

    fun hasPrevious(): Boolean = player.hasPreviousMediaItem()

    fun nextMediaId(): String? {
        val currentIndex = player.currentMediaItemIndex
        if (currentIndex < 0 || currentIndex + 1 >= player.mediaItemCount) return null
        return player.getMediaItemAt(currentIndex + 1).mediaId
    }

    /**
     * Thay candidate đang lỗi bằng candidate kế tiếp, giữ nguyên vị trí xem.
     * Trả false khi đã hết candidate.
     */
    fun replaceCandidate(
        mediaId: String?,
        positionMs: Long
    ): Boolean {
        val id = mediaId ?: currentMediaId() ?: return false
        val current = resolvedById[id] ?: return false
        val next = resolver.nextCandidate(current) ?: return false
        val item = resolver.buildMediaItem(next.video, next.plan, next.candidateIndex)
            ?: return false

        val index = player.currentMediaItemIndex
        if (index < 0) return false
        resolvedById[id] = next
        player.replaceMediaItem(index, item)
        player.seekTo(positionMs.coerceAtLeast(0L))
        player.prepare()
        player.play()
        return true
    }

    fun clear() {
        resolvedById.clear()
    }
}
