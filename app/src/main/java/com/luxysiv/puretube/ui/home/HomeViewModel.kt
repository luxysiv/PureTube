package com.luxysiv.puretube.ui.home

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.HomeMix
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.repository.YouTubeDataRepository
import com.luxysiv.puretube.error.AppError
import com.luxysiv.puretube.error.AppResult
import com.luxysiv.puretube.error.getOrElse
import com.luxysiv.puretube.error.runAppCatching
import com.luxysiv.puretube.ui.base.PureTubeViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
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
 *
 * Luồng dữ liệu được mô tả khai báo thay vì dùng cờ version thủ công:
 * - chọn danh mục/làm mới phát một [FeedRequest] vào [feedRequests];
 * - mỗi request chạy trong `flatMapLatest`, nên request cũ tự bị huỷ và không
 *   bao giờ ghi đè kết quả mới;
 * - lịch sử xem được `distinctUntilChanged` theo seed trước khi tải mix, nên
 *   ticker ghi tiến độ mỗi 5 giây không tạo request mạng lặp.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(application: Application) : PureTubeViewModel(application) {

    private val _selectedTab = MutableStateFlow(HomeTab.TRENDING)
    private val _selectedCategory = MutableStateFlow(VideoCategory.ALL)
    private val _feedState = MutableStateFlow(FeedState())
    private val _homeMixes = MutableStateFlow<List<HomeMix>>(emptyList())
    private val _homeSuggestions = MutableStateFlow<List<VideoItem>>(emptyList())
    private val _isLoadingPersonalization = MutableStateFlow(false)
    private val _isHistoryLoaded = MutableStateFlow(false)

    /**
     * Request feed gần nhất; replay để collector khởi động muộn vẫn nhận request
     * đầu, buffer thêm một phần tử + DROP_OLDEST để thao tác đổi danh mục/làm mới
     * liên tiếp không bị mất request mới nhất khi collector đang bận.
     */
    private val feedRequests = MutableSharedFlow<FeedRequest>(
        replay = 1,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    /** Tăng khi người dùng kéo làm mới, buộc tải lại mix dù seed không đổi. */
    private val personalizationRefresh = MutableStateFlow(0)

    private var defaultTabResolved = false
    private var tabPinnedByUser = false

    private data class FeedRequest(
        val category: VideoCategory,
        val forceRefresh: Boolean = false
    )

    private data class FeedState(
        val videos: List<VideoItem> = emptyList(),
        val isLoading: Boolean = false,
        val error: AppError? = null
    )

    private sealed interface FeedUpdate {
        data object Loading : FeedUpdate
        data class Loaded(val result: AppResult<List<VideoItem>>) : FeedUpdate
    }

    private sealed interface PersonalizationUpdate {
        data object Cleared : PersonalizationUpdate
        data object Loading : PersonalizationUpdate
        data class Loaded(
            val mixes: List<HomeMix>,
            val suggestions: List<VideoItem>
        ) : PersonalizationUpdate
    }

    private data class PersonalizationState(
        val history: List<VideoEntity>,
        val mixes: List<HomeMix>,
        val suggestions: List<VideoItem>,
        val isLoading: Boolean,
        val historyLoaded: Boolean
    )

    private data class LibraryState(
        val favoriteIds: Set<String>,
        val watchLaterIds: Set<String>,
        val currentVideoId: String?
    )

    private val personalizationState = combine(
        history,
        _homeMixes,
        _homeSuggestions,
        _isLoadingPersonalization,
        _isHistoryLoaded
    ) { entries, mixes, suggestions, loading, loaded ->
        PersonalizationState(entries, mixes, suggestions, loading, loaded)
    }

    private val libraryState = combine(
        favoriteIds,
        watchLaterIds,
        playerState.map { it.currentVideo?.id }.distinctUntilChanged()
    ) { favorites, watchLater, videoId ->
        LibraryState(favorites, watchLater, videoId)
    }

    /** Trạng thái duy nhất cho HomeNativeView. */
    val uiState: StateFlow<HomeUiState> = combine(
        _selectedTab,
        _selectedCategory,
        _feedState,
        personalizationState,
        libraryState
    ) { tab, category, feed, personalization, library ->
        HomeUiState(
            selectedTab = tab,
            selectedCategory = category,
            trendingVideos = feed.videos,
            isLoadingFeed = feed.isLoading,
            feedError = feed.error,
            history = personalization.history,
            homeMixes = personalization.mixes,
            homeSuggestions = personalization.suggestions,
            isLoadingPersonalization = personalization.isLoading,
            historyLoaded = personalization.historyLoaded,
            favoriteIds = library.favoriteIds,
            watchLaterIds = library.watchLaterIds,
            currentVideoId = library.currentVideoId
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

    init {
        observeFeed()
        observeHomePersonalization()
        feedRequests.tryEmit(FeedRequest(VideoCategory.ALL))
    }

    /** Người dùng tự chuyển tab: từ đây không tự đổi tab mặc định nữa. */
    fun selectTab(tab: HomeTab) {
        tabPinnedByUser = true
        _selectedTab.value = tab
    }

    fun selectCategory(category: VideoCategory) {
        _selectedCategory.value = category
        feedRequests.tryEmit(FeedRequest(category))
    }

    fun refreshFeed() {
        feedRequests.tryEmit(FeedRequest(_selectedCategory.value, forceRefresh = true))
        personalizationRefresh.update { it + 1 }
    }

    /**
     * Giữ API tải feed tường minh cho nơi khác (nếu cần); UI Trang chủ chỉ cần
     * [refreshFeed]/[selectCategory].
     */
    fun loadTrendingFeed(
        category: VideoCategory = _selectedCategory.value,
        forceRefresh: Boolean = false
    ) {
        _selectedCategory.value = category
        feedRequests.tryEmit(FeedRequest(category, forceRefresh))
    }

    /** Chạm thẻ mix ở trang chủ: phát video đầu tiên của mix đó. */
    fun playHomeMix(mix: HomeMix) {
        playVideo(mix.playlist.videos.firstOrNull() ?: mix.seed)
    }

    // ------------------------------------------------------------------
    // Feed
    // ------------------------------------------------------------------

    private fun observeFeed() {
        viewModelScope.launch {
            feedRequests
                .flatMapLatest { request -> feedFlow(request) }
                .collect { update -> applyFeedUpdate(update) }
        }
    }

    private fun feedFlow(request: FeedRequest): Flow<FeedUpdate> = flow {
        emit(FeedUpdate.Loading)
        emit(
            FeedUpdate.Loaded(
                YouTubeDataRepository.loadTrendingVideos(
                    category = request.category,
                    forceRefresh = request.forceRefresh
                )
            )
        )
    }

    private fun applyFeedUpdate(update: FeedUpdate) {
        when (update) {
            FeedUpdate.Loading -> _feedState.update { it.copy(isLoading = true) }

            is FeedUpdate.Loaded -> {
                val videos = update.result.getOrNull().orEmpty()
                _feedState.value = FeedState(
                    videos = videos,
                    isLoading = false,
                    error = update.result.errorOrNull()
                )
                // Coordinator dùng danh sách này làm phương án cuối khi hết mix/related.
                playbackController.setTrending(videos)
            }
        }
    }

    // ------------------------------------------------------------------
    // Cá nhân hoá theo lịch sử
    // ------------------------------------------------------------------

    private fun observeHomePersonalization() {
        viewModelScope.launch {
            combine(history, personalizationRefresh) { entries, token ->
                entries.take(HOME_MIX_SEED_COUNT) to token
            }
                .onEach { (entries, _) ->
                    _isHistoryLoaded.value = true
                    resolveDefaultTab(entries)
                }
                // Ticker lịch sử phát lại mỗi 5 giây; chỉ tải lại khi seed đổi
                // hoặc người dùng chủ động làm mới (token tăng).
                .distinctUntilChanged { old, new ->
                    old.second == new.second &&
                        old.first.map { it.videoId } == new.first.map { it.videoId }
                }
                .flatMapLatest { (seeds, _) -> personalizationFlow(seeds) }
                .collect { update -> applyPersonalizationUpdate(update) }
        }
    }

    private fun personalizationFlow(
        seeds: List<VideoEntity>
    ): Flow<PersonalizationUpdate> = flow {
        if (seeds.isEmpty()) {
            emit(PersonalizationUpdate.Cleared)
            return@flow
        }
        emit(PersonalizationUpdate.Loading)

        val mixes = seeds.mapNotNull { entry ->
            val playlist = YouTubeDataRepository.getHomeMix(entry.videoId)
                .getOrNull() ?: return@mapNotNull null
            HomeMix(seed = entry.toVideoItem(), playlist = playlist)
        }
        val watched = runAppCatching { videoDao.getWatchedVideoIds() }
            .getOrElse(emptyList())
            .toSet()
        val excluded = watched + mixes.map { it.seed.id }
        emit(
            PersonalizationUpdate.Loaded(
                mixes = mixes,
                suggestions = buildHomeSuggestions(
                    mixVideos = mixes.map { it.playlist.videos },
                    excludedIds = excluded,
                    limit = HOME_SUGGESTION_COUNT
                )
            )
        )
    }

    private fun applyPersonalizationUpdate(update: PersonalizationUpdate) {
        when (update) {
            PersonalizationUpdate.Cleared -> {
                _homeMixes.value = emptyList()
                _homeSuggestions.value = emptyList()
                _isLoadingPersonalization.value = false
            }

            PersonalizationUpdate.Loading -> _isLoadingPersonalization.value = true

            is PersonalizationUpdate.Loaded -> {
                _isLoadingPersonalization.value = false
                // Mạng lỗi tạm thời: giữ kệ cũ thay vì làm trang chủ nhấp nháy.
                if (update.mixes.isEmpty()) return
                _homeMixes.value = update.mixes
                _homeSuggestions.value = update.suggestions
            }
        }
    }

    /**
     * Chọn tab mặc định theo lịch sử xem:
     * - chưa xem gì -> Thịnh hành;
     * - đã có lịch sử -> Dành cho bạn.
     *
     * Chỉ áp dụng khi người dùng chưa tự bấm tab. Nếu lịch sử bị xoá sạch khi
     * đang ở Dành cho bạn thì quay về Thịnh hành để trang chủ không trống.
     */
    private fun resolveDefaultTab(entries: List<VideoEntity>) {
        if (tabPinnedByUser) return
        if (!defaultTabResolved) {
            _selectedTab.value =
                if (entries.isEmpty()) HomeTab.TRENDING else HomeTab.FOR_YOU
            defaultTabResolved = true
            return
        }
        if (entries.isEmpty() && _selectedTab.value == HomeTab.FOR_YOU) {
            _selectedTab.value = HomeTab.TRENDING
        }
    }
}
