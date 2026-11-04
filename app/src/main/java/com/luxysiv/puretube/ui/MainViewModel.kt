package com.luxysiv.puretube.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.luxysiv.puretube.data.database.AppDatabase
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.local.AppSettings
import com.luxysiv.puretube.data.local.BackupManager
import com.luxysiv.puretube.data.local.QueueStore
import com.luxysiv.puretube.data.local.SearchHistoryStore
import com.luxysiv.puretube.data.local.SettingsStore
import com.luxysiv.puretube.data.model.CommentItem
import com.luxysiv.puretube.data.model.HomeMix
import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.data.model.PlaybackPlan
import com.luxysiv.puretube.data.model.SponsorCategory
import com.luxysiv.puretube.data.model.SponsorMode
import com.luxysiv.puretube.data.model.SponsorSegment
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoDetails
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.model.parseDurationSeconds
import com.luxysiv.puretube.data.repository.FeedResult
import com.luxysiv.puretube.data.repository.SearchResult
import com.luxysiv.puretube.data.repository.SponsorBlockDataSource
import com.luxysiv.puretube.data.repository.YouTubeDataRepository
import com.luxysiv.puretube.data.repository.findSegmentAt
import com.luxysiv.puretube.data.repository.findSkipTarget
import com.luxysiv.puretube.player.PlaybackEngineProvider
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PlaybackService
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.player.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppTab {
    HOME,
    SUBSCRIPTIONS,
    LIBRARY,
    SEARCH,
    SETTINGS
}

/** Chỉ tua qua đoạn tài trợ khi vừa đi vào đầu đoạn (tránh cướp thao tác seek tay). */
private const val SPONSOR_ENTER_TOLERANCE_MS = 2_000L

/** Cửa sổ 5 giây để người dùng hoàn tác lần bỏ qua gần nhất. */
private const val SPONSOR_UNSKIP_WINDOW_MS = 5_000L

/** Thời gian chờ giữa các lần tự thử lại khi phát lỗi (mạng vẫn có). */
private val AUTO_RETRY_DELAYS_MS = longArrayOf(1_000L, 3_000L, 6_000L, 12_000L)

private const val TAG = "PureTube"

/** Số video gần nhất trong lịch sử dùng để tạo mix cho trang chủ. */
private const val HOME_MIX_SEED_COUNT = 2

/** Số video gợi ý tối đa hiển thị ở trang chủ. */
private const val HOME_SUGGESTION_COUNT = 12

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val database = AppDatabase.getDatabase(application)
    private val videoDao = database.videoDao()

    private val searchHistoryStore = SearchHistoryStore(application)
    private val settingsStore = SettingsStore(application)
    private val queueStore = QueueStore(application)
    private var settings: AppSettings = settingsStore.load()

    // ExoPlayer sống ngoài UI, dùng chung với PlaybackService
    private val playbackEngine = PlaybackEngineProvider.get(application)
    val player: Player get() = playbackEngine.player

    private val connectivityManager =
        appContext.getSystemService(ConnectivityManager::class.java)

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
    val watchedIds = videoDao.observeWatchedVideoIds().map { it.toSet() }

    // Player State
    private val _playerState = MutableStateFlow(
        PurePlayerState(
            isBackgroundPlayEnabled = settings.backgroundPlay,
            isAutoNextEnabled = settings.autoNext,
            isAutoPiPEnabled = settings.autoPiP,
            isResumeEnabled = settings.resumePlayback,
            isSponsorBlockEnabled = settings.skipSponsors,
            playbackSpeed = settings.playbackSpeed,
            playbackPitch = settings.playbackPitch,
            isSkipSilenceEnabled = settings.skipSilence,
            selectedQuality = qualityLabel(currentConfiguredQuality()),
            wifiQualityLabel = qualityLabel(settings.qualityHeight),
            mobileQualityLabel = qualityLabel(settings.qualityMobileHeight),
            isDataSaverEnabled = settings.dataSaver,
            captionsEnabled = settings.captionsEnabled,
            captionLanguageTag = settings.captionLanguageTag,
            sponsorCategoryModes = settings.sponsorCategoryModes,
            sponsorNotify = settings.sponsorNotify,
            sponsorShowSkipButton = settings.sponsorShowSkipButton,
            sponsorGracefulRewind = settings.sponsorGracefulRewind,
            sponsorApiUrl = settings.sponsorApiUrl,
            sponsorWhitelistCount = settings.sponsorWhitelist.size,
            hideComments = settings.hideComments,
            hideRelated = settings.hideRelated,
            hideDescription = settings.hideDescription
        )
    )
    val playerState: StateFlow<PurePlayerState> = _playerState.asStateFlow()

    // Hàng đợi do người dùng tạo, được lưu lại qua các phiên bằng [QueueStore].
    private val _queue = MutableStateFlow(queueStore.load())
    val queue: StateFlow<List<VideoItem>> = _queue.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    // Các video đã từng nằm trong hàng đợi, dùng để quay vòng khi bật "Lặp tất cả".
    private val queueCycle = mutableListOf<VideoItem>()

    /** Tiến độ phát tách riêng để root không recompose mỗi 500 ms. */
    private val _position = MutableStateFlow(PlaybackPosition())
    val position: StateFlow<PlaybackPosition> = _position.asStateFlow()

    // Kế hoạch phát từ NewPipe Extractor (URL stream DASH/HLS/progressive cho ExoPlayer)
    private val _playbackPlan = MutableStateFlow<PlaybackPlan?>(null)
    val playbackPlan: StateFlow<PlaybackPlan?> = _playbackPlan.asStateFlow()

    /** true = không trích/phát được video -> hiển thị màn hình lỗi có nút thử lại. */
    private val _playbackFailed = MutableStateFlow(false)
    val playbackFailed: StateFlow<Boolean> = _playbackFailed.asStateFlow()

    /** Chi tiết lỗi phát gần nhất (mã lỗi ExoPlayer hoặc bước trích xuất). */
    private val _playbackFailureDetail = MutableStateFlow<String?>(null)
    val playbackFailureDetail: StateFlow<String?> = _playbackFailureDetail.asStateFlow()

    /** Danh sách video liên quan THẬT của video đang phát (từ NewPipe Extractor). */
    private val _relatedVideos = MutableStateFlow<List<VideoItem>>(emptyList())
    val relatedVideos: StateFlow<List<VideoItem>> = _relatedVideos.asStateFlow()

    /**
     * "Danh sách kết hợp" YouTube của video đang phát.
     *
     * Khi có mix, nút Next và chế độ tự động phát đi theo đúng thứ tự mix này
     * (kể cả tải thêm trang khi hết 25 video đầu); [relatedVideos] chỉ còn là
     * phương án dự phòng khi YouTube không trả mix.
     */
    private val _mixPlaylist = MutableStateFlow<MixPlaylist?>(null)
    val mixPlaylist: StateFlow<MixPlaylist?> = _mixPlaylist.asStateFlow()

    /**
     * Mix của những video vừa xem, dùng cho kệ "Danh sách kết hợp" ở trang chủ.
     *
     * Tách hẳn khỏi [mixPlaylist]: tải gợi ý trang chủ không được thay đổi mix
     * mà trình phát đang dùng cho nút Next/Previous.
     */
    private val _homeMixes = MutableStateFlow<List<HomeMix>>(emptyList())
    val homeMixes: StateFlow<List<HomeMix>> = _homeMixes.asStateFlow()

    /** Video gợi ý lấy từ các mix của lịch sử, đã bỏ video đã xem và trùng nhau. */
    private val _homeSuggestions = MutableStateFlow<List<VideoItem>>(emptyList())
    val homeSuggestions: StateFlow<List<VideoItem>> = _homeSuggestions.asStateFlow()

    /** Mô tả đầy đủ + lượt xem/thích/avatar kênh thật của video đang xem. */
    private val _videoDetails = MutableStateFlow<VideoDetails?>(null)
    val videoDetails: StateFlow<VideoDetails?> = _videoDetails.asStateFlow()

    // Bình luận thật của video đang xem (phân trang qua CommentsExtractor)
    private val _comments = MutableStateFlow<List<CommentItem>>(emptyList())
    val comments: StateFlow<List<CommentItem>> = _comments.asStateFlow()

    private val _commentsLoading = MutableStateFlow(false)
    val commentsLoading: StateFlow<Boolean> = _commentsLoading.asStateFlow()

    private val _commentsHasMore = MutableStateFlow(false)
    val commentsHasMore: StateFlow<Boolean> = _commentsHasMore.asStateFlow()

    private val _commentsTotal = MutableStateFlow(0)
    val commentsTotal: StateFlow<Int> = _commentsTotal.asStateFlow()

    private val _commentsDisabled = MutableStateFlow(false)
    val commentsDisabled: StateFlow<Boolean> = _commentsDisabled.asStateFlow()

    private val _commentsError = MutableStateFlow(false)
    val commentsError: StateFlow<Boolean> = _commentsError.asStateFlow()

    /** Phản hồi thật theo id bình luận cha; chỉ chứa mục đã tải. */
    private val _commentReplies =
        MutableStateFlow<Map<String, List<CommentItem>>>(emptyMap())
    val commentReplies: StateFlow<Map<String, List<CommentItem>>> =
        _commentReplies.asStateFlow()

    private val _replyLoading = MutableStateFlow<Set<String>>(emptySet())
    val replyLoading: StateFlow<Set<String>> = _replyLoading.asStateFlow()

    private val _replyHasMore = MutableStateFlow<Set<String>>(emptySet())
    val replyHasMore: StateFlow<Set<String>> = _replyHasMore.asStateFlow()

    private val _replyError = MutableStateFlow<Set<String>>(emptySet())
    val replyError: StateFlow<Set<String>> = _replyError.asStateFlow()

    // Job tải bình luận + video id đang sở hữu kết quả (chống ghi đè khi đổi video nhanh)
    private var commentsJob: Job? = null
    private var commentsVideoId: String? = null
    private val replyJobs = mutableMapOf<String, Job>()

    // Job trích URL stream cho video đang phát
    private var playbackResolveJob: Job? = null

    // Job tải mix của video đang phát + job tải thêm trang mix khi hết danh sách
    private var mixJob: Job? = null
    private var mixMoreJob: Job? = null

    // Job tải mix cho kệ gợi ý ở trang chủ + danh sách video gốc đang dùng
    private var homeMixesJob: Job? = null
    private var homeMixSeedIds: List<String> = emptyList()

    // Sleep timer job
    private var sleepTimerJob: Job? = null

    // Ticker cập nhật vị trí phát + lưu tiến độ
    private var tickerJob: Job? = null

    // Tự thử lại khi phát lỗi và mạng trở lại (backoff 1s → 3s → 6s → 12s)
    private var autoRetryJob: Job? = null
    private var autoRetryAttempt = 0

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            viewModelScope.launch {
                if (_playbackFailed.value) {
                    // Có mạng trở lại: thử ngay, không chờ hết thời gian backoff.
                    autoRetryJob?.cancel()
                    autoRetryAttempt = 0
                    _playerState.update { it.copy(isWaitingForNetwork = false) }
                    retryPlaybackInternal()
                }
            }
        }

        override fun onLost(network: Network) {
            viewModelScope.launch {
                applyNetworkQuality()
                if (_playbackFailed.value && !isNetworkAvailable()) {
                    autoRetryJob?.cancel()
                    autoRetryJob = null
                    _playerState.update { it.copy(isWaitingForNetwork = true) }
                }
            }
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            viewModelScope.launch { applyNetworkQuality() }
        }
    }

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

    // Các video đã phát trong phiên (để phím "bài trước" của tai nghe quay lại)
    private val playStack = ArrayDeque<VideoItem>()

    // SponsorBlock: các đoạn hiển thị của video hiện tại và những đoạn đã tua qua.
    private var sponsorSegments: List<SponsorSegment> = emptyList()
    private val skippedSponsorSegments = mutableSetOf<String>()
    // Đoạn người dùng đã tua lại vào: tạm ngừng tự tua cho tới khi ra khỏi đoạn.
    private val gracedSponsorSegments = mutableSetOf<String>()
    private var sponsorLoadJob: Job? = null
    private var sponsorUnskipJob: Job? = null
    private var lastSponsorPositionMs = 0L
    private var lastSponsorSkipKeys: Set<String> = emptySet()

    // Video vừa tải xong cần kiểm tra SponsorBlock một lần, kể cả khi resume vào
    // giữa đoạn tài trợ (lúc đó ticker bỏ qua vì đã qua 2 giây đầu của đoạn).
    private var pendingSponsorCheck = false

    init {
        // Khôi phục "chu kỳ lặp tất cả" từ hàng đợi đã lưu.
        _queue.value.forEach(::rememberQueueItem)
        playbackEngine.setCaptions(settings.captionsEnabled, settings.captionLanguageTag)
        playbackEngine.setSpeed(settings.playbackSpeed)
        playbackEngine.setPitch(settings.playbackPitch)
        playbackEngine.setSkipSilenceEnabled(settings.skipSilence)
        applyNetworkQuality()
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        }
        playbackEngine.onEnded = { onPlaybackEnded() }
        playbackEngine.onIsPlayingChanged = { isPlaying ->
            _playerState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                PlaybackService.start(appContext)
                if (pendingSponsorCheck) {
                    pendingSponsorCheck = false
                    skipSponsorIfNeeded(
                        playbackEngine.currentPositionMs(),
                        fromFreshData = true
                    )
                }
            }
        }

        playbackEngine.onBufferingChanged = { buffering ->
            _playerState.update { it.copy(isBuffering = buffering) }
        }

        // Bluetooth/tai nghe và nút next/previous trên notification/System UI.
        playbackEngine.onNextRequested = { playNextVideo(force = true) }
        playbackEngine.onPreviousRequested = { playPreviousVideo() }

        viewModelScope.launch {
            playbackEngine.failed.collect { failed ->
                if (failed) onPlaybackFailure()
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
                    playbackPitch = settings.playbackPitch,
                    isSkipSilenceEnabled = settings.skipSilence,
                    selectedQuality = qualityLabel(currentConfiguredQuality()),
                    isCurrentChannelSponsorWhitelisted = isSponsorWhitelisted(video)
                )
            }
            if (playbackEngine.player.isPlaying) startTicker()
            // ViewModel mới (process sống tiếp) vẫn cần dữ liệu SponsorBlock.
            loadSponsorSegments(video.id)
            // Và mô tả/bình luận thật cho trang xem đang mở.
            startComments(video.id)
            loadVideoDetails(video)
            // ViewModel mới (xoay màn hình) cần tải lại mix cho nút Next.
            startMixLoad(video.id)
        }

        loadTrendingFeed(VideoCategory.ALL)
        observeHomePersonalization()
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
        // Làm mới cả phần cá nhân hoá: mix và gợi ý dựa trên lịch sử hiện tại.
        viewModelScope.launch {
            val entries = runCatching { videoDao.getHistory().first() }
                .getOrDefault(emptyList())
            val seeds = entries.take(HOME_MIX_SEED_COUNT)
            homeMixSeedIds = seeds.map { it.videoId }
            loadHomeMixes(seeds)
        }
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

    /** Chạm thẻ mix ở trang chủ: phát video đầu tiên của mix đó. */
    fun playHomeMix(mix: HomeMix) {
        playVideo(mix.playlist.videos.firstOrNull() ?: mix.seed)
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
                _searchResults.value = prioritizeWatched(result.videos)
                _searchError.value = result.failed
                _isSearching.value = false
            }
        }
    }

    /**
     * Đưa các video người dùng đã phát lên đầu kết quả tìm kiếm, video xem gần
     * nhất đứng trước; các video còn lại giữ nguyên thứ tự liên quan của
     * YouTube (sortedBy là sắp xếp ổn định).
     */
    private suspend fun prioritizeWatched(videos: List<VideoItem>): List<VideoItem> {
        if (videos.isEmpty()) return videos
        val watchedIds = runCatching { videoDao.getWatchedVideoIds() }
            .getOrDefault(emptyList())
        if (watchedIds.isEmpty()) return videos

        val rankById = watchedIds.withIndex().associate { (index, id) -> id to index }
        return videos.sortedBy { rankById[it.id] ?: Int.MAX_VALUE }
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

    /** Xuất cài đặt + video đã lưu + lịch sử tìm kiếm ra tệp JSON người dùng chọn. */
    fun exportBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            val videos = runCatching { videoDao.getAllVideosOnce() }
                .getOrDefault(emptyList())
            val json = BackupManager.export(
                settings = settings,
                videos = videos,
                recentSearches = searchHistoryStore.load()
            )
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Không mở được tệp đích")
                }.isSuccess
            }
            _message.value = if (success) {
                "Đã xuất bản sao lưu"
            } else {
                "Không thể xuất bản sao lưu"
            }
        }
    }

    /** Khôi phục cài đặt + video đã lưu + lịch sử tìm kiếm từ tệp JSON. */
    fun importBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                }.getOrNull()
            }
            val payload = raw?.let { BackupManager.parse(it) }
            if (payload == null) {
                _message.value = "Tệp sao lưu không hợp lệ"
                return@launch
            }

            val restored = runCatching {
                if (payload.videos.isNotEmpty()) {
                    videoDao.insertAll(payload.videos)
                }
                searchHistoryStore.replaceAll(payload.recentSearches)
                _recentSearches.value = searchHistoryStore.load()
            }.isSuccess
            if (!restored) {
                _message.value = "Không thể khôi phục dữ liệu video"
                return@launch
            }

            settings = payload.settings
            settingsStore.save(settings)
            SponsorBlockDataSource.clearCache()
            applyRestoredSettings()
            _message.value = "Đã khôi phục bản sao lưu"
        }
    }

    /** Áp cài đặt vừa khôi phục vào player đang chạy và UI. */
    private fun applyRestoredSettings() {
        playbackEngine.setCaptions(settings.captionsEnabled, settings.captionLanguageTag)
        playbackEngine.setSpeed(settings.playbackSpeed)
        playbackEngine.setPitch(settings.playbackPitch)
        playbackEngine.setSkipSilenceEnabled(settings.skipSilence)
        _playerState.update {
            it.copy(
                isBackgroundPlayEnabled = settings.backgroundPlay,
                isAutoNextEnabled = settings.autoNext,
                isAutoPiPEnabled = settings.autoPiP,
                isResumeEnabled = settings.resumePlayback,
                isSponsorBlockEnabled = settings.skipSponsors,
                playbackSpeed = settings.playbackSpeed,
                playbackPitch = settings.playbackPitch,
                isSkipSilenceEnabled = settings.skipSilence,
                captionsEnabled = settings.captionsEnabled,
                captionLanguageTag = settings.captionLanguageTag,
                isDataSaverEnabled = settings.dataSaver,
                sponsorCategoryModes = settings.sponsorCategoryModes,
                sponsorNotify = settings.sponsorNotify,
                sponsorShowSkipButton = settings.sponsorShowSkipButton,
                sponsorGracefulRewind = settings.sponsorGracefulRewind,
                sponsorApiUrl = settings.sponsorApiUrl,
                sponsorWhitelistCount = settings.sponsorWhitelist.size,
                isCurrentChannelSponsorWhitelisted =
                    isSponsorWhitelisted(it.currentVideo),
                hideComments = settings.hideComments,
                hideRelated = settings.hideRelated,
                hideDescription = settings.hideDescription
            )
        }
        applyNetworkQuality()
        resetSponsorState()
        if (settings.skipSponsors) {
            _playerState.value.currentVideo?.let { loadSponsorSegments(it.id) }
        }
        // Áp cài đặt nội dung cho phiên đang mở, tránh trạng thái tải bình luận
        // bị kẹt khi bản sao lưu bật/tắt "Ẩn bình luận".
        if (settings.hideComments) {
            commentsJob?.cancel()
            _commentsLoading.value = false
        } else if (_comments.value.isEmpty()) {
            _playerState.value.currentVideo?.let { startComments(it.id) }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun playVideo(
        video: VideoItem,
        addToBackStack: Boolean = true,
        isAutoRetry: Boolean = false
    ) {
        if (isAutoRetry) {
            // Đang chạy trong chính autoRetryJob: không cancel job hiện tại.
            autoRetryJob = null
        } else {
            autoRetryJob?.cancel()
            autoRetryJob = null
            autoRetryAttempt = 0
        }
        // Tạm dừng NGAY video cũ. Nếu để ExoPlayer tiếp tục chạy trong lúc trích URL
        // cho video mới (1-3 giây), người dùng sẽ nghe thấy bài cũ phát tiếp
        // trước khi bài mới bắt đầu. Chỉ pause (không stop/xoá media item) để
        // MediaSession + service phát nền còn sống trong lúc chờ URL; nếu xoá
        // item ở đây, chế độ nền có thể dừng và video kế tiếp không tự phát.
        playbackEngine.pauseForSwitch()
        PlaybackService.start(appContext)

        // Video được chọn từ nơi khác mà đang nằm trong hàng đợi: bỏ khỏi hàng
        // đợi để không phát lặp lại lần nữa (nó đã trở thành video hiện tại).
        if (_queue.value.any { it.id == video.id }) {
            _queue.update { items -> items.filterNot { it.id == video.id } }
            persistQueue()
        }

        // Chuẩn bị kế hoạch phát mới (trích URL stream cho ExoPlayer)
        playbackResolveJob?.cancel()
        // Ticker cũ đọc vị trí của media item đang tạm dừng; dừng nó để không
        // ghi nhầm tiến độ cho video mới trong lúc chờ URL.
        tickerJob?.cancel()
        stoppedBySleepTimer = false
        _playbackPlan.value = null
        // Khi tự thử lại, giữ màn hình lỗi cho tới khi có kết quả để tránh nhấp nháy.
        if (!isAutoRetry) _playbackFailed.value = false
        _playbackFailureDetail.value = null
        val previousVideo = _playerState.value.currentVideo
        // Giữ nguyên mix khi người dùng chuyển sang một video nằm trong mix hiện
        // tại; chỉ tạo mix mới khi mở video từ nơi khác (tìm kiếm, trang chủ...).
        val videoInCurrentMix = _mixPlaylist.value
            ?.videos
            ?.any { it.id == video.id } == true
        if (_playerState.value.currentVideo?.id != video.id) {
            _relatedVideos.value = emptyList()
            if (!videoInCurrentMix) {
                mixJob?.cancel()
                mixMoreJob?.cancel()
                _mixPlaylist.value = null
            }
            if (addToBackStack && previousVideo != null) {
                playStack.addLast(previousVideo)
                while (playStack.size > 50) playStack.removeFirst()
            }
        }

        // Trang xem mới: xóa mô tả/bình luận của video trước rồi tải lại thật.
        _videoDetails.value = null
        startComments(video.id)

        _playerState.update {
            it.copy(
                currentVideo = video,
                isPlaying = true,
                isBuffering = true,
                isFavorite = false,
                isWatchLater = false,
                isWaitingForNetwork = false
            )
        }
        _position.value = PlaybackPosition()

        // Tải mix song song với việc trích URL stream để nút Next có dữ liệu
        // ngay khi video bắt đầu phát.
        if (!videoInCurrentMix) startMixLoad(video.id)

        // SponsorBlock: bỏ dữ liệu của video cũ và tải đoạn tài trợ của video mới.
        sponsorLoadJob?.cancel()
        sponsorUnskipJob?.cancel()
        sponsorSegments = emptyList()
        skippedSponsorSegments.clear()
        gracedSponsorSegments.clear()
        lastSponsorSkipKeys = emptySet()
        lastSponsorPositionMs = 0L
        _playerState.update {
            it.copy(
                sponsorSegments = emptyList(),
                sponsorLastSkipped = null,
                sponsorCanUnskip = false,
                sponsorManualSegment = null,
                isCurrentChannelSponsorWhitelisted = isSponsorWhitelisted(video)
            )
        }
        pendingSponsorCheck = true
        loadSponsorSegments(video.id)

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

            // Không có mạng: khỏi chờ extractor timeout, báo "Đang chờ mạng" và
            // tự thử lại ngay khi kết nối trở lại.
            if (!isNetworkAvailable()) {
                playbackEngine.stop()
                _playbackFailureDetail.value = "Không có kết nối mạng"
                onPlaybackFailure()
                return@launch
            }

            // Trích URL stream (DASH/HLS/progressive) + danh sách video liên quan thật
            val data = YouTubeDataRepository.getPlaybackData(video)
            if (_playerState.value.currentVideo?.id != video.id) return@launch

            if (data?.plan == null) {
                // Không phát được: xoá media item cũ đang tạm dừng để tránh
                // notification/MediaSession trỏ nhầm sang video trước.
                playbackEngine.stop()
                _relatedVideos.value = data?.related.orEmpty()
                _videoDetails.value = data?.details
                _playbackFailureDetail.value = if (isNetworkAvailable()) {
                    "Không trích xuất được link phát (NewPipe)"
                } else {
                    "Không có kết nối mạng"
                }
                onPlaybackFailure()
                return@launch
            }

            // Thành công: huỷ chuỗi tự thử lại và ghi nhớ trạng thái.
            autoRetryJob?.cancel()
            autoRetryJob = null
            autoRetryAttempt = 0
            _playbackFailed.value = false
            _playbackPlan.value = data.plan
            _relatedVideos.value = data.related
            _videoDetails.value = data.details
            _playerState.update {
                it.copy(
                    availableQualities = data.plan.qualities.sortedDescending(),
                    isWaitingForNetwork = false
                )
            }

            playbackEngine.setSpeed(settings.playbackSpeed)
            playbackEngine.setPitch(settings.playbackPitch)
            playbackEngine.setSkipSilenceEnabled(settings.skipSilence)
            playbackEngine.setQualityHeight(effectiveQualityHeight().takeIf { it > 0 })
            playbackEngine.load(
                video = video,
                plan = data.plan,
                startPositionMs = resumeSeconds * 1000L,
                autoPlay = true
            )
            startTicker()
        }
    }

    fun retryPlayback() {
        autoRetryJob?.cancel()
        autoRetryJob = null
        autoRetryAttempt = 0
        _playbackFailed.value = false
        _playerState.update { it.copy(isWaitingForNetwork = false) }
        _playerState.value.currentVideo?.let { playVideo(it) }
    }

    // ------------------------------------------------------------------
    // Tự thử lại khi lỗi phát / mạng trở lại
    // ------------------------------------------------------------------

    private fun isNetworkAvailable(): Boolean {
        val manager = connectivityManager ?: return true
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return false)
            ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Mạng hiện tại có tính lưu lượng không (dữ liệu di động, hotspot...).
     * Wi-Fi thường có NET_CAPABILITY_NOT_METERED.
     */
    private fun isMeteredNetwork(): Boolean {
        val manager = connectivityManager ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return false)
            ?: return false
        return !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun currentConfiguredQuality(): Int =
        if (isMeteredNetwork()) settings.qualityMobileHeight else settings.qualityHeight

    /**
     * Chất lượng thực sự áp cho ExoPlayer. "Tiết kiệm dữ liệu" chỉ hạ mức
     * "Tự động" trên mạng di động xuống 480p; nếu người dùng đã chọn mức cụ
     * thể thì tôn trọng lựa chọn đó.
     */
    private fun effectiveQualityHeight(): Int {
        val metered = isMeteredNetwork()
        val configured = if (metered) settings.qualityMobileHeight else settings.qualityHeight
        return if (metered && configured <= 0 && settings.dataSaver) 480 else configured
    }

    /** Áp lại chất lượng khi đổi Wi-Fi ↔ dữ liệu di động hoặc đổi tuỳ chọn. */
    private fun applyNetworkQuality() {
        val metered = isMeteredNetwork()
        playbackEngine.setQualityHeight(effectiveQualityHeight().takeIf { it > 0 })
        _playerState.update {
            it.copy(
                selectedQuality = qualityLabel(
                    if (metered) settings.qualityMobileHeight else settings.qualityHeight
                ),
                wifiQualityLabel = qualityLabel(settings.qualityHeight),
                mobileQualityLabel = qualityLabel(settings.qualityMobileHeight),
                isDataSaverEnabled = settings.dataSaver,
                isMeteredNetwork = metered
            )
        }
    }

    private fun onPlaybackFailure() {
        _playbackFailed.value = true
        val hasNetwork = isNetworkAvailable()
        _playerState.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                isWaitingForNetwork = !hasNetwork
            )
        }
        if (hasNetwork) {
            scheduleAutoRetry()
        } else {
            autoRetryJob?.cancel()
            autoRetryJob = null
        }
    }

    /** Backoff 1s → 3s → 6s → 12s; mạng trở lại thì [networkCallback] thử ngay. */
    private fun scheduleAutoRetry() {
        if (autoRetryAttempt >= AUTO_RETRY_DELAYS_MS.size) return
        autoRetryJob?.cancel()
        val delayMs = AUTO_RETRY_DELAYS_MS[autoRetryAttempt]
        autoRetryAttempt += 1
        autoRetryJob = viewModelScope.launch {
            delay(delayMs)
            val video = _playerState.value.currentVideo ?: return@launch
            if (_playbackFailed.value) {
                playVideo(video, addToBackStack = false, isAutoRetry = true)
            }
        }
    }

    private fun retryPlaybackInternal() {
        _playerState.value.currentVideo?.let {
            playVideo(it, addToBackStack = false, isAutoRetry = true)
        }
    }

    // ------------------------------------------------------------------
    // Bình luận thật của trang xem
    // ------------------------------------------------------------------

    /** Tải trang bình luận kế tiếp (nút "Xem thêm bình luận"). */
    fun loadMoreComments() {
        if (_commentsLoading.value || !_commentsHasMore.value) return
        val videoId = commentsVideoId ?: return
        _commentsLoading.value = true
        _commentsError.value = false
        commentsJob = viewModelScope.launch {
            val page = YouTubeDataRepository.getComments(videoId, loadMore = true)
            if (commentsVideoId != videoId) return@launch
            if (page == null) {
                _commentsError.value = true
            } else {
                val existingIds = _comments.value.mapTo(mutableSetOf()) { it.id }
                _comments.value = _comments.value +
                    page.comments.filter { it.id !in existingIds }
                _commentsHasMore.value = page.hasMore
                if (page.totalCount > 0) _commentsTotal.value = page.totalCount
            }
            _commentsLoading.value = false
        }
    }

    fun retryComments() {
        val videoId = _playerState.value.currentVideo?.id ?: return
        startComments(videoId)
    }

    /**
     * Mở rộng "Xem N câu trả lời" (hoặc tải thêm phản hồi) bằng dữ liệu thật.
     * Gọi lại khi lỗi sẽ thử lại đúng trang đang dở.
     */
    fun loadReplies(commentId: String) {
        val videoId = commentsVideoId ?: return
        if (commentId in _replyLoading.value) return
        val alreadyLoaded = _commentReplies.value.containsKey(commentId)
        if (alreadyLoaded && commentId !in _replyHasMore.value) return

        _replyError.update { it - commentId }
        _replyLoading.update { it + commentId }
        val job = viewModelScope.launch {
            val page = YouTubeDataRepository.getCommentReplies(
                videoId = videoId,
                commentId = commentId,
                loadMore = alreadyLoaded
            )
            if (commentsVideoId != videoId) return@launch
            if (page == null) {
                _replyError.update { it + commentId }
            } else {
                val previous = _commentReplies.value[commentId].orEmpty()
                val merged = if (alreadyLoaded) {
                    val existingIds = previous.mapTo(mutableSetOf()) { it.id }
                    previous + page.comments.filter { it.id !in existingIds }
                } else {
                    page.comments
                }
                _commentReplies.update { it + (commentId to merged) }
                _replyHasMore.update {
                    if (page.hasMore) it + commentId else it - commentId
                }
            }
            _replyLoading.update { it - commentId }
            replyJobs.remove(commentId)
        }
        replyJobs[commentId] = job
    }

    fun retryReplies(commentId: String) {
        loadReplies(commentId)
    }

    /** Bắt đầu tải trang bình luận đầu tiên cho [videoId]. */
    private fun startComments(videoId: String) {
        commentsJob?.cancel()
        replyJobs.values.forEach { it.cancel() }
        replyJobs.clear()
        commentsVideoId = videoId
        _comments.value = emptyList()
        _commentsTotal.value = 0
        _commentsHasMore.value = false
        _commentsDisabled.value = false
        _commentsError.value = false
        _replyError.value = emptySet()
        _replyLoading.value = emptySet()
        _replyHasMore.value = emptySet()
        _commentReplies.value = emptyMap()
        if (settings.hideComments) {
            // Người dùng đã ẩn bình luận: không gọi mạng.
            _commentsLoading.value = false
            return
        }
        _commentsLoading.value = true
        commentsJob = viewModelScope.launch {
            val page = YouTubeDataRepository.getComments(videoId, loadMore = false)
            if (commentsVideoId != videoId) return@launch
            if (page == null) {
                _commentsError.value = true
            } else {
                _comments.value = page.comments
                _commentsHasMore.value = page.hasMore
                _commentsTotal.value = page.totalCount
                _commentsDisabled.value = page.isDisabled
            }
            _commentsLoading.value = false
        }
    }

    /** Tải mô tả đầy đủ khi khôi phục phiên đang phát (không chặn phát lại). */
    private fun loadVideoDetails(video: VideoItem) {
        viewModelScope.launch {
            val details = YouTubeDataRepository.getVideoDetails(video.id) ?: return@launch
            if (_playerState.value.currentVideo?.id == video.id) {
                _videoDetails.value = details
            }
        }
    }

    fun closePlayer() {
        playbackResolveJob?.cancel()
        tickerJob?.cancel()
        mixJob?.cancel()
        mixMoreJob?.cancel()
        autoRetryJob?.cancel()
        autoRetryJob = null
        autoRetryAttempt = 0

        // Lưu vị trí hiện tại trước khi dừng để lần sau "Tiếp tục xem" đúng chỗ.
        val video = _playerState.value.currentVideo
        val progressMs = playbackEngine.currentPositionMs()
        if (video != null && progressMs > 0L) {
            // Scope tách rời vì closePlayer còn được gọi khi thoát hẳn app: lúc đó
            // viewModelScope bị huỷ ngay nên coroutine bên trong không kịp ghi DB.
            val dao = videoDao
            CoroutineScope(Dispatchers.IO).launch {
                dao.updateWatchHistory(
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
        _playbackFailureDetail.value = null
        _relatedVideos.value = emptyList()
        _mixPlaylist.value = null
        playStack.clear()
        // Hàng đợi được giữ lại qua các phiên (QueueStore), không xoá khi đóng
        // trình phát; người dùng có thể dùng nút "Xoá hàng đợi" nếu muốn.
        _repeatMode.value = RepeatMode.OFF
        sponsorLoadJob?.cancel()
        sponsorUnskipJob?.cancel()
        sponsorSegments = emptyList()
        skippedSponsorSegments.clear()
        gracedSponsorSegments.clear()
        lastSponsorSkipKeys = emptySet()
        lastSponsorPositionMs = 0L
        pendingSponsorCheck = false
        _position.value = PlaybackPosition()
        _playerState.update {
            it.copy(
                currentVideo = null,
                isPlaying = false,
                isFullscreen = false,
                isBuffering = false,
                isWaitingForNetwork = false,
                sponsorSegments = emptyList(),
                sponsorLastSkipped = null,
                sponsorCanUnskip = false,
                sponsorManualSegment = null,
                isCurrentChannelSponsorWhitelisted = false
            )
        }
    }

    /**
     * Gọi khi người dùng thoát HẲN app (Back ở màn hình gốc hoặc vuốt khỏi đa nhiệm).
     *
     * Khác [onAppBackgrounded] (chỉ nhấn Home): dừng ExoPlayer, tắt service và xoá
     * video đang xem, để lần mở sau không tự phát tiếp.
     */
    fun stopPlaybackOnExit() {
        closePlayer()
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
        val targetMs = (target * 1000f).toLong()

        // Tua lại vào đoạn vừa được bỏ qua: cho xem đoạn đó thay vì tua vòng lại.
        if (settings.skipSponsors && settings.sponsorGracefulRewind) {
            val atTarget = sponsorSegments.filter { targetMs >= it.startMs && targetMs < it.endMs }
            if (atTarget.isNotEmpty()) {
                val keys = atTarget.mapTo(mutableSetOf()) { it.key }
                skippedSponsorSegments -= keys
                gracedSponsorSegments += keys
                sponsorUnskipJob?.cancel()
                _playerState.update {
                    it.copy(sponsorLastSkipped = null, sponsorCanUnskip = false)
                }
            }
        }

        playbackEngine.seekTo(targetMs)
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

    fun setPlaybackPitch(pitch: Float) {
        settings = settings.copy(playbackPitch = pitch)
        settingsStore.save(settings)
        playbackEngine.setPitch(pitch)
        _playerState.update { it.copy(playbackPitch = pitch) }
    }

    fun toggleSkipSilence() {
        settings = settings.copy(skipSilence = !settings.skipSilence)
        settingsStore.save(settings)
        playbackEngine.setSkipSilenceEnabled(settings.skipSilence)
        _playerState.update { it.copy(isSkipSilenceEnabled = settings.skipSilence) }
    }

    /** Đưa tốc độ và cao độ về 1.0x như nút "Đặt lại" của YouTube. */
    fun resetPlaybackParameters() {
        settings = settings.copy(playbackSpeed = 1.0f, playbackPitch = 1.0f)
        settingsStore.save(settings)
        playbackEngine.setSpeed(1.0f)
        playbackEngine.setPitch(1.0f)
        _playerState.update { it.copy(playbackSpeed = 1.0f, playbackPitch = 1.0f) }
    }

    /**
     * Chọn chất lượng cho **loại mạng đang dùng**. Trình phát của YouTube cũng
     * ghi nhớ riêng Wi-Fi và dữ liệu di động.
     */
    fun setQuality(height: Int?) {
        val normalized = height?.takeIf { it > 0 }
        settings = if (isMeteredNetwork()) {
            settings.copy(qualityMobileHeight = normalized ?: 0)
        } else {
            settings.copy(qualityHeight = normalized ?: 0)
        }
        settingsStore.save(settings)
        applyNetworkQuality()
    }

    fun setWifiQuality(height: Int?) {
        settings = settings.copy(qualityHeight = height?.takeIf { it > 0 } ?: 0)
        settingsStore.save(settings)
        applyNetworkQuality()
    }

    fun setMobileQuality(height: Int?) {
        settings = settings.copy(qualityMobileHeight = height?.takeIf { it > 0 } ?: 0)
        settingsStore.save(settings)
        applyNetworkQuality()
    }

    fun toggleDataSaver() {
        settings = settings.copy(dataSaver = !settings.dataSaver)
        settingsStore.save(settings)
        applyNetworkQuality()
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

    /** Bật/tắt tự tua qua đoạn tài trợ (SponsorBlock). */
    fun toggleSponsorBlock() {
        settings = settings.copy(skipSponsors = !settings.skipSponsors)
        settingsStore.save(settings)
        _playerState.update { it.copy(isSponsorBlockEnabled = settings.skipSponsors) }

        if (settings.skipSponsors) {
            resetSponsorState()
            _playerState.value.currentVideo?.let { loadSponsorSegments(it.id) }
        } else {
            sponsorLoadJob?.cancel()
            sponsorUnskipJob?.cancel()
            resetSponsorState()
        }
    }

    private fun resetSponsorState() {
        sponsorSegments = emptyList()
        skippedSponsorSegments.clear()
        gracedSponsorSegments.clear()
        lastSponsorSkipKeys = emptySet()
        lastSponsorPositionMs = 0L
        _playerState.update {
            it.copy(
                sponsorSegments = emptyList(),
                sponsorLastSkipped = null,
                sponsorCanUnskip = false,
                sponsorManualSegment = null
            )
        }
    }

    /** Đổi cách xử lý một category rồi tải lại dữ liệu của video hiện tại. */
    fun setSponsorCategoryMode(category: SponsorCategory, mode: SponsorMode) {
        settings = settings.copy(
            sponsorCategoryModes = settings.sponsorCategoryModes + (category.apiName to mode)
        )
        settingsStore.save(settings)
        SponsorBlockDataSource.clearCache()
        _playerState.update { it.copy(sponsorCategoryModes = settings.sponsorCategoryModes) }
        if (settings.skipSponsors) {
            resetSponsorState()
            _playerState.value.currentVideo?.let { loadSponsorSegments(it.id) }
        }
    }

    fun setSponsorNotify(enabled: Boolean) {
        settings = settings.copy(sponsorNotify = enabled)
        settingsStore.save(settings)
        _playerState.update { it.copy(sponsorNotify = enabled) }
    }

    fun setSponsorShowSkipButton(enabled: Boolean) {
        settings = settings.copy(sponsorShowSkipButton = enabled)
        settingsStore.save(settings)
        _playerState.update {
            it.copy(
                sponsorShowSkipButton = enabled,
                sponsorCanUnskip = if (enabled) it.sponsorCanUnskip else false,
                sponsorManualSegment = if (enabled) it.sponsorManualSegment else null
            )
        }
        if (!enabled) {
            sponsorUnskipJob?.cancel()
        }
    }

    fun setSponsorGracefulRewind(enabled: Boolean) {
        settings = settings.copy(sponsorGracefulRewind = enabled)
        settingsStore.save(settings)
        _playerState.update { it.copy(sponsorGracefulRewind = enabled) }
        if (!enabled) gracedSponsorSegments.clear()
    }

    fun setSponsorApiUrl(url: String) {
        val normalized = url.trim().ifBlank { SponsorBlockDataSource.DEFAULT_API_URL }
        settings = settings.copy(sponsorApiUrl = normalized)
        settingsStore.save(settings)
        SponsorBlockDataSource.clearCache()
        _playerState.update { it.copy(sponsorApiUrl = normalized) }
        if (settings.skipSponsors) {
            resetSponsorState()
            _playerState.value.currentVideo?.let { loadSponsorSegments(it.id) }
        }
    }

    /** Thêm/bỏ kênh của video hiện tại khỏi danh sách miễn trừ SponsorBlock. */
    fun toggleCurrentChannelSponsorWhitelist() {
        val video = _playerState.value.currentVideo ?: return
        val key = sponsorChannelKey(video)
        if (key.isBlank()) return
        val whitelist = if (key in settings.sponsorWhitelist) {
            settings.sponsorWhitelist - key
        } else {
            settings.sponsorWhitelist + key
        }
        settings = settings.copy(sponsorWhitelist = whitelist)
        settingsStore.save(settings)

        val isWhitelisted = key in whitelist
        _playerState.update {
            it.copy(
                sponsorWhitelistCount = whitelist.size,
                isCurrentChannelSponsorWhitelisted = isWhitelisted
            )
        }
        if (isWhitelisted) {
            sponsorLoadJob?.cancel()
            sponsorUnskipJob?.cancel()
            resetSponsorState()
            _message.value = "Đã miễn trừ kênh khỏi SponsorBlock"
        } else {
            _message.value = "Đã áp dụng SponsorBlock cho kênh"
            if (settings.skipSponsors) loadSponsorSegments(video.id)
        }
    }

    /** Xoá toàn bộ kênh miễn trừ SponsorBlock. */
    fun clearSponsorWhitelist() {
        settings = settings.copy(sponsorWhitelist = emptySet())
        settingsStore.save(settings)
        _playerState.update {
            it.copy(
                sponsorWhitelistCount = 0,
                isCurrentChannelSponsorWhitelisted = false
            )
        }
        if (settings.skipSponsors) {
            _playerState.value.currentVideo?.let { loadSponsorSegments(it.id) }
        }
    }

    fun setHideComments(enabled: Boolean) {
        settings = settings.copy(hideComments = enabled)
        settingsStore.save(settings)
        _playerState.update { it.copy(hideComments = enabled) }
        if (enabled) {
            // Không tải bình luận khi người dùng đã ẩn để tiết kiệm dữ liệu.
            commentsJob?.cancel()
            _commentsLoading.value = false
        } else if (_comments.value.isEmpty()) {
            // Bật lại sau khi ẩn: nạp bình luận cho video đang xem.
            _playerState.value.currentVideo?.let { startComments(it.id) }
        }
    }

    fun setHideRelated(enabled: Boolean) {
        settings = settings.copy(hideRelated = enabled)
        settingsStore.save(settings)
        _playerState.update { it.copy(hideRelated = enabled) }
    }

    fun setHideDescription(enabled: Boolean) {
        settings = settings.copy(hideDescription = enabled)
        settingsStore.save(settings)
        _playerState.update { it.copy(hideDescription = enabled) }
    }

    /** Bật/tắt phụ đề và nhớ lựa chọn cho các video sau. */
    fun toggleCaptions() {
        setCaptionsEnabled(!settings.captionsEnabled)
    }

    fun setCaptionsEnabled(enabled: Boolean) {
        settings = settings.copy(captionsEnabled = enabled)
        settingsStore.save(settings)
        playbackEngine.setCaptions(enabled, settings.captionLanguageTag)
        _playerState.update { it.copy(captionsEnabled = enabled) }
    }

    /** Chọn ngôn ngữ phụ đề; chọn ngôn ngữ cũng tự bật CC như YouTube. */
    fun setCaptionLanguage(languageTag: String) {
        settings = settings.copy(
            captionsEnabled = true,
            captionLanguageTag = languageTag
        )
        settingsStore.save(settings)
        playbackEngine.setCaptions(true, languageTag)
        _playerState.update {
            it.copy(captionsEnabled = true, captionLanguageTag = languageTag)
        }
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

    /**
     * Tải "danh sách kết hợp" của [videoId] ở nền. Lỗi mạng/extractor thì giữ
     * nguyên danh sách video liên quan làm phương án dự phòng.
     */
    private fun startMixLoad(videoId: String) {
        mixJob?.cancel()
        mixMoreJob?.cancel()
        mixJob = viewModelScope.launch {
            val mix = YouTubeDataRepository.getMixPlaylist(videoId)
            if (_playerState.value.currentVideo?.id != videoId) return@launch
            if (mix != null && mix.videos.isNotEmpty()) {
                _mixPlaylist.value = mix
            }
        }
    }

    fun addToQueue(video: VideoItem) {
        if (video.id == _playerState.value.currentVideo?.id) {
            _message.value = "Video này đang phát"
            return
        }
        if (_queue.value.any { it.id == video.id }) {
            _message.value = "Video đã có trong hàng đợi"
            return
        }
        _queue.update { it + video }
        rememberQueueItem(video)
        persistQueue()
        _message.value = "Đã thêm vào hàng đợi"
    }

    /** Chèn ngay sau video hiện tại (đầu hàng đợi), giống "Phát tiếp theo". */
    fun playNextInQueue(video: VideoItem) {
        if (video.id == _playerState.value.currentVideo?.id) {
            _message.value = "Video này đang phát"
            return
        }
        _queue.update { current ->
            listOf(video) + current.filterNot { it.id == video.id }
        }
        rememberQueueItem(video)
        persistQueue()
        _message.value = "Sẽ phát tiếp theo"
    }

    fun playQueueItem(index: Int) {
        val items = _queue.value
        val video = items.getOrNull(index) ?: return
        items.take(index + 1).forEach(::rememberQueueItem)
        _queue.value = items.drop(index + 1)
        persistQueue()
        playVideo(video)
    }

    fun removeQueueItem(index: Int) {
        _queue.update { items -> items.filterIndexed { i, _ -> i != index } }
        persistQueue()
    }

    fun moveQueueItem(from: Int, to: Int) {
        val items = _queue.value.toMutableList()
        if (from !in items.indices || to !in items.indices || from == to) return
        val item = items.removeAt(from)
        items.add(to, item)
        _queue.value = items
        persistQueue()
    }

    /** Xáo trộn một lần các video sắp phát (không đụng video đang phát). */
    fun shuffleQueue() {
        if (_queue.value.size < 2) return
        _queue.value = _queue.value.shuffled()
        persistQueue()
        _message.value = "Đã xáo trộn hàng đợi"
    }

    fun clearQueue() {
        _queue.value = emptyList()
        queueCycle.clear()
        queueStore.clear()
        _message.value = "Đã xoá hàng đợi"
    }

    private fun persistQueue() {
        queueStore.save(_queue.value)
    }

    fun cycleRepeatMode() {
        _repeatMode.update { it.next() }
    }

    private fun rememberQueueItem(video: VideoItem) {
        if (queueCycle.none { it.id == video.id }) queueCycle += video
    }

    /**
     * Lấy video kế tiếp từ hàng đợi người dùng. Trả về true nếu đã chuyển bài.
     * Khi hàng đợi cạn và bật "Lặp tất cả", quay vòng lại các video đã phát.
     */
    private fun playQueuedNext(currentId: String?): Boolean {
        val queued = _queue.value
        if (queued.isNotEmpty()) {
            val next = queued.first()
            _queue.value = queued.drop(1)
            persistQueue()
            rememberQueueItem(next)
            playVideo(next)
            return true
        }
        if (_repeatMode.value == RepeatMode.ALL && queueCycle.isNotEmpty()) {
            // Nếu hàng đợi chỉ có đúng video đang phát, lặp lại chính nó; ngược
            // lại bỏ video hiện tại để không phát trùng hai lần liên tiếp.
            val replay = if (
                queueCycle.size == 1 && queueCycle.first().id == currentId
            ) {
                queueCycle.toList()
            } else {
                queueCycle.filter { it.id != currentId }
            }
            if (replay.isNotEmpty()) {
                val next = replay.first()
                _queue.value = replay.drop(1)
                persistQueue()
                rememberQueueItem(next)
                playVideo(next)
                return true
            }
        }
        // Hết hàng đợi và không lặp: dọn lịch sử hàng đợi để lần sau bắt đầu mới.
        if (_repeatMode.value != RepeatMode.ALL) queueCycle.clear()
        return false
    }

    private fun onPlaybackEnded() {
        if (stoppedBySleepTimer) return
        if (_repeatMode.value == RepeatMode.ONE) {
            playbackEngine.seekTo(0L)
            _position.value = _position.value.copy(currentSeconds = 0f)
            playbackEngine.play()
            return
        }
        playNextVideo()
    }

    fun playNextVideo(force: Boolean = false) {
        if (!force && !_playerState.value.isAutoNextEnabled) return
        // Hẹn giờ tắt vừa dừng phát -> không tự phát tiếp để tôn trọng ý người dùng.
        if (stoppedBySleepTimer && !force) return
        val currentId = _playerState.value.currentVideo?.id
        val mix = _mixPlaylist.value

        // Hàng đợi người dùng luôn được ưu tiên trước mix/gợi ý của YouTube.
        if (playQueuedNext(currentId)) return

        // Ưu tiên đi đúng thứ tự "danh sách kết hợp" của YouTube.
        if (mix != null) {
            val index = mix.videos.indexOfFirst { it.id == currentId }
            if (index >= 0) {
                val next = mix.videos.getOrNull(index + 1)
                if (next != null) {
                    playVideo(next)
                    return
                }
            } else {
                val next = mix.videos.firstOrNull { it.id != currentId }
                if (next != null) {
                    playVideo(next)
                    return
                }
            }
            // Hết 25 video của trang hiện tại: tải thêm rồi mới phát tiếp.
            if (mix.hasMore) {
                loadMoreMixAndPlay(currentId)
                return
            }
        }

        playNextFallback(currentId, mix)
    }

    /** Tải trang mix kế tiếp rồi tự phát video đầu tiên của trang đó. */
    private fun loadMoreMixAndPlay(currentId: String?) {
        if (mixMoreJob?.isActive == true) return
        val mixId = _mixPlaylist.value?.id ?: run {
            playNextFallback(currentId, _mixPlaylist.value)
            return
        }
        mixMoreJob = viewModelScope.launch {
            val page = YouTubeDataRepository.getMoreMix(mixId)
            val current = _mixPlaylist.value
            if (current == null || current.id != mixId) return@launch

            if (page == null) {
                // Không tải thêm được: đánh dấu hết để không thử lại liên tục
                // mỗi lần bấm Next, rồi chuyển sang video liên quan.
                _mixPlaylist.value = current.copy(hasMore = false)
                playNextFallback(_playerState.value.currentVideo?.id, _mixPlaylist.value)
                return@launch
            }

            val knownIds = current.videos.mapTo(mutableSetOf()) { it.id }
            val merged = current.copy(
                videos = current.videos + page.videos.filter { it.id !in knownIds },
                hasMore = page.hasMore
            )
            _mixPlaylist.value = merged

            // Người dùng đã đổi video trong lúc chờ mạng: không tự phát đè lên.
            if (_playerState.value.currentVideo?.id != currentId) return@launch

            val index = merged.videos.indexOfFirst { it.id == currentId }
            val next = if (index >= 0) merged.videos.getOrNull(index + 1) else null
            if (next != null) {
                playVideo(next)
            } else {
                playNextFallback(currentId, merged)
            }
        }
    }

    /** Khi không có mix (hoặc mix đã hết): dùng video liên quan, tránh lặp lại mix. */
    private fun playNextFallback(currentId: String?, mix: MixPlaylist?) {
        val mixIds: Set<String> = mix?.videos?.mapTo(mutableSetOf()) { it.id } ?: emptySet()
        val next = _relatedVideos.value.firstOrNull { it.id != currentId && it.id !in mixIds }
            ?: _relatedVideos.value.firstOrNull { it.id != currentId }
            ?: _trendingVideos.value.firstOrNull { it.id != currentId && it.id !in mixIds }
            ?: _trendingVideos.value.firstOrNull { it.id != currentId }
            ?: return
        playVideo(next)
    }

    /**
     * Nút "bài trước" (Bluetooth/tai nghe, notification hoặc System UI).
     *
     * Đang xem dở (quá 3 giây) thì quay về đầu video như YouTube; nếu đã ở đầu
     * video thì lùi về video trước đó trong "danh sách kết hợp" (hoặc trong
     * phiên phát nếu video hiện tại không thuộc mix).
     */
    fun playPreviousVideo() {
        if (playbackEngine.currentPositionMs() > 3_000L) {
            playbackEngine.seekTo(0L)
            _position.value = _position.value.copy(currentSeconds = 0f)
            return
        }

        // Trong mix, "bài trước" đi đúng thứ tự playlist của YouTube, kể cả khi
        // người dùng đã nhảy cóc tới một video ở giữa danh sách.
        val currentId = _playerState.value.currentVideo?.id
        val mix = _mixPlaylist.value
        val mixIndex = mix?.videos?.indexOfFirst { it.id == currentId } ?: -1
        if (mix != null && mixIndex > 0) {
            playVideo(mix.videos[mixIndex - 1], addToBackStack = false)
            return
        }

        val previous = playStack.removeLastOrNull()
        if (previous != null) {
            playVideo(previous, addToBackStack = false)
        } else {
            playbackEngine.seekTo(0L)
            _position.value = _position.value.copy(currentSeconds = 0f)
        }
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

    /** Chế độ áp dụng cho một category; rơi về mặc định của SponsorBlock. */
    private fun sponsorModeFor(category: String): SponsorMode =
        settings.sponsorCategoryModes[category]
            ?: SponsorCategory.fromApiName(category)?.defaultMode
            ?: SponsorMode.DISABLED

    /** Khoá nhận diện kênh trong danh sách miễn trừ (ưu tiên channelId ổn định). */
    private fun sponsorChannelKey(video: VideoItem): String =
        video.channelId.ifBlank { video.channelTitle }

    private fun isSponsorWhitelisted(video: VideoItem?): Boolean {
        if (video == null) return false
        val key = sponsorChannelKey(video)
        return key.isNotBlank() && key in settings.sponsorWhitelist
    }

    /**
     * Cập nhật trạng thái SponsorBlock theo vị trí phát hiện tại.
     *
     * - Bỏ đánh dấu "graceful" khi đã ra khỏi đoạn người dùng tua lại.
     * - Tính đoạn Thủ công đang đi qua để hiện nút "Bỏ qua".
     */
    private fun updateSponsorUi(positionMs: Long) {
        if (gracedSponsorSegments.isNotEmpty()) {
            // Giữ toàn bộ key của chuỗi đã gộp cho tới khi ra khỏi mọi đoạn
            // được "ân hạn"; nếu xoá riêng lẻ, đoạn kế tiếp trong chuỗi sẽ bị
            // tự tua ngay khi vừa bước sang.
            val insideGraced = sponsorSegments.any { segment ->
                segment.key in gracedSponsorSegments &&
                    positionMs >= segment.startMs && positionMs < segment.endMs
            }
            if (!insideGraced) gracedSponsorSegments.clear()
        }

        val active = findSegmentAt(sponsorSegments, positionMs)
        val manual = active?.takeIf {
            it.actionType == "skip" &&
                it.key !in skippedSponsorSegments &&
                sponsorModeFor(it.category) == SponsorMode.MANUAL
        }
        if (_playerState.value.sponsorManualSegment?.key != manual?.key) {
            _playerState.update { it.copy(sponsorManualSegment = manual) }
        }
        lastSponsorPositionMs = positionMs
    }

    /**
     * Tự tua qua đoạn tài trợ ở chế độ Tự động khi vừa đi vào đầu đoạn.
     *
     * Chỉ xử lý khi vị trí còn trong ~2 giây đầu của đoạn để không cướp thao tác
     * tua tay của người dùng (seek vào giữa đoạn thì tôn trọng vị trí đó).
     *
     * [fromFreshData] = true khi dữ liệu SponsorBlock vừa tải xong: lúc đó player
     * có thể chưa kịp báo `isPlaying` và vị trí đã đi sâu vào đoạn (mạng chậm,
     * video đang phát), nên bỏ qua cả hai điều kiện để đoạn hiện tại cũng được tua.
     */
    private fun skipSponsorIfNeeded(positionMs: Long, fromFreshData: Boolean = false) {
        if (!settings.skipSponsors || sponsorSegments.isEmpty()) return
        val video = _playerState.value.currentVideo ?: return
        if (isSponsorWhitelisted(video)) return
        if (!fromFreshData && !_playerState.value.isPlaying) return

        // Người dùng vừa tua lại vào đoạn này: tôn trọng, không tự tua vòng lại.
        if (sponsorSegments.any {
                positionMs >= it.startMs && positionMs < it.endMs &&
                    it.key in gracedSponsorSegments
            }
        ) {
            return
        }

        val autoSegments = sponsorSegments.filter {
            it.actionType == "skip" && sponsorModeFor(it.category) == SponsorMode.AUTO
        }
        if (autoSegments.isEmpty()) return

        val target = findSkipTarget(
            segments = autoSegments,
            positionMs = positionMs,
            toleranceMs = SPONSOR_ENTER_TOLERANCE_MS,
            skipped = skippedSponsorSegments,
            ignoreTolerance = fromFreshData
        ) ?: return

        performSponsorSkip(
            segment = target.segment,
            keys = target.keys,
            automatic = true,
            positionMs = positionMs
        )
    }

    /**
     * Tua qua [segment] và ghi nhớ để người dùng có thể hoàn tác.
     *
     * Nhiều category có thể chồng lên nhau tại cùng một vị trí; [keys] chứa toàn
     * bộ key của chuỗi đoạn đã gộp để lần bỏ qua này không bị lặp lại.
     */
    private fun performSponsorSkip(
        segment: SponsorSegment,
        keys: Set<String>,
        automatic: Boolean,
        positionMs: Long
    ) {
        skippedSponsorSegments += keys
        gracedSponsorSegments -= keys
        lastSponsorSkipKeys = keys

        playbackEngine.seekToExact(segment.endMs)
        _position.value = _position.value.copy(currentSeconds = segment.endMs / 1000f)

        _playerState.update {
            it.copy(
                sponsorLastSkipped = segment,
                sponsorCanUnskip = settings.sponsorShowSkipButton,
                sponsorManualSegment = null
            )
        }
        scheduleSponsorUnskipTimeout()

        Log.d(
            TAG,
            "SponsorBlock: ${if (automatic) "tự" else "thủ công"} bỏ qua " +
                "${segment.category} ${segment.startMs / 1000}s-${segment.endMs / 1000}s " +
                "(từ ${positionMs / 1000}s)"
        )
        if (settings.sponsorNotify) {
            val label = segment.categoryInfo?.label ?: segment.category
            _message.value = if (automatic) {
                "Đã bỏ qua $label"
            } else {
                "Đã bỏ qua $label (có thể hoàn tác)"
            }
        }
    }

    /** Ẩn nút "Hoàn tác" sau 5 giây kể từ lần bỏ qua gần nhất. */
    private fun scheduleSponsorUnskipTimeout() {
        sponsorUnskipJob?.cancel()
        if (!settings.sponsorShowSkipButton) return
        sponsorUnskipJob = viewModelScope.launch {
            delay(SPONSOR_UNSKIP_WINDOW_MS)
            _playerState.update {
                it.copy(sponsorLastSkipped = null, sponsorCanUnskip = false)
            }
        }
    }

    /** Bỏ qua đoạn Thủ công đang đi qua (nút "Bỏ qua" trên trình phát). */
    fun skipCurrentSponsorSegment() {
        val segment = _playerState.value.sponsorManualSegment ?: return
        performSponsorSkip(
            segment = segment,
            keys = setOf(segment.key),
            automatic = false,
            positionMs = (segment.startMs).coerceAtLeast(0L)
        )
    }

    /** Hoàn tác lần bỏ qua gần nhất: tua về đầu đoạn và cho phát bình thường. */
    fun unskipCurrentSponsorSegment() {
        val segment = _playerState.value.sponsorLastSkipped ?: return
        val keys = lastSponsorSkipKeys.ifEmpty { setOf(segment.key) }
        skippedSponsorSegments -= keys
        // Hoàn tác là thao tác chủ động: luôn cho xem hết đoạn này, kể cả khi
        // "tôn trọng tua lại" đang tắt — nếu không, ticker sẽ tua đi ngay.
        gracedSponsorSegments += keys
        // Bỏ qua đoạn này lần nữa thì phải bắt đầu lại từ đầu đoạn, không nhảy
        // tiếp về cuối (người dùng vừa chủ động xem lại).
        sponsorUnskipJob?.cancel()
        playbackEngine.seekToExact(segment.startMs)
        _position.value = _position.value.copy(currentSeconds = segment.startMs / 1000f)
        _playerState.update {
            it.copy(
                sponsorLastSkipped = null,
                sponsorCanUnskip = false,
                sponsorManualSegment = null
            )
        }
        if (settings.sponsorNotify) {
            _message.value = "Đã hoàn tác bỏ qua đoạn"
        }
    }

    /** Tải các đoạn tài trợ của [videoId] (bỏ qua nếu người dùng đã tắt). */
    private fun loadSponsorSegments(videoId: String) {
        if (!settings.skipSponsors) return
        sponsorLoadJob?.cancel()
        sponsorLoadJob = viewModelScope.launch {
            val video = _playerState.value.currentVideo
            if (video?.id == videoId && isSponsorWhitelisted(video)) {
                applySponsorSegments(videoId, emptyList())
                return@launch
            }

            val categories = SponsorCategory.apiNamesFor(settings.sponsorCategoryModes)
            val segments = SponsorBlockDataSource.segments(
                videoId = videoId,
                apiUrl = settings.sponsorApiUrl,
                categories = categories
            )
            applySponsorSegments(videoId, segments)
        }
    }

    private fun applySponsorSegments(videoId: String, segments: List<SponsorSegment>) {
        if (_playerState.value.currentVideo?.id != videoId) return
        sponsorSegments = segments
        _playerState.update { it.copy(sponsorSegments = segments) }
        Log.d(TAG, "SponsorBlock: ${segments.size} đoạn cho $videoId")

        // Dữ liệu có thể về sau khi video đã phát qua đầu đoạn. Chỉ kiểm tra khi
        // media của đúng video này đã được nạp (tránh dùng vị trí của video cũ
        // trong lúc NewPipe còn đang trích link).
        if (playbackEngine.nowPlaying?.id == videoId) {
            val positionMs = playbackEngine.currentPositionMs()
            updateSponsorUi(positionMs)
            skipSponsorIfNeeded(positionMs, fromFreshData = true)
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
                updateSponsorUi(positionMs)
                skipSponsorIfNeeded(positionMs)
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
        playbackEngine.onNextRequested = null
        playbackEngine.onPreviousRequested = null

        tickerJob?.cancel()
        playbackResolveJob?.cancel()
        autoRetryJob?.cancel()
        autoRetryJob = null
        runCatching {
            connectivityManager?.unregisterNetworkCallback(networkCallback)
        }
        commentsJob?.cancel()
        homeMixesJob?.cancel()
        replyJobs.values.forEach { it.cancel() }
        replyJobs.clear()
        searchJob?.cancel()
        suggestionJob?.cancel()
        sleepTimerJob?.cancel()
        super.onCleared()
    }
}
