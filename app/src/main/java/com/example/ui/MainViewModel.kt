package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.database.AppDatabase
import com.example.data.database.VideoEntity
import com.example.data.local.SearchHistoryStore
import com.example.data.model.PlaybackPlan
import com.example.data.model.VideoCategory
import com.example.data.model.VideoItem
import com.example.data.repository.YouTubeDataRepository
import com.example.player.PurePlayerState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab {
    HOME,
    SEARCH,
    LIBRARY,
    SETTINGS
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getDatabase(application)
    private val videoDao = database.videoDao()

    // Lịch sử tìm kiếm thật, lưu bền trên thiết bị
    private val searchHistoryStore = SearchHistoryStore(application)

    // Navigation & Tabs
    private val _currentTab = MutableStateFlow(AppTab.HOME)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    // Home / Trending
    private val _selectedCategory = MutableStateFlow(VideoCategory.ALL)
    val selectedCategory: StateFlow<VideoCategory> = _selectedCategory.asStateFlow()

    private val _trendingVideos = MutableStateFlow<List<VideoItem>>(emptyList())
    val trendingVideos: StateFlow<List<VideoItem>> = _trendingVideos.asStateFlow()

    private val _isLoadingFeed = MutableStateFlow(false)
    val isLoadingFeed: StateFlow<Boolean> = _isLoadingFeed.asStateFlow()

    /** true = feed lấy từ YouTube online; false = đang dùng danh sách dự phòng (ngoại tuyến). */
    private val _isFeedOnline = MutableStateFlow(true)
    val isFeedOnline: StateFlow<Boolean> = _isFeedOnline.asStateFlow()

    // Search
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<VideoItem>>(emptyList())
    val searchResults: StateFlow<List<VideoItem>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    /** true = đang hiển thị kết quả của lần tìm kiếm đã xác nhận; false = đang gợi ý dạng chữ. */
    private val _isShowingResults = MutableStateFlow(false)
    val isShowingResults: StateFlow<Boolean> = _isShowingResults.asStateFlow()

    /** Gợi ý tìm kiếm THẬT từ YouTube autocomplete (giống danh sách chữ của youtube.com). */
    private val _searchSuggestions = MutableStateFlow<List<String>>(emptyList())
    val searchSuggestions: StateFlow<List<String>> = _searchSuggestions.asStateFlow()

    /** Lịch sử tìm kiếm THẬT của người dùng (đọc từ bộ nhớ thiết bị). */
    private val _recentSearches = MutableStateFlow(searchHistoryStore.load())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    /** Gợi ý ở trạng thái trống, lấy từ kênh thật của feed đang hiển thị (không set cứng). */
    private val _popularSearches = MutableStateFlow<List<String>>(emptyList())
    val popularSearches: StateFlow<List<String>> = _popularSearches.asStateFlow()

    // Library data from Room
    val favorites = videoDao.getFavorites()
    val history = videoDao.getHistory()
    val watchLater = videoDao.getWatchLater()

    // Player State
    private val _playerState = MutableStateFlow(PurePlayerState())
    val playerState: StateFlow<PurePlayerState> = _playerState.asStateFlow()

    // Kế hoạch phát từ NewPipe Extractor (URL stream DASH/HLS/progressive cho ExoPlayer)
    private val _playbackPlan = MutableStateFlow<PlaybackPlan?>(null)
    val playbackPlan: StateFlow<PlaybackPlan?> = _playbackPlan.asStateFlow()

    /** true = không trích được URL stream -> hiển thị màn hình lỗi có nút thử lại. */
    private val _playbackFailed = MutableStateFlow(false)
    val playbackFailed: StateFlow<Boolean> = _playbackFailed.asStateFlow()

    /** Danh sách video liên quan THẬT của video đang phát (từ NewPipe Extractor). */
    private val _relatedVideos = MutableStateFlow<List<VideoItem>>(emptyList())
    val relatedVideos: StateFlow<List<VideoItem>> = _relatedVideos.asStateFlow()

    // Job trích URL stream cho video đang phát
    private var playbackResolveJob: Job? = null

    // Sleep timer job
    private var sleepTimerJob: Job? = null

    // true khi hẹn giờ tắt vừa dừng phát -> chặn auto-next cho tới khi người dùng phát lại
    private var stoppedBySleepTimer = false

    // Thời điểm ghi lịch sử xem gần nhất (tránh ghi DB quá nhiều lần/giây)
    private var lastHistorySaveAt = 0L

    // Search debounce
    private var searchJob: Job? = null

    // Debounce cho gợi ý tìm kiếm (autocomplete)
    private var suggestionJob: Job? = null

    // Đánh dấu lượt tìm kiếm mới nhất để bỏ qua kết quả của lượt đã huỷ
    private var searchRequestId = 0

    init {
        loadTrendingFeed(VideoCategory.ALL)
    }

    fun selectTab(tab: AppTab) {
        _currentTab.value = tab
    }

    fun selectCategory(category: VideoCategory) {
        _selectedCategory.value = category
        loadTrendingFeed(category)
    }

    /**
     * Gợi ý ở trạng thái trống lấy từ KÊNH THẬT của feed đang hiển thị,
     * không còn danh sách từ khóa set cứng.
     */
    private fun buildPopularSearches(videos: List<VideoItem>): List<String> =
        videos.asSequence()
            .map { it.channelTitle.trim() }
            .filter { it.isNotEmpty() && !it.equals("YouTube", ignoreCase = true) }
            .distinctBy { it.lowercase() }
            .take(8)
            .toList()

    fun loadTrendingFeed(category: VideoCategory = _selectedCategory.value) {
        viewModelScope.launch {
            _isLoadingFeed.value = true
            try {
                val videos = YouTubeDataRepository.getTrendingVideos(category)
                _trendingVideos.value = videos
                _popularSearches.value = buildPopularSearches(videos)
                _isFeedOnline.value = YouTubeDataRepository.lastSourceOnline
            } catch (_: Exception) {
                _trendingVideos.value = YouTubeDataRepository.CURATED_VIDEOS
                _popularSearches.value = buildPopularSearches(YouTubeDataRepository.CURATED_VIDEOS)
                _isFeedOnline.value = false
            } finally {
                _isLoadingFeed.value = false
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
        searchJob?.cancel()
        suggestionJob?.cancel()
        searchRequestId++

        if (query.isBlank()) {
            _searchResults.value = emptyList()
            _searchSuggestions.value = emptyList()
            _isSearching.value = false
            _isShowingResults.value = false
            return
        }

        // Người dùng đang gõ: hiện danh sách gợi ý dạng chữ (giống YouTube).
        // Kết quả chỉ tải khi họ xác nhận tìm kiếm.
        _isSearching.value = false
        _isShowingResults.value = false

        // Hiện ngay các từ khóa thật trong lịch sử khớp với từ khóa đang gõ
        val typed = query.trim()
        _searchSuggestions.value = _recentSearches.value
            .filter { it.contains(typed, ignoreCase = true) }
            .distinctBy { it.lowercase() }

        suggestionJob = viewModelScope.launch {
            delay(250) // debounce
            val remote = runCatching {
                YouTubeDataRepository.getSearchSuggestions(typed)
            }.getOrDefault(emptyList())

            // Bỏ kết quả cũ nếu người dùng đã gõ từ khóa khác hoặc đã tìm kiếm
            if (_searchQuery.value.trim() != typed) return@launch
            if (_isShowingResults.value) return@launch

            // Ghép gợi ý thật từ YouTube với lịch sử tìm kiếm thật khớp từ khóa
            val local = _recentSearches.value.filter {
                it.contains(typed, ignoreCase = true)
            }
            _searchSuggestions.value = (local + remote)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .take(10)
        }
    }

    fun performSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return

        searchJob?.cancel()
        suggestionJob?.cancel()
        _searchSuggestions.value = emptyList()
        _searchQuery.value = trimmed
        _isShowingResults.value = true

        val requestId = ++searchRequestId
        searchJob = viewModelScope.launch {
            _isSearching.value = true
            // Lưu từ khóa vào lịch sử tìm kiếm thật trên thiết bị
            _recentSearches.value = searchHistoryStore.add(trimmed)

            try {
                val results = YouTubeDataRepository.searchVideos(trimmed)
                if (requestId == searchRequestId) _searchResults.value = results
            } catch (_: Exception) {
                // Không có kết quả online và không có dữ liệu dự phòng khớp -> để trống
                // thay vì hiển thị video không liên quan.
                if (requestId == searchRequestId) _searchResults.value = emptyList()
            } finally {
                if (requestId == searchRequestId) _isSearching.value = false
            }
        }
    }

    /** Xoá lịch sử tìm kiếm thật đang lưu trên thiết bị. */
    fun clearSearchHistory() {
        searchHistoryStore.clear()
        _recentSearches.value = emptyList()
    }

    fun playVideo(video: VideoItem) {
        // Chuẩn bị kế hoạch phát mới (trích URL stream cho ExoPlayer)
        playbackResolveJob?.cancel()
        stoppedBySleepTimer = false
        _playbackPlan.value = null
        _playbackFailed.value = false
        if (_playerState.value.currentVideo?.id != video.id) {
            _relatedVideos.value = emptyList()
        }

        viewModelScope.launch {
            val existing = videoDao.getVideoById(video.id)
            val isFav = existing?.isFavorite ?: false
            val isWl = existing?.isWatchLater ?: false

            _playerState.update {
                it.copy(
                    currentVideo = video,
                    isPlaying = true,
                    currentTimeSeconds = 0f,
                    isFavorite = isFav,
                    isWatchLater = isWl
                )
            }

            // Save to history in Room
            val entity = VideoEntity.fromVideoItem(
                item = video,
                isFavorite = isFav,
                isWatchLater = isWl,
                lastWatchedTimestamp = System.currentTimeMillis(),
                progress = 0L
            )
            videoDao.insertOrUpdate(entity)
        }

        // Trích URL stream (DASH/HLS/progressive) + danh sách video liên quan thật
        playbackResolveJob = viewModelScope.launch {
            val data = YouTubeDataRepository.getPlaybackData(video)
            if (_playerState.value.currentVideo?.id != video.id) return@launch
            if (data == null || data.plan == null) {
                _playbackFailed.value = true
                _relatedVideos.value = data?.related.orEmpty()
            } else {
                _playbackPlan.value = data.plan
                _relatedVideos.value = data.related
            }
        }
    }

    fun playFromUrl(urlOrId: String) {
        val videoId = YouTubeDataRepository.extractVideoId(urlOrId) ?: return
        viewModelScope.launch {
            // Lấy title/kênh/thumbnail THẬT từ YouTube thay vì hiển thị ID chung chung
            val item = YouTubeDataRepository.resolveVideo(videoId)
            playVideo(item)
        }
    }

    fun closePlayer() {
        playbackResolveJob?.cancel()
        _playbackPlan.value = null
        _playbackFailed.value = false
        _relatedVideos.value = emptyList()
        _playerState.update {
            it.copy(currentVideo = null, isPlaying = false, isFullscreen = false)
        }
    }

    fun togglePlayPause() {
        stoppedBySleepTimer = false
        _playerState.update {
            it.copy(isPlaying = !it.isPlaying)
        }
    }

    fun seekTo(seconds: Float) {
        _playerState.update {
            it.copy(currentTimeSeconds = seconds.coerceIn(0f, it.durationSeconds))
        }
    }

    fun forward10Seconds() {
        val cur = _playerState.value.currentTimeSeconds
        val max = _playerState.value.durationSeconds
        val target = if (max > 0) (cur + 10f).coerceAtMost(max) else cur + 10f
        seekTo(target)
    }

    fun rewind10Seconds() {
        val cur = _playerState.value.currentTimeSeconds
        val target = (cur - 10f).coerceAtLeast(0f)
        seekTo(target)
    }

    fun setPlaybackSpeed(speed: Float) {
        _playerState.update { it.copy(playbackSpeed = speed) }
    }

    fun setQuality(quality: String) {
        _playerState.update { it.copy(selectedQuality = quality) }
    }

    fun toggleFullscreen() {
        _playerState.update { it.copy(isFullscreen = !it.isFullscreen) }
    }

    fun setFullscreen(fullscreen: Boolean) {
        _playerState.update { it.copy(isFullscreen = fullscreen) }
    }

    fun toggleControls() {
        _playerState.update { it.copy(isControlsVisible = !it.isControlsVisible) }
    }

    fun onTimeUpdate(currentTime: Float, duration: Float) {
        _playerState.update {
            it.copy(
                currentTimeSeconds = currentTime,
                durationSeconds = if (duration > 0) duration else it.durationSeconds
            )
        }

        val video = _playerState.value.currentVideo
        val now = System.currentTimeMillis()
        if (video != null && currentTime > 5 && now - lastHistorySaveAt > 5000) {
            lastHistorySaveAt = now
            viewModelScope.launch {
                videoDao.updateWatchHistory(video.id, now, currentTime.toLong())
            }
        }
    }

    fun onPlayerStateChange(stateCode: Int) {
        // YT state: 1 = PLAYING, 2 = PAUSED, 3 = BUFFERING, 4 = ENDED
        when (stateCode) {
            1 -> _playerState.update { it.copy(isPlaying = true, isBuffering = false) }
            2 -> _playerState.update { it.copy(isPlaying = false, isBuffering = false) }
            3 -> _playerState.update { it.copy(isBuffering = true) }
            4 -> playNextVideo()
        }
    }

    /**
     * Phát video kế tiếp trong danh sách liên quan (chỉ khi bật "Tự phát tiếp"
     * và danh sách liên quan đã tải xong, nếu không thì dừng ở màn hình chờ).
     */
    fun playNextVideo() {
        if (!_playerState.value.isAutoNextEnabled) return
        // Hẹn giờ tắt vừa dừng phát -> không tự phát tiếp để tôn trọng ý người dùng.
        if (stoppedBySleepTimer) return
        val next = _relatedVideos.value
            .firstOrNull { it.id != _playerState.value.currentVideo?.id }
            ?: return
        playVideo(next)
    }

    fun toggleFavorite(video: VideoItem) {
        viewModelScope.launch {
            val existing = videoDao.getVideoById(video.id)
            val newFavState = !(existing?.isFavorite ?: false)
            val entity = (existing ?: VideoEntity.fromVideoItem(video)).copy(isFavorite = newFavState)
            videoDao.insertOrUpdate(entity)
            if (_playerState.value.currentVideo?.id == video.id) {
                _playerState.update { it.copy(isFavorite = newFavState) }
            }
        }
    }

    fun toggleWatchLater(video: VideoItem) {
        viewModelScope.launch {
            val existing = videoDao.getVideoById(video.id)
            val newWlState = !(existing?.isWatchLater ?: false)
            val entity = (existing ?: VideoEntity.fromVideoItem(video)).copy(isWatchLater = newWlState)
            videoDao.insertOrUpdate(entity)
            if (_playerState.value.currentVideo?.id == video.id) {
                _playerState.update { it.copy(isWatchLater = newWlState) }
            }
        }
    }

    fun toggleBackgroundPlay() {
        _playerState.update {
            it.copy(isBackgroundPlayEnabled = !it.isBackgroundPlayEnabled)
        }
    }

    fun toggleAutoNext() {
        _playerState.update {
            it.copy(isAutoNextEnabled = !it.isAutoNextEnabled)
        }
    }

    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        // Đặt/đổi hẹn giờ là tín hiệu người dùng vẫn đang xem -> xoá cờ chặn auto-next.
        stoppedBySleepTimer = false
        _playerState.update { it.copy(sleepTimerMinutes = minutes) }

        if (minutes > 0) {
            sleepTimerJob = viewModelScope.launch {
                delay(minutes * 60 * 1000L)
                stoppedBySleepTimer = true
                _playerState.update {
                    it.copy(isPlaying = false, sleepTimerMinutes = 0)
                }
            }
        }
    }

    fun clearWatchHistory() {
        viewModelScope.launch {
            videoDao.clearHistory()
        }
    }

    fun removeFromFavorites(videoId: String) {
        viewModelScope.launch {
            videoDao.setFavorite(videoId, false)
        }
    }

    fun removeFromWatchLater(videoId: String) {
        viewModelScope.launch {
            videoDao.setWatchLater(videoId, false)
        }
    }
}
