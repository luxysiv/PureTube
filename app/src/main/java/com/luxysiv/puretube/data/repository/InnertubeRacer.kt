package com.luxysiv.puretube.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

/**
 * Kết quả trích xuất thắng cuộc: response `player` nguyên bản của InnerTube,
 * `cpn` đã gắn vào URL googlevideo và tên client đã trả luồng dùng được.
 */
internal data class RacerPlayerResult(
    val player: JSONObject,
    val cpn: String,
    val clientName: String
)

internal data class RacerHttpResponse(val code: Int, val body: String)

/**
 * Lớp vận chuyển HTTP tách riêng để unit test chạy offline (và mô phỏng race
 * song song) mà không cần mạng thật.
 */
internal interface RacerTransport {
    suspend fun post(url: String, body: String, headers: Map<String, String>): RacerHttpResponse?
    suspend fun rangeStatus(url: String, rangeHeader: String): Int?
    suspend fun headContentLength(url: String): Long?
}

/**
 * Trích xuất luồng phát bằng InnerTube `player` thuần Kotlin, chạy song song
 * nhiều client profile và lấy response đầu tiên vượt qua kiểm chứng phát.
 *
 * Thay thế hoàn toàn `libytextract.so` + JNI: không tải native library, không
 * marshal JSON qua C, dùng chung connection pool OkHttp của app. Các client
 * `VISIONOS`/`ANDROID`/`ANDROID_VR` đều trả URL sạch (không cipher, không PO
 * token); `params=2AMB` + `cpn` giữ URL có hiệu lực toàn bộ thời lượng, và
 * tail-Range 206 loại bỏ client bị cắt ~60s.
 */
internal object InnertubeRacer {

    internal const val PLAYER_URL =
        "https://www.youtube.com/youtubei/v1/player?prettyPrint=false&params=2AMB"
    internal const val PLAYER_URL_NO_PARAMS =
        "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
    internal const val GAPIS_PLAYER_URL =
        "https://youtubei.googleapis.com/youtubei/v1/player"
    internal const val VISITOR_ID_URL =
        "https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false"
    internal const val VISIONOS_API_VERSION = "2"

    private const val COOKIE = "SOCS=CAI; CONSENT=YES+1"
    private const val WEB_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    internal const val VISITOR_TTL_MS = 30L * 60 * 1000
    private const val VISITOR_RETRY_MS = 5L * 60 * 1000
    private const val MAX_ATTEMPTS = 2
    private const val NONCE_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private val VIDEO_ID_RE = Regex("^[A-Za-z0-9_-]{11}$")
    private val ANY_VIDEO_ID_RE = Regex("[A-Za-z0-9_-]{11}")
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    internal data class ClientProfile(
        val name: String,
        val userAgent: String,
        val clientFields: Map<String, Any>,
        val isVisionOS: Boolean = false,
        val webHeaders: Boolean = true
    )

    internal val defaultClients = listOf(
        ClientProfile(
            name = "VISIONOS",
            userAgent = InnerTubeHttp.VISIONOS_USER_AGENT,
            isVisionOS = true,
            webHeaders = false,
            clientFields = mapOf(
                "clientVersion" to "1.04",
                "clientScreen" to "WATCH",
                "platform" to "MOBILE",
                "deviceMake" to "Apple",
                "deviceModel" to "RealityDevice17,1",
                "osName" to "visionOS",
                "osVersion" to "26.6.0.23O770"
            )
        ),
        ClientProfile(
            name = "ANDROID",
            userAgent = InnerTubeHttp.ANDROID_USER_AGENT.replace("Android 15", "Android 16"),
            clientFields = mapOf(
                "clientVersion" to "21.03.36",
                "clientScreen" to "WATCH",
                "platform" to "MOBILE",
                "osName" to "Android",
                "osVersion" to "16",
                "androidSdkVersion" to 36
            )
        ),
        ClientProfile(
            name = "ANDROID_VR",
            userAgent = InnerTubeHttp.ANDROID_USER_AGENT.replace("Android 15", "Android 16"),
            clientFields = mapOf(
                "clientVersion" to "1.65.10",
                "clientScreen" to "WATCH",
                "platform" to "MOBILE",
                "deviceMake" to "Oculus",
                "deviceModel" to "Quest 3",
                "osName" to "Android",
                "osVersion" to "12L",
                "androidSdkVersion" to 32
            )
        )
    )

    private val preferredClient = AtomicReference<String?>(null)

    internal fun orderedClients(): List<ClientProfile> {
        val preferred = preferredClient.get()
        if (preferred.isNullOrBlank()) return defaultClients
        return listOfNotNull(defaultClients.firstOrNull { it.name == preferred }) +
            defaultClients.filter { it.name != preferred }
    }

    /** Giữ visitorData ẩn danh cho VISIONOS (bắt buộc để có streamingData). */
    internal class VisitorCache(
        private val fetch: suspend () -> String?,
        private val now: () -> Long = { System.currentTimeMillis() }
    ) {
        @Volatile
        private var value: String = ""

        @Volatile
        private var fetchedAt: Long = 0L

        @Volatile
        private var retryAt: Long = 0L

        suspend fun get(): String {
            val timestamp = now()
            if (value.isNotEmpty() && timestamp - fetchedAt < VISITOR_TTL_MS) return value
            if (retryAt > timestamp) return value
            val fetched = try {
                fetch()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (fetched.isNullOrBlank()) {
                synchronized(this) { retryAt = timestamp + VISITOR_RETRY_MS }
                return value
            }
            synchronized(this) {
                value = fetched
                fetchedAt = timestamp
                retryAt = 0L
            }
            return fetched
        }

        fun invalidate() {
            if (value.isNotEmpty()) {
                synchronized(this) {
                    fetchedAt = 0L
                    retryAt = 0L
                }
            }
        }
    }

    /** Trích xuất response `player` từ videoId hoặc URL YouTube bất kỳ. */
    internal suspend fun extract(
        input: String,
        transport: RacerTransport = OkHttpRacerTransport,
        visitorCache: VisitorCache = OkHttpRacerTransport.visitorCache
    ): RacerPlayerResult? {
        val videoId = extractVideoId(input) ?: return null
        val profiles = orderedClients()
        val outcomes = Channel<RacerOutcome>(profiles.size)

        return coroutineScope {
            val jobs = profiles.map { profile ->
                launch(Dispatchers.IO) {
                    val outcome = try {
                        runClient(videoId, profile, transport, visitorCache)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        RacerFailure(profile.name, e.message ?: "lỗi không xác định")
                    }
                    if (isActive) outcomes.send(outcome)
                }
            }

            var winner: RacerPlayerResult? = null
            val errors = ArrayList<String>()
            for (i in profiles.indices) {
                when (val outcome = outcomes.receive()) {
                    is RacerSuccess -> {
                        winner = outcome.result
                        break
                    }
                    is RacerFailure -> errors.add("${outcome.client}: ${outcome.reason}")
                }
            }
            // Huỷ các request đang bay của client thua để giải phóng socket ngay.
            jobs.forEach { it.cancel() }

            if (winner == null) {
                if (errors.any { it.startsWith("VISIONOS:") }) visitorCache.invalidate()
                null
            } else {
                preferredClient.set(winner!!.clientName)
                winner
            }
        }
    }

    private sealed interface RacerOutcome
    private data class RacerSuccess(val result: RacerPlayerResult) : RacerOutcome
    private data class RacerFailure(val client: String, val reason: String) : RacerOutcome

    private suspend fun runClient(
        videoId: String,
        profile: ClientProfile,
        transport: RacerTransport,
        visitorCache: VisitorCache
    ): RacerOutcome {
        val cpn = randomToken(16)
        val visitorData = if (profile.isVisionOS) {
            visitorCache.get().also {
                if (it.isBlank()) return RacerFailure(profile.name, "không lấy được visitorData")
            }
        } else {
            ""
        }
        val payload = buildRequestBody(profile, videoId, visitorData, cpn)
        val headers = buildHeaders(profile, videoId)
        var lastReason = "không lấy được player response"

        for (url in playerUrls(profile, videoId)) {
            val response = postWithRetry(transport, url, payload, headers) ?: continue
            if (response.code !in 200..299) {
                lastReason = "HTTP ${response.code}"
                continue
            }
            val player = InnerTubeJson.parseObject(response.body)
            if (player == null) {
                lastReason = "JSON không hợp lệ"
                continue
            }
            val status = player.optJSONObject("playabilityStatus")
            val statusCode = status?.optString("status").orEmpty()
            if (statusCode.isNotEmpty() && statusCode != "OK") {
                lastReason = status?.optString("reason").orEmpty().ifBlank { statusCode }
                continue
            }
            // YouTube đôi khi trả player response của video khác khi IP bị hạn chế.
            val gotId = player.optJSONObject("videoDetails")?.optString("videoId").orEmpty()
            if (gotId.isNotEmpty() && gotId != videoId) {
                lastReason = "videoId không khớp ($gotId)"
                continue
            }
            if (player.optJSONObject("streamingData") == null) {
                lastReason = "không có streamingData"
                continue
            }
            val result = buildResult(transport, player, profile, cpn, videoId)
            if (result != null) return RacerSuccess(result)
            lastReason = "không có luồng phát được"
        }
        return RacerFailure(profile.name, lastReason)
    }

    private suspend fun buildResult(
        transport: RacerTransport,
        player: JSONObject,
        profile: ClientProfile,
        cpn: String,
        videoId: String
    ): RacerPlayerResult? {
        val streamingData = player.optJSONObject("streamingData") ?: return null
        val streams = ArrayList<Pair<JSONObject, String>>()
        val seen = HashSet<String>()
        for (key in listOf("formats", "adaptiveFormats")) {
            val formats = streamingData.optJSONArray(key) ?: continue
            for (i in 0 until formats.length()) {
                val format = formats.optJSONObject(i) ?: continue
                val url = format.optString("url")
                if (url.isBlank() || format.optInt("itag", 0) == 0) continue
                val playableUrl = if (url.contains("googlevideo.com")) appendCPN(url, cpn) else url
                val audioTrackId = format.optJSONObject("audioTrack")?.optString("id").orEmpty()
                val dedupKey =
                    "${format.optInt("itag")}|$audioTrackId|${format.optString("mimeType")}|${format.optInt("height")}"
                if (seen.add(dedupKey)) streams.add(format to playableUrl)
            }
        }
        if (streams.isEmpty() || !verifyPlayback(transport, streams)) return null

        val captions = captionTracksFrom(player).let { own ->
            if (own.length() > 0) own else fetchCaptionTracks(transport, videoId)
        }
        if (captions.length() > 0) applyCaptionTracks(player, captions)
        return RacerPlayerResult(player, cpn, profile.name)
    }

    /** Xin phụ đề riêng khi client phát không trả; WEB hiện bị bot wall. */
    private suspend fun fetchCaptionTracks(transport: RacerTransport, videoId: String): JSONArray {
        for (profile in orderedClients()) {
            if (profile.isVisionOS) continue
            val payload = buildRequestBody(profile, videoId, "", "")
            val headers = buildHeaders(profile, videoId)
            val response = postWithRetry(transport, PLAYER_URL_NO_PARAMS, payload, headers)
                ?: continue
            if (response.code !in 200..299) continue
            val tracks = captionTracksFrom(InnerTubeJson.parseObject(response.body) ?: continue)
            if (tracks.length() > 0) return tracks
        }
        return JSONArray()
    }

    internal fun captionTracksFrom(player: JSONObject): JSONArray {
        val renderer = player.optJSONObject("captions")
            ?.optJSONObject("playerCaptionsTracklistRenderer")
            ?: return JSONArray()
        val tracks = renderer.optJSONArray("captionTracks") ?: return JSONArray()
        val deduped = LinkedHashMap<String, JSONObject>()
        for (i in 0 until tracks.length()) {
            val track = tracks.optJSONObject(i) ?: continue
            if (track.optString("baseUrl").isBlank()) continue
            val key = track.optString("languageCode") + "|" + track.optString("kind")
            deduped.putIfAbsent(key, track)
        }
        val sorted = deduped.values.sortedWith(
            compareBy<JSONObject> { it.optString("languageCode") }
                .thenBy { it.optString("kind") }
        )
        return JSONArray(sorted)
    }

    private fun applyCaptionTracks(player: JSONObject, tracks: JSONArray) {
        val captions = player.optJSONObject("captions")
            ?: JSONObject().also { player.put("captions", it) }
        val renderer = captions.optJSONObject("playerCaptionsTracklistRenderer")
            ?: JSONObject().also { captions.put("playerCaptionsTracklistRenderer", it) }
        renderer.put("captionTracks", tracks)
    }

    /**
     * Kiểm chứng URL tải được ở đoạn cuối file (Range 206) trước khi chấp nhận
     * client, loại bỏ URL bị cắt ~60s rồi 403.
     */
    internal suspend fun verifyPlayback(
        transport: RacerTransport,
        streams: List<Pair<JSONObject, String>>
    ): Boolean {
        val candidate = pickVerifyStream(streams) ?: return true
        val (format, url) = candidate
        var length = format.optString("contentLength").toLongOrNull() ?: -1L
        if (length < 200) {
            length = try {
                transport.headContentLength(url) ?: -1L
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                -1L
            }
        }
        val status = try {
            if (length >= 200) {
                transport.rangeStatus(url, "bytes=${length - 150}-${length - 50}")
            } else {
                transport.rangeStatus(url, "bytes=5000000-5001023")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        return status == 206 || (length < 200 && status == 416)
    }

    internal fun pickVerifyStream(
        streams: List<Pair<JSONObject, String>>
    ): Pair<JSONObject, String>? {
        val direct = streams.filter { it.second.contains("googlevideo.com/videoplayback") }
        if (direct.isEmpty()) return null

        fun flags(format: JSONObject): Triple<Boolean, Boolean, Boolean> {
            val mime = format.optString("mimeType")
            val codecs = InnerTubeJson.mimeCodec(mime)
            val isVideoContainer = mime.startsWith("video/")
            val isAudioContainer = mime.startsWith("audio/")
            val hasAudioCodec = listOf("mp4a", "opus", "vorbis", "mp3", "ac-3", "ec-3")
                .any { codecs.contains(it) }
            val hasAudio = isAudioContainer ||
                format.optString("audioQuality").isNotBlank() ||
                hasAudioCodec
            val isVideo = isVideoContainer && (
                format.optString("qualityLabel").isNotBlank() ||
                    format.optInt("width") > 0 ||
                    format.optInt("fps") > 0 ||
                    (!isAudioContainer && !hasAudioCodec && format.optString("audioQuality").isBlank())
                )
            return Triple(isVideo, hasAudio, isVideo && hasAudio)
        }

        // Ưu tiên audio-only nhỏ nhất (đại diện rẻ nhất cho toàn bộ session).
        val audioOnly = direct.filter { (format, _) ->
            val (isVideo, hasAudio, _) = flags(format)
            hasAudio && !isVideo
        }
        if (audioOnly.isNotEmpty()) {
            return audioOnly.minByOrNull { it.first.optInt("bitrate", Int.MAX_VALUE) }
        }
        return direct.minWith(
            compareBy<Pair<JSONObject, String>> { !(flags(it.first).third) }
                .thenBy { it.first.optInt("bitrate", Int.MAX_VALUE) }
        )
    }

    private suspend fun postWithRetry(
        transport: RacerTransport,
        url: String,
        body: String,
        headers: Map<String, String>
    ): RacerHttpResponse? {
        for (attempt in 0 until MAX_ATTEMPTS) {
            val response = try {
                transport.post(url, body, headers)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val retryable = response == null ||
                response.code in 500..599 ||
                response.code == 429
            if (!retryable || attempt == MAX_ATTEMPTS - 1) return response
            delay(300L * (attempt + 1))
        }
        return null
    }

    internal fun buildRequestBody(
        profile: ClientProfile,
        videoId: String,
        visitorData: String,
        cpn: String
    ): String {
        val client = JSONObject()
            .put("hl", "vi")
            .put("gl", "VN")
            .put("utcOffsetMinutes", 0)
        profile.clientFields.forEach { (key, value) -> client.put(key, value) }
        client.put("clientName", profile.name)
        if (visitorData.isNotEmpty()) client.put("visitorData", visitorData)

        val body = JSONObject()
            .put(
                "context",
                JSONObject()
                    .put("client", client)
                    .put(
                        "request",
                        JSONObject()
                            .put("internalExperimentFlags", JSONArray())
                            .put("useSsl", true)
                    )
                    .put("user", JSONObject().put("lockedSafetyMode", false))
            )
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
        if (profile.isVisionOS) body.put("cpn", cpn)
        return body.toString()
    }

    internal fun buildHeaders(profile: ClientProfile, videoId: String): Map<String, String> =
        buildMap {
            put("User-Agent", profile.userAgent)
            put("Content-Type", "application/json; charset=UTF-8")
            put("Accept", "application/json")
            put("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8")
            if (profile.isVisionOS) {
                put("X-Goog-Api-Format-Version", VISIONOS_API_VERSION)
            } else if (profile.webHeaders) {
                put("Origin", "https://www.youtube.com")
                put("Referer", "https://www.youtube.com/watch?v=$videoId")
                put("Cookie", COOKIE)
            }
        }

    internal fun playerUrls(profile: ClientProfile, videoId: String): List<String> =
        if (profile.isVisionOS) {
            listOf("$GAPIS_PLAYER_URL?prettyPrint=false&t=${randomToken(12)}&id=$videoId")
        } else {
            listOf(PLAYER_URL, PLAYER_URL_NO_PARAMS)
        }

    /** Nối `cpn` mà không re-encode query (re-encode làm sai chữ ký sig/sparams). */
    internal fun appendCPN(url: String, cpn: String): String {
        if (url.isBlank() || cpn.isBlank() || url.contains("?cpn=") || url.contains("&cpn=")) {
            return url
        }
        val separator = if (url.contains('?')) "&" else "?"
        return "$url$separator" + "cpn=$cpn"
    }

    internal fun extractVideoId(input: String): String? {
        val trimmed = input.trim()
        if (VIDEO_ID_RE.matches(trimmed)) return trimmed

        val uri = runCatching { URI(trimmed) }.getOrNull()
        if (uri != null) {
            val query = uri.query.orEmpty()
            val v = Regex("(?:^|&)v=([A-Za-z0-9_-]{11})(?:&|$)").find(query)?.groupValues?.get(1)
            if (v != null) return v
            val parts = uri.path.orEmpty().trim('/').split('/')
            for (i in parts.indices) {
                if (parts[i] in setOf("shorts", "embed", "live", "v") && i + 1 < parts.size) {
                    val candidate = parts[i + 1].take(11)
                    if (VIDEO_ID_RE.matches(candidate)) return candidate
                }
            }
            if (parts.size == 1 && VIDEO_ID_RE.matches(parts[0])) return parts[0]
        }
        return ANY_VIDEO_ID_RE.find(trimmed)?.value
    }

    internal fun randomToken(length: Int): String = buildString(length) {
        repeat(length) { append(NONCE_ALPHABET[kotlin.random.Random.nextInt(NONCE_ALPHABET.length)]) }
    }

    /** Vận chuyển HTTP thật qua connection pool OkHttp dùng chung của app. */
    internal object OkHttpRacerTransport : RacerTransport {
        val visitorCache = VisitorCache(fetch = { fetchVisitorData(this) })

        override suspend fun post(
            url: String,
            body: String,
            headers: Map<String, String>
        ): RacerHttpResponse? {
            val request = Request.Builder()
                .url(url)
                .apply { headers.forEach { (key, value) -> header(key, value) } }
                .post(body.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            val response = execute(InnerTubeHttp.client.newCall(request)) ?: return null
            return response.use {
                val text = if (it.code in 200..299) it.body?.string().orEmpty() else ""
                RacerHttpResponse(it.code, text)
            }
        }

        override suspend fun rangeStatus(url: String, rangeHeader: String): Int? {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", WEB_UA)
                .header("Range", rangeHeader)
                .get()
                .build()
            return execute(InnerTubeHttp.client.newCall(request))?.use { it.code }
        }

        override suspend fun headContentLength(url: String): Long? {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", WEB_UA)
                .head()
                .build()
            return execute(InnerTubeHttp.client.newCall(request))?.use {
                it.body?.contentLength()?.takeIf { len -> len >= 200 }
            }
        }

        private suspend fun execute(call: Call): Response? = suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            try {
                val response = call.execute()
                if (cont.isActive) cont.resume(response) else response.close()
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }

        private suspend fun fetchVisitorData(transport: RacerTransport): String? {
            val profile = defaultClients.first()
            val payload = JSONObject()
                .put("context", buildContextWithoutVideoId(profile))
                .toString()
            val response = postWithRetry(
                transport,
                VISITOR_ID_URL,
                payload,
                buildHeaders(profile, "")
            ) ?: return null
            if (response.code !in 200..299) return null
            return InnerTubeJson.parseObject(response.body)
                ?.optJSONObject("responseContext")
                ?.optString("visitorData")
                ?.takeIf { it.isNotBlank() }
        }

        private fun buildContextWithoutVideoId(profile: ClientProfile): JSONObject {
            val client = JSONObject()
                .put("hl", "vi")
                .put("gl", "VN")
                .put("utcOffsetMinutes", 0)
                .put("clientName", profile.name)
            profile.clientFields.forEach { (key, value) -> client.put(key, value) }
            return JSONObject()
                .put("client", client)
                .put(
                    "request",
                    JSONObject()
                        .put("internalExperimentFlags", JSONArray())
                        .put("useSsl", true)
                )
                .put("user", JSONObject().put("lockedSafetyMode", false))
        }
    }
}
