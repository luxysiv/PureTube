package com.luxysiv.puretube.ui.home

import com.luxysiv.puretube.data.model.VideoItem

/**
 * Trộn đều nhiều danh sách video và bỏ mọi id đã có trong [excludedIds].
 *
 * Dùng cho cả trang đầu của tab Dành cho bạn lẫn các trang tải thêm: mỗi lần
 * chỉ cần truyền danh sách video đã hiển thị vào [excludedIds] là các trang
 * nối tiếp sẽ không lặp lại video cũ.
 *
 * Lấy lần lượt video thứ 0 của từng danh sách, rồi video thứ 1... để kết quả
 * không bị chiếm hết bởi một nguồn. Không giới hạn khi [limit] âm hoặc bằng
 * [Int.MAX_VALUE]; vòng lặp tự dừng khi mọi danh sách đã cạn.
 */
internal fun interleaveHomeVideos(
    mixVideos: List<List<VideoItem>>,
    excludedIds: Set<String>,
    limit: Int = Int.MAX_VALUE
): List<VideoItem> {
    if (mixVideos.isEmpty() || limit <= 0) return emptyList()

    val lists = mixVideos.map { videos -> videos.filter { it.id !in excludedIds } }
    val suggestions = ArrayList<VideoItem>()
    val seen = HashSet<String>(excludedIds)
    var index = 0
    while (suggestions.size < limit) {
        var hasMoreAtThisIndex = false
        for (list in lists) {
            if (index < list.size) hasMoreAtThisIndex = true
            val video = list.getOrNull(index) ?: continue
            if (seen.add(video.id)) {
                suggestions += video
                if (suggestions.size == limit) break
            }
        }
        if (!hasMoreAtThisIndex) break
        index++
    }
    return suggestions
}
