package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.database.AppDatabase
import com.example.data.database.VideoEntity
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

    private val _recentSearches = MutableStateFlow(listOf("Sơn Tùng M-TP", "Lofi chill ngủ ngon", "Numb Linkin Park", "Ed Sheeran Perfect", "Tin tức hôm nay"))
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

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

    fun loadTrendingFeed(category: VideoCategory = _selectedCategory.value) {
        viewModelScope.launch {
            _isLoadingFeed.value = true
            try {
                val videos = YouTubeDataRepository.getTrendingVideos(category)
                _trendingVideos.value = videos
                _isFeedOnline.value = YouTubeDataRepository.lastSourceOnline
            } catch (_: Exception) {
                _trendingVideos.value = YouTubeDataRepository.CURATED_VIDEOS
                _isFeedOnline.value = false
            } finally {
                _isLoadingFeed.value = false
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
        searchJob?.cancel()
        if (query.isBlank()) {
            _searchResults.value = emptyList()
            _isSearching.value = false
            return
        }

        searchJob = viewModelScope.launch {
            delay(400) // debounce
            performSearch(query)
        }
    }

    fun performSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            _isSearching.value = true
            // Add to recent
            val currentList = _recentSearches.value.toMutableList()
            currentList.remove(trimmed)
            currentList.add(0, trimmed)
            _recentSearches.value = currentList.take(8)

            try {
                val results = YouTubeDataRepository.searchVideos(trimmed)
                _searchResults.value = results
            } catch (_: Exception) {
                // Không có kết quả online và không có dữ liệu dự phòng khớp -> để trống
                // thay vì hiển thị video không liên quan.
                _searchResults.value = emptyList()
            } finally {
                _isSearching.value = false
            }
        }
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
