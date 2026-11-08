package com.luxysiv.puretube.ui.home

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.HomeMix
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.repository.FeedResult
import com.luxysiv.puretube.data.repository.YouTubeDataRepository
import com.luxysiv.puretube.ui.base.PureTubeViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Số video gần nhất trong lịch sử dùng để tạo mix cho trang chủ. */
private const val HOME_MIX_SEED_COUNT = 2

/** Số video gợi ý tối đa hiển thị ở trang chủ. */
private const val HOME_SUGGESTION_COUNT = 12

/**
 * ViewModel riêng cho trang chủ.
 *
 * Chỉ giữ trạng thái feed, danh mục và phần cá nhân hoá (mix/gợi ý). Trạng
 * thái phát và thư viện dùng chung nằm ở [PureTubeViewModel].
 */
class HomeViewModel(application: Application) : PureTubeViewModel(application) {

    private val _selectedCategory = MutableStateFlow(VideoCategory.ALL)
    val selectedCategory: StateFlow<VideoCategory> = _selectedCategory.asStateFlow()

    private val _trendingVideos = MutableStateFlow<List<VideoItem>>(emptyList())
    val trendingVideos: StateFlow<List<VideoItem>> = _trendingVideos.asStateFlow()

    private val _isLoadingFeed = MutableStateFlow(false)
    val isLoadingFeed: StateFlow<Boolean> = _isLoadingFeed.asStateFlow()

    /** true = feed lấy được từ YouTube; false = ngoại tuyến/lỗi mạng (feed rỗng). */
    private val _isFeedOnline = MutableStateFlow(true)
    val isFeedOnline: StateFlow<Boolean> = _isFeedOnline.asStateFlow()

    /**
     * Mix của những video vừa xem, dùng cho kệ "Danh sách kết hợp" ở trang chủ.
     *
     * Tách hẳn khỏi mix của trình phát ([queueState]): tải gợi ý trang chủ không
     * được thay đổi mix mà trình phát đang dùng cho nút Next/Previous.
     */
    private val _homeMixes = MutableStateFlow<List<HomeMix>>(emptyList())
    val homeMixes: StateFlow<List<HomeMix>> = _homeMixes.asStateFlow()

    /** Video gợi ý lấy từ các mix của lịch sử, đã bỏ video đã xem và trùng nhau. */
    private val _homeSuggestions = MutableStateFlow<List<VideoItem>>(emptyList())
    val homeSuggestions: StateFlow<List<VideoItem>> = _homeSuggestions.asStateFlow()

    // Job tải mix cho kệ gợi ý ở trang chủ + danh sách video gốc đang dùng
    private var homeMixesJob: Job? = null
    private var homeMixSeedIds: List<String> = emptyList()

    // Đánh dấu lượt tải feed mới nhất (đổi category nhanh không bị ghi đè)
    private var feedRequestId = 0

    init {
        loadTrendingFeed(VideoCategory.ALL)
        observeHomePersonalization()
    }

    fun selectCategory(category: VideoCategory) {
        _selectedCategory.value = category
        loadTrendingFeed(category)
    }

    fun refreshFeed() {
        loadTrendingFeed(_selectedCategory.value, forceRefresh = true)
        // Làm mới cả phần cá nhân hoá: mix và gợi ý dựa trên lịch sử hiện tại.
        viewModelScope.launch {
            val entries = runCatching { videoDao.getHistory().first() }
                .getOrDefault(emptyList())
            val seeds = entries.take(HOME_MIX_SEED_COUNT)
            homeMixSeedIds = seeds.map { it.videoId }
            loadHomeMixes(seeds)
        }
    }

    fun loadTrendingFeed(
        category: VideoCategory = _selectedCategory.value,
        forceRefresh: Boolean = false
    ) {
        val requestId = ++feedRequestId
        viewModelScope.launch {
            _isLoadingFeed.value = true
            val result = runCatching {
                YouTubeDataRepository.loadTrendingVideos(category, forceRefresh)
            }.getOrElse {
                FeedResult(emptyList(), isOnline = false)
            }

            if (requestId != feedRequestId) return@launch
            _trendingVideos.value = result.videos
            // Coordinator dùng danh sách này làm phương án cuối khi hết mix/related.
            playbackController.setTrending(result.videos)
            _isFeedOnline.value = result.isOnline
            _isLoadingFeed.value = false
        }
    }

    /** Chạm thẻ mix ở trang chủ: phát video đầu tiên của mix đó. */
    fun playHomeMix(mix: HomeMix) {
        playVideo(mix.playlist.videos.firstOrNull() ?: mix.seed)
    }

    /**
     * Theo dõi lịch sử xem để dựng trang chủ giống YouTube: kệ "Xem tiếp",
     * "Danh sách kết hợp" từ video vừa xem và các video gợi ý lấy từ mix đó.
     *
     * Ticker ghi tiến độ mỗi 5 giây nên flow lịch sử phát lại rất thường
     * xuyên; chỉ khi danh sách video gốc đổi mới tải lại mix.
     */
    private fun observeHomePersonalization() {
        viewModelScope.launch {
            videoDao.getHistory().collect { entries ->
                val seeds = entries.take(HOME_MIX_SEED_COUNT)
                val seedIds = seeds.map { it.videoId }
                if (seedIds == homeMixSeedIds) return@collect
                homeMixSeedIds = seedIds
                loadHomeMixes(seeds)
            }
        }
    }

    private fun loadHomeMixes(seeds: List<VideoEntity>) {
        homeMixesJob?.cancel()
        if (seeds.isEmpty()) {
            _homeMixes.value = emptyList()
            _homeSuggestions.value = emptyList()
            return
        }
        val seedIds = seeds.map { it.videoId }
        homeMixesJob = viewModelScope.launch {
            val mixes = seeds.mapNotNull { entry ->
                val playlist = YouTubeDataRepository.getHomeMix(entry.videoId)
                    ?: return@mapNotNull null
                HomeMix(seed = entry.toVideoItem(), playlist = playlist)
            }
            // Lịch sử có thể đã đổi trong lúc mạng trả kết quả.
            if (homeMixSeedIds != seedIds) return@launch
            // Mạng lỗi tạm thời: giữ kệ cũ thay vì làm trang chủ nhấp nháy.
            if (mixes.isEmpty()) return@launch
            _homeMixes.value = mixes
            _homeSuggestions.value = buildHomeSuggestions(mixes)
        }
    }

    /** Ghép video của các mix thành dải gợi ý, bỏ video đã xem và video trùng. */
    private suspend fun buildHomeSuggestions(mixes: List<HomeMix>): List<VideoItem> {
        if (mixes.isEmpty()) return emptyList()
        val watched = runCatching { videoDao.getWatchedVideoIds() }
            .getOrDefault(emptyList())
            .toSet()
        val excluded = watched + mixes.map { it.seed.id }
        val lists = mixes.map { homeMix ->
            homeMix.playlist.videos.filter { it.id !in excluded }
        }

        val suggestions = ArrayList<VideoItem>(HOME_SUGGESTION_COUNT)
        var index = 0
        while (suggestions.size < HOME_SUGGESTION_COUNT) {
            var added = false
            for (list in lists) {
                val video = list.getOrNull(index) ?: continue
                added = true
                if (suggestions.none { it.id == video.id }) {
                    suggestions += video
                    if (suggestions.size == HOME_SUGGESTION_COUNT) break
                }
            }
            if (!added) break
            index++
        }
        return suggestions
    }

    override fun onCleared() {
        homeMixesJob?.cancel()
        super.onCleared()
    }
}
