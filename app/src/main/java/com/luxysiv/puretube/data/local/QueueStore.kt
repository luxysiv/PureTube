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

    /**
     * Lưu video đang phát + vị trí để khôi phục sau khi process bị kill.
     * Không lưu URL stream (URL YouTube hết hạn); chỉ lưu metadata công khai.
     */
    fun saveNowPlaying(video: VideoItem?, positionMs: Long) {
        if (video == null) {
            clearNowPlaying()
            return
        }
        prefs.edit()
            .putString(KEY_NOW_PLAYING, video.toJson().toString())
            .putLong(KEY_NOW_PLAYING_POSITION, positionMs.coerceAtLeast(0L))
            .apply()
    }

    fun loadNowPlaying(): NowPlayingState? {
        val raw = prefs.getString(KEY_NOW_PLAYING, null) ?: return null
        val video = runCatching { JSONObject(raw).toVideoItem() }.getOrNull() ?: return null
        return NowPlayingState(
            video = video,
            positionMs = prefs.getLong(KEY_NOW_PLAYING_POSITION, 0L)
        )
    }

    fun clearNowPlaying() {
        prefs.edit()
            .remove(KEY_NOW_PLAYING)
            .remove(KEY_NOW_PLAYING_POSITION)
            .apply()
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
        const val KEY_NOW_PLAYING = "now_playing"
        const val KEY_NOW_PLAYING_POSITION = "now_playing_position"
    }
}

/** Video + vị trí đã lưu để khôi phục phiên sau khi process bị kill. */
data class NowPlayingState(
    val video: VideoItem,
    val positionMs: Long
)
