package com.luxysiv.puretube.data.local

import android.content.Context
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.error.getOrElse
import com.luxysiv.puretube.error.runAppCatchingBlocking
import org.json.JSONArray

/**
 * Bản xem trước ngắn hạn của feed "Tất cả" đã cá nhân hóa theo lịch sử xem.
 *
 * YouTube server-render sẵn màn hình đầu tiên trong HTML nên người dùng thấy
 * video gần như ngay lập tức; PureTube dùng bản lưu này để hiện ngay một dải
 * video khớp với lịch sử hiện tại, rồi cập nhật tiến bộ khi mạng trả về.
 * Chỉ lưu metadata công khai của [MAX_ITEMS] video đầu, khóa theo seed lịch sử
 * nên đổi lịch sử không bao giờ hiện feed cũ.
 */
class HomeFeedCache(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    fun load(seedKey: String): List<VideoItem> = synchronized(lock) {
        if (seedKey.isBlank()) return@synchronized emptyList()
        if (prefs.getString(KEY_SEED, null) != seedKey) return@synchronized emptyList()
        val raw = prefs.getString(KEY_VIDEOS, null) ?: return@synchronized emptyList()
        runAppCatchingBlocking {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    item.toVideoItem()?.let(::add)
                }
            }
        }.getOrElse(emptyList())
    }

    fun save(seedKey: String, videos: List<VideoItem>) {
        if (seedKey.isBlank() || videos.isEmpty()) return
        val array = JSONArray()
        videos.take(MAX_ITEMS).forEach { array.put(it.toJson()) }
        synchronized(lock) {
            prefs.edit()
                .putString(KEY_SEED, seedKey)
                .putString(KEY_VIDEOS, array.toString())
                .apply()
        }
    }

    private companion object {
        const val PREFS_NAME = "home_feed_cache"
        const val KEY_SEED = "seed_key"
        const val KEY_VIDEOS = "videos"
        const val MAX_ITEMS = 24
    }
}
