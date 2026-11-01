package com.luxysiv.puretube.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Một đoạn tài trợ/quảng cáo do cộng đồng SponsorBlock đánh dấu. */
data class SponsorSegment(
    val startMs: Long,
    val endMs: Long,
    val category: String,
    val uuid: String
)

/**
 * Lấy dữ liệu SponsorBlock (sponsor.ajay.app) cho video đang xem.
 *
 * Chỉ lấy các category phổ biến (tài trợ, tự quảng bá, kêu gọi tương tác) với
 * `actionType = "skip"`. Kết quả được cache trong RAM theo videoId, kể cả video
 * không có đoạn nào, để không gọi mạng lặp lại.
 */
object SponsorBlockDataSource {

    private const val BASE_URL = "https://sponsor.ajay.app/api/skipSegments"
    // Các category được tua qua. Không gồm intro/outro/filler: đó thường là nội
    // dung chính, tự tua sẽ giống như lỗi hơn là tính năng.
    private const val CATEGORIES =
        "[\"sponsor\",\"selfpromo\",\"interaction\",\"preview\",\"music_offtopic\"]"
    private const val USER_AGENT = "PureTube/1.0 (https://github.com/luxysiv/PureTube)"
    private const val MAX_CACHE_ENTRIES = 200

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val cache = ConcurrentHashMap<String, List<SponsorSegment>>()

    /** Trả về danh sách đoạn cần tua qua (rỗng nếu video không có dữ liệu). */
    suspend fun segments(videoId: String): List<SponsorSegment> =
        withContext(Dispatchers.IO) {
            if (videoId.isBlank()) return@withContext emptyList()
            cache[videoId]?.let { return@withContext it }

            val result = runCatching { fetch(videoId) }.getOrDefault(emptyList())
            if (cache.size >= MAX_CACHE_ENTRIES) cache.clear()
            cache[videoId] = result
            result
        }

    private fun fetch(videoId: String): List<SponsorSegment> {
        val url = BASE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("videoID", videoId)
            .addQueryParameter("categories", CATEGORIES)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            // 404 = chưa có ai đánh dấu video này.
            if (!response.isSuccessful) return emptyList()
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return emptyList()
            return parseSegments(body)
        }
    }

    /** Tách JSON của SponsorBlock thành danh sách đoạn; internal để unit test gọi được. */
    internal fun parseSegments(body: String): List<SponsorSegment> {
        val array = JSONArray(body)
        val segments = ArrayList<SponsorSegment>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            if (item.optString("actionType", "skip") != "skip") continue
            val range = item.optJSONArray("segment") ?: continue
            val startSeconds = range.optDouble(0, 0.0)
            val endSeconds = range.optDouble(1, 0.0)
            if (endSeconds <= startSeconds) continue

            segments += SponsorSegment(
                startMs = (startSeconds * 1000).toLong(),
                endMs = (endSeconds * 1000).toLong(),
                category = item.optString("category"),
                uuid = item.optString("UUID")
            )
        }
        return segments
    }
}

/**
 * Chọn đoạn cần tua qua tại [positionMs].
 *
 * - Chỉ chọn đoạn chứa vị trí hiện tại và chưa được tua (theo UUID).
 * - Bình thường chỉ nhận khi vị trí còn trong [toleranceMs] đầu đoạn, để thao
 *   tác tua tay vào giữa đoạn được tôn trọng.
 * - [ignoreTolerance] dùng khi dữ liệu SponsorBlock vừa về hoặc video vừa resume
 *   vào giữa đoạn: lúc đó vẫn phải tua, nếu không người dùng sẽ thấy "không chạy".
 */
internal fun findSegmentToSkip(
    segments: List<SponsorSegment>,
    positionMs: Long,
    toleranceMs: Long,
    skipped: Set<String>,
    ignoreTolerance: Boolean = false
): SponsorSegment? = segments.firstOrNull { segment ->
    positionMs >= segment.startMs &&
        positionMs < segment.endMs &&
        (ignoreTolerance || positionMs - segment.startMs < toleranceMs) &&
        segment.uuid !in skipped
}
