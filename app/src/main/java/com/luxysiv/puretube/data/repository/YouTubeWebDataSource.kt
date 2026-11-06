package com.luxysiv.puretube.data.repository

import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.data.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Feed danh mục công khai của YouTube, lấy bằng InnerTube `browse`
 * — không dùng tìm kiếm và không cần API key.
 */
sealed interface YouTubeBrowseFeed {

    /** Bảng xếp hạng của YouTube Music (khu vực Việt Nam). */
    data object MusicCharts : YouTubeBrowseFeed

    /** Một trang đích/browse id công khai của YouTube. */
    data class Browse(
        val browseId: String,
        val params: String? = null
    ) : YouTubeBrowseFeed
}

/**
 * Nguồn dữ liệu YouTube TRỰC TUYẾN, không cần API key.
 *
 * Trình tự:
 *  1. Gọi thẳng InnerTube API (cùng endpoint mà youtube.com dùng) -> JSON gọn, ổn định.
 *  2. Dự phòng: tải trang kết quả của YouTube rồi parse `ytInitialData`.
 *  3. Dự phòng cuối: lấy metadata thật của video qua oEmbed.
 *
 * Không còn phụ thuộc Invidious/Piped (hiện tất cả instance đều chết: 403/401/502).
 */
object YouTubeWebDataSource {

    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private const val RESULTS_URL = "https://www.youtube.com/results?search_query="

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    // Thông tin client của InnerTube, lấy 1 lần từ trang chủ youtube.com
    @Volatile
    private var apiKey: String? = null

    @Volatile
    private var clientVersion: String? = null

    // Client riêng của YouTube Music (WEB_REMIX) cho bảng xếp hạng nhạc
    @Volatile
    private var musicApiKey: String? = null

    @Volatile
    private var musicClientVersion: String? = null

    // Trang chủ tải nhiều feed song song: chỉ request cấu hình client một lần.
    private val configLock = Any()
    private val musicConfigLock = Any()

    // ------------------------------------------------------------------
    // API công khai
    // ------------------------------------------------------------------

    /** Tìm kiếm video trên YouTube (thực sự online). Trả về rỗng nếu cả 2 nguồn đều lỗi. */
    suspend fun search(query: String, limit: Int = 25): List<VideoItem> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()

            val fromApi = runCatching { innerTubeSearch(trimmed) }.getOrDefault(emptyList())
            if (fromApi.isNotEmpty()) return@withContext fromApi.take(limit)

            val fromPage = runCatching { scrapeSearchPage(trimmed) }.getOrDefault(emptyList())
            fromPage.take(limit)
        }

    /**
     * Tải một feed danh mục bằng InnerTube `browse` (không dùng tìm kiếm).
     *
     * Trả về `null` khi không kết nối được hoặc YouTube trả lỗi; trả về danh
     * sách rỗng khi request thành công nhưng feed không có video.
     */
    suspend fun categoryVideos(feed: YouTubeBrowseFeed): List<VideoItem>? =
        withContext(Dispatchers.IO) {
            when (feed) {
                YouTubeBrowseFeed.MusicCharts -> musicChartVideos()
                is YouTubeBrowseFeed.Browse -> browseVideos(feed.browseId, feed.params)
            }
        }

    // ------------------------------------------------------------------
    // InnerTube (youtubei/v1/search)
    // ------------------------------------------------------------------

    private fun innerTubeSearch(query: String): List<VideoItem> {
        if (!ensureClientConfig()) return emptyList()
        val key = apiKey ?: return emptyList()
        val version = clientVersion ?: return emptyList()

        val payload = JSONObject()
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB")
                        .put("clientVersion", version)
                        .put("hl", "vi")
                        .put("gl", "VN")
                )
            )
            .put("query", query)
            .toString()

        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/search?key=$key&prettyPrint=false")
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val body = execute(request) ?: return emptyList()
        val root = try {
            JSONObject(body)
        } catch (_: Exception) {
            return emptyList()
        }
        if (root.has("error")) return emptyList()
        return collectVideos(root)
    }

    // ------------------------------------------------------------------
    // Feed danh mục (InnerTube browse)
    // ------------------------------------------------------------------

    private fun browseVideos(browseId: String, params: String?): List<VideoItem>? {
        if (browseId.isBlank()) return null
        if (!ensureClientConfig()) return null
        val key = apiKey ?: return null
        val version = clientVersion ?: return null

        val root = browseWithClient(
            browseId = browseId,
            params = params,
            key = key,
            clientName = "WEB",
            clientVersion = version,
            clientHeaderId = "1"
        ) ?: return null
        return parseBrowseVideos(root)
    }

    /**
     * Bảng xếp hạng nhạc: đọc hub `FEmusic_charts`, lấy playlist chart đầu tiên
     * (Trending của khu vực) rồi tải danh sách bài hát trong playlist đó.
     */
    private fun musicChartVideos(): List<VideoItem>? {
        if (!ensureMusicClientConfig()) return null
        val key = musicApiKey ?: return null
        val version = musicClientVersion ?: return null

        val charts = browseWithClient(
            browseId = "FEmusic_charts",
            params = null,
            key = key,
            clientName = "WEB_REMIX",
            clientVersion = version,
            clientHeaderId = "67"
        ) ?: return null

        val playlistId = findFirstChartPlaylistId(charts) ?: return emptyList()
        val playlist = browseWithClient(
            browseId = playlistId,
            params = null,
            key = key,
            clientName = "WEB_REMIX",
            clientVersion = version,
            clientHeaderId = "67"
        ) ?: return null
        return parseMusicChart(playlist)
    }

    private fun browseWithClient(
        browseId: String,
        params: String?,
        key: String,
        clientName: String,
        clientVersion: String,
        clientHeaderId: String
    ): JSONObject? {
        val payload = JSONObject()
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", clientName)
                        .put("clientVersion", clientVersion)
                        .put("hl", "vi")
                        .put("gl", "VN")
                )
            )
            .put("browseId", browseId)
        if (!params.isNullOrBlank()) payload.put("params", params)

        val body = postInnerTube(
            path = "/youtubei/v1/browse",
            key = key,
            payload = payload,
            clientHeaderId = clientHeaderId,
            clientVersion = clientVersion
        ) ?: return null

        val root = try {
            JSONObject(body)
        } catch (_: Exception) {
            return null
        }
        if (root.has("error")) return null
        return root
    }

    private fun postInnerTube(
        path: String,
        key: String,
        payload: JSONObject,
        clientHeaderId: String,
        clientVersion: String
    ): String? {
        val request = Request.Builder()
            .url("https://www.youtube.com$path?key=$key&prettyPrint=false")
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Accept", "application/json")
            .header("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8")
            .header("Content-Type", "application/json")
            .header("Cookie", "SOCS=CAI; CONSENT=YES+1")
            .header("X-Youtube-Client-Name", clientHeaderId)
            .header("X-Youtube-Client-Version", clientVersion)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return execute(request)
    }

    /** Playlist chart đầu tiên trong hub charts (browseId dạng `VL...`). */
    private fun findFirstChartPlaylistId(root: JSONObject): String? {
        var found: String? = null

        fun scan(node: Any?) {
            if (found != null) return
            when (node) {
                is JSONObject -> {
                    val item = node.optJSONObject("musicTwoRowItemRenderer")
                    if (item != null) {
                        val title = runsText(item.optJSONObject("title")).orEmpty()
                        val browseId = item.optJSONObject("navigationEndpoint")
                            ?.optJSONObject("browseEndpoint")
                            ?.optString("browseId")
                            .orEmpty()
                        if (title.isNotBlank() && browseId.startsWith("VL")) {
                            found = browseId
                            return
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) scan(node.opt(keys.next()))
                }
                is JSONArray -> for (i in 0 until node.length()) scan(node.opt(i))
            }
        }

        scan(root)
        return found
    }

    /** Tách riêng để test được bằng JSON mẫu (không cần mạng). */
    internal fun parseBrowseVideos(root: JSONObject): List<VideoItem> = collectVideos(root)

    /** Parse danh sách bài hát của một playlist chart YouTube Music. */
    internal fun parseMusicChart(root: JSONObject): List<VideoItem> {
        val out = ArrayList<VideoItem>()

        fun scan(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("musicResponsiveListItemRenderer")
                        ?.let { toMusicVideoItem(it) }
                        ?.let(out::add)
                    val keys = node.keys()
                    while (keys.hasNext()) scan(node.opt(keys.next()))
                }
                is JSONArray -> for (i in 0 until node.length()) scan(node.opt(i))
            }
        }

        scan(root)
        return out.distinctBy { it.id }
    }

    private fun toMusicVideoItem(renderer: JSONObject): VideoItem? {
        val watchEndpoint = renderer.optJSONObject("overlay")
            ?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")
            ?.optJSONObject("playNavigationEndpoint")
            ?.optJSONObject("watchEndpoint")
        val id = watchEndpoint?.optString("videoId").orEmpty()
        if (id.length != 11) return null

        val title = flexColumnText(renderer, 0) ?: return null
        val channel = flexColumnText(renderer, 1) ?: "YouTube"
        val duration = renderer.optJSONArray("fixedColumns")
            ?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
            ?.let { runsText(it.optJSONObject("text")) }
            ?.takeIf { it.isNotBlank() }
            ?: "--:--"
        val thumbnailUrl = renderer.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.let { bestThumbnailUrl(it) }
            .orEmpty()

        return VideoItem(
            id = id,
            title = title,
            channelTitle = channel,
            duration = duration,
            thumbnailUrl = thumbnailUrl.ifBlank {
                "https://i.ytimg.com/vi/$id/hqdefault.jpg"
            },
            category = "Âm nhạc"
        )
    }

    private fun flexColumnText(renderer: JSONObject, index: Int): String? =
        renderer.optJSONArray("flexColumns")
            ?.optJSONObject(index)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.let { runsText(it.optJSONObject("text")) }
            ?.takeIf { it.isNotBlank() }

    /** Lấy API key + client version từ trang youtube.com (chỉ cần làm 1 lần). */
    private fun ensureClientConfig(): Boolean {
        apiKey?.let { key ->
            if (!clientVersion.isNullOrBlank() && key.isNotBlank()) return true
        }
        synchronized(configLock) {
            apiKey?.let { key ->
                if (!clientVersion.isNullOrBlank() && key.isNotBlank()) return true
            }
            val html = httpGet("https://www.youtube.com/") ?: return false
            val key = Regex("\"INNERTUBE_API_KEY\":\"([^\"]+)\"").find(html)?.groupValues?.get(1)
            val version = Regex("\"INNERTUBE_CLIENT_VERSION\":\"([^\"]+)\"")
                .find(html)?.groupValues?.get(1)
            if (key.isNullOrBlank() || version.isNullOrBlank()) return false
            apiKey = key
            clientVersion = version
            return true
        }
    }

    /** Lấy API key + client version của YouTube Music (chỉ cần làm 1 lần). */
    private fun ensureMusicClientConfig(): Boolean {
        musicApiKey?.let { key ->
            if (!musicClientVersion.isNullOrBlank() && key.isNotBlank()) return true
        }
        synchronized(musicConfigLock) {
            musicApiKey?.let { key ->
                if (!musicClientVersion.isNullOrBlank() && key.isNotBlank()) return true
            }
            val html = httpGet("https://music.youtube.com/") ?: return false
            val key = Regex("\"INNERTUBE_API_KEY\":\"([^\"]+)\"").find(html)?.groupValues?.get(1)
            val version = Regex("\"INNERTUBE_CLIENT_VERSION\":\"([^\"]+)\"")
                .find(html)?.groupValues?.get(1)
            if (key.isNullOrBlank() || version.isNullOrBlank()) return false
            musicApiKey = key
            musicClientVersion = version
            return true
        }
    }

    // ------------------------------------------------------------------
    // Trang watch của YouTube - Danh sách kết hợp
    // ------------------------------------------------------------------

    /**
     * Lấy một trang "Danh sách kết hợp" bằng cách tải trang watch của YouTube
     * và đọc `ytInitialData` — cùng nguồn dữ liệu mà trình phát web dùng.
     *
     * Không gọi InnerTube, không cần API key. Trang đầu dùng video đang phát
     * làm mốc; trang sau dùng video cuối đã biết. YouTube đặt video mốc ở đầu
     * danh sách nên bỏ nó đi ([includeAnchor] = false) để lấy 24 video kế tiếp.
     */
    internal fun mixPageBlocking(
        anchorVideoId: String,
        playlistId: String,
        includeAnchor: Boolean
    ): MixPlaylist? {
        if (anchorVideoId.isBlank() || playlistId.isBlank()) return null

        val url = "https://www.youtube.com/watch?v=$anchorVideoId&list=$playlistId"
        val html = httpGet(url) ?: return null
        val json = extractInitialData(html) ?: return null
        return parseMixPlaylist(json, anchorVideoId, playlistId, includeAnchor)
    }

    /**
     * Tách riêng phần parse để test được bằng JSON mẫu (không cần mạng).
     *
     * [json] là nguyên `ytInitialData` của trang watch. Danh sách kết hợp nằm ở
     * `contents.twoColumnWatchNextResults.playlist.playlist`.
     */
    internal fun parseMixPlaylist(
        json: String,
        anchorVideoId: String,
        playlistId: String,
        includeAnchor: Boolean
    ): MixPlaylist? {
        val root = try {
            JSONObject(json)
        } catch (_: Exception) {
            return null
        }

        val playlist = root.optJSONObject("contents")
            ?.optJSONObject("twoColumnWatchNextResults")
            ?.optJSONObject("playlist")
            ?.optJSONObject("playlist")
            ?: return null

        val contents = playlist.optJSONArray("contents") ?: return null
        val items = ArrayList<VideoItem>(contents.length())
        for (i in 0 until contents.length()) {
            val renderer = contents.optJSONObject(i)
                ?.optJSONObject("playlistPanelVideoRenderer")
                ?: continue
            playlistPanelToVideoItem(renderer)?.let { items.add(it) }
        }

        val distinct = items.distinctBy { it.id }
        val anchorIndex = distinct.indexOfFirst { it.id == anchorVideoId }
        val videos = when {
            includeAnchor -> distinct
            anchorIndex >= 0 -> distinct.drop(anchorIndex + 1)
            else -> distinct
        }

        return MixPlaylist(
            id = playlist.optString("playlistId").ifBlank { playlistId },
            title = playlist.optString("title"),
            videos = videos,
            // Mix luôn "vô hạn"; dừng thật sự khi một trang không còn video mới.
            hasMore = videos.isNotEmpty()
        )
    }

    /** Chuyển `playlistPanelVideoRenderer` (Danh sách kết hợp) sang [VideoItem]. */
    private fun playlistPanelToVideoItem(renderer: JSONObject): VideoItem? {
        val id = renderer.optString("videoId")
        if (id.length != 11) return null
        val title = runsText(renderer.optJSONObject("title"))
            ?.takeIf { it.isNotBlank() }
            ?: return null

        val byline = renderer.optJSONObject("longBylineText")
            ?: renderer.optJSONObject("shortBylineText")
        val channelId = byline
            ?.optJSONArray("runs")?.optJSONObject(0)
            ?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            .orEmpty()
        val thumbnailUrl = renderer.optJSONObject("thumbnail")
            ?.let { bestThumbnailUrl(it) }
            .orEmpty()

        return VideoItem(
            id = id,
            title = title,
            channelTitle = runsText(byline) ?: "YouTube",
            channelId = channelId,
            duration = runsText(renderer.optJSONObject("lengthText")) ?: "--:--",
            viewCount = runsText(renderer.optJSONObject("shortViewCountText")) ?: "",
            thumbnailUrl = thumbnailUrl.ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" },
            category = "YouTube"
        )
    }

    // ------------------------------------------------------------------
    // Dự phòng: parse trang kết quả của YouTube
    // ------------------------------------------------------------------

    private fun scrapeSearchPage(query: String): List<VideoItem> {
        val url = RESULTS_URL + URLEncoder.encode(query, "UTF-8")
        val html = httpGet(url) ?: return emptyList()
        val json = extractInitialData(html) ?: return emptyList()
        val root = try {
            JSONObject(json)
        } catch (_: Exception) {
            return emptyList()
        }
        return collectVideos(root)
    }

    /**
     * Trích phần JSON của `var ytInitialData = {...}` (hoặc `window["ytInitialData"] = {...}`)
     * bằng cách đếm ngoặc vuông, có xét đến chuỗi ký tự và ký tự escape.
     */
    private fun extractInitialData(html: String): String? {
        val markerIndex = html.indexOf("ytInitialData")
        if (markerIndex < 0) return null
        val start = html.indexOf('{', markerIndex)
        if (start < 0) return null

        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until html.length) {
            val c = html[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\') {
                if (inString) escaped = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (inString) continue
            when (c) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return html.substring(start, i + 1)
                }
            }
        }
        return null
    }

    // ------------------------------------------------------------------
    // Parse JSON -> List<VideoItem>
    // ------------------------------------------------------------------

    /**
     * Duyệt đệ quy toàn bộ JSON và gom mọi renderer chứa video: `videoRenderer`,
     * `videoWithContextRenderer`, `gridVideoRenderer` (Trò chơi) và
     * `playlistVideoRenderer`. Bọc rộng như vậy để không vỡ khi YouTube đổi
     * cấu trúc cây (mobile, shorts, shelf...).
     */
    private fun collectVideos(root: Any?): List<VideoItem> {
        val out = ArrayList<VideoItem>()
        walk(root, out)
        return out.filter { it.id.isNotBlank() }.distinctBy { it.id }
    }

    private fun walk(node: Any?, out: MutableList<VideoItem>) {
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("videoRenderer")
                    ?: node.optJSONObject("videoWithContextRenderer")
                    ?: node.optJSONObject("gridVideoRenderer")
                    ?: node.optJSONObject("playlistVideoRenderer")
                if (renderer != null) {
                    toVideoItem(renderer)?.let { out.add(it) }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    walk(node.opt(keys.next()), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    walk(node.opt(i), out)
                }
            }
        }
    }

    private fun toVideoItem(renderer: JSONObject): VideoItem? {
        val id = renderer.optString("videoId")
        if (id.isBlank()) return null

        val ownerObject = renderer.optJSONObject("ownerText")
            ?: renderer.optJSONObject("longBylineText")
            ?: renderer.optJSONObject("shortBylineText")

        val channelId = ownerObject
            ?.optJSONArray("runs")?.optJSONObject(0)
            ?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId") ?: ""

        // Avatar kênh nằm trong channelThumbnailSupportedRenderers của
        // videoRenderer (một số renderer trả về trực tiếp ở channelThumbnail).
        val channelAvatarUrl = renderer
            .optJSONObject("channelThumbnailSupportedRenderers")
            ?.optJSONObject("channelThumbnailWithLinkRenderer")
            ?.optJSONObject("thumbnail")
            ?.let { bestThumbnailUrl(it) }
            ?: renderer.optJSONObject("channelThumbnail")
                ?.let { bestThumbnailUrl(it) }
            ?: ""

        return VideoItem(
            id = id,
            title = runsText(renderer.optJSONObject("title"))
                ?: renderer.optString("title", "Video YouTube"),
            channelTitle = runsText(ownerObject) ?: "YouTube",
            channelId = channelId,
            description = runsText(renderer.optJSONObject("descriptionSnippet")) ?: "",
            duration = rendererDuration(renderer),
            viewCount = renderer.optJSONObject("viewCountText")?.optString("simpleText")
                ?: renderer.optJSONObject("shortViewCountText")?.optString("simpleText")
                ?: "",
            publishedTime = renderer.optJSONObject("publishedTimeText")?.optString("simpleText")
                ?: "",
            category = "YouTube",
            channelAvatarUrl = channelAvatarUrl
        )
    }

    /**
     * `gridVideoRenderer` không có `lengthText`; thời lượng nằm trong
     * `thumbnailOverlays[].thumbnailOverlayTimeStatusRenderer.text`.
     */
    private fun rendererDuration(renderer: JSONObject): String {
        runsText(renderer.optJSONObject("lengthText"))
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }

        val overlays = renderer.optJSONArray("thumbnailOverlays")
        if (overlays != null) {
            for (i in 0 until overlays.length()) {
                val text = overlays.optJSONObject(i)
                    ?.optJSONObject("thumbnailOverlayTimeStatusRenderer")
                    ?.optJSONObject("text")
                runsText(text)?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        return "--:--"
    }

    /** Chọn ảnh đại diện lớn nhất trong object `thumbnail` của YouTube. */
    private fun bestThumbnailUrl(thumbnail: JSONObject): String {
        val thumbnails = thumbnail.optJSONArray("thumbnails") ?: return ""
        var bestUrl = ""
        var bestArea = -1
        for (i in 0 until thumbnails.length()) {
            val item = thumbnails.optJSONObject(i) ?: continue
            val url = item.optString("url")
            if (url.isBlank()) continue
            val area = item.optInt("width") * item.optInt("height")
            if (area >= bestArea) {
                bestUrl = url
                bestArea = area
            }
        }
        return bestUrl
    }

    private fun runsText(obj: JSONObject?): String? {
        if (obj == null) return null
        val runs = obj.optJSONArray("runs")
        if (runs != null && runs.length() > 0) {
            val sb = StringBuilder()
            for (i in 0 until runs.length()) {
                sb.append(runs.optJSONObject(i)?.optString("text") ?: "")
            }
            val text = sb.toString().trim()
            if (text.isNotBlank()) return text
        }
        val simple = obj.optString("simpleText").trim()
        return simple.ifBlank { null }
    }

    // ------------------------------------------------------------------
    // HTTP helpers
    // ------------------------------------------------------------------

    private fun httpGet(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8")
            .header("Cookie", "SOCS=CAI; CONSENT=YES+1")
            .get()
            .build()
        return execute(request)
    }

    private fun execute(request: Request): String? {
        return try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }
}
