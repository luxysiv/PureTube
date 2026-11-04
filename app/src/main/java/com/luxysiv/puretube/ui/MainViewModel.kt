package com.luxysiv.puretube.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.luxysiv.puretube.data.database.AppDatabase
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.local.AppSettings
import com.luxysiv.puretube.data.local.BackupManager
import com.luxysiv.puretube.data.local.SearchHistoryStore
import com.luxysiv.puretube.data.model.CommentItem
import com.luxysiv.puretube.data.model.HomeMix
import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.data.model.PlaybackPlan
import com.luxysiv.puretube.data.model.SponsorCategory
import com.luxysiv.puretube.data.model.SponsorMode
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoDetails
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.repository.FeedResult
import com.luxysiv.puretube.data.repository.SearchResult
import com.luxysiv.puretube.data.repository.YouTubeDataRepository
import com.luxysiv.puretube.player.PlaybackControllerProvider
import com.luxysiv.puretube.player.PlaybackOrigin
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.player.RepeatMode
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppTab {
    HOME,
    SUBSCRIPTIONS,
    LIBRARY,
    SEARCH,
    SETTINGS
}

/** Số video gần nhất trong lịch sử dùng để tạo mix cho trang chủ. */
private const val HOME_MIX_SEED_COUNT = 2

/** Số video gợi ý tối đa hiển thị ở trang chủ. */
private const val HOME_SUGGESTION_COUNT = 12

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getDatabase(application)
    private val videoDao = database.videoDao()

    private val searchHistoryStore = SearchHistoryStore(application)

    /**
     * Cửa duy nhất xuống bộ điều phối phát cấp process.
     *
     * ViewModel không còn sở hữu ExoPlayer, queue, SponsorBlock hay vòng đời
     * phát; nó chỉ tổng hợp StateFlow cho Compose và chuyển lệnh xuống facade.
     */
    private val playbackController = PlaybackControllerProvider.get(application)

    /** Cài đặt dùng chung với coordinator (luôn là bản mới nhất). */
    private val settings: AppSettings get() = playbackController.settings.value

    val player: Player get() = playbackController.player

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

    // ------------------------------------------------------------------
    // Trạng thái phát tổng hợp cho Compose (nguồn: PlaybackCoordinator)
    // ------------------------------------------------------------------

    private val _playerState = MutableStateFlow(PurePlayerState())
    val playerState: StateFlow<PurePlayerState> = _playerState.asStateFlow()

    private val _queue = MutableStateFlow(playbackController.queueState.value.queue)
    val queue: StateFlow<List<VideoItem>> = _queue.asStateFlow()

    private val _repeatMode = MutableStateFlow(playbackController.queueState.value.repeatMode)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    /** Tiến độ phát lấy trực tiếp từ coordinator (cập nhật 2 lần/giây). */
    val position: StateFlow<PlaybackPosition> = playbackController.position

    val playbackPlan: StateFlow<PlaybackPlan?> = playbackController.plan

    /** true = không trích/phát được video -> hiển thị màn hình lỗi có nút thử lại. */
    private val _playbackFailed = MutableStateFlow(false)
    val playbackFailed: StateFlow<Boolean> = _playbackFailed.asStateFlow()

    /** Chi tiết lỗi phát gần nhất (mã lỗi ExoPlayer hoặc bước trích xuất). */
    private val _playbackFailureDetail = MutableStateFlow<String?>(null)
    val playbackFailureDetail: StateFlow<String?> = _playbackFailureDetail.asStateFlow()

    /** Danh sách video liên quan THẬT của video đang phát (từ NewPipe Extractor). */
    private val _relatedVideos = MutableStateFlow(playbackController.queueState.value.related)
    val relatedVideos: StateFlow<List<VideoItem>> = _relatedVideos.asStateFlow()

    /**
     * "Danh sách kết hợp" YouTube của video đang phát.
     *
     * Khi có mix, nút Next và chế độ tự động phát đi theo đúng thứ tự mix này
     * (kể cả tải thêm trang khi hết 25 video đầu); [relatedVideos] chỉ còn là
     * phương án dự phòng khi YouTube không trả mix.
     */
    private val _mixPlaylist = MutableStateFlow(playbackController.queueState.value.mix)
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
    private val _videoDetails = MutableStateFlow(playbackController.details.value)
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

    // Job tải mix cho kệ gợi ý ở trang chủ + danh sách video gốc đang dùng
    private var homeMixesJob: Job? = null
    private var homeMixSeedIds: List<String> = emptyList()

    // Search debounce
    private var searchJob: Job? = null

    // Debounce cho gợi ý tìm kiếm (autocomplete)
    private var suggestionJob: Job? = null

    // Đánh dấu lượt tìm kiếm mới nhất để bỏ qua kết quả của lượt đã huỷ
    private var searchRequestId = 0

    // Đánh dấu lượt tải feed mới nhất (đổi category nhanh không bị ghi đè)
    private var feedRequestId = 0

    init {
        // ViewModel chỉ tổng hợp StateFlow từ coordinator. Mọi thay đổi phát
        // (kể cả khi UI đã bị huỷ) đều đến từ tiến trình, không phải từ đây.
        viewModelScope.launch {
            playbackController.playback.collect { syncPlaybackState() }
        }
        viewModelScope.launch {
            playbackController.queueState.collect { syncPlaybackState() }
        }
        viewModelScope.launch {
            playbackController.sponsorState.collect { syncPlaybackState() }
        }
        viewModelScope.launch {
            playbackController.settings.collect { syncPlaybackState() }
        }
        viewModelScope.launch {
            playbackController.libraryFlags.collect { syncPlaybackState() }
        }
        viewModelScope.launch {
            playbackController.details.collect { syncPlaybackState() }
        }
        viewModelScope.launch {
            playbackController.isMeteredNetwork.collect { syncPlaybackState() }
        }
        viewModelScope.launch {
            playbackController.messages.collect { _message.value = it }
        }

        syncPlaybackState()
        loadTrendingFeed(VideoCategory.ALL)
        observeHomePersonalization()
    }

    /** Gom trạng thái phát + cấu hình + thư viện thành [PurePlayerState] cho UI. */
    private fun syncPlaybackState() {
        val playback = playbackController.playback.value
        val queueState = playbackController.queueState.value
        val sponsor = playbackController.sponsorState.value
        val settings = playbackController.settings.value
        val library = playbackController.libraryFlags.value
        val details = playbackController.details.value
        val metered = playbackController.isMeteredNetwork.value
        val failure = playback.failure

        _queue.value = queueState.queue
        _repeatMode.value = queueState.repeatMode
        _mixPlaylist.value = queueState.mix
        _relatedVideos.value = queueState.related
        _videoDetails.value = details
        _playbackFailed.value = failure != null
        _playbackFailureDetail.value = failure?.detail ?: failure?.message

        _playerState.update { current ->
            current.copy(
                currentVideo = playback.video,
                isPlaying = playback.isPlaying,
                playbackSpeed = playback.speed,
                playbackPitch = playback.pitch,
                isSkipSilenceEnabled = playback.skipSilence,
                isBuffering = playback.isBuffering,
                isBackgroundPlayEnabled = settings.backgroundPlay,
                isAutoNextEnabled = playback.isAutoNextEnabled,
                isAutoPiPEnabled = settings.autoPiP,
                isResumeEnabled = playback.isResumeEnabled,
                isSponsorBlockEnabled = settings.skipSponsors,
                sponsorSegments = sponsor.segments,
                sponsorLastSkipped = sponsor.lastSkipped,
                sponsorCanUnskip = sponsor.canUnskip,
                sponsorManualSegment = sponsor.manualSegment,
                sponsorCategoryModes = settings.sponsorCategoryModes,
                sponsorNotify = settings.sponsorNotify,
                sponsorShowSkipButton = settings.sponsorShowSkipButton,
                sponsorGracefulRewind = settings.sponsorGracefulRewind,
                sponsorApiUrl = settings.sponsorApiUrl,
                sponsorWhitelistCount = settings.sponsorWhitelist.size,
                isCurrentChannelSponsorWhitelisted = sponsor.isCurrentChannelWhitelisted,
                sleepTimerMinutes = playback.sleepTimerMinutes,
                isFavorite = library.isFavorite,
                isWatchLater = library.isWatchLater,
                selectedQuality = playback.selectedQuality,
                wifiQualityLabel = qualityLabel(settings.qualityHeight),
                mobileQualityLabel = qualityLabel(settings.qualityMobileHeight),
                isDataSaverEnabled = settings.dataSaver,
                isMeteredNetwork = metered,
                availableQualities = playback.availableQualities,
                captionsEnabled = playback.captionsEnabled,
                captionLanguageTag = playback.captionLanguageTag,
                isWaitingForNetwork = playback.isWaitingForNetwork,
                hideComments = settings.hideComments,
                hideRelated = settings.hideRelated,
                hideDescription = settings.hideDescription
            )
        }

        val videoId = playback.video?.id
        if (videoId != null && videoId != commentsVideoId) {
            startComments(videoId)
        } else if (videoId == null && commentsVideoId != null) {
            commentsJob?.cancel()
            commentsVideoId = null
            _comments.value = emptyList()
            _commentsLoading.value = false
            _commentsHasMore.value = false
            _commentsTotal.value = 0
        }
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
            // Coordinator dùng danh sách này làm phương án cuối khi hết mix/related.
            playbackController.setTrending(result.videos)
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

            // Coordinator tự áp cài đặt vào player, SponsorBlock và network quality.
            playbackController.replaceSettings(payload.settings)
            applyRestoredSettings()
            _message.value = "Đã khôi phục bản sao lưu"
        }
    }

    /** Áp cài đặt nội dung (bình luận) cho phiên đang mở sau khi khôi phục. */
    private fun applyRestoredSettings() {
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
        @Suppress("UNUSED_PARAMETER") isAutoRetry: Boolean = false
    ) {
        // isAutoRetry chỉ còn để giữ chữ ký cũ; coordinator tự lo chuỗi thử lại.
        playbackController.play(
            video = video,
            origin = PlaybackOrigin.USER,
            addToBackStack = addToBackStack
        )
    }

    fun retryPlayback() = playbackController.retry()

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

    fun closePlayer() = playbackController.close()

    /**
     * Gọi khi người dùng thoát HẲN app (Back ở màn hình gốc hoặc vuốt khỏi đa nhiệm).
     *
     * Khác [onAppBackgrounded] (chỉ nhấn Home): dừng ExoPlayer, tắt service và xoá
     * video đang xem, để lần mở sau không tự phát tiếp.
     */
    fun stopPlaybackOnExit() = closePlayer()

    fun togglePlayPause() = playbackController.togglePlayPause()

    fun seekTo(seconds: Float) = playbackController.seekTo(seconds)

    fun forward10Seconds() = playbackController.forward10Seconds()

    fun rewind10Seconds() = playbackController.rewind10Seconds()

    fun setPlaybackSpeed(speed: Float) = playbackController.setPlaybackSpeed(speed)

    fun setPlaybackPitch(pitch: Float) = playbackController.setPlaybackPitch(pitch)

    fun toggleSkipSilence() = playbackController.toggleSkipSilence()

    /** Đưa tốc độ và cao độ về 1.0x như nút "Đặt lại" của YouTube. */
    fun resetPlaybackParameters() = playbackController.resetPlaybackParameters()

    /**
     * Chọn chất lượng cho **loại mạng đang dùng**. Trình phát của YouTube cũng
     * ghi nhớ riêng Wi-Fi và dữ liệu di động.
     */
    fun setQuality(height: Int?) = playbackController.setQuality(height)

    fun setWifiQuality(height: Int?) = playbackController.setWifiQuality(height)

    fun setMobileQuality(height: Int?) = playbackController.setMobileQuality(height)

    fun toggleDataSaver() = playbackController.toggleDataSaver()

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
                playbackController.refreshLibraryFlags(video.id)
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
                playbackController.refreshLibraryFlags(video.id)
            }
        }
    }

    fun removeFromFavorites(videoId: String) {
        viewModelScope.launch {
            val existing = videoDao.getVideoById(videoId) ?: return@launch
            videoDao.insertOrUpdate(existing.copy(isFavorite = false, favoriteAddedAt = 0L))
            if (_playerState.value.currentVideo?.id == videoId) {
                playbackController.refreshLibraryFlags(videoId)
            }
        }
    }

    fun removeFromWatchLater(videoId: String) {
        viewModelScope.launch {
            val existing = videoDao.getVideoById(videoId) ?: return@launch
            videoDao.insertOrUpdate(existing.copy(isWatchLater = false, watchLaterAddedAt = 0L))
            if (_playerState.value.currentVideo?.id == videoId) {
                playbackController.refreshLibraryFlags(videoId)
            }
        }
    }

    fun toggleBackgroundPlay() = playbackController.toggleBackgroundPlay()

    fun toggleAutoNext() = playbackController.toggleAutoNext()

    fun toggleAutoPiP() = playbackController.toggleAutoPiP()

    fun toggleResumePlayback() = playbackController.toggleResumePlayback()

    /** Bật/tắt tự tua qua đoạn tài trợ (SponsorBlock). */
    fun toggleSponsorBlock() = playbackController.toggleSponsorBlock()

    /** Đổi cách xử lý một category rồi tải lại dữ liệu của video hiện tại. */
    fun setSponsorCategoryMode(category: SponsorCategory, mode: SponsorMode) =
        playbackController.setSponsorCategoryMode(category, mode)

    fun setSponsorNotify(enabled: Boolean) =
        playbackController.setSponsorNotify(enabled)

    fun setSponsorShowSkipButton(enabled: Boolean) =
        playbackController.setSponsorShowSkipButton(enabled)

    fun setSponsorGracefulRewind(enabled: Boolean) =
        playbackController.setSponsorGracefulRewind(enabled)

    fun setSponsorApiUrl(url: String) = playbackController.setSponsorApiUrl(url)

    /** Thêm/bỏ kênh của video hiện tại khỏi danh sách miễn trừ SponsorBlock. */
    fun toggleCurrentChannelSponsorWhitelist() =
        playbackController.toggleCurrentChannelSponsorWhitelist()

    /** Xoá toàn bộ kênh miễn trừ SponsorBlock. */
    fun clearSponsorWhitelist() = playbackController.clearSponsorWhitelist()

    fun setHideComments(enabled: Boolean) {
        playbackController.setHideComments(enabled)
        if (enabled) {
            // Không tải bình luận khi người dùng đã ẩn để tiết kiệm dữ liệu.
            commentsJob?.cancel()
            _commentsLoading.value = false
        } else if (_comments.value.isEmpty()) {
            // Bật lại sau khi ẩn: nạp bình luận cho video đang xem.
            _playerState.value.currentVideo?.let { startComments(it.id) }
        }
    }

    fun setHideRelated(enabled: Boolean) = playbackController.setHideRelated(enabled)

    fun setHideDescription(enabled: Boolean) =
        playbackController.setHideDescription(enabled)

    /** Bật/tắt phụ đề và nhớ lựa chọn cho các video sau. */
    fun toggleCaptions() = playbackController.toggleCaptions()

    fun setCaptionsEnabled(enabled: Boolean) =
        playbackController.setCaptionsEnabled(enabled)

    /** Chọn ngôn ngữ phụ đề; chọn ngôn ngữ cũng tự bật CC như YouTube. */
    fun setCaptionLanguage(languageTag: String) =
        playbackController.setCaptionLanguage(languageTag)

    fun shouldAutoEnterPiP(): Boolean = settings.autoPiP

    /**
     * Gọi khi Activity vào background (không phải PiP): nếu người dùng TẮT phát nền
     * thì dừng phát; nếu BẬT thì để service tiếp tục.
     */
    fun onAppBackgrounded() = playbackController.onAppBackgrounded()

    fun setSleepTimer(minutes: Int) = playbackController.setSleepTimer(minutes)

    fun addToQueue(video: VideoItem) = playbackController.addToQueue(video)

    /** Chèn ngay sau video hiện tại (đầu hàng đợi), giống "Phát tiếp theo". */
    fun playNextInQueue(video: VideoItem) =
        playbackController.playNextInQueue(video)

    fun playQueueItem(index: Int) = playbackController.playQueueItem(index)

    fun removeQueueItem(index: Int) = playbackController.removeQueueItem(index)

    fun moveQueueItem(from: Int, to: Int) =
        playbackController.moveQueueItem(from, to)

    /** Xáo trộn một lần các video sắp phát (không đụng video đang phát). */
    fun shuffleQueue() = playbackController.shuffleQueue()

    fun clearQueue() = playbackController.clearQueue()

    fun cycleRepeatMode() = playbackController.cycleRepeatMode()

    fun playNextVideo(force: Boolean = false) = playbackController.next(force)

    fun playPreviousVideo() = playbackController.previous()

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

    /** Bỏ qua đoạn Thủ công đang đi qua (nút "Bỏ qua" trên trình phát). */
    fun skipCurrentSponsorSegment() =
        playbackController.skipCurrentSponsorSegment()

    /** Hoàn tác lần bỏ qua gần nhất: tua về đầu đoạn và cho phát bình thường. */
    fun unskipCurrentSponsorSegment() =
        playbackController.unskipCurrentSponsorSegment()

    private fun qualityLabel(height: Int): String =
        if (height > 0) "${height}p" else "Tự động"

    override fun onCleared() {
        // Player, hàng đợi và SponsorBlock sống ở cấp process nên không bị huỷ
        // theo ViewModel. Chỉ dọn các job thuộc riêng màn hình này.
        commentsJob?.cancel()
        homeMixesJob?.cancel()
        replyJobs.values.forEach { it.cancel() }
        replyJobs.clear()
        searchJob?.cancel()
        suggestionJob?.cancel()
        super.onCleared()
    }
}
