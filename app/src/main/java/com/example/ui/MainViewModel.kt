package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.example.data.database.AppDatabase
import com.example.data.database.VideoEntity
import com.example.data.local.AppSettings
import com.example.data.local.SearchHistoryStore
import com.example.data.local.SettingsStore
import com.example.data.model.PlaybackPlan
import com.example.data.model.VideoCategory
import com.example.data.model.VideoItem
import com.example.data.model.parseDurationSeconds
import com.example.data.repository.FeedResult
import com.example.data.repository.SearchResult
import com.example.data.repository.YouTubeDataRepository
import com.example.player.PlaybackEngineProvider
import com.example.player.PlaybackPosition
import com.example.player.PlaybackService
import com.example.player.PurePlayerState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AppTab {
    HOME,
    SEARCH,
    LIBRARY,
    SETTINGS
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val database = AppDatabase.getDatabase(application)
    private val videoDao = database.videoDao()

    private val searchHistoryStore = SearchHistoryStore(application)
    private val settingsStore = SettingsStore(application)
    private var settings: AppSettings = settingsStore.load()

    // ExoPlayer sống ngoài UI, dùng chung với PlaybackService
    private val playbackEngine = PlaybackEngineProvider.get(application)
    val player: Player get() = playbackEngine.player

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

    /** true = lần tìm gần nhất lỗi mạng (khác với "không có kết quả"). */
    private val _searchError = MutableStateFlow(false)
    val searchError: StateFlow<Boolean> = _searchError.asStateFlow()

    /** Gợi ý tìm kiếm THẬT từ YouTube autocomplete (giống danh sách chữ của youtube.com). */
    private val _searchSuggestions = MutableStateFlow<List<String>>(emptyList())
    val searchSuggestions: StateFlow<List<String>> = _searchSuggestions.asStateFlow()

    /** Lịch sử tìm kiếm THẬT của người dùng (đọc từ bộ nhớ thiết bị). */
    private val _recentSearches = MutableStateFlow(searchHistoryStore.load())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    /** Gợi ý ở trạng thái trống, lấy từ kênh thật của feed đang hiển thị (không set cứng). */
    private val _popularSearches = MutableStateFlow<List<String>>(emptyList())
    val popularSearches: StateFlow<List<String>> = _popularSearches.asStateFlow()

    /** Snackbar/toast ngắn cho lỗi link, clipboard... */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    // Library data from Room
    val favorites = videoDao.getFavorites()
    val history = videoDao.getHistory()
    val watchLater = videoDao.getWatchLater()
    val favoriteIds = videoDao.getFavoriteIds().map { it.toSet() }
    val watchLaterIds = videoDao.getWatchLaterIds().map { it.toSet() }

    // Player State
    private val _playerState = MutableStateFlow(
        PurePlayerState(
            isBackgroundPlayEnabled = settings.backgroundPlay,
            isAutoNextEnabled = settings.autoNext,
            isAutoPiPEnabled = settings.autoPiP,
            isResumeEnabled = settings.resumePlayback,
            playbackSpeed = settings.playbackSpeed,
            selectedQuality = qualityLabel(settings.qualityHeight)
        )
    )
    val playerState: StateFlow<PurePlayerState> = _playerState.asStateFlow()

    /** Tiến độ phát tách riêng để root không recompose mỗi 500 ms. */
    private val _position = MutableStateFlow(PlaybackPosition())
    val position: StateFlow<PlaybackPosition> = _position.asStateFlow()

    // Kế hoạch phát từ NewPipe Extractor (URL stream DASH/HLS/progressive cho ExoPlayer)
    private val _playbackPlan = MutableStateFlow<PlaybackPlan?>(null)
    val playbackPlan: StateFlow<PlaybackPlan?> = _playbackPlan.asStateFlow()

    /** true = không trích/phát được video -> hiển thị màn hình lỗi có nút thử lại. */
    private val _playbackFailed = MutableStateFlow(false)
    val playbackFailed: StateFlow<Boolean> = _playbackFailed.asStateFlow()

    /**
     * true = đang phát bằng WebView dự phòng.
     *
     * ExoPlayer là lựa chọn chính (mượt, có MediaSession, không quảng cáo). Nếu
     * YouTube/CDN từ chối URL stream trên thiết bị này, app tự chuyển sang
     * [com.example.ui.player.FallbackEmbedPlayer] để video vẫn xem được.
     */
    private val _useFallbackPlayer = MutableStateFlow(false)
    val useFallbackPlayer: StateFlow<Boolean> = _useFallbackPlayer.asStateFlow()

    /** Chi tiết lỗi phát gần nhất (mã lỗi ExoPlayer hoặc bước trích xuất). */
    private val _playbackFailureDetail = MutableStateFlow<String?>(null)
    val playbackFailureDetail: StateFlow<String?> = _playbackFailureDetail.asStateFlow()

    /** Danh sách video liên quan THẬT của video đang phát (từ NewPipe Extractor). */
    private val _relatedVideos = MutableStateFlow<List<VideoItem>>(emptyList())
    val relatedVideos: StateFlow<List<VideoItem>> = _relatedVideos.asStateFlow()

    // Job trích URL stream cho video đang phát
    private var playbackResolveJob: Job? = null

    // Sleep timer job
    private var sleepTimerJob: Job? = null

    // Ticker cập nhật vị trí phát + lưu tiến độ
    private var tickerJob: Job? = null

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

    // Đánh dấu lượt tải feed mới nhất (đổi category nhanh không bị ghi đè)
    private var feedRequestId = 0

    init {
        playbackEngine.onEnded = { playNextVideo() }
        playbackEngine.onIsPlayingChanged = { isPlaying ->
            _playerState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) PlaybackService.start(appContext)
        }

        playbackEngine.onBufferingChanged = { buffering ->
            _playerState.update { it.copy(isBuffering = buffering) }
        }

        viewModelScope.launch {
            playbackEngine.failed.collect { failed ->
                if (failed) {
                    // ExoPlayer đã thử hết link phát -> dùng WebView để vẫn xem được
                    // video, thay vì dừng ở màn hình lỗi.
                    enterFallbackPlayback()
                }
            }
        }

        viewModelScope.launch {
            playbackEngine.failureDetail.collect { detail ->
                if (!detail.isNullOrBlank()) _playbackFailureDetail.value = detail
            }
        }

        // Activity bị tạo lại (xoay màn hình, mở lại app) trong khi player vẫn đang
        // chạy ở tiến trình: khôi phục video + trạng thái để mini player hiện đúng.
        playbackEngine.nowPlaying?.let { video ->
            _playerState.update {
                it.copy(
                    currentVideo = video,
                    isPlaying = playbackEngine.player.isPlaying,
                    playbackSpeed = settings.playbackSpeed,
                    selectedQuality = qualityLabel(settings.qualityHeight)
                )
            }
            if (playbackEngine.player.isPlaying) startTicker()
        }

        loadTrendingFeed(VideoCategory.ALL)
    }

    fun selectTab(tab: AppTab) {
        _currentTab.value = tab
    }

    fun selectCategory(category: VideoCategory) {
        _selectedCategory.value = category
        loadTrendingFeed(category)
    }

    fun refreshFeed() {
        loadTrendingFeed(_selectedCategory.value, forceRefresh = true)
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
                FeedResult(YouTubeDataRepository.CURATED_VIDEOS, isOnline = false)
            }

            if (requestId != feedRequestId) return@launch
            _trendingVideos.value = result.videos
            _popularSearches.value = buildPopularSearches(result.videos)
            _isFeedOnline.value = result.isOnline
            _isLoadingFeed.value = false
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
        searchJob?.cancel()
        suggestionJob?.cancel()
        searchRequestId++
        _searchError.value = false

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
        _searchError.value = false

        val requestId = ++searchRequestId
        searchJob = viewModelScope.launch {
            _isSearching.value = true
            // Lưu từ khóa vào lịch sử tìm kiếm thật trên thiết bị
            _recentSearches.value = searchHistoryStore.add(trimmed)

            val result = runCatching {
                YouTubeDataRepository.searchVideosWithStatus(trimmed)
            }.getOrElse {
                SearchResult(emptyList(), isOnline = false, failed = true)
            }

            if (requestId == searchRequestId) {
                _searchResults.value = result.videos
                _searchError.value = result.failed
                _isSearching.value = false
            }
        }
    }

    /** Xoá lịch sử tìm kiếm thật đang lưu trên thiết bị. */
    fun clearSearchHistory() {
        searchHistoryStore.clear()
        _recentSearches.value = emptyList()
    }

    /** Xoá một từ khoá khỏi lịch sử tìm kiếm. */
    fun removeSearchHistory(query: String) {
        _recentSearches.value = searchHistoryStore.remove(query)
    }

    /**
     * Dán từ clipboard: link YouTube -> phát ngay; text khác -> tìm kiếm.
     * Không còn im lặng khi clipboard trống / link sai.
     */
    fun pasteFromClipboard(text: String?) {
        val value = text?.trim().orEmpty()
        if (value.isEmpty()) {
            _message.value = "Bộ nhớ tạm đang trống"
            return
        }
        if (YouTubeDataRepository.extractVideoId(value) != null) {
            playFromUrl(value)
        } else {
            _searchQuery.value = value
            performSearch(value)
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun playVideo(video: VideoItem) {
        // Chuẩn bị kế hoạch phát mới (trích URL stream cho ExoPlayer)
        playbackResolveJob?.cancel()
        stoppedBySleepTimer = false
        _playbackPlan.value = null
        _playbackFailed.value = false
        _useFallbackPlayer.value = false
        _playbackFailureDetail.value = null
        if (_playerState.value.currentVideo?.id != video.id) {
            _relatedVideos.value = emptyList()
        }

        _playerState.update {
            it.copy(
                currentVideo = video,
                isPlaying = true,
                isBuffering = true,
                isFavorite = false,
                isWatchLater = false
            )
        }
        _position.value = PlaybackPosition()
        startTicker()

        playbackResolveJob = viewModelScope.launch {
            val existing = videoDao.getVideoById(video.id)
            val durationSeconds = parseDurationSeconds(video.duration).toLong()
            val savedProgress = existing?.watchProgressSeconds ?: 0L
            // Nếu đã xem gần hết thì bắt đầu lại từ đầu thay vì phát 2 giây cuối
            val resumeSeconds = if (
                settings.resumePlayback &&
                savedProgress > 5L &&
                (durationSeconds <= 0L || savedProgress < durationSeconds - 5L)
            ) {
                savedProgress
            } else {
                0L
            }

            _playerState.update {
                it.copy(
                    isFavorite = existing?.isFavorite ?: false,
                    isWatchLater = existing?.isWatchLater ?: false
                )
            }
            _position.value = PlaybackPosition(currentSeconds = resumeSeconds.toFloat())

            // Lưu vào lịch sử, GIỮ tiến độ cũ thay vì ghi đè 0
            videoDao.insertOrUpdate(
                VideoEntity.fromVideoItem(
                    item = video,
                    isFavorite = existing?.isFavorite ?: false,
                    isWatchLater = existing?.isWatchLater ?: false,
                    lastWatchedTimestamp = System.currentTimeMillis(),
                    progress = resumeSeconds,
                    favoriteAddedAt = existing?.favoriteAddedAt ?: 0L,
                    watchLaterAddedAt = existing?.watchLaterAddedAt ?: 0L
                )
            )

            // Trích URL stream (DASH/HLS/progressive) + danh sách video liên quan thật
            val data = YouTubeDataRepository.getPlaybackData(video)
            if (_playerState.value.currentVideo?.id != video.id) return@launch

            if (data?.plan == null) {
                _relatedVideos.value = data?.related.orEmpty()
                _playbackFailureDetail.value = "Không trích xuất được link phát (NewPipe)"
                // Không có link phát vẫn xem được bằng WebView dự phòng.
                enterFallbackPlayback()
                return@launch
            }

            _playbackPlan.value = data.plan
            _relatedVideos.value = data.related
            _playerState.update {
                it.copy(availableQualities = data.plan.qualities.sortedDescending())
            }

            playbackEngine.setSpeed(settings.playbackSpeed)
            playbackEngine.setQualityHeight(settings.qualityHeight.takeIf { it > 0 })
            playbackEngine.load(
                video = video,
                plan = data.plan,
                startPositionMs = resumeSeconds * 1000L,
                autoPlay = true
            )
        }
    }

    fun playFromUrl(urlOrId: String) {
        val videoId = YouTubeDataRepository.extractVideoId(urlOrId)
        if (videoId == null) {
            _message.value = "Link YouTube không hợp lệ"
            return
        }
        viewModelScope.launch {
            val item = YouTubeDataRepository.resolveVideo(videoId)
            playVideo(item)
        }
    }

    fun retryPlayback() {
        _playerState.value.currentVideo?.let { playVideo(it) }
    }

    /**
     * Chuyển sang trình phát WebView dự phòng.
     *
     * Dừng ExoPlayer (nếu đang dở) và tắt ticker để tiến độ không bị ghi đè bằng 0
     * trong lúc WebView tự báo tiến độ của nó.
     */
    private fun enterFallbackPlayback() {
        playbackEngine.pause()
        tickerJob?.cancel()
        tickerJob = null
        _playbackPlan.value = null
        _playbackFailed.value = false
        _useFallbackPlayer.value = true
        _playerState.update { it.copy(isPlaying = false, isBuffering = false) }
    }

    /** WebView dự phòng báo trạng thái phát/tạm dừng. */
    fun onFallbackPlayingChanged(playing: Boolean) {
        _playerState.update { it.copy(isPlaying = playing, isBuffering = false) }
    }

    /** WebView dự phòng báo tiến độ (giây) — dùng cho thanh tiến độ + lịch sử xem. */
    fun onFallbackProgress(currentSeconds: Float, durationSeconds: Float) {
        _position.value = PlaybackPosition(
            currentSeconds = currentSeconds.coerceAtLeast(0f),
            durationSeconds = durationSeconds.coerceAtLeast(0f)
        )

        val video = _playerState.value.currentVideo ?: return
        val now = System.currentTimeMillis()
        if (currentSeconds > 5f && now - lastHistorySaveAt > 5_000L) {
            lastHistorySaveAt = now
            viewModelScope.launch {
                videoDao.updateWatchHistory(video.id, now, currentSeconds.toLong())
            }
        }
    }

    /** WebView dự phòng cũng thất bại -> mới hiện màn hình lỗi. */
    fun onFallbackFailed() {
        _useFallbackPlayer.value = false
        _playbackFailed.value = true
        _playerState.update { it.copy(isPlaying = false, isBuffering = false) }
    }

    fun closePlayer() {
        playbackResolveJob?.cancel()
        tickerJob?.cancel()

        // Lưu vị trí hiện tại trước khi dừng để lần sau "Tiếp tục xem" đúng chỗ.
        val video = _playerState.value.currentVideo
        val progressMs = playbackEngine.currentPositionMs()
        if (video != null && progressMs > 0L) {
            viewModelScope.launch {
                videoDao.updateWatchHistory(
                    video.id,
                    System.currentTimeMillis(),
                    progressMs / 1000L
                )
            }
        }

        playbackEngine.stop()
        PlaybackService.stop(appContext)
        _playbackPlan.value = null
        _playbackFailed.value = false
        _useFallbackPlayer.value = false
        _playbackFailureDetail.value = null
        _relatedVideos.value = emptyList()
        _position.value = PlaybackPosition()
        _playerState.update {
            it.copy(
                currentVideo = null,
                isPlaying = false,
                isFullscreen = false,
                isBuffering = false
            )
        }
    }

    fun togglePlayPause() {
        stoppedBySleepTimer = false
        val targetPlaying = !_playerState.value.isPlaying
        if (_playerState.value.currentVideo != null) {
            if (targetPlaying) {
                playbackEngine.play()
                PlaybackService.start(appContext)
            } else {
                playbackEngine.pause()
            }
        }
        _playerState.update { it.copy(isPlaying = targetPlaying) }
    }

    fun seekTo(seconds: Float) {
        val duration = _position.value.durationSeconds
        val target = if (duration > 0f) seconds.coerceIn(0f, duration) else seconds.coerceAtLeast(0f)
        playbackEngine.seekTo((target * 1000f).toLong())
        _position.value = _position.value.copy(currentSeconds = target)
    }

    fun forward10Seconds() {
        seekTo(_position.value.currentSeconds + 10f)
    }

    fun rewind10Seconds() {
        seekTo(_position.value.currentSeconds - 10f)
    }

    fun setPlaybackSpeed(speed: Float) {
        settings = settings.copy(playbackSpeed = speed)
        settingsStore.save(settings)
        playbackEngine.setSpeed(speed)
        _playerState.update { it.copy(playbackSpeed = speed) }
    }

    fun setQuality(height: Int?) {
        val normalized = height?.takeIf { it > 0 }
        settings = settings.copy(qualityHeight = normalized ?: 0)
        settingsStore.save(settings)
        playbackEngine.setQualityHeight(normalized)
        _playerState.update {
            it.copy(selectedQuality = qualityLabel(normalized ?: 0))
        }
    }

    fun toggleFullscreen() {
        _playerState.update { it.copy(isFullscreen = !it.isFullscreen) }
    }

    fun setFullscreen(fullscreen: Boolean) {
        _playerState.update { it.copy(isFullscreen = fullscreen) }
    }

    fun toggleFavorite(video: VideoItem) {
        viewModelScope.launch {
            val existing = videoDao.getVideoById(video.id)
            val base = existing ?: VideoEntity.fromVideoItem(video)
            val newState = !base.isFavorite
            val entity = base.copy(
                isFavorite = newState,
                favoriteAddedAt = if (newState) System.currentTimeMillis() else 0L
            )
            videoDao.insertOrUpdate(entity)
            if (_playerState.value.currentVideo?.id == video.id) {
                _playerState.update { it.copy(isFavorite = newState) }
            }
        }
    }

    fun toggleWatchLater(video: VideoItem) {
        viewModelScope.launch {
            val existing = videoDao.getVideoById(video.id)
            val base = existing ?: VideoEntity.fromVideoItem(video)
            val newState = !base.isWatchLater
            val entity = base.copy(
                isWatchLater = newState,
                watchLaterAddedAt = if (newState) System.currentTimeMillis() else 0L
            )
            videoDao.insertOrUpdate(entity)
            if (_playerState.value.currentVideo?.id == video.id) {
                _playerState.update { it.copy(isWatchLater = newState) }
            }
        }
    }

    fun removeFromFavorites(videoId: String) {
        viewModelScope.launch {
            val existing = videoDao.getVideoById(videoId) ?: return@launch
            videoDao.insertOrUpdate(existing.copy(isFavorite = false, favoriteAddedAt = 0L))
        }
    }

    fun removeFromWatchLater(videoId: String) {
        viewModelScope.launch {
            val existing = videoDao.getVideoById(videoId) ?: return@launch
            videoDao.insertOrUpdate(existing.copy(isWatchLater = false, watchLaterAddedAt = 0L))
        }
    }

    fun toggleBackgroundPlay() {
        settings = settings.copy(backgroundPlay = !settings.backgroundPlay)
        settingsStore.save(settings)
        _playerState.update { it.copy(isBackgroundPlayEnabled = settings.backgroundPlay) }
    }

    fun toggleAutoNext() {
        settings = settings.copy(autoNext = !settings.autoNext)
        settingsStore.save(settings)
        _playerState.update { it.copy(isAutoNextEnabled = settings.autoNext) }
    }

    fun toggleAutoPiP() {
        settings = settings.copy(autoPiP = !settings.autoPiP)
        settingsStore.save(settings)
        _playerState.update { it.copy(isAutoPiPEnabled = settings.autoPiP) }
    }

    fun toggleResumePlayback() {
        settings = settings.copy(resumePlayback = !settings.resumePlayback)
        settingsStore.save(settings)
        _playerState.update { it.copy(isResumeEnabled = settings.resumePlayback) }
    }

    fun shouldAutoEnterPiP(): Boolean = settings.autoPiP

    /**
     * Gọi khi Activity vào background (không phải PiP): nếu người dùng TẮT phát nền
     * thì dừng phát; nếu BẬT thì để service tiếp tục.
     */
    fun onAppBackgrounded() {
        if (!settings.backgroundPlay && _playerState.value.isPlaying) {
            playbackEngine.pause()
            _playerState.update { it.copy(isPlaying = false) }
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
                playbackEngine.pause()
                _playerState.update {
                    it.copy(isPlaying = false, sleepTimerMinutes = 0)
                }
            }
        }
    }

    fun playNextVideo(force: Boolean = false) {
        if (!force && !_playerState.value.isAutoNextEnabled) return
        // Hẹn giờ tắt vừa dừng phát -> không tự phát tiếp để tôn trọng ý người dùng.
        if (stoppedBySleepTimer && !force) return
        val currentId = _playerState.value.currentVideo?.id
        val next = _relatedVideos.value.firstOrNull { it.id != currentId }
            ?: _trendingVideos.value.firstOrNull { it.id != currentId }
            ?: return
        playVideo(next)
    }

    fun clearWatchHistory() {
        viewModelScope.launch {
            videoDao.clearHistory()
        }
    }

    /** Xoá một video khỏi lịch sử xem (giữ nguyên trạng thái Yêu thích / Xem sau). */
    fun removeFromHistory(videoId: String) {
        viewModelScope.launch {
            videoDao.clearProgress(videoId)
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (isActive) {
                val durationMs = playbackEngine.durationMs()
                val positionMs = playbackEngine.currentPositionMs()
                val bufferedFraction = if (durationMs > 0L) {
                    (playbackEngine.bufferedPositionMs().toFloat() / durationMs).coerceIn(0f, 1f)
                } else {
                    0f
                }

                _position.value = PlaybackPosition(
                    currentSeconds = positionMs / 1000f,
                    durationSeconds = if (durationMs > 0L) {
                        durationMs / 1000f
                    } else {
                        _position.value.durationSeconds
                    },
                    bufferedFraction = bufferedFraction
                )

                val video = _playerState.value.currentVideo
                val now = System.currentTimeMillis()
                if (video != null && positionMs > 5_000L && now - lastHistorySaveAt > 5_000L) {
                    lastHistorySaveAt = now
                    videoDao.updateWatchHistory(video.id, now, positionMs / 1000L)
                }

                delay(500)
            }
        }
    }

    private fun qualityLabel(height: Int): String =
        if (height > 0) "${height}p" else "Tự động"

    override fun onCleared() {
        // Player sống ở cấp process (có thể đang phát trong service), nên gỡ callback
        // trỏ về ViewModel này để tránh giữ Activity/ViewModel sau khi bị huỷ.
        playbackEngine.onEnded = null
        playbackEngine.onIsPlayingChanged = null
        playbackEngine.onBufferingChanged = null

        tickerJob?.cancel()
        playbackResolveJob?.cancel()
        searchJob?.cancel()
        suggestionJob?.cancel()
        sleepTimerJob?.cancel()
        super.onCleared()
    }
}
