package com.example.data.repository

import com.example.data.model.PlaybackData
import com.example.data.model.PlaybackPlan
import com.example.data.model.VideoCategory
import com.example.data.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Nguồn dữ liệu video của app.
 *
 * Thứ tự ưu tiên khi tải dữ liệu:
 *  1. NewPipe Extractor — trích xuất trực tiếp từ YouTube (search, metadata, URL stream).
 *  2. YouTube online qua InnerTube API + parse trang youtube.com ([YouTubeWebDataSource]).
 *  3. Danh sách dự phòng [CURATED_VIDEOS] — CHỈ dùng khi thiết bị không có mạng.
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
     * Danh sách dự phòng CHỈ dùng khi không có mạng (video đều là ID thật, kiểm tra qua oEmbed).
     * Khi có mạng, feed sẽ lấy dữ liệu trực tiếp từ YouTube.
     */
    val CURATED_VIDEOS = listOf(
        VideoItem(
            id = "kXYiU_JCYtU",
            title = "Linkin Park - Numb (Official Music Video) [4K Upgrade]",
            channelTitle = "Linkin Park",
            duration = "03:07",
            viewCount = "2.3 tỷ lượt xem",
            publishedTime = "17 năm trước",
            category = "Âm nhạc",
            description = "The official music video for Linkin Park's 'Numb' - off their sophomore album Meteora."
        ),
        VideoItem(
            id = "jfKfPfyJRdk",
            title = "lofi hip hop radio 📚 - beats to relax/study to",
            channelTitle = "Lofi Girl",
            duration = "TRỰC TIẾP",
            viewCount = "54K đang xem",
            publishedTime = "Trực tiếp",
            category = "Lofi & Chill",
            description = "Peaceful lofi hip hop radio - 24/7 beats to study, relax, sleep and code to."
        ),
        VideoItem(
            id = "2Vv-BfVoq4g",
            title = "Ed Sheeran - Perfect (Official Music Video)",
            channelTitle = "Ed Sheeran",
            duration = "04:40",
            viewCount = "3.6 tỷ lượt xem",
            publishedTime = "6 năm trước",
            category = "Âm nhạc",
            description = "The official music video for Ed Sheeran - Perfect from album ÷ (Divide)."
        ),
        VideoItem(
            id = "knW7-x7Y7RE",
            title = "SƠN TÙNG M-TP | ĐỪNG LÀM TRÁI TIM ANH ĐAU | OFFICIAL MUSIC VIDEO",
            channelTitle = "Sơn Tùng M-TP Official",
            duration = "05:32",
            viewCount = "98 triệu lượt xem",
            publishedTime = "3 tháng trước",
            category = "Âm nhạc",
            description = "Official MV 'Đừng Làm Trái Tim Anh Đau' by Sơn Tùng M-TP."
        ),
        VideoItem(
            id = "fJ9rUzIMcZQ",
            title = "Queen - Bohemian Rhapsody (Official Video Remastered)",
            channelTitle = "Queen Official",
            duration = "05:59",
            viewCount = "1.7 tỷ lượt xem",
            publishedTime = "15 năm trước",
            category = "Âm nhạc",
            description = "Taken from A Night At The Opera, 1975. Queen - Bohemian Rhapsody."
        ),
        VideoItem(
            id = "3JZ_D3ELwOQ",
            title = "Mark Ronson - Uptown Funk (Official Video) ft. Bruno Mars",
            channelTitle = "Mark Ronson",
            duration = "04:30",
            viewCount = "5.1 tỷ lượt xem",
            publishedTime = "9 năm trước",
            category = "Âm nhạc",
            description = "Mark Ronson's official music video for 'Uptown Funk' ft. Bruno Mars."
        ),
        VideoItem(
            id = "kJQP7kiw5Fk",
            title = "Luis Fonsi - Despacito ft. Daddy Yankee",
            channelTitle = "Luis Fonsi",
            duration = "04:41",
            viewCount = "8.4 tỷ lượt xem",
            publishedTime = "7 năm trước",
            category = "Âm nhạc",
            description = "Despacito disponible en todas las plataformas digitales."
        ),
        VideoItem(
            id = "5qap5aO4i9A",
            title = "lofi hip hop radio - beats to sleep/chill to",
            channelTitle = "Lofi Girl",
            duration = "TRỰC TIẾP",
            viewCount = "28K đang xem",
            publishedTime = "Trực tiếp",
            category = "Lofi & Chill",
            description = "Chill beats to sleep, study and unwind after a long day."
        ),
        VideoItem(
            id = "dQw4w9WgXcQ",
            title = "Rick Astley - Never Gonna Give You Up (Official Music Video)",
            channelTitle = "Rick Astley",
            duration = "03:33",
            viewCount = "1.5 tỷ lượt xem",
            publishedTime = "14 năm trước",
            category = "Âm nhạc",
            description = "The official video for “Never Gonna Give You Up” by Rick Astley."
        ),
        VideoItem(
            id = "9bZkp7q19f0",
            title = "PSY - GANGNAM STYLE(강남스타일) M/V",
            channelTitle = "OfficialPsy",
            duration = "04:13",
            viewCount = "5.1 tỷ lượt xem",
            publishedTime = "11 năm trước",
            category = "Âm nhạc",
            description = "PSY - ‘GANGNAM STYLE(강남스타일)’ M/V from the 6th Album [PSY 6甲 part.1]"
        ),
        VideoItem(
            id = "CevxZvSJLk8",
            title = "Katy Perry - Roar (Official)",
            channelTitle = "Katy Perry",
            duration = "04:30",
            viewCount = "3.9 tỷ lượt xem",
            publishedTime = "10 năm trước",
            category = "Âm nhạc",
            description = "Official Music Video for 'Roar' performed by Katy Perry."
        ),
        VideoItem(
            id = "hTWKbfoikeg",
            title = "Nirvana - Smells Like Teen Spirit (Official Music Video)",
            channelTitle = "Nirvana",
            duration = "04:38",
            viewCount = "1.8 tỷ lượt xem",
            publishedTime = "14 năm trước",
            category = "Âm nhạc",
            description = "Official music video for Smells Like Teen Spirit by Nirvana remastered in HD."
        ),
        VideoItem(
            id = "09R8_2nJtjg",
            title = "Maroon 5 - Sugar (Official Music Video)",
            channelTitle = "Maroon 5",
            duration = "05:01",
            viewCount = "4.0 tỷ lượt xem",
            publishedTime = "9 năm trước",
            category = "Âm nhạc",
            description = "Maroon 5 crash real weddings across Los Angeles to perform Sugar."
        )
    )

    /** Các truy vấn dùng để trộn thành feed "Tất cả" khi YouTube không còn cung cấp trang Trending. */
    private val HOME_FEED_QUERIES = listOf(
        VideoCategory.MUSIC,
        VideoCategory.GAMING,
        VideoCategory.NEWS,
        VideoCategory.TECH
    )

    fun extractVideoId(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        // Direct 11-char ID
        if (trimmed.matches(Regex("^[a-zA-Z0-9_-]{11}$"))) {
            return trimmed
        }

        val host = "(?:https?://)?(?:www\\.|m\\.|music\\.)?(?:youtube\\.com|youtube-nocookie\\.com)"
        val patterns = listOf(
            "$host/watch\\?(?:[^#]*&)?v=([a-zA-Z0-9_-]{11})",
            "(?:https?://)?youtu\\.be/([a-zA-Z0-9_-]{11})",
            "$host/embed/([a-zA-Z0-9_-]{11})",
            "$host/shorts/([a-zA-Z0-9_-]{11})",
            "$host/live/([a-zA-Z0-9_-]{11})",
            "$host/v/([a-zA-Z0-9_-]{11})"
        )

        for (patternStr in patterns) {
            val matcher = java.util.regex.Pattern
                .compile(patternStr, java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(trimmed)
            if (matcher.find()) {
                val group = matcher.group(1)
                if (!group.isNullOrEmpty()) {
                    return group
                }
            }
        }
        return null
    }

    /**
     * Feed của màn hình Trang chủ — luôn lấy từ YouTube online, có cache 5 phút.
     * "Tất cả" = trộn kết quả của several truy vấn phổ biến (YouTube đã gỡ trang Trending).
     */
    suspend fun loadTrendingVideos(
        category: VideoCategory = VideoCategory.ALL,
        forceRefresh: Boolean = false
    ): FeedResult = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cachedFeed(category)?.let { return@withContext FeedResult(it, true) }
        }

        val online = if (category == VideoCategory.ALL) {
            fetchHomeFeed()
        } else {
            searchOnline(category.query)
        }

        if (online.isNotEmpty()) {
            putFeedCache(category, online)
            FeedResult(online, isOnline = true)
        } else {
            // Ngoại tuyến / YouTube lỗi: dùng danh sách dự phòng
            FeedResult(curatedFor(category), isOnline = false)
        }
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

            // Người dùng dán link hoặc dán thẳng ID video
            val directId = extractVideoId(trimmed)
            if (directId != null) {
                val resolved = resolveVideo(directId)
                return@withContext SearchResult(listOf(resolved), isOnline = true, failed = false)
            }

            // NewPipe Extractor trước, InnerTube (parse trang) làm dự phòng
            val online = searchOnline(trimmed)
            if (online.isNotEmpty()) {
                return@withContext SearchResult(online, isOnline = true, failed = false)
            }

            // Ngoại tuyến: tìm trong danh sách dự phòng
            val fallback = CURATED_VIDEOS.filter {
                it.title.contains(trimmed, ignoreCase = true) ||
                    it.channelTitle.contains(trimmed, ignoreCase = true) ||
                    it.category.contains(trimmed, ignoreCase = true) ||
                    it.description.contains(trimmed, ignoreCase = true)
            }
            SearchResult(fallback, isOnline = false, failed = fallback.isEmpty())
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
     * Lấy metadata THẬT của video theo ID/link (dùng khi người dùng dán liên kết),
     * không còn hiển thị "Video YouTube (id)" chung chung nữa.
     */
    suspend fun resolveVideo(videoId: String): VideoItem = withContext(Dispatchers.IO) {
        // NewPipe Extractor: metadata đầy đủ nhất (title, kênh, thời lượng, lượt xem...)
        val fromExtractor = runCatching { NewPipeDataSource.resolveVideoBlocking(videoId) }
            .getOrNull()
        if (fromExtractor != null) return@withContext fromExtractor

        YouTubeWebDataSource.resolveVideo(videoId) ?: placeholderVideo(videoId)
    }

    /**
     * Lấy kế hoạch phát (URL stream DASH/HLS/progressive) VÀ danh sách video liên quan
     * THẬT của video qua NewPipe Extractor (một lần gọi duy nhất).
     * Trả về null khi extractor không lấy được thông tin video.
     */
    suspend fun getPlaybackData(video: VideoItem): PlaybackData? = withContext(Dispatchers.IO) {
        runCatching {
            val (plan, related) = NewPipeDataSource.playbackAndRelatedBlocking(video.id)
                ?: return@runCatching null
            PlaybackData(plan = plan, related = related)
        }.getOrNull()
    }

    /** Tìm kiếm online: NewPipe Extractor trước, InnerTube (parse trang) làm dự phòng. */
    private suspend fun searchOnline(query: String): List<VideoItem> {
        val fromExtractor = runCatching { NewPipeDataSource.searchBlocking(query) }
            .getOrDefault(emptyList())
        if (fromExtractor.isNotEmpty()) return fromExtractor
        return runCatching { YouTubeWebDataSource.search(query) }.getOrDefault(emptyList())
    }

    private suspend fun fetchHomeFeed(): List<VideoItem> = coroutineScope {
        val results = HOME_FEED_QUERIES.map { category ->
            async {
                searchOnline(category.query)
            }
        }.awaitAll()

        // Xếp xen kẽ từng nhóm để feed có sự pha trộn tự nhiên
        val merged = ArrayList<VideoItem>()
        val maxSize = results.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxSize) {
            for (list in results) {
                if (i < list.size) merged.add(list[i])
            }
        }
        merged.distinctBy { it.id }.take(60)
    }

    private fun curatedFor(category: VideoCategory): List<VideoItem> {
        if (category == VideoCategory.ALL) return CURATED_VIDEOS
        // Không trả cả danh sách khi category không khớp: tránh hiển thị video
        // không liên quan dưới nhãn "ngoại tuyến".
        return CURATED_VIDEOS.filter {
            it.category.equals(category.displayName, ignoreCase = true) ||
                it.title.contains(category.query, ignoreCase = true)
        }
    }

    private fun placeholderVideo(videoId: String) = VideoItem(
        id = videoId,
        title = "Video YouTube ($videoId)",
        channelTitle = "Phát từ liên kết",
        duration = "--:--",
        viewCount = "",
        publishedTime = "",
        category = "Liên kết"
    )
}
