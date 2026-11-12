package com.luxysiv.puretube.data.local

import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.error.runAppCatchingBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Xuất/nhập bản sao lưu dạng JSON.
 *
 * Bản sao lưu chỉ chứa dữ liệu do người dùng tạo trên thiết bị: cài đặt, video
 * đã lưu/lịch sử xem, lịch sử tìm kiếm và danh sách kênh miễn trừ SponsorBlock.
 * Không có tài khoản, cookie hay mã nhận diện cá nhân.
 */
object BackupManager {

    private const val APP_NAME = "PureTube"
    private const val FORMAT_VERSION = 1

    data class BackupPayload(
        val settings: AppSettings,
        val videos: List<VideoEntity>,
        val recentSearches: List<String>
    )

    fun export(
        settings: AppSettings,
        videos: List<VideoEntity>,
        recentSearches: List<String>
    ): String {
        val root = JSONObject().apply {
            put("app", APP_NAME)
            put("version", FORMAT_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("settings", SettingsCodec.toJson(settings))
            put("videos", JSONArray().apply { videos.forEach { put(it.toJson()) } })
            put(
                "recentSearches",
                JSONArray().apply { recentSearches.forEach { put(it) } }
            )
        }
        return root.toString(2)
    }

    /** Trả về null nếu tệp không phải bản sao lưu của PureTube. */
    fun parse(raw: String): BackupPayload? {
        val root = runAppCatchingBlocking { JSONTokener(raw).nextValue() as? JSONObject }
            .getOrNull() ?: return null
        if (root.optString("app") != APP_NAME) return null

        val settings = SettingsCodec.fromJson(root.optJSONObject("settings"))

        val videosJson = root.optJSONArray("videos") ?: JSONArray()
        val videos = buildList {
            for (index in 0 until videosJson.length()) {
                videosJson.optJSONObject(index)?.toVideoEntity()?.let(::add)
            }
        }

        val searchesJson = root.optJSONArray("recentSearches") ?: JSONArray()
        val searches = buildList {
            for (index in 0 until searchesJson.length()) {
                searchesJson.optString(index).trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let(::add)
            }
        }

        return BackupPayload(settings = settings, videos = videos, recentSearches = searches)
    }
}
