package com.luxysiv.puretube.data.model

data class VideoItem(
    val id: String,
    val title: String,
    val channelTitle: String,
    val channelId: String = "",
    val description: String = "",
    val duration: String = "00:00",
    val viewCount: String = "0",
    val publishedTime: String = "",
    val thumbnailUrl: String = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
    val category: String = "General",
    /** Avatar thật của kênh (nếu nguồn dữ liệu trả về), dùng cho thẻ video. */
    val channelAvatarUrl: String = ""
) {
    val shareUrl: String
        get() = "https://www.youtube.com/watch?v=$id"
}

/** "01:02:03" / "4:05" -> tổng giây; 0 nếu không parse được (live, --:--...). */
fun parseDurationSeconds(duration: String): Int {
    val parts = duration.trim().split(":").mapNotNull { it.toIntOrNull() }
    return when (parts.size) {
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        2 -> parts[0] * 60 + parts[1]
        1 -> parts[0]
        else -> 0
    }
}

enum class VideoCategory(val displayName: String, val query: String) {
    ALL("Tất cả", "trending"),
    MUSIC("Âm nhạc", "vietnamese music lofi pop"),
    GAMING("Trò chơi", "gaming highlights"),
    NEWS("Tin tức", "tin tức nóng mới nhất"),
    TECH("Công nghệ", "cong nghe review gadgets"),
    LEARNING("Học tập", "kien thuc khoa hoc lap trinh"),
    LOFI("Lofi & Chill", "lofi chill hip hop study music"),
    PODCAST("Podcast", "podcast hay viet nam")
}
