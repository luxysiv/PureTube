package com.luxysiv.puretube.ui.home

import com.luxysiv.puretube.data.model.VideoItem

/**
 * Ghép video gợi ý từ nhiều mix theo kiểu chia đều (round-robin).
 *
 * Lấy lần lượt video thứ 0 của từng mix, rồi video thứ 1... để kệ "Đề xuất cho
 * bạn" không bị chiếm hết bởi một mix. Bỏ video đã xem/trùng và giới hạn
 * [limit]. Hàm thuần để test được mà không cần DB/Android.
 */
internal fun buildHomeSuggestions(
    mixVideos: List<List<VideoItem>>,
    excludedIds: Set<String>,
    limit: Int
): List<VideoItem> {
    if (mixVideos.isEmpty() || limit <= 0) return emptyList()
    val lists = mixVideos.map { videos -> videos.filter { it.id !in excludedIds } }
    val suggestions = ArrayList<VideoItem>(limit)
    var index = 0
    while (suggestions.size < limit) {
        var added = false
        for (list in lists) {
            val video = list.getOrNull(index) ?: continue
            added = true
            if (suggestions.none { it.id == video.id }) {
                suggestions += video
                if (suggestions.size == limit) break
            }
        }
        if (!added) break
        index++
    }
    return suggestions
}
