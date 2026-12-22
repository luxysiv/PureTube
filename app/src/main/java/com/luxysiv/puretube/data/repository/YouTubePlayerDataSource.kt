package com.luxysiv.puretube.data.repository

import android.util.Base64
import com.luxysiv.puretube.data.model.PlaybackPlan
import com.luxysiv.puretube.data.model.PlaybackSource
import com.luxysiv.puretube.data.model.PlaybackSubtitle
import com.luxysiv.puretube.data.model.VideoDetails
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Kết quả một lần lấy luồng phát từ core Go: kế hoạch phát + metadata cơ bản. */
data class YouTubePlayerResult(
    val plan: PlaybackPlan,
    val details: VideoDetails,
    val title: String = ""
)

/**
 * Lấy luồng phát trực tiếp từ `libytextract.so` đóng gói sẵn trong app.
 *
 * Core Go thay thế hoàn toàn InnerTube `player` phía Kotlin: `params=2AMB`,
 * `cpn`, `visitorData`, `VISIONOS`/GAPIS, giải cipher và dừng ở client đầu
 * tiên trả luồng dùng được. Điều này xoá lỗi URL chỉ tải ~60s rồi 403.
 *
 * Luồng video-only + audio-only được ghép thành manifest DASH tự dựng với
 * **một họ codec duy nhất** ([DashManifestBuilder]) để đổi chất lượng bằng track
 * selection, không dựng lại sample stream giữa bài.
 */
object YouTubePlayerDataSource {

    private const val MIME_DASH = "application/dash+xml"
    private const val MIME_HLS = "application/x-mpegURL"
    private const val MIME_MP4 = "video/mp4"
    private const val MIME_VTT = "text/vtt"
    private const val DATA_URI_PREFIX = "data:application/dash+xml;base64,"

    /** Lấy kế hoạch phát; null khi core Go không trả luồng dùng được. */
    fun playbackBlocking(videoId: String): YouTubePlayerResult? {
        if (videoId.isBlank()) return null
        val raw = YtExtractBridge.extractBlocking(videoId) ?: return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null

        val streams = parseGoStreams(root)
        val subtitles = parseGoSubtitles(root).ifEmpty { parseSubtitles(root) }
        val plan = buildPlaybackPlan(streams, subtitles) ?: return null
        val details = VideoDetails(
            channelTitle = root.optString("author").trim()
        )
        return YouTubePlayerResult(
            plan = plan,
            details = details,
            title = root.optString("title")
        )
    }

    /**
     * Chuyển JSON `VideoInfo` của core Go sang [YouTubeMediaStreams] để tái
     * dùng [buildPlaybackPlan] (DASH tự dựng → HLS → progressive).
     */
    internal fun parseGoStreams(root: JSONObject): YouTubeMediaStreams {
        val videos = ArrayList<YouTubeDashVideo>()
        val audios = ArrayList<YouTubeDashAudio>()
        val progressive = ArrayList<YouTubeProgressiveStream>()
        val formats = root.optJSONArray("streams") ?: return YouTubeMediaStreams()

        for (i in 0 until formats.length()) {
            val stream = formats.optJSONObject(i) ?: continue
            val url = stream.optString("url")
            if (url.isBlank()) continue
            val mimeType = InnerTubeJson.mimeBase(stream.optString("mimeType"))
            val codec = stream.optString("codecs")
                .ifBlank { InnerTubeJson.mimeCodec(stream.optString("mimeType")) }
            val isVideo = stream.optBoolean("isVideo")
            val isAudio = stream.optBoolean("isAudio")
            val isMuxed = stream.optBoolean("isMuxed") || (isVideo && isAudio)
            val height = stream.optInt("height", 0)
            val init = parseGoRange(stream.optJSONObject("initRange"))
            val index = parseGoRange(stream.optJSONObject("indexRange"))
            val approxDurationMs = stream.longValue("approxDurationMs")

            when {
                isMuxed -> progressive.add(
                    YouTubeProgressiveStream(
                        url = url,
                        mimeType = mimeType.ifBlank { MIME_MP4 },
                        height = height
                    )
                )
                isVideo && init != null && index != null -> {
                    val bitrate = stream.optInt("bitrate", 0)
                    if (height <= 0 || stream.optInt("width", 0) <= 0 || bitrate <= 0 || codec.isBlank()) continue
                    videos.add(
                        YouTubeDashVideo(
                            itag = stream.optInt("itag", 0),
                            url = url,
                            mimeType = mimeType,
                            codec = codec,
                            width = stream.optInt("width", 0),
                            height = height,
                            fps = stream.optInt("fps", 0),
                            bitrate = bitrate,
                            initStart = init.first,
                            initEnd = init.second,
                            indexStart = index.first,
                            indexEnd = index.second,
                            approxDurationMs = approxDurationMs
                        )
                    )
                }
                isAudio && init != null && index != null -> {
                    val bitrate = stream.optInt("bitrate", 0)
                    if (bitrate <= 0 || codec.isBlank()) continue
                    val trackId = stream.optString("audioTrackId")
                    audios.add(
                        YouTubeDashAudio(
                            itag = stream.optInt("itag", 0),
                            url = url,
                            mimeType = mimeType,
                            codec = codec,
                            bitrate = bitrate,
                            averageBitrate = stream.optInt("averageBitrate", 0),
                            sampleRate = stream.intValue("audioSampleRate"),
                            channels = stream.intValue("audioChannels"),
                            isDrc = false,
                            isOriginal = trackId.isBlank() || trackId == "audio-track/default",
                            initStart = init.first,
                            initEnd = init.second,
                            indexStart = index.first,
                            indexEnd = index.second,
                            approxDurationMs = approxDurationMs
                        )
                    )
                }
            }
        }

        return YouTubeMediaStreams(
            dashVideos = videos,
            dashAudios = audios,
            progressive = progressive,
            hlsUrl = root.optString("hlsManifestUrl").takeIf { it.isNotBlank() },
            durationSeconds = root.optLong("durationSec", 0L),
            isLive = root.optBoolean("isLive")
        )
    }

    private fun parseGoRange(range: JSONObject?): Pair<Long, Long>? {
        if (range == null) return null
        val start = range.longValue("start")
        val end = range.longValue("end")
        if (start < 0 || end <= start) return null
        return start to end
    }

    /** Đưa danh sách phụ đề của core Go qua bộ lọc/chuẩn hoá của [parseSubtitles]. */
    private fun parseGoSubtitles(root: JSONObject): List<PlaybackSubtitle> {
        val tracks = root.optJSONArray("captions") ?: return emptyList()
        val rendererTracks = JSONArray()
        for (i in 0 until tracks.length()) {
            val cap = tracks.optJSONObject(i) ?: continue
            val url = cap.optString("url")
            if (url.isBlank()) continue
            rendererTracks.put(
                JSONObject()
                    .put("baseUrl", url)
                    .put("languageCode", cap.optString("languageCode"))
                    .put("kind", cap.optString("kind"))
                    .put("name", JSONObject().put("simpleText", cap.optString("name")))
            )
        }
        if (rendererTracks.length() == 0) return emptyList()
        val synthetic = JSONObject().put(
            "captions",
            JSONObject().put(
                "playerCaptionsTracklistRenderer",
                JSONObject().put("captionTracks", rendererTracks)
            )
        )
        return parseSubtitles(synthetic)
    }

    internal fun parseMediaStreams(
        root: JSONObject,
        cpn: String? = null
    ): YouTubeMediaStreams {
        val videoDetails = root.optJSONObject("videoDetails")
        val streamingData = root.optJSONObject("streamingData")
            ?: return YouTubeMediaStreams()

        val videos = ArrayList<YouTubeDashVideo>()
        val audios = ArrayList<YouTubeDashAudio>()
        val adaptive = streamingData.optJSONArray("adaptiveFormats")
        if (adaptive != null) {
            for (i in 0 until adaptive.length()) {
                val format = adaptive.optJSONObject(i) ?: continue
                when {
                    isVideoMime(format) -> parseDashVideo(format, cpn)?.let(videos::add)
                    isAudioMime(format) -> parseDashAudio(format, cpn)?.let(audios::add)
                }
            }
        }

        val progressive = ArrayList<YouTubeProgressiveStream>()
        val formats = streamingData.optJSONArray("formats")
        if (formats != null) {
            for (i in 0 until formats.length()) {
                val format = formats.optJSONObject(i) ?: continue
                val url = appendContentPlaybackNonce(format.optString("url"), cpn)
                if (url.isBlank() || !isVideoMime(format)) continue
                val mimeType = InnerTubeJson.mimeBase(format.optString("mimeType"))
                    .ifBlank { MIME_MP4 }
                progressive.add(
                    YouTubeProgressiveStream(
                        url = url,
                        mimeType = mimeType,
                        height = format.optInt("height", 0)
                    )
                )
            }
        }

        val hlsUrl = streamingData.optString("hlsManifestUrl")
            .takeIf { it.isNotBlank() }

        val isLive = videoDetails?.optBoolean("isLive") == true
        var duration = videoDetails?.optString("lengthSeconds")?.toLongOrNull() ?: 0L
        if (duration <= 0) {
            duration = (videos.map { it.approxDurationMs } + audios.map { it.approxDurationMs })
                .filter { it > 0 }
                .maxOrNull()
                ?.div(1000L)
                ?: 0L
        }

        return YouTubeMediaStreams(
            dashVideos = videos,
            dashAudios = audios,
            progressive = progressive,
            hlsUrl = hlsUrl,
            durationSeconds = duration,
            isLive = isLive
        )
    }

    /**
     * Gắn `cpn` vào URL `googlevideo`.
     *
     * URL đã có sẵn query (`?itag=...`), nên chỉ cần thêm `&cpn=...`. Nếu
     * YouTube lỡ trả URL đã có `cpn` thì giữ nguyên để không tạo tham số trùng.
     */
    private fun appendContentPlaybackNonce(url: String, cpn: String?): String {
        if (url.isBlank() || cpn.isNullOrBlank()) return url
        if (url.contains("?cpn=") || url.contains("&cpn=")) return url
        val separator = if (url.contains('?')) "&" else "?"
        return "$url$separator" + "cpn=$cpn"
    }

    private fun isVideoMime(format: JSONObject): Boolean =
        InnerTubeJson.mimeBase(format.optString("mimeType")).startsWith("video/")

    private fun isAudioMime(format: JSONObject): Boolean =
        InnerTubeJson.mimeBase(format.optString("mimeType")).startsWith("audio/")

    private fun parseDashVideo(format: JSONObject, cpn: String?): YouTubeDashVideo? {
        val url = appendContentPlaybackNonce(format.optString("url"), cpn)
        if (url.isBlank()) return null
        val init = InnerTubeJson.range(format, "initRange") ?: return null
        val index = InnerTubeJson.range(format, "indexRange") ?: return null
        val mimeType = InnerTubeJson.mimeBase(format.optString("mimeType"))
        val codec = InnerTubeJson.mimeCodec(format.optString("mimeType"))
        val height = format.optInt("height", 0)
        val width = format.optInt("width", 0)
        val bitrate = format.optInt("bitrate", 0)
        if (height <= 0 || width <= 0 || bitrate <= 0 || codec.isBlank()) return null

        return YouTubeDashVideo(
            itag = format.optInt("itag", 0),
            url = url,
            mimeType = mimeType,
            codec = codec,
            width = width,
            height = height,
            fps = format.optInt("fps", 0),
            bitrate = bitrate,
            initStart = init.first,
            initEnd = init.second,
            indexStart = index.first,
            indexEnd = index.second,
            approxDurationMs = format.longValue("approxDurationMs")
        )
    }

    private fun parseDashAudio(format: JSONObject, cpn: String?): YouTubeDashAudio? {
        val url = appendContentPlaybackNonce(format.optString("url"), cpn)
        if (url.isBlank()) return null
        val init = InnerTubeJson.range(format, "initRange") ?: return null
        val index = InnerTubeJson.range(format, "indexRange") ?: return null
        val mimeType = InnerTubeJson.mimeBase(format.optString("mimeType"))
        val codec = InnerTubeJson.mimeCodec(format.optString("mimeType"))
        val bitrate = format.optInt("bitrate", 0)
        if (bitrate <= 0 || codec.isBlank()) return null

        val audioTrack = format.optJSONObject("audioTrack")
        return YouTubeDashAudio(
            itag = format.optInt("itag", 0),
            url = url,
            mimeType = mimeType,
            codec = codec,
            bitrate = bitrate,
            averageBitrate = format.optInt("averageBitrate", 0),
            sampleRate = format.intValue("audioSampleRate"),
            channels = format.intValue("audioChannels"),
            // YouTube không đánh dấu DRC trong response mobile; mặc định tắt.
            isDrc = false,
            isOriginal = audioTrack == null || audioTrack.optBoolean("audioIsDefault", true),
            initStart = init.first,
            initEnd = init.second,
            indexStart = index.first,
            indexEnd = index.second,
            approxDurationMs = format.longValue("approxDurationMs")
        )
    }

    private fun buildPlaybackPlan(
        streams: YouTubeMediaStreams,
        subtitles: List<PlaybackSubtitle>
    ): PlaybackPlan? {
        val generated = if (streams.isLive) {
            null
        } else {
            DashManifestBuilder.build(
                videoStreams = streams.dashVideos,
                audioStreams = streams.dashAudios,
                durationSeconds = streams.durationSeconds,
                supportedCodecFamilies = DeviceVideoCodecs.supportedFamilies
            )
        }
        val generatedSource = generated?.let { manifest ->
            PlaybackSource(
                uri = DATA_URI_PREFIX + Base64.encodeToString(
                    manifest.xml.toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP
                ),
                mimeType = MIME_DASH,
                isAdaptive = true
            )
        }
        val hls = streams.hlsUrl?.let {
            PlaybackSource(it, MIME_HLS, isAdaptive = true)
        }
        val progressive = streams.progressive
            .sortedByDescending { it.height }
            .map { stream ->
                PlaybackSource(
                    uri = stream.url,
                    mimeType = stream.mimeType.ifBlank { MIME_MP4 },
                    height = stream.height.takeIf { it > 0 }
                )
            }

        val candidates = listOfNotNull(generatedSource, hls) + progressive
        if (candidates.isEmpty()) return null

        val supportedFamilies = DeviceVideoCodecs.supportedFamilies
        val adaptiveHeights = streams.dashVideos
            .filter { stream ->
                supportedFamilies.isEmpty() ||
                    DashManifestBuilder.codecFamilyOf(stream.codec, stream.mimeType) in supportedFamilies
            }
            .map { it.height }

        val qualities = when {
            generated != null -> generated.videoHeights
            hls != null -> (adaptiveHeights + streams.progressive.map { it.height })
                .filter { it > 0 }
                .distinct()
                .sortedDescending()
            else -> streams.progressive.map { it.height }
                .filter { it > 0 }
                .distinct()
                .sortedDescending()
        }

        return PlaybackPlan(
            candidates = candidates,
            isLive = streams.isLive,
            qualities = qualities,
            subtitles = subtitles
        )
    }

    private fun parseSubtitles(root: JSONObject): List<PlaybackSubtitle> {
        val tracks = root.optJSONObject("captions")
            ?.optJSONObject("playerCaptionsTracklistRenderer")
            ?.optJSONArray("captionTracks")
            ?: return emptyList()

        val deviceLanguage = Locale.getDefault().language.lowercase(Locale.US)
        fun matchesDevice(languageTag: String): Boolean {
            if (deviceLanguage.isBlank()) return false
            val tag = languageTag.lowercase(Locale.US)
            return tag == deviceLanguage || tag.startsWith("$deviceLanguage-")
        }

        val mapped = ArrayList<PlaybackSubtitle>()
        for (i in 0 until tracks.length()) {
            val track = tracks.optJSONObject(i) ?: continue
            val baseUrl = track.optString("baseUrl")
            if (baseUrl.isBlank()) continue
            val languageTag = track.optString("languageCode")
            val isAuto = track.optString("kind") == "asr"
            val label = InnerTubeJson.text(track.optJSONObject("name"))
                ?: languageTag
            mapped.add(
                PlaybackSubtitle(
                    uri = forceVttFormat(baseUrl),
                    mimeType = MIME_VTT,
                    languageTag = languageTag,
                    label = if (isAuto) "$label (tự động)" else label,
                    isAutoGenerated = isAuto
                )
            )
        }

        val deduped = mapped
            .sortedWith(
                compareBy<PlaybackSubtitle> { it.isAutoGenerated }
                    .thenByDescending { matchesDevice(it.languageTag) }
            )
            .distinctBy { it.languageTag }

        val defaultTag = deduped.firstOrNull {
            !it.isAutoGenerated && matchesDevice(it.languageTag)
        }?.languageTag
            ?: deduped.firstOrNull { matchesDevice(it.languageTag) }?.languageTag
            ?: deduped.firstOrNull { !it.isAutoGenerated }?.languageTag

        return deduped
            .map { it.copy(isDefault = it.languageTag == defaultTag) }
            .sortedWith(
                compareByDescending<PlaybackSubtitle> { it.isDefault }
                    .thenBy { it.isAutoGenerated }
                    .thenBy { it.label }
            )
    }

    /**
     * YouTube trả `baseUrl` của phụ đề kèm `fmt=srv3` tuỳ client; Media3 chỉ
     * hiểu WebVTT nên ta thay tham số định dạng bằng `fmt=vtt`.
     */
    private fun forceVttFormat(baseUrl: String): String {
        val stripped = baseUrl.replace(Regex("([?&])fmt=[^&]*&?"), "$1")
        val separator = when {
            stripped.endsWith("?") || stripped.endsWith("&") -> ""
            stripped.contains('?') -> "&"
            else -> "?"
        }
        return "${stripped}${separator}fmt=vtt"
    }

    private fun JSONObject.intValue(key: String): Int {
        val raw = opt(key)
        return when (raw) {
            is Number -> raw.toInt()
            is String -> raw.toIntOrNull() ?: 0
            else -> 0
        }
    }

    private fun JSONObject.longValue(key: String): Long {
        val raw = opt(key)
        return when (raw) {
            is Number -> raw.toLong()
            is String -> raw.toLongOrNull() ?: -1L
            else -> -1L
        }
    }
}
