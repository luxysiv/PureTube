package com.example.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Gợi ý tìm kiếm THẬT từ YouTube (endpoint autocomplete mà youtube.com sử dụng),
 * trả về danh sách chuỗi — đúng kiểu danh sách chữ YouTube hiện ra khi đang gõ.
 *
 * Không cần API key. Khi lỗi mạng/endpoint đổi, trả về danh sách rỗng để UI
 * dùng tiếp lịch sử tìm kiếm thật của người dùng.
 */
object SearchSuggestionDataSource {

    private const val SUGGEST_URL =
        "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=vi&gl=VN&q="

    private const val USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Gợi ý cho [query], tối đa [limit] chuỗi, đã loại trùng. */
    suspend fun suggestions(query: String, limit: Int = 10): List<String> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()

            try {
                val url = SUGGEST_URL + URLEncoder.encode(trimmed, "UTF-8")
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8")
                    .get()
                    .build()

                val body = httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()
                } ?: return@withContext emptyList()

                // Định dạng: ["từ khóa", ["gợi ý 1", "gợi ý 2", ...], ...]
                val array = JSONArray(body).optJSONArray(1) ?: return@withContext emptyList()
                val result = ArrayList<String>(limit)
                for (i in 0 until array.length()) {
                    val suggestion = array.optString(i).trim()
                    if (suggestion.isEmpty()) continue
                    if (result.any { it.equals(suggestion, ignoreCase = true) }) continue
                    result.add(suggestion)
                    if (result.size >= limit) break
                }
                result
            } catch (_: Exception) {
                emptyList()
            }
        }
}
