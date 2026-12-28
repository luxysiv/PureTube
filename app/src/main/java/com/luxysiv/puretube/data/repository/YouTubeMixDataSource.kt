package com.luxysiv.puretube.data.repository

import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.error.runAppCatchingBlocking
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * "Danh sách kết hợp" (mix) của YouTube, lấy từ `ytInitialData` của trang watch.
 *
 * YouTube trả trang đầu tiên (tối đa 25 video) ngay trên trang watch. Các trang
 * sau được tải lại với video cuối đã biết làm mốc; danh sách trả về luôn đặt
 * video mốc ở đầu nên ta bỏ nó đi.
 *
 * Mix là nguồn Up Next **vô hạn** của YouTube: khi YouTube quay vòng đề xuất,
 * chỉ loại bỏ các video vừa phát gần đây (cửa sổ trượt) để chuỗi tiếp tục nối
 * dài thay vì kết thúc sau một vòng lặp.
 */
object YouTubeMixDataSource {

    /** Số video gần nhất tránh lặp liền khi mix quay vòng. */
    private const val RECENT_WINDOW = 60

    private const val HOME_MIX_CACHE_TTL_MS = 5 * 60 * 1000L
    private const val HOME_MIX_CACHE_MAX_ENTRIES = 8
    private const val IN_FLIGHT_TIMEOUT_MS = 20_000L

    private class InFlightMix {
        val result = AtomicReference<MixPlaylist?>()
        val latch = CountDownLatch(1)
    }

    /**
     * Cache + gộp request đồng thời cho mix của Trang chủ: luồng feed cá nhân
     * hóa và luồng chip "Danh sách kết hợp" thường xin cùng một seed lúc khởi
     * động, không nên tải lại trang watch HTML (~1MB) hai lần.
     */
    private val homeMixCache = ExpiringLruCache<String, MixPlaylist>(
        ttlMs = HOME_MIX_CACHE_TTL_MS,
        maxEntries = HOME_MIX_CACHE_MAX_ENTRIES
    )
    private val homeMixInFlight = ConcurrentHashMap<String, InFlightMix>()

    private class MixSession(
        val id: String,
        val title: String,
        /** Video cuối đã biết, dùng làm mốc để tải trang kế tiếp. */
        var lastVideoId: String,
        /** Các video vừa trả gần đây, dùng để tránh lặp ngay lập tức. */
        val recentIds: ArrayDeque<String>
    )

    private val lock = Any()

    private var session: MixSession? = null

    /** Mix id của lần tải gần nhất; chặn kết quả cũ ghi đè khi đổi video nhanh. */
    private var requestedMixId: String? = null

    /** Mix của video đang phát (có phiên để tải trang kế tiếp). */
    fun mixPlaylistBlocking(videoId: String): MixPlaylist? {
        if (videoId.isBlank()) return null
        val mixId = "RD$videoId"
        synchronized(lock) { requestedMixId = mixId }

        val page = runAppCatchingBlocking {
            YouTubeWebDataSource.mixPageBlocking(videoId, mixId, includeAnchor = true)
        }.getOrNull() ?: return null

        // Mix thật luôn có nhiều video; một dòng là dữ liệu lỗi, đừng hiện.
        if (page.videos.size <= 1) return null

        synchronized(lock) {
            if (requestedMixId != mixId) return null
            session = MixSession(
                id = mixId,
                title = page.title,
                lastVideoId = page.videos.last().id,
                recentIds = recentWindowOf(page.videos.map { it.id })
            )
        }
        return page.copy(id = mixId)
    }

    /**
     * Dùng một mix đã có sẵn (mở từ thẻ Mix trên Trang chủ) làm phiên phát
     * hiện tại, không gọi mạng lại để tải trang đầu.
     */
    fun seedSession(playlist: MixPlaylist) {
        val lastVideoId = playlist.videos.lastOrNull()?.id ?: return
        synchronized(lock) {
            requestedMixId = playlist.id
            session = MixSession(
                id = playlist.id,
                title = playlist.title,
                lastVideoId = lastVideoId,
                recentIds = recentWindowOf(playlist.videos.map { it.id })
            )
        }
    }

    /**
     * Mix dùng cho kệ gợi ý ở trang chủ.
     *
     * Không ghi vào [session] để việc tải nền không làm lệch nút Next/Previous
     * của video đang phát.
     */
    fun homeMixBlocking(videoId: String): MixPlaylist? {
        if (videoId.isBlank()) return null
        homeMixCache.get(videoId)?.let { return it }

        val call = InFlightMix()
        val existing = homeMixInFlight.putIfAbsent(videoId, call)
        if (existing != null) {
            try {
                existing.latch.await(IN_FLIGHT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            return existing.result.get() ?: homeMixCache.get(videoId)
        }

        try {
            val mixId = "RD$videoId"
            val page = runAppCatchingBlocking {
                YouTubeWebDataSource.mixPageBlocking(videoId, mixId, includeAnchor = true)
            }.getOrNull()
            val mix = page?.takeIf { it.videos.size > 1 }?.copy(id = mixId)
            if (mix != null) homeMixCache.put(videoId, mix)
            call.result.set(mix)
            return mix
        } finally {
            call.latch.countDown()
            homeMixInFlight.remove(videoId, call)
        }
    }

    /**
     * Trang kế tiếp của một mix dùng cho kệ gợi ý ở trang chủ.
     *
     * Giống [moreMixBlocking] nhưng không đọc/ghi [session] của trình phát, nên
     * kệ gợi ý có thể cuộn vô hạn mà không làm lệch nút Next/Previous
     * của video đang phát. Trả trang rỗng khi mix đã hết thay vì coi là lỗi.
     */
    fun moreHomeMixBlocking(mixId: String, anchorVideoId: String): MixPlaylist? {
        if (mixId.isBlank() || anchorVideoId.isBlank()) return null

        val page = runAppCatchingBlocking {
            YouTubeWebDataSource.mixPageBlocking(
                anchorVideoId = anchorVideoId,
                playlistId = mixId,
                includeAnchor = false
            )
        }.getOrNull() ?: return null

        return page.copy(
            id = mixId,
            // Trang rỗng nghĩa là mix đã quay vòng/hết video mới.
            hasMore = page.videos.isNotEmpty()
        )
    }

    /** Trang kế tiếp của mix đang phát (tối đa 25 video), nối dài vô hạn. */
    fun moreMixBlocking(mixId: String): MixPlaylist? {
        val current = synchronized(lock) {
            session?.takeIf { it.id == mixId }
        } ?: return null

        val page = runAppCatchingBlocking {
            YouTubeWebDataSource.mixPageBlocking(
                anchorVideoId = current.lastVideoId,
                playlistId = current.id,
                includeAnchor = false
            )
        }.getOrNull() ?: return null

        return synchronized(lock) {
            if (session?.id != current.id) return null
            // Ưu tiên video chưa xuất hiện gần đây; nếu YouTube đã quay vòng
            // về cùng một tập đề xuất thì vẫn lấy trang đó (bỏ đúng mốc hiện tại)
            // để danh sách Tiếp theo không bao giờ cạn.
            val fresh = page.videos.filter { it.id !in current.recentIds }
            val videos = if (fresh.isNotEmpty()) {
                fresh
            } else {
                page.videos.filter { it.id != current.lastVideoId }
            }
            current.recentIds.addAll(page.videos.map { it.id })
            while (current.recentIds.size > RECENT_WINDOW) {
                current.recentIds.removeFirst()
            }
            page.videos.lastOrNull()?.let { current.lastVideoId = it.id }
            MixPlaylist(
                id = current.id,
                title = current.title.ifBlank { page.title },
                videos = videos,
                // Chỉ dừng khi mạng/parse lỗi (trang rỗng), không dừng vì đã thấy id cũ.
                hasMore = page.videos.isNotEmpty()
            )
        }
    }

    private fun recentWindowOf(ids: List<String>): ArrayDeque<String> =
        ArrayDeque(ids.takeLast(RECENT_WINDOW))
}
