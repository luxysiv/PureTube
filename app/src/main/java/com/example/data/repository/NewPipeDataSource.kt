package com.example.data.repository

import com.example.data.model.PlaybackPlan
import com.example.data.model.PlaybackSource
import com.example.data.model.VideoItem
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandlerFactory
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Nguồn dữ liệu YouTube qua **NewPipe Extractor** (trích xuất trực tiếp, không API key).
 *
 * Mọi hàm đều *blocking* — chỉ được gọi trên Dispatchers.IO.
 * Khi extractor lỗi (YouTube đổi giao thức...), các hàm trả về rỗng/null để
 * [YouTubeDataRepository] chuyển sang InnerTube/Web làm dự phòng.
 */
object NewPipeDataSource {

    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private const val MIME_DASH = "application/dash+xml"
    private const val MIME_HLS = "application/x-mpegURL"
    private const val MIME_MP4 = "video/mp4"

    private val initLock = Any()

    @Volatile
    private var initialized = false

    /** Downloader dùng OkHttp — thay thế lớp downloader mặc định (chưa có trong thư viện). */
    private class NewPipeOkHttpDownloader : Downloader() {

        private val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        @Throws(IOException::class)
        override fun execute(req: Request): Response {
            val builder = okhttp3.Request.Builder().url(req.url())

            // Header mặc định (extractor có thể ghi đè sau)
            builder.header("User-Agent", DESKTOP_USER_AGENT)
            builder.header("Cookie", "SOCS=CAI")
            val localizationCode = req.localization()?.localizationCode
            if (!localizationCode.isNullOrBlank()) {
                builder.header("Accept-Language", localizationCode)
            }

            var contentType: String? = null
            req.headers()?.forEach { (name, values) ->
                if (name.isNullOrBlank() || values.isNullOrEmpty()) return@forEach
                if (name.equals("Content-Type", ignoreCase = true)) {
                    contentType = values.joinToString(", ")
                }
                builder.header(name, values.joinToString(", "))
            }

            val data = req.dataToSend()
            if (data != null && data.isNotEmpty()) {
                val mediaType = (contentType ?: "application/x-www-form-urlencoded")
                    .toMediaTypeOrNull()
                    ?: "application/octet-stream".toMediaType()
                builder.method(req.httpMethod(), data.toRequestBody(mediaType))
            } else if (!req.httpMethod().equals("GET", ignoreCase = true)) {
                builder.method(req.httpMethod(), null)
            }

            client.newCall(builder.build()).execute().use { resp ->
                val headerMap = HashMap<String, List<String>>()
                for (name in resp.headers.names()) {
                    headerMap[name] = resp.headers.values(name)
                }
                return Response(
                    resp.code,
                    resp.message,
                    headerMap,
                    resp.body?.string().orEmpty(),
                    resp.request.url.toString()
                )
            }
        }
    }

    private fun ensureInit() {
        if (initialized) return
        synchronized(initLock) {
            if (initialized) return
            NewPipe.init(
                NewPipeOkHttpDownloader(),
                Localization("vi", "VN"),
                ContentCountry("VN")
            )
            initialized = true
        }
    }

    // ------------------------------------------------------------------
    // Danh sách (search)
    // ------------------------------------------------------------------

    /** Tìm kiếm video trên YouTube (chỉ video). Trả về rỗng nếu extractor lỗi. */
    fun searchBlocking(query: String, limit: Int = 25): List<VideoItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return try {
            ensureInit()
            val queryHandler: SearchQueryHandlerFactory = ServiceList.YouTube.searchQHFactory
            val info = SearchInfo.getInfo(
                ServiceList.YouTube,
                queryHandler.fromQuery(trimmed, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), "")
            )
            info.relatedItems
                .orEmpty()
                .filterIsInstance<StreamInfoItem>()
                .mapNotNull { it.toVideoItem() }
                .take(limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ------------------------------------------------------------------
    // Thông tin stream (metadata + URL phát)
    // ------------------------------------------------------------------

    /** Lấy [StreamInfo] (metadata đầy đủ + URL stream) của một video. */
    fun streams(videoId: String): StreamInfo? {
        if (videoId.isBlank()) return null
        return try {
            ensureInit()
            val info = StreamInfo.getInfo(
                ServiceList.YouTube,
                "https://www.youtube.com/watch?v=$videoId"
            )
            if (info.name.isBlank()) null else info
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Chuyển [StreamInfo] thành kế hoạch phát cho ExoPlayer.
     *
     * Video thường: progressive MP4 trước (một luồng ghép sẵn, tương thích nhất),
     * rồi HLS, cuối cùng DASH. Live: DASH → HLS → progressive vì live thường chỉ
     * có manifest.
     */
    fun buildPlaybackPlan(info: StreamInfo): PlaybackPlan? {
        val progressive = info.videoStreams
            .orEmpty()
            .filter { !it.isVideoOnly && it.content.isNotBlank() }
            .sortedByDescending { it.height }
            .map { stream ->
                // MediaFormat.mimeType: "video/mp4" / "video/3gpp" / "video/webm"...
                PlaybackSource(stream.content, stream.format?.mimeType ?: MIME_MP4)
            }

        val dash = info.dashMpdUrl?.takeIf { it.isNotBlank() }?.let {
            PlaybackSource(it, MIME_DASH)
        }
        val hls = info.hlsUrl?.takeIf { it.isNotBlank() }?.let {
            PlaybackSource(it, MIME_HLS)
        }

        val isLive = info.streamType == StreamType.LIVE_STREAM ||
            info.streamType == StreamType.AUDIO_LIVE_STREAM

        val candidates = if (isLive) {
            listOfNotNull(dash, hls) + progressive
        } else {
            progressive + listOfNotNull(hls, dash)
        }

        if (candidates.isEmpty()) return null
        val qualities = info.videoStreams
            .orEmpty()
            .map { it.height }
            .filter { it > 0 }
            .distinct()
            .sortedDescending()
        return PlaybackPlan(
            candidates = candidates,
            isLive = isLive,
            qualities = qualities
        )
    }

    /** Metadata ĐẦY ĐỦ của video theo ID (dùng khi người dùng dán liên kết). */
    fun resolveVideoBlocking(videoId: String): VideoItem? {
        val info = streams(videoId) ?: return null
        return VideoItem(
            id = videoId,
            title = info.name,
            channelTitle = info.uploaderName?.takeIf { it.isNotBlank() } ?: "YouTube",
            channelId = extractChannelId(info.uploaderUrl),
            description = info.description?.content.orEmpty(),
            duration = formatDuration(info.duration),
            viewCount = formatViewCount(info.viewCount),
            publishedTime = info.textualUploadDate.orEmpty(),
            thumbnailUrl = info.thumbnails?.lastOrNull()?.url
                ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
            category = "Liên kết"
        )
    }

    /**
     * Lấy CẢ kế hoạch phát LẪN danh sách video liên quan THẬT trong một lần gọi
     * extractor (StreamInfo đã chứa sẵn relatedItems, không cần request thêm).
     */
    fun playbackAndRelatedBlocking(videoId: String): Pair<PlaybackPlan?, List<VideoItem>>? {
        val info = streams(videoId) ?: return null
        val plan = buildPlaybackPlan(info)
        val related = info.relatedItems
            .orEmpty()
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { it.toVideoItem() }
            .filter { it.id != videoId }
            .distinctBy { it.id }
        return plan to related
    }

    // ------------------------------------------------------------------
    // Ánh xạ & định dạng
    // ------------------------------------------------------------------

    private fun StreamInfoItem.toVideoItem(): VideoItem? {
        val id = extractVideoId(url) ?: return null
        val title = name?.takeIf { it.isNotBlank() } ?: return null
        return VideoItem(
            id = id,
            title = title,
            channelTitle = uploaderName?.takeIf { it.isNotBlank() } ?: "YouTube",
            channelId = extractChannelId(uploaderUrl),
            description = shortDescription.orEmpty(),
            duration = formatDuration(duration),
            viewCount = formatViewCount(viewCount),
            publishedTime = textualUploadDate.orEmpty(),
            thumbnailUrl = thumbnails?.lastOrNull()?.url
                ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
            category = "YouTube"
        )
    }

    fun extractVideoId(url: String): String? {
        Regex("[?&]v=([A-Za-z0-9_-]{11})").find(url)?.let { return it.groupValues[1] }
        Regex("(?:shorts|live|embed)/([A-Za-z0-9_-]{11})").find(url)?.let { return it.groupValues[1] }
        return null
    }

    private fun extractChannelId(uploaderUrl: String?): String {
        if (uploaderUrl.isNullOrBlank()) return ""
        return Regex("/channel/(UC[A-Za-z0-9_-]+)").find(uploaderUrl)?.groupValues?.get(1) ?: ""
    }

    /** "1:02:03" / "4:05" theo kiểu YouTube; "--:--" nếu không có thời lượng (live...). */
    private fun formatDuration(totalSeconds: Long): String {
        if (totalSeconds <= 0) return "--:--"
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(java.util.Locale.US, "%d:%02d", m, s)
        }
    }

    /** "1,2 tỷ lượt xem" / "345 tr lượt xem" / "12 N lượt xem" — đúng kiểu YouTube tiếng Việt. */
    private fun formatViewCount(count: Long): String {
        if (count <= 0) return ""
        fun compact(value: Long, divisor: Long, suffix: String): String {
            val v = value.toDouble() / divisor
            val text = if (v >= 100) {
                String.format(java.util.Locale.US, "%.0f", v)
            } else {
                String.format(java.util.Locale.US, "%.1f", v)
            }
            return text.replace('.', ',') + " $suffix"
        }
        val compacted = when {
            count >= 1_000_000_000L -> compact(count, 1_000_000_000L, "tỷ")
            count >= 1_000_000L -> compact(count, 1_000_000L, "tr")
            count >= 1_000L -> compact(count, 1_000L, "N")
            else -> count.toString()
        }
        return "$compacted lượt xem"
    }
}
