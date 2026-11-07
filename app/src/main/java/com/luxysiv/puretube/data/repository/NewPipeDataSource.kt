package com.luxysiv.puretube.data.repository

import android.util.Base64
import com.luxysiv.puretube.data.model.CommentItem
import com.luxysiv.puretube.data.model.CommentPage
import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.data.model.PlaybackData
import com.luxysiv.puretube.data.model.PlaybackPlan
import com.luxysiv.puretube.data.model.PlaybackSource
import com.luxysiv.puretube.data.model.PlaybackSubtitle
import com.luxysiv.puretube.data.model.VideoDetails
import com.luxysiv.puretube.data.model.VideoItem
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandlerFactory
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.SubtitlesStream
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
    private const val DATA_URI_PREFIX = "data:application/dash+xml;base64,"
    private const val MIME_MP4 = "video/mp4"
    private const val MIME_VTT = "text/vtt"
    private const val MIME_TTML = "application/ttml+xml"
    private const val MIME_SRT = "application/x-subrip"

    /** Mix do YouTube trả mặc định 25 video/trang; dưới ngưỡng này coi là trang đầu bị thiếu. */
    private const val MIX_MIN_INITIAL_ITEMS = 10

    /** Tối đa số trang tự tải thêm khi trang đầu của mix quá ngắn, tránh chậm mở video. */
    private const val MIX_MAX_AUTO_PAGES = 2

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
     * Nguồn ưu tiên là manifest DASH **tự dựng** từ `videoOnlyStreams` +
     * `audioStreams` (xem [DashManifestBuilder]): YouTube chỉ trả các luồng
     * video nhiều độ phân giải ở nhóm video-only, nên nếu chỉ dùng
     * `videoStreams`/`dashMpdUrl` thì nút chọn chất lượng gần như vô tác dụng.
     *
     * Thứ tự dự phòng: DASH tự dựng → `dashMpdUrl` → HLS → progressive MP4.
     * Khi rơi xuống progressive, mỗi file là một chất lượng cố định và
     * [PlaybackPlan.candidateIndexFor] sẽ chọn đúng file theo mức đã lưu.
     */
    fun buildPlaybackPlan(info: StreamInfo): PlaybackPlan? {
        val progressiveStreams = info.videoStreams
            .orEmpty()
            .filter { !it.isVideoOnly && it.content.isNotBlank() }
        val progressive = progressiveStreams
            .sortedByDescending { it.height }
            .map { stream ->
                // MediaFormat.mimeType: "video/mp4" / "video/3gpp" / "video/webm"...
                PlaybackSource(
                    uri = stream.content,
                    mimeType = stream.format?.mimeType ?: MIME_MP4,
                    height = stream.height.takeIf { it > 0 }
                )
            }

        val isLive = info.streamType == StreamType.LIVE_STREAM ||
            info.streamType == StreamType.AUDIO_LIVE_STREAM

        // Live không có duration cố định nên SegmentBase/MPD tĩnh không dùng được.
        val generatedDash = if (isLive) null else DashManifestBuilder.build(info)
        val generated = generatedDash?.let { manifest ->
            PlaybackSource(
                uri = DATA_URI_PREFIX + Base64.encodeToString(
                    manifest.xml.toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP
                ),
                mimeType = MIME_DASH,
                isAdaptive = true
            )
        }

        val dash = info.dashMpdUrl?.takeIf { it.isNotBlank() }?.let {
            PlaybackSource(it, MIME_DASH, isAdaptive = true)
        }
        val hls = info.hlsUrl?.takeIf { it.isNotBlank() }?.let {
            PlaybackSource(it, MIME_HLS, isAdaptive = true)
        }

        // Manifest tự dựng → DASH → HLS → progressive. Mọi nguồn adaptive đều
        // giữ nguyên MediaItem khi đổi chất lượng (track selection), nên không
        // phải nạp lại video.
        val candidates = listOfNotNull(generated, dash, hls) + progressive

        if (candidates.isEmpty()) return null

        // Chỉ quảng bá những chiều cao thực sự chọn được. Manifest tự dựng biết
        // chính xác danh sách track; manifest của YouTube/HLS chỉ có thể suy ra
        // từ các VideoStream extractor trả về.
        val availableHeights = when {
            generatedDash != null -> generatedDash.videoHeights
            dash != null || hls != null ->
                info.videoStreams.orEmpty().map { it.height } +
                    info.videoOnlyStreams.orEmpty().map { it.height }
            else -> progressiveStreams.map { it.height }
        }
        val qualities = availableHeights
            .filter { it > 0 }
            .distinct()
            .sortedDescending()
        return PlaybackPlan(
            candidates = candidates,
            isLive = isLive,
            qualities = qualities,
            subtitles = buildSubtitles(info.subtitles)
        )
    }

    /**
     * Chuyển phụ đề NewPipe thành cấu hình tải kèm cho ExoPlayer.
     *
     * YouTube trả phụ đề dưới dạng URL riêng (không nằm trong luồng video), nên
     * nếu không lấy danh sách này thì player không có track text nào để bật CC.
     *
     * Mỗi ngôn ngữ chỉ giữ một track: bản do người tạo video cung cấp được ưu
     * tiên hơn bản tự động. Track mặc định là bản không tự động cùng ngôn ngữ
     * thiết bị (nếu có).
     */
    private fun buildSubtitles(streams: List<SubtitlesStream>): List<PlaybackSubtitle> {
        val deviceLanguage = java.util.Locale.getDefault().language.lowercase()
        fun matchesDevice(languageTag: String): Boolean {
            if (deviceLanguage.isBlank()) return false
            val tag = languageTag.lowercase()
            return tag == deviceLanguage || tag.startsWith("$deviceLanguage-")
        }

        val mapped = streams
            .asSequence()
            .filter { it.isUrl && it.content.isNotBlank() }
            .sortedWith(
                compareBy<SubtitlesStream> { it.isAutoGenerated }
                    .thenByDescending { matchesDevice(it.languageTag) }
            )
            .mapNotNull { stream ->
                val format = stream.format ?: return@mapNotNull null
                val mimeType = subtitleMimeType(format) ?: return@mapNotNull null
                PlaybackSubtitle(
                    uri = stream.content,
                    mimeType = mimeType,
                    languageTag = stream.languageTag,
                    label = buildString {
                        append(stream.displayLanguageName)
                        if (stream.isAutoGenerated) append(" (tự động)")
                    },
                    isAutoGenerated = stream.isAutoGenerated
                )
            }
            // distinctBy giữ phần tử đầu tiên, tức bản không tự động và cùng
            // ngôn ngữ thiết bị đã được xếp lên trước.
            .distinctBy { it.languageTag }
            .toList()

        val defaultTag = mapped.firstOrNull {
            !it.isAutoGenerated && matchesDevice(it.languageTag)
        }?.languageTag
            ?: mapped.firstOrNull { matchesDevice(it.languageTag) }?.languageTag
            ?: mapped.firstOrNull { !it.isAutoGenerated }?.languageTag

        return mapped
            .map { it.copy(isDefault = it.languageTag == defaultTag) }
            .sortedWith(
                compareByDescending<PlaybackSubtitle> { it.isDefault }
                    .thenBy { it.isAutoGenerated }
                    .thenBy { it.label }
            )
    }

    /** MIME mà Media3 có bộ giải mã tương ứng; định dạng lạ (srv1-3...) bị bỏ qua. */
    private fun subtitleMimeType(format: MediaFormat): String? = when (format) {
        MediaFormat.VTT -> MIME_VTT
        MediaFormat.TTML -> MIME_TTML
        MediaFormat.SRT -> MIME_SRT
        else -> null
    }

    /**
     * Lấy kế hoạch phát, danh sách video liên quan THẬT và thông tin chi tiết
     * (mô tả đầy đủ, lượt xem/thích, avatar kênh) trong một lần gọi extractor.
     */
    fun playbackAndRelatedBlocking(videoId: String): PlaybackData? {
        val info = streams(videoId) ?: return null
        val plan = buildPlaybackPlan(info)
        val related = info.relatedItems
            .orEmpty()
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { it.toVideoItem() }
            .filter { it.id != videoId }
            .distinctBy { it.id }
        return PlaybackData(
            plan = plan,
            related = related,
            details = info.toVideoDetails()
        )
    }

    /** Chỉ lấy thông tin chi tiết (dùng khi khôi phục phiên đang phát). */
    fun videoDetailsBlocking(videoId: String): VideoDetails? =
        streams(videoId)?.toVideoDetails()

    // ------------------------------------------------------------------
    // Danh sách kết hợp (YouTube Mix)
    // ------------------------------------------------------------------

    private class MixSession(
        val id: String,
        val url: String,
        val title: String,
        /** Có giá trị khi mix lấy bằng NewPipe; null khi đọc từ trang watch. */
        val info: PlaylistInfo?,
        /** Video mốc để xin trang kế tiếp từ trang watch (video cuối đã biết). */
        var lastVideoId: String,
        /** Id đã trả cho trình phát, tránh tải lại cùng một vòng mix. */
        val seenIds: MutableSet<String>
    )

    private val mixLock = Any()

    /** Phiên mix của video đang phát, dùng để tải trang kế tiếp khi hết 25 video đầu. */
    private var mixSession: MixSession? = null

    /** Mix id của lần tải gần nhất; chặn kết quả cũ ghi đè khi người dùng đổi video nhanh. */
    private var requestedMixId: String? = null

    /**
     * Dự phòng khi trang watch lỗi: trang đầu của NewPipe đôi khi chỉ có đúng video
     * hiện tại. Khi đó nếu còn trang kế tiếp, tải thêm vài trang ngay để danh
     * sách kết hợp trong player không bị hiện đúng một dòng.
     */
    private fun fillShortMix(
        info: PlaylistInfo,
        url: String,
        initial: List<VideoItem>
    ): List<VideoItem> {
        if (initial.size >= MIX_MIN_INITIAL_ITEMS) return initial
        var page: Page? = info.nextPage
        var items = initial
        val knownIds = items.mapTo(mutableSetOf()) { it.id }
        var fetchedPages = 0
        while (page != null &&
            items.size < MIX_MIN_INITIAL_ITEMS &&
            fetchedPages < MIX_MAX_AUTO_PAGES
        ) {
            val result = try {
                PlaylistInfo.getMoreItems(ServiceList.YouTube, url, page)
            } catch (_: Exception) {
                break
            }
            val more = result.items
                .orEmpty()
                .filterIsInstance<StreamInfoItem>()
                .mapNotNull { it.toVideoItem() }
                .filter { knownIds.add(it.id) }
            items = items + more
            page = result.nextPage
            fetchedPages++
        }
        // Giữ continuation mới nhất cho [moreMixBlocking].
        info.nextPage = page
        return items
    }

    /**
     * Lấy "danh sách kết hợp" YouTube của một video.
     *
     * Ưu tiên đọc `ytInitialData` của trang watch (cùng dữ liệu youtube.com
     * dùng để vẽ playlist panel), vì NewPipe đôi khi chỉ trả về đúng video
     * hiện tại. NewPipe Extractor chỉ còn là dự phòng.
     * Trả về null khi cả hai nguồn lỗi/trả về dưới 2 video, để UI quay về danh
     * sách video liên quan thay vì hiện một "mix" một dòng.
     */
    fun mixPlaylistBlocking(videoId: String): MixPlaylist? {
        if (videoId.isBlank()) return null
        val mixId = "RD$videoId"
        synchronized(mixLock) { requestedMixId = mixId }

        // Trang watch trả đúng trang đầu 25 video, giống youtube.com. NewPipe
        // chỉ còn là dự phòng khi trang watch lỗi.
        val direct = runCatching {
            YouTubeWebDataSource.mixPageBlocking(videoId, mixId, includeAnchor = true)
        }.getOrNull()
        if (direct != null && direct.videos.size > 1) {
            val url = "https://www.youtube.com/watch?v=$videoId&list=$mixId"
            synchronized(mixLock) {
                // Người dùng đã đổi video trong lúc chờ mạng: bỏ kết quả cũ.
                if (requestedMixId != mixId) return null
                mixSession = MixSession(
                    id = mixId,
                    url = url,
                    title = direct.title,
                    info = null,
                    lastVideoId = direct.videos.last().id,
                    seenIds = direct.videos.mapTo(mutableSetOf()) { it.id }
                )
            }
            return direct.copy(id = mixId)
        }

        return try {
            ensureInit()
            val url = "https://www.youtube.com/watch?v=$videoId&list=$mixId"
            val info = PlaylistInfo.getInfo(ServiceList.YouTube, url)
            val videos = fillShortMix(
                info = info,
                url = url,
                initial = info.relatedItems
                    .orEmpty()
                    .filterIsInstance<StreamInfoItem>()
                    .mapNotNull { it.toVideoItem() }
                    .distinctBy { it.id }
            )
            // Mix thật luôn có nhiều video; một dòng là dữ liệu lỗi, đừng hiện.
            if (videos.size <= 1) return null

            synchronized(mixLock) {
                if (requestedMixId != mixId) return null
                mixSession = MixSession(
                    id = mixId,
                    url = url,
                    title = info.name.orEmpty(),
                    info = info,
                    lastVideoId = videos.last().id,
                    seenIds = videos.mapTo(mutableSetOf()) { it.id }
                )
            }
            MixPlaylist(
                id = mixId,
                title = info.name.orEmpty(),
                videos = videos,
                hasMore = info.nextPage != null
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Lấy mix của [videoId] cho trang chủ.
     *
     * Khác với [mixPlaylistBlocking], hàm này KHÔNG ghi vào [mixSession] hay
     * [requestedMixId]: việc tải gợi ý ở trang chủ không được phép thay đổi mix
     * mà trình phát đang dùng cho nút Next/Previous.
     */
    fun homeMixBlocking(videoId: String): MixPlaylist? {
        if (videoId.isBlank()) return null
        val mixId = "RD$videoId"

        val direct = runCatching {
            YouTubeWebDataSource.mixPageBlocking(videoId, mixId, includeAnchor = true)
        }.getOrNull()
        if (direct != null && direct.videos.size > 1) {
            return direct.copy(id = mixId)
        }

        return try {
            ensureInit()
            val url = "https://www.youtube.com/watch?v=$videoId&list=$mixId"
            val info = PlaylistInfo.getInfo(ServiceList.YouTube, url)
            val videos = fillShortMix(
                info = info,
                url = url,
                initial = info.relatedItems
                    .orEmpty()
                    .filterIsInstance<StreamInfoItem>()
                    .mapNotNull { it.toVideoItem() }
                    .distinctBy { it.id }
            )
            if (videos.size <= 1) return null
            MixPlaylist(
                id = mixId,
                title = info.name.orEmpty(),
                videos = videos,
                hasMore = info.nextPage != null
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Tải trang kế tiếp của mix [mixId] (YouTube trả thêm tối đa 25 video).
     * Trả về null nếu phiên mix đã bị thay bởi video khác hoặc mạng lỗi.
     */
    fun moreMixBlocking(mixId: String): MixPlaylist? {
        val session = synchronized(mixLock) {
            mixSession?.takeIf { it.id == mixId }
        } ?: return null

        val info = session.info
        if (info == null) return moreWebMixBlocking(session)

        return try {
            ensureInit()
            val page = info.nextPage
                ?: return MixPlaylist(
                    id = session.id,
                    title = session.title.ifBlank { info.name.orEmpty() },
                    hasMore = false
                )
            val result = PlaylistInfo.getMoreItems(ServiceList.YouTube, session.url, page)
            info.nextPage = result.nextPage
            val videos = result.items
                .orEmpty()
                .filterIsInstance<StreamInfoItem>()
                .mapNotNull { it.toVideoItem() }
                .filter { session.seenIds.add(it.id) }
            synchronized(mixLock) {
                if (mixSession?.id != mixId) return null
            }
            MixPlaylist(
                id = session.id,
                title = session.title.ifBlank { info.name.orEmpty() },
                videos = videos,
                hasMore = result.hasNextPage()
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Trang kế tiếp của mix từ trang watch: tải lại trang với video cuối đã
     * biết làm mốc, bỏ video mốc, rồi chỉ giữ id chưa từng trả cho trình phát.
     */
    private fun moreWebMixBlocking(session: MixSession): MixPlaylist? {
        val page = runCatching {
            YouTubeWebDataSource.mixPageBlocking(
                anchorVideoId = session.lastVideoId,
                playlistId = session.id,
                includeAnchor = false
            )
        }.getOrNull() ?: return null

        return synchronized(mixLock) {
            if (mixSession?.id != session.id) return null
            val videos = page.videos.filter { session.seenIds.add(it.id) }
            page.videos.lastOrNull()?.let { session.lastVideoId = it.id }
            MixPlaylist(
                id = session.id,
                title = session.title.ifBlank { page.title },
                videos = videos,
                // Không còn video mới = mix đã quay vòng, dừng tải thêm.
                hasMore = videos.isNotEmpty()
            )
        }
    }

    // ------------------------------------------------------------------
    // Bình luận (CommentsExtractor của NewPipe)
    // ------------------------------------------------------------------

    private class CommentsSession(
        val videoId: String,
        val info: CommentsInfo,
        /** Trang phản hồi đầu tiên của từng bình luận, lấy từ CommentsInfoItem. */
        val replyPages: MutableMap<String, Page> = mutableMapOf(),
        /** Trang phản hồi kế tiếp sau khi đã mở rộng "Xem N câu trả lời". */
        val replyNextPages: MutableMap<String, Page> = mutableMapOf(),
        val replyHasMore: MutableMap<String, Boolean> = mutableMapOf()
    )

    private val commentsLock = Any()
    private var commentsSession: CommentsSession? = null

    /**
     * Tải một trang bình luận thật của video.
     *
     * [loadMore] = false: tải trang đầu (đồng thời tạo phiên mới).
     * [loadMore] = true: lấy trang kế tiếp của phiên hiện tại.
     * Trả về null khi extractor lỗi để UI hiện nút thử lại.
     */
    fun commentsBlocking(videoId: String, loadMore: Boolean): CommentPage? {
        if (videoId.isBlank()) return null
        return try {
            ensureInit()
            val service = ServiceList.YouTube
            synchronized(commentsLock) {
                val session = if (!loadMore || commentsSession?.videoId != videoId) {
                    CommentsInfo.getInfo(
                        service,
                        "https://www.youtube.com/watch?v=$videoId"
                    ).let { info ->
                        CommentsSession(videoId, info).also { commentsSession = it }
                    }
                } else {
                    commentsSession!!
                }
                val info = session.info

                if (info.isCommentsDisabled) {
                    return CommentPage(isDisabled = true)
                }

                val items: List<CommentsInfoItem>
                val hasMore: Boolean
                if (!loadMore) {
                    items = info.relatedItems.orEmpty()
                        .filterIsInstance<CommentsInfoItem>()
                    hasMore = info.hasNextPage()
                } else {
                    val nextPage = info.nextPage
                        ?: return CommentPage(totalCount = info.commentsCount.coerceAtLeast(0))
                    val page = CommentsInfo.getMoreItems(service, info, nextPage)
                    info.nextPage = page.nextPage
                    items = page.items.orEmpty()
                        .filterIsInstance<CommentsInfoItem>()
                    hasMore = page.hasNextPage()
                }

                CommentPage(
                    comments = session.mapComments(items),
                    hasMore = hasMore,
                    totalCount = info.commentsCount.coerceAtLeast(0)
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Tải phản hồi thật của một bình luận.
     *
     * NewPipe trả về một [Page] riêng cho từng bình luận có phản hồi; trang này
     * được lấy lại bằng [CommentsInfo.getMoreItems] giống trang bình luận thường.
     * Trả về null khi lỗi mạng/extractor.
     */
    fun commentRepliesBlocking(
        videoId: String,
        commentId: String,
        loadMore: Boolean
    ): CommentPage? {
        if (videoId.isBlank() || commentId.isBlank()) return null
        return try {
            ensureInit()
            val service = ServiceList.YouTube
            synchronized(commentsLock) {
                var session = commentsSession
                if (session?.videoId != videoId) {
                    // Chưa có phiên (hoặc đã đổi video): nạp lại trang đầu để có Page phản hồi.
                    commentsBlocking(videoId, loadMore = false) ?: return null
                    session = commentsSession
                }
                val current = session ?: return null
                val page = if (loadMore) {
                    current.replyNextPages[commentId]
                } else {
                    current.replyPages[commentId]
                } ?: return CommentPage()

                val result = CommentsInfo.getMoreItems(service, current.info, page)
                val replies = current.mapComments(
                    result.items.orEmpty().filterIsInstance<CommentsInfoItem>()
                )
                val hasMore = result.hasNextPage()
                result.nextPage?.let { current.replyNextPages[commentId] = it }
                current.replyHasMore[commentId] = hasMore

                CommentPage(comments = replies, hasMore = hasMore)
            }
        } catch (_: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------
    // Ánh xạ & định dạng
    // ------------------------------------------------------------------

    private fun StreamInfo.toVideoDetails(): VideoDetails = VideoDetails(
        description = description.toPlainText(),
        viewCount = viewCount.coerceAtLeast(0),
        likeCount = likeCount.coerceAtLeast(0),
        publishedTime = textualUploadDate.orEmpty(),
        subscriberCount = uploaderSubscriberCount.coerceAtLeast(0),
        channelAvatarUrl = uploaderAvatars.bestAvatarUrl()
    )

    private fun CommentsSession.mapComments(
        items: List<CommentsInfoItem>
    ): List<CommentItem> = items.mapNotNull { item ->
        val comment = item.toCommentItem() ?: return@mapNotNull null
        // Ghi nhớ Page phản hồi để mở rộng "Xem N câu trả lời" sau này.
        item.replies?.let { replyPages[comment.id] = it }
        comment
    }.distinctBy { it.id }

    private fun CommentsInfoItem.toCommentItem(): CommentItem? {
        val text = commentText.toPlainText()
        if (text.isBlank()) return null
        return CommentItem(
            id = commentId ?: "${uploaderUrl.orEmpty()}#$text".hashCode().toString(),
            author = uploaderName?.takeIf { it.isNotBlank() } ?: "Người xem",
            avatarUrl = uploaderAvatars.bestAvatarUrl(),
            text = text,
            publishedTime = textualUploadDate.orEmpty(),
            likeCount = likeCount.coerceAtLeast(0),
            likeText = textualLikeCount.orEmpty(),
            replyCount = replyCount.coerceAtLeast(0),
            hasReplies = replies != null,
            isPinned = isPinned,
            isHeartedByUploader = isHeartedByUploader,
            isVerified = isUploaderVerified,
            isChannelOwner = isChannelOwner
        )
    }

    /** Avatar kênh/bình luận: chọn ảnh có kích thước lớn nhất extractor trả về. */
    private fun List<Image>?.bestAvatarUrl(): String =
        this.orEmpty()
            .filter { it.url.isNotBlank() }
            .maxByOrNull { it.height }
            ?.url
            .orEmpty()

    /** Chuyển Description (HTML/markdown) của NewPipe sang văn bản thuần để hiển thị. */
    private fun Description?.toPlainText(): String {
        if (this == null) return ""
        val raw = content.orEmpty()
        if (raw.isBlank()) return ""
        val plain = if (type == Description.HTML) {
            android.text.Html.fromHtml(raw, android.text.Html.FROM_HTML_MODE_LEGACY)
                .toString()
        } else {
            raw
        }
        return plain.trim().replace(Regex("\n{3,}"), "\n\n")
    }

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
            category = "YouTube",
            channelAvatarUrl = uploaderAvatars.bestAvatarUrl()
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
