package com.luxysiv.puretube.ui.home

import com.luxysiv.puretube.data.database.PlaylistHistoryEntity
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.HomeMix
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.error.AppError

/**
 * Ảnh chụp duy nhất của Trang chủ để View render một lần.
 *
 * Chỉ còn một feed phẳng `FEwhat_to_watch` (không có tab "Dành cho bạn"):
 * chip danh mục quyết định nguồn, còn Mix/Radio từ lịch sử được chen thẳng
 * vào dòng video. ViewModel tổng hợp mọi nguồn thành [HomeUiState].
 */
data class HomeUiState(
    val selectedCategory: VideoCategory = VideoCategory.ALL,
    val trendingVideos: List<VideoItem> = emptyList(),
    val isLoadingFeed: Boolean = false,
    val feedError: AppError? = null,
    val isLoadingMoreFeed: Boolean = false,
    val hasMoreFeed: Boolean = false,
    val feedLoadMoreError: AppError? = null,
    val history: List<VideoEntity> = emptyList(),
    val playlistHistory: List<PlaylistHistoryEntity> = emptyList(),
    val homeMixes: List<HomeMix> = emptyList(),
    val isLoadingPersonalization: Boolean = false,
    val historyLoaded: Boolean = false,
    val favoriteIds: Set<String> = emptySet(),
    val watchLaterIds: Set<String> = emptySet(),
    val savedPlaylistIds: Set<String> = emptySet(),
    val currentVideoId: String? = null
)
