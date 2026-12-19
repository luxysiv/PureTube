package com.luxysiv.puretube.data.repository

import com.luxysiv.puretube.core.CoreJson
import com.luxysiv.puretube.core.JavaScriptBridge
import com.luxysiv.puretube.core.coreCall
import com.luxysiv.puretube.data.model.ChannelPage
import com.luxysiv.puretube.data.model.CommentPage
import com.luxysiv.puretube.data.model.CommentSort
import com.luxysiv.puretube.data.model.HomeFeedPage
import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.data.model.PlaybackData
import com.luxysiv.puretube.data.model.PlaylistPage
import com.luxysiv.puretube.data.model.SearchPage
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoDetails
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.error.AppResult
import com.luxysiv.puretube.error.runAppCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

/**
 * Public façade của data layer. Mọi network/parse/cache nằm ở Rust core; Kotlin
 * chỉ chuyển tham số và map JSON về model. UI/player giữ nguyên API cũ.
 */
object YouTubeDataRepository {

    private val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val warmupInFlight = AtomicInteger(0)
    private const val MAX_WARMUP_REQUESTS = 2
    private const val JS_TOKEN_TIMEOUT_MS = 300L

    private fun categoryName(category: VideoCategory): String = when (category) {
        VideoCategory.ALL -> "all"
        VideoCategory.MUSIC -> "music"
        VideoCategory.GAMING -> "gaming"
        VideoCategory.NEWS -> "news"
        VideoCategory.LEARNING -> "learning"
    }

    private suspend fun <T> fetch(
        method: String,
        payload: JSONObject.() -> Unit = {},
        mapper: (String) -> T?
    ): AppResult<T> = runAppCatching {
        mapper(coreCall(method, payload)) ?: throw IllegalStateException("Rust core returned no data")
    }

    suspend fun loadTrendingVideos(
        category: VideoCategory = VideoCategory.ALL,
        forceRefresh: Boolean = false
    ): AppResult<List<VideoItem>> = fetch("trending.videos", {
        put("category", categoryName(category))
        put("forceRefresh", forceRefresh)
    }) { raw -> CoreJson.videoItems(CoreJson.arrayOf(raw)) }

    suspend fun loadTrendingFeed(
        category: VideoCategory = VideoCategory.ALL,
        forceRefresh: Boolean = false,
        updatePagination: Boolean = true
    ): AppResult<HomeFeedPage> = fetch("trending.feed", {
        put("category", categoryName(category))
        put("forceRefresh", forceRefresh)
        put("updatePagination", updatePagination)
    }) { raw -> CoreJson.homeFeedPage(raw) }

    suspend fun loadMoreTrendingFeed(
        category: VideoCategory = VideoCategory.ALL
    ): AppResult<HomeFeedPage> = fetch("trending.more", {
        put("category", categoryName(category))
    }) { raw -> CoreJson.homeFeedPage(raw) }

    suspend fun searchVideosWithStatus(query: String): AppResult<List<VideoItem>> =
        fetch("search.videos", { put("query", query) }) { raw ->
            CoreJson.searchPage(raw)?.videos
        }

    suspend fun searchItemsWithStatus(query: String): AppResult<SearchPage> =
        fetch("search.items", { put("query", query) }) { raw -> CoreJson.searchPage(raw) }

    suspend fun loadMoreSearchItemsWithStatus(token: String): AppResult<SearchPage> =
        fetch("search.more", { put("token", token) }) { raw -> CoreJson.searchPage(raw) }

    suspend fun getPlaylistPage(
        playlistId: String,
        continuation: String = ""
    ): AppResult<PlaylistPage> = fetch("playlist.page", {
        put("playlistId", playlistId)
        put("continuation", continuation)
    }) { raw -> CoreJson.playlistPage(raw) }

    suspend fun getChannelPage(channelId: String): AppResult<ChannelPage> =
        fetch("channel.page", { put("channelId", channelId) }) { raw -> CoreJson.channelPage(raw) }

    suspend fun getChannelPageMore(
        channelId: String,
        continuation: String
    ): AppResult<ChannelPage> = fetch("channel.more", {
        put("channelId", channelId)
        put("continuation", continuation)
    }) { raw -> CoreJson.channelPage(raw) }

    suspend fun getSearchSuggestions(query: String, limit: Int = 10): AppResult<List<String>> =
        fetch("suggestions", {
            put("query", query)
            put("limit", limit)
        }) { raw -> CoreJson.strings(raw) }

    /**
     * Đường phát nóng: chỉ chờ Rust resolve player/plan. Metadata `next` được
     * nạp muộn qua [getPlaybackExtras] để bấm play không chờ phần phụ.
     */
    suspend fun getPlaybackData(video: VideoItem): AppResult<PlaybackData> {
        // `/player` cần token gắn videoId; GVS/SABR cần token gắn visitorData.
        // Lấy visitor và token player song song, rồi mint token GVS ngay khi có
        // visitor. Có ngân sách cố định: WebView chậm không được chặn đường phát.
        val tokens = withTimeoutOrNull(JS_TOKEN_TIMEOUT_MS) {
            coroutineScope {
                val visitorDeferred = async { JavaScriptBridge.visitorData() }
                val playerToken = async { JavaScriptBridge.mint(video.id) }
                val visitor = visitorDeferred.await()
                val gvsToken = visitor?.let { JavaScriptBridge.mint(it) }
                Triple(playerToken.await(), visitor, gvsToken)
            }
        }
        val poToken = tokens?.first
        val visitorData = tokens?.second
        val sabrPoToken = tokens?.third
        return fetch("playback", {
            put("videoId", video.id)
            put("poToken", poToken)
            put("sabrPoToken", sabrPoToken)
            put("visitorData", visitorData)
            put("subtitlePoToken", poToken)
        }) { raw -> CoreJson.playbackData(raw) }
    }

    /** Dữ liệu phụ: related/details/subtitles. Lỗi ở đây không ảnh hưởng phát. */
    suspend fun getPlaybackExtras(video: VideoItem): AppResult<PlaybackData> =
        fetch("playback.extras", { put("videoId", video.id) }) { raw ->
            CoreJson.playbackData(raw)
        }

    /**
     * Xoá plan đã resolve khi nguồn lỗi (đổi IP/403) để lần sau lấy URL mới.
     * Phải await: nếu xoá chưa xong thì resolve ngay sau đó vẫn trúng cache cũ.
     */
    suspend fun invalidatePlayback(videoId: String) {
        if (videoId.isBlank()) return
        runCatching { coreCall("playback.invalidate") { put("videoId", videoId) } }
    }

    /** Warm-up fire-and-forget từ thẻ video; tối đa 2 request cùng lúc. */
    fun warmUp(videoId: String) {
        if (videoId.isBlank()) return
        while (true) {
            val current = warmupInFlight.get()
            if (current >= MAX_WARMUP_REQUESTS) return
            if (warmupInFlight.compareAndSet(current, current + 1)) break
        }
        warmupScope.launch {
            try {
                coreCall("playback.warm") { put("videoId", videoId) }
            } catch (_: Throwable) {
                // warm-up là tối ưu, không được ảnh hưởng UI.
            } finally {
                warmupInFlight.decrementAndGet()
            }
        }
    }

    suspend fun getVideoDetails(videoId: String): AppResult<VideoDetails> =
        fetch("video.details", { put("videoId", videoId) }) { raw ->
            val o = CoreJson.objectOf(raw)
            CoreJson.videoDetails(o)
        }

    suspend fun getMixPlaylist(videoId: String): AppResult<MixPlaylist> =
        fetch("mix", { put("videoId", videoId) }) { raw -> CoreJson.mixPlaylist(raw) }

    suspend fun getHomeMix(videoId: String): AppResult<MixPlaylist> =
        fetch("home.mix", { put("videoId", videoId) }) { raw -> CoreJson.mixPlaylist(raw) }

    suspend fun getMoreMix(mixId: String): AppResult<MixPlaylist> =
        fetch("mix.more", { put("mixId", mixId) }) { raw -> CoreJson.mixPlaylist(raw) }

    suspend fun getMoreHomeMix(
        mixId: String,
        anchorVideoId: String
    ): AppResult<MixPlaylist> = fetch("home.mix.more", {
        put("mixId", mixId)
        put("anchorVideoId", anchorVideoId)
    }) { raw -> CoreJson.mixPlaylist(raw) }

    suspend fun getComments(
        videoId: String,
        loadMore: Boolean,
        sort: CommentSort? = null
    ): AppResult<CommentPage> = fetch("comments", {
        put("videoId", videoId)
        put("loadMore", loadMore)
        sort?.let { put("sort", it.name.lowercase()) }
    }) { raw -> CoreJson.commentPage(raw) }

    suspend fun getCommentReplies(
        videoId: String,
        commentId: String,
        loadMore: Boolean
    ): AppResult<CommentPage> = fetch("replies", {
        put("videoId", videoId)
        put("commentId", commentId)
        put("loadMore", loadMore)
    }) { raw -> CoreJson.commentPage(raw) }
}
