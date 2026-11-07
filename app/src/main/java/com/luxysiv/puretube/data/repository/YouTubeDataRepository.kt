package com.luxysiv.puretube.data.repository

import com.luxysiv.puretube.data.model.CommentPage
import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.data.model.PlaybackData
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoDetails
import com.luxysiv.puretube.data.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Nguồn dữ liệu video của app.
 *
 * Nguồn dữ liệu:
 *  1. InnerTube `player` — luồng phát DASH/HLS/progressive và metadata cơ bản.
 *  2. InnerTube `next` — chi tiết video, video liên quan, bình luận.
 *  3. InnerTube `browse` — feed danh mục Trang chủ (không dùng tìm kiếm).
 *  4. InnerTube `search` + parse trang youtube.com — tìm kiếm dự phòng.
 *
 * Không còn danh sách video hard-code: khi ngoại tuyến, feed trả về rỗng và
 * UI hiển thị trạng thái lỗi/ngoại tuyến để người dùng thử lại.
 */
/** Kết quả tải feed kèm nguồn dữ liệu, thay cho cờ global dễ bị race. */
data class FeedResult(
    val videos: List<VideoItem>,
    val isOnline: Boolean
)

/** Kết quả tìm kiếm: phân biệt "không có kết quả" với "lỗi mạng". */
data class SearchResult(
    val videos: List<VideoItem>,
    val isOnline: Boolean,
    val failed: Boolean
)

object YouTubeDataRepository {

    private const val FEED_CACHE_TTL_MS = 5 * 60 * 1000L
    private val feedCache = mutableMapOf<VideoCategory, Pair<Long, List<VideoItem>>>()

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
    ): FeedResult = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cachedFeed(category)?.let { return@withContext FeedResult(it, true) }
        }

        val result = if (category == VideoCategory.ALL) {
            fetchAllCategoryFeeds()
        } else {
            fetchCategoryFeed(category)
        }

        if (result.videos.isNotEmpty()) {
            putFeedCache(category, result.videos)
        }
        result
    }

    suspend fun getTrendingVideos(category: VideoCategory = VideoCategory.ALL): List<VideoItem> =
        loadTrendingVideos(category).videos

    /** Tìm kiếm video — trả kèm trạng thái mạng để UI phân biệt rỗng và lỗi. */
    suspend fun searchVideosWithStatus(query: String): SearchResult =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                return@withContext SearchResult(emptyList(), isOnline = true, failed = false)
            }

            // InnerTube `search`; nếu lỗi thì parse trang kết quả youtube.com.
            val online = searchOnline(trimmed)
            if (online.isNotEmpty()) {
                return@withContext SearchResult(online, isOnline = true, failed = false)
            }

            // Không còn danh sách video hard-code để tìm khi ngoại tuyến.
            SearchResult(emptyList(), isOnline = false, failed = true)
        }

    suspend fun searchVideos(query: String): List<VideoItem> =
        searchVideosWithStatus(query).videos

    private fun cachedFeed(category: VideoCategory): List<VideoItem>? =
        synchronized(feedCache) {
            val cached = feedCache[category] ?: return@synchronized null
            val age = System.currentTimeMillis() - cached.first
            if (age in 0..FEED_CACHE_TTL_MS) cached.second else {
                feedCache.remove(category)
                null
            }
        }

    private fun putFeedCache(category: VideoCategory, videos: List<VideoItem>) {
        synchronized(feedCache) {
            feedCache[category] = System.currentTimeMillis() to videos
        }
    }

    /** Gợi ý tìm kiếm THẬT (YouTube autocomplete) — danh sách chữ như khi gõ trên youtube.com. */
    suspend fun getSearchSuggestions(query: String, limit: Int = 10): List<String> =
        SearchSuggestionDataSource.suggestions(query, limit)

    /**
     * Lấy kế hoạch phát (DASH tự dựng/HLS/progressive) và danh sách video liên
     * quan của video bằng InnerTube `player` + `next`.
     * Trả về null khi cả ba client player đều không trả luồng dùng được.
     */
    suspend fun getPlaybackData(video: VideoItem): PlaybackData? = withContext(Dispatchers.IO) {
        runCatching {
            val player = YouTubePlayerDataSource.playbackBlocking(video.id) ?: return@runCatching null
            val metadata = YouTubeMetadataDataSource.fetchBlocking(video.id)
            PlaybackData(
                plan = player.plan,
                related = metadata?.related.orEmpty(),
                details = mergeDetails(player.details, metadata?.details)
            )
        }.getOrNull()
    }

    /** Thông tin chi tiết của video (mô tả đầy đủ...) khi khôi phục phiên xem. */
    suspend fun getVideoDetails(videoId: String): VideoDetails? = withContext(Dispatchers.IO) {
        runCatching {
            YouTubeMetadataDataSource.cachedBlocking(videoId)?.details
                ?: YouTubeMetadataDataSource.fetchBlocking(videoId)?.details
        }.getOrNull()
    }

    /** "Danh sách kết hợp" YouTube của video; null khi không lấy được (dùng related làm dự phòng). */
    suspend fun getMixPlaylist(videoId: String): MixPlaylist? = withContext(Dispatchers.IO) {
        runCatching { YouTubeMixDataSource.mixPlaylistBlocking(videoId) }.getOrNull()
    }

    /**
     * Mix của một video vừa xem để dựng kệ gợi ý ở trang chủ.
     *
     * Không đụng tới phiên mix của trình phát, nhờ vậy trang chủ có thể tải
     * nhiều mix nền mà không làm lệch nút Next/Previous của video đang phát.
     */
    suspend fun getHomeMix(videoId: String): MixPlaylist? = withContext(Dispatchers.IO) {
        runCatching { YouTubeMixDataSource.homeMixBlocking(videoId) }.getOrNull()
    }

    /** Trang kế tiếp của mix đang phát (tối đa 25 video). */
    suspend fun getMoreMix(mixId: String): MixPlaylist? = withContext(Dispatchers.IO) {
        runCatching { YouTubeMixDataSource.moreMixBlocking(mixId) }.getOrNull()
    }

    /** Một trang bình luận thật; null nghĩa là lỗi mạng. */
    suspend fun getComments(videoId: String, loadMore: Boolean): CommentPage? =
        withContext(Dispatchers.IO) {
            runCatching {
                YouTubeCommentsDataSource.commentsBlocking(videoId, loadMore)
            }.getOrNull()
        }

    /** Phản hồi thật của một bình luận; null nghĩa là lỗi mạng. */
    suspend fun getCommentReplies(
        videoId: String,
        commentId: String,
        loadMore: Boolean
    ): CommentPage? = withContext(Dispatchers.IO) {
        runCatching {
            YouTubeCommentsDataSource.commentRepliesBlocking(videoId, commentId, loadMore)
        }.getOrNull()
    }

    /** Tìm kiếm online: InnerTube `search`, dự phòng parse trang kết quả. */
    private suspend fun searchOnline(query: String): List<VideoItem> =
        runCatching { YouTubeWebDataSource.search(query) }.getOrDefault(emptyList())

    /** Tải feed của một tab; `isOnline = false` khi mọi request đều thất bại. */
    private suspend fun fetchCategoryFeed(category: VideoCategory): FeedResult {
        val feeds = CATEGORY_FEEDS[category].orEmpty()
        if (feeds.isEmpty()) return FeedResult(emptyList(), isOnline = false)

        val pages = feeds.map { YouTubeWebDataSource.categoryVideos(it) }
        return FeedResult(
            videos = pages.filterNotNull().flatten().distinctBy { it.id },
            isOnline = pages.any { it != null }
        )
    }

    /** "Tất cả": tải song song các feed danh mục rồi trộn xen kẽ. */
    private suspend fun fetchAllCategoryFeeds(): FeedResult = coroutineScope {
        val feeds = CATEGORY_FEEDS.values.flatten()
        val pages = feeds.map { feed ->
            async { YouTubeWebDataSource.categoryVideos(feed) }
        }.awaitAll()

        FeedResult(
            videos = interleave(pages.filterNotNull()).distinctBy { it.id }.take(60),
            isOnline = pages.any { it != null }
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
