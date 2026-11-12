package com.luxysiv.puretube.data.repository

import com.luxysiv.puretube.data.model.CommentPage
import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.data.model.PlaybackData
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoDetails
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.error.AppError
import com.luxysiv.puretube.error.AppResult
import com.luxysiv.puretube.error.runAppCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Nguồn dữ liệu video của app.
 *
 * Nguồn dữ liệu:
 *  1. InnerTube `player` — luồng phát DASH/HLS/progressive và metadata cơ bản.
 *  2. InnerTube `next` — chi tiết video, video liên quan, bình luận.
 *  3. InnerTube `browse` — feed danh mục Trang chủ (không dùng tìm kiếm).
 *  4. InnerTube `search` + parse trang youtube.com — tìm kiếm dự phòng.
 *
 * Không còn danh sách video hard-code: khi ngoại tuyến, feed trả về lỗi để UI
 * hiển thị trạng thái ngoại tuyến và nút thử lại.
 *
 * Mọi API công khai trả [AppResult] thay vì `null`/danh sách rỗng, nhờ đó tầng
 * UI phân biệt được "không có dữ liệu" với lỗi mạng/dữ liệu hỏng.
 */
object YouTubeDataRepository {

    private const val FEED_CACHE_TTL_MS = 5 * 60 * 1000L
    private const val FEED_CACHE_MAX_ENTRIES = 8
    private val feedCache = ExpiringLruCache<VideoCategory, List<VideoItem>>(
        ttlMs = FEED_CACHE_TTL_MS,
        maxEntries = FEED_CACHE_MAX_ENTRIES
    )

    /**
     * Mỗi danh mục có một lock riêng để coalesce request đồng thời: tab Trang
     * chủ và các luồng khác có thể cùng xin một feed, chỉ request đầu tiên đi
     * mạng, các request sau dùng kết quả vừa cache.
     */
    private val feedLocks = ConcurrentHashMap<VideoCategory, Mutex>()

    /** Kết quả tải feed nội bộ: giữ cả trường hợp request thành công nhưng rỗng. */
    private data class FeedFetch(
        val videos: List<VideoItem>,
        val loaded: Boolean
    )

    /**
     * Feed công khai của từng tab Trang chủ.
     *
     * Tất cả đều là endpoint `browse` thật của YouTube, không dùng tìm kiếm:
     * - Âm nhạc: bảng xếp hạng YouTube Music (FEmusic_charts → playlist chart).
     * - Trò chơi: trang Gaming của YouTube, tab Thịnh hành.
     * - Tin tức / Học tập: trang đích `FEnews_destination` / `FElearning_destination`.
     *
     * Các danh mục không có feed công khai tương ứng (Công nghệ, Lofi, Podcast)
     * không còn trong [VideoCategory] để tránh giả lập bằng tìm kiếm.
     */
    private val CATEGORY_FEEDS: Map<VideoCategory, List<YouTubeBrowseFeed>> = mapOf(
        VideoCategory.MUSIC to listOf(YouTubeBrowseFeed.MusicCharts),
        VideoCategory.GAMING to listOf(
            YouTubeBrowseFeed.Browse(
                browseId = "FEgaming_destination",
                params = "Egh0cmVuZGluZw=="
            )
        ),
        VideoCategory.NEWS to listOf(
            YouTubeBrowseFeed.Browse(browseId = "FEnews_destination")
        ),
        VideoCategory.LEARNING to listOf(
            YouTubeBrowseFeed.Browse(browseId = "FElearning_destination")
        )
    )

    /**
     * Feed của màn hình Trang chủ — lấy từ các feed `browse` công khai của
     * YouTube, có cache 5 phút. "Tất cả" trộn mọi danh mục có feed.
     */
    suspend fun loadTrendingVideos(
        category: VideoCategory = VideoCategory.ALL,
        forceRefresh: Boolean = false
    ): AppResult<List<VideoItem>> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cachedFeed(category)?.let { return@withContext AppResult.Success(it) }
        }

        // Coalesce các request đồng thời cho cùng danh mục. Kiểm tra cache lại
        // bên trong lock: request thứ hai (kể cả forceRefresh) dùng kết quả mà
        // request đầu vừa tải thay vì gọi mạng lần nữa.
        val lock = feedLocks.getOrPut(category) { Mutex() }
        lock.withLock {
            cachedFeed(category)?.let { return@withLock AppResult.Success(it) }

            val fetched = runAppCatching {
                if (category == VideoCategory.ALL) {
                    fetchAllCategoryFeeds()
                } else {
                    fetchCategoryFeed(category)
                }
            }
            val fetch = fetched.getOrNull()
                ?: return@withLock AppResult.Failure(
                    fetched.errorOrNull() ?: AppError.Unknown()
                )

            if (fetch.videos.isNotEmpty()) {
                putFeedCache(category, fetch.videos)
            }
            if (fetch.loaded) {
                AppResult.Success(fetch.videos)
            } else {
                AppResult.Failure(AppError.Network())
            }
        }
    }

    /**
     * Tìm kiếm video.
     *
     * - Query rỗng: `Success(emptyList())`.
     * - Hoàn tất không có exception: `Success(videos)` (kể cả rỗng = không có kết quả khớp).
     * - Exception không bắt được từ tầng dưới: `Failure(...)`.
     *
     * Tránh gán nhãn sai "lỗi mạng" cho trường hợp tìm kiếm hợp lệ nhưng không có kết quả.
     */
    suspend fun searchVideosWithStatus(query: String): AppResult<List<VideoItem>> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                return@withContext AppResult.Success(emptyList())
            }

            // InnerTube `search`; nếu rỗng/lỗi đã xử lý bên trong thì parse trang youtube.com.
            runAppCatching { YouTubeWebDataSource.search(trimmed) }.fold(
                onSuccess = { videos -> AppResult.Success(videos) },
                onFailure = { AppResult.Failure(it) }
            )
        }

    private fun cachedFeed(category: VideoCategory): List<VideoItem>? =
        feedCache.get(category)

    private fun putFeedCache(category: VideoCategory, videos: List<VideoItem>) {
        feedCache.put(category, videos)
    }

    /** Gợi ý tìm kiếm THẬT (YouTube autocomplete) — danh sách chữ như khi gõ trên youtube.com. */
    suspend fun getSearchSuggestions(query: String, limit: Int = 10): AppResult<List<String>> =
        runAppCatching { SearchSuggestionDataSource.suggestions(query, limit) }

    /**
     * Lấy kế hoạch phát (DASH tự dựng/HLS/progressive) và danh sách video liên
     * quan của video bằng InnerTube `player` + `next`.
     * Trả lỗi khi mọi client player đều không trả luồng dùng được.
     */
    suspend fun getPlaybackData(video: VideoItem): AppResult<PlaybackData> =
        withContext(Dispatchers.IO) {
            load {
                YouTubePlayerDataSource.playbackBlocking(video.id)?.let { player ->
                    // Metadata `next` là phần phụ: lỗi ở đây không làm mất luồng phát.
                    val metadata = runAppCatching {
                        YouTubeMetadataDataSource.fetchBlocking(video.id)
                    }.getOrNull()
                    PlaybackData(
                        plan = player.plan,
                        related = metadata?.related.orEmpty(),
                        details = mergeDetails(player.details, metadata?.details)
                    )
                }
            }
        }

    /** Thông tin chi tiết của video (mô tả đầy đủ...) khi khôi phục phiên xem. */
    suspend fun getVideoDetails(videoId: String): AppResult<VideoDetails> =
        withContext(Dispatchers.IO) {
            load {
                YouTubeMetadataDataSource.cachedBlocking(videoId)?.details
                    ?: YouTubeMetadataDataSource.fetchBlocking(videoId)?.details
            }
        }

    /** "Danh sách kết hợp" YouTube của video; lỗi khi không lấy được (dùng related làm dự phòng). */
    suspend fun getMixPlaylist(videoId: String): AppResult<MixPlaylist> =
        withContext(Dispatchers.IO) {
            load { YouTubeMixDataSource.mixPlaylistBlocking(videoId) }
        }

    /**
     * Mix của một video vừa xem để dựng kệ gợi ý ở trang chủ.
     *
     * Không đụng tới phiên mix của trình phát, nhờ vậy trang chủ có thể tải
     * nhiều mix nền mà không làm lệch nút Next/Previous của video đang phát.
     */
    suspend fun getHomeMix(videoId: String): AppResult<MixPlaylist> =
        withContext(Dispatchers.IO) {
            load { YouTubeMixDataSource.homeMixBlocking(videoId) }
        }

    /** Trang kế tiếp của mix đang phát (tối đa 25 video). */
    suspend fun getMoreMix(mixId: String): AppResult<MixPlaylist> =
        withContext(Dispatchers.IO) {
            load { YouTubeMixDataSource.moreMixBlocking(mixId) }
        }

    /** Một trang bình luận thật; lỗi khi không tải được (mạng/JSON). */
    suspend fun getComments(videoId: String, loadMore: Boolean): AppResult<CommentPage> =
        withContext(Dispatchers.IO) {
            load { YouTubeCommentsDataSource.commentsBlocking(videoId, loadMore) }
        }

    /** Phản hồi thật của một bình luận; lỗi khi không tải được (mạng/JSON). */
    suspend fun getCommentReplies(
        videoId: String,
        commentId: String,
        loadMore: Boolean
    ): AppResult<CommentPage> = withContext(Dispatchers.IO) {
        load {
            YouTubeCommentsDataSource.commentRepliesBlocking(videoId, commentId, loadMore)
        }
    }

    /**
     * Gọi một nguồn trả nullable rồi chuẩn hoá thành [AppResult].
     *
     * `null` nghĩa là nguồn đã trả lời nhưng không có dữ liệu dùng được; exception
     * được quy về [AppError] tương ứng. Cancellation luôn được ném lại.
     */
    private suspend fun <T : Any> load(block: suspend () -> T?): AppResult<T> =
        runAppCatching { block() }.fold(
            onSuccess = { value ->
                if (value == null) {
                    AppResult.Failure(AppError.Unavailable())
                } else {
                    AppResult.Success(value)
                }
            },
            onFailure = { AppResult.Failure(it) }
        )

    /** Tải feed của một tab; `loaded = false` khi request thất bại. */
    private suspend fun fetchCategoryFeed(category: VideoCategory): FeedFetch {
        val feeds = CATEGORY_FEEDS[category].orEmpty()
        if (feeds.isEmpty()) return FeedFetch(emptyList(), loaded = false)

        val pages = feeds.map { YouTubeWebDataSource.categoryVideos(it) }
        return FeedFetch(
            videos = pages.filterNotNull().flatten().distinctBy { it.id },
            loaded = pages.any { it != null }
        )
    }

    /** "Tất cả": tải song song các feed danh mục rồi trộn xen kẽ. */
    private suspend fun fetchAllCategoryFeeds(): FeedFetch = coroutineScope {
        val feeds = CATEGORY_FEEDS.values.flatten()
        val pages = feeds.map { feed ->
            async { YouTubeWebDataSource.categoryVideos(feed) }
        }.awaitAll()

        FeedFetch(
            videos = interleave(pages.filterNotNull()).distinctBy { it.id }.take(60),
            loaded = pages.any { it != null }
        )
    }

    /**
     * Ghép metadata của `player` (mô tả, lượt xem) với `next` (ngày đăng,
     * lượt thích, người đăng ký, avatar). Trường nào nguồn phụ có dữ liệu thì
     * ưu tiên nguồn phụ.
     */
    private fun mergeDetails(base: VideoDetails?, extra: VideoDetails?): VideoDetails? {
        if (base == null) return extra
        if (extra == null) return base
        return VideoDetails(
            description = extra.description.ifBlank { base.description },
            viewCount = extra.viewCount.takeIf { it > 0 } ?: base.viewCount,
            likeCount = extra.likeCount.takeIf { it > 0 } ?: base.likeCount,
            publishedTime = extra.publishedTime.ifBlank { base.publishedTime },
            subscriberCount = extra.subscriberCount.takeIf { it > 0 } ?: base.subscriberCount,
            channelAvatarUrl = extra.channelAvatarUrl.ifBlank { base.channelAvatarUrl }
        )
    }

    private fun interleave(lists: List<List<VideoItem>>): List<VideoItem> {
        val merged = ArrayList<VideoItem>()
        val maxSize = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxSize) {
            for (list in lists) {
                if (i < list.size) merged.add(list[i])
            }
        }
        return merged
    }
}
