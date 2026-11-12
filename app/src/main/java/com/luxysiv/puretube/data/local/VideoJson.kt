package com.luxysiv.puretube.data.local

import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.VideoItem
import org.json.JSONObject

/**
 * Codec JSON dùng chung cho video.
 *
 * Hàng đợi, "đang phát" và bản sao lưu đều lưu metadata video dưới dạng JSON.
 * Trước đây mỗi nơi tự viết lại danh sách trường nên rất dễ lệch khi thêm một
 * trường mới (ví dụ `channelAvatarUrl`). Gom về một chỗ để mọi định dạng đọc/ghi
 * luôn khớp nhau.
 */

private const val DEFAULT_CHANNEL = "YouTube"
private const val DEFAULT_DURATION = "00:00"
private const val DEFAULT_VIEW_COUNT = "0"
private const val DEFAULT_CATEGORY = "General"

private fun fallbackThumbnail(videoId: String): String =
    "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

internal fun VideoItem.toJson(): JSONObject = JSONObject().apply {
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

internal fun JSONObject.toVideoItem(): VideoItem? {
    val id = optString("id")
    val title = optString("title")
    if (id.isBlank() || title.isBlank()) return null
    return VideoItem(
        id = id,
        title = title,
        channelTitle = optString("channelTitle", DEFAULT_CHANNEL),
        channelId = optString("channelId"),
        description = optString("description"),
        duration = optString("duration", DEFAULT_DURATION),
        viewCount = optString("viewCount", DEFAULT_VIEW_COUNT),
        publishedTime = optString("publishedTime"),
        thumbnailUrl = optString("thumbnailUrl").ifBlank { fallbackThumbnail(id) },
        category = optString("category", DEFAULT_CATEGORY),
        channelAvatarUrl = optString("channelAvatarUrl")
    )
}

internal fun VideoEntity.toJson(): JSONObject = JSONObject().apply {
    put("videoId", videoId)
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
    put("isFavorite", isFavorite)
    put("isWatchLater", isWatchLater)
    put("lastWatchedTimestamp", lastWatchedTimestamp)
    put("watchProgressSeconds", watchProgressSeconds)
    put("favoriteAddedAt", favoriteAddedAt)
    put("watchLaterAddedAt", watchLaterAddedAt)
}

internal fun JSONObject.toVideoEntity(): VideoEntity? {
    val videoId = optString("videoId").trim()
    val title = optString("title").trim()
    if (videoId.isEmpty() || title.isEmpty()) return null
    return VideoEntity(
        videoId = videoId,
        title = title,
        channelTitle = optString("channelTitle", DEFAULT_CHANNEL),
        channelId = optString("channelId"),
        description = optString("description"),
        duration = optString("duration", DEFAULT_DURATION),
        viewCount = optString("viewCount", DEFAULT_VIEW_COUNT),
        publishedTime = optString("publishedTime"),
        thumbnailUrl = optString("thumbnailUrl").ifBlank { fallbackThumbnail(videoId) },
        category = optString("category", DEFAULT_CATEGORY),
        channelAvatarUrl = optString("channelAvatarUrl"),
        isFavorite = optBoolean("isFavorite"),
        isWatchLater = optBoolean("isWatchLater"),
        lastWatchedTimestamp = optLong("lastWatchedTimestamp"),
        watchProgressSeconds = optLong("watchProgressSeconds"),
        favoriteAddedAt = optLong("favoriteAddedAt"),
        watchLaterAddedAt = optLong("watchLaterAddedAt")
    )
}
