package com.luxysiv.puretube.data.local

import android.content.Context
import com.luxysiv.puretube.data.model.VideoItem
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lưu hàng đợi qua các phiên.
 *
 * Hàng đợi trước đây chỉ nằm trong RAM nên tắt app là mất. Giờ danh sách được
 * serialize thành JSON trong SharedPreferences; dữ liệu chỉ là metadata công
 * khai của video (không có lịch sử xem hay tài khoản).
 */
class QueueStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): List<VideoItem> {
        val raw = prefs.getString(KEY_QUEUE, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    item.toVideoItem()?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(queue: List<VideoItem>) {
        val array = JSONArray()
        queue.forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY_QUEUE, array.toString()).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_QUEUE).apply()
    }

    private fun VideoItem.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("channelTitle", channelTitle)
        put("channelId", channelId)
        put("description", description)
        put("duration", duration)
        put("viewCount", viewCount)
        put("publishedTime", publishedTime)
        put("thumbnailUrl", thumbnailUrl)
        put("category", category)
        put("channelAvatarUrl", channelAvatarUrl)
    }

    private fun JSONObject.toVideoItem(): VideoItem? {
        val id = optString("id")
        val title = optString("title")
        if (id.isBlank() || title.isBlank()) return null
        return VideoItem(
            id = id,
            title = title,
            channelTitle = optString("channelTitle", "YouTube"),
            channelId = optString("channelId"),
            description = optString("description"),
            duration = optString("duration", "00:00"),
            viewCount = optString("viewCount", "0"),
            publishedTime = optString("publishedTime"),
            thumbnailUrl = optString("thumbnailUrl")
                .ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" },
            category = optString("category", "General"),
            channelAvatarUrl = optString("channelAvatarUrl")
        )
    }

    private companion object {
        const val PREFS_NAME = "puretube_queue"
        const val KEY_QUEUE = "pending_queue"
    }
}
