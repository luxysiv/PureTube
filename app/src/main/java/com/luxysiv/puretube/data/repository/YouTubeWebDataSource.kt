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
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    // Thông tin client của InnerTube, lấy 1 lần từ trang chủ youtube.com
    @Volatile
    private var apiKey: String? = null

    @Volatile
    private var clientVersion: String? = null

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

    /** Lấy API key + client version từ trang youtube.com (chỉ cần làm 1 lần). */
    private fun ensureClientConfig(): Boolean {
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

    // ------------------------------------------------------------------
    // InnerTube (youtubei/v1/next) - Danh sách kết hợp
    // ------------------------------------------------------------------

    /**
     * Lấy một trang "Danh sách kết hợp" trực tiếp từ InnerTube.
     *
     * YouTube trả 25 video quanh video mốc [anchorVideoId]:
     *  - Trang đầu: mốc là chính video đang phát, [includeAnchor] = true.
     *  - Trang sau: mốc là video cuối đã biết; YouTube đặt nó ở đầu trang nên
     *    bỏ nó đi ([includeAnchor] = false) để lấy 24 video kế tiếp.
     *
     * Mix không trả continuation token, nên mỗi trang được sinh lại từ mốc.
     */
    internal fun mixPageBlocking(
        anchorVideoId: String,
        playlistId: String,
        includeAnchor: Boolean
    ): MixPlaylist? {
        if (anchorVideoId.isBlank() || playlistId.isBlank()) return null
        if (!ensureClientConfig()) return null
        val key = apiKey ?: return null
        val version = clientVersion ?: return null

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
            .put("videoId", anchorVideoId)
            .put("playlistId", playlistId)
            .put("playlistIndex", 0)
            .put("isAudioOnly", false)
            .toString()

        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/next?key=$key&prettyPrint=false")
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val body = execute(request) ?: return null
        val root = try {
            JSONObject(body)
        } catch (_: Exception) {
            return null
        }
        if (root.has("error")) return null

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
     * Duyệt đệ quy toàn bộ JSON và gom mọi videoRenderer / videoWithContextRenderer.
     * Bọc rộng như vậy để không vỡ khi YouTube đổi cấu trúc cây (mobile, shorts, shelf...).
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
            duration = renderer.optJSONObject("lengthText")?.optString("simpleText") ?: "--:--",
            viewCount = renderer.optJSONObject("viewCountText")?.optString("simpleText")
                ?: renderer.optJSONObject("shortViewCountText")?.optString("simpleText")
                ?: "",
            publishedTime = renderer.optJSONObject("publishedTimeText")?.optString("simpleText")
                ?: "",
            category = "YouTube",
            channelAvatarUrl = channelAvatarUrl
        )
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
