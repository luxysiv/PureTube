package com.example.data.model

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
    val category: String = "General"
) {
    val shareUrl: String
        get() = "https://www.youtube.com/watch?v=$id"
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
