package com.luxysiv.puretube.ui.home

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.luxysiv.puretube.data.database.PlaylistHistoryEntity
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.HomeFeedPage
import com.luxysiv.puretube.data.model.HomeMix
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.repository.YouTubeDataRepository
import com.luxysiv.puretube.error.AppError
import com.luxysiv.puretube.error.AppResult
import com.luxysiv.puretube.ui.base.PureTubeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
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
import kotlinx.coroutines.withContext

/** Số video gần nhất trong lịch sử dùng làm hạt giống cá nhân hóa trang chủ. */
private const val HOME_MIX_SEED_COUNT = 5

/** Số video liên quan lấy từ mỗi hạt giống (giống nguồn gợi ý của m.youtube). */
private const val RELATED_PER_SEED = 12

/**
 * ViewModel riêng cho trang chủ.
 *
 * Chỉ giữ trạng thái feed, danh mục và phần cá nhân hoá (Mix/Radio chen trong
 * feed phẳng). Trạng thái phát và thư viện dùng chung nằm ở [PureTubeViewModel].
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

    private val _selectedCategory = MutableStateFlow(VideoCategory.ALL)
    private val _feedState = MutableStateFlow(FeedState())
    private val _homeMixes = MutableStateFlow<List<HomeMix>>(emptyList())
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

    private var loadMoreJob: Job? = null
    @Volatile
    private var lastHomeSeedKey: String? = null
    @Volatile
    private var lastTriggeredFeedSeedKey: String? = null

    private data class FeedRequest(
        val category: VideoCategory,
        val forceRefresh: Boolean = false
    )

    private data class FeedState(
        val videos: List<VideoItem> = emptyList(),
        val isLoading: Boolean = false,
        val error: AppError? = null,
        val isLoadingMore: Boolean = false,
        val hasMore: Boolean = false,
        val loadMoreError: AppError? = null
    )

    private sealed interface FeedUpdate {
        data object Loading : FeedUpdate
        data class Loaded(val result: AppResult<HomeFeedPage>) : FeedUpdate
        /** Feed "Tất cả" dựng từ lịch sử xem (related + mix) như m.youtube. */
        data class Personalized(val videos: List<VideoItem>, val error: AppError?) : FeedUpdate
    }

    private sealed interface PersonalizationUpdate {
        data object Cleared : PersonalizationUpdate
        data object Loading : PersonalizationUpdate
        data class Loaded(val mixes: List<HomeMix>) : PersonalizationUpdate
    }

    private data class HistoryEntries(
        val videos: List<VideoEntity>,
        val playlists: List<PlaylistHistoryEntity>
    )

    private data class PersonalizationState(
        val history: HistoryEntries,
        val mixes: List<HomeMix>,
        val isLoading: Boolean,
        val historyLoaded: Boolean
    )

    private data class LibraryState(
        val favoriteIds: Set<String>,
        val watchLaterIds: Set<String>,
        val savedPlaylistIds: Set<String>,
        val currentVideoId: String?
    )

    /** Lịch sử video và playlist được gộp để tạo Mix/Radio cho feed phẳng. */
    private val historyEntries = combine(history, playlistHistory) { videos, playlists ->
        HistoryEntries(videos, playlists)
    }

    private val personalizationState = combine(
        historyEntries,
        _homeMixes,
        _isLoadingPersonalization,
        _isHistoryLoaded
    ) { entries, mixes, loading, loaded ->
        PersonalizationState(entries, mixes, loading, loaded)
    }

    private val libraryState = combine(
        favoriteIds,
        watchLaterIds,
        savedPlaylistIds,
        playerState.map { it.currentVideo?.id }.distinctUntilChanged()
    ) { favorites, watchLater, savedPlaylists, videoId ->
        LibraryState(favorites, watchLater, savedPlaylists, videoId)
    }

    /** Trạng thái duy nhất cho HomeNativeView. */
    val uiState: StateFlow<HomeUiState> = combine(
        _selectedCategory,
        _feedState,
        personalizationState,
        libraryState
    ) { category, feed, personalization, library ->
        HomeUiState(
            selectedCategory = category,
            trendingVideos = feed.videos,
            isLoadingFeed = feed.isLoading,
            feedError = feed.error,
            isLoadingMoreFeed = feed.isLoadingMore,
            hasMoreFeed = feed.hasMore,
            feedLoadMoreError = feed.loadMoreError,
            history = personalization.history.videos,
            playlistHistory = personalization.history.playlists,
            homeMixes = personalization.mixes,
            isLoadingPersonalization = personalization.isLoading,
            historyLoaded = personalization.historyLoaded,
            favoriteIds = library.favoriteIds,
            watchLaterIds = library.watchLaterIds,
            savedPlaylistIds = library.savedPlaylistIds,
            currentVideoId = library.currentVideoId
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

    init {
        observeFeed()
        observeHomePersonalization()
        feedRequests.tryEmit(FeedRequest(VideoCategory.ALL))
    }

    fun selectCategory(category: VideoCategory) {
        loadMoreJob?.cancel()
        _selectedCategory.value = category
        feedRequests.tryEmit(FeedRequest(category))
    }

    fun refreshFeed() {
        loadMoreJob?.cancel()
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
        loadMoreJob?.cancel()
        _selectedCategory.value = category
        feedRequests.tryEmit(FeedRequest(category, forceRefresh))
    }

    /**
     * Tải thêm một trang cho feed Thịnh hành hiện tại.
     *
     * Lỗi trang trước dừng tự động tải để scroll listener không gọi mạng liên
     * tục; UI hiện footer thử lại và gọi [retryLoadMore] khi người dùng bấm.
     */
    fun loadMoreFeed() {
        // Job đang chạy được kiểm tra ngay (không chờ coroutine đặt cờ) để
        // nhiều sự kiện scroll trong cùng một khung hình không tạo request trùng.
        if (loadMoreJob?.isActive == true) return
        if (_selectedCategory.value == VideoCategory.MIXES) return
        val state = _feedState.value
        if (state.isLoading ||
            state.isLoadingMore ||
            !state.hasMore ||
            state.loadMoreError != null
        ) {
            return
        }

        val category = _selectedCategory.value
        loadMoreJob = viewModelScope.launch {
            _feedState.update { it.copy(isLoadingMore = true, loadMoreError = null) }
            val result = YouTubeDataRepository.loadMoreTrendingFeed(category)
            // Job có thể vừa bị huỷ do đổi danh mục/làm mới; không ghi đè trạng
            // thái mới bằng kết quả của feed cũ.
            coroutineContext.ensureActive()
            if (_selectedCategory.value != category) return@launch

            val page = result.getOrNull()
            if (page != null) {
                _feedState.update { current ->
                    if (_selectedCategory.value != category) {
                        current
                    } else {
                        current.copy(
                            videos = (current.videos + page.videos).distinctBy { it.id },
                            isLoadingMore = false,
                            hasMore = page.hasMore,
                            loadMoreError = null
                        )
                    }
                }
                // Feed dài hơn cũng là nguồn dự phòng cuối khi hết mix/related.
                if (_selectedCategory.value == category) {
                    playbackController.setTrending(_feedState.value.videos)
                }
            } else {
                _feedState.update {
                    it.copy(
                        isLoadingMore = false,
                        loadMoreError = result.errorOrNull() ?: AppError.Unknown()
                    )
                }
            }
        }
    }

    /** Người dùng bấm "Thử lại" ở footer sau khi tải thêm thất bại. */
    fun retryLoadMore() {
        _feedState.update { it.copy(loadMoreError = null) }
        loadMoreFeed()
    }

    /**
     * Chạm thẻ mix ở trang chủ: mở đúng phiên Mix/Radio `RD<seed>` đã tải sẵn
     * (giống `watch?v=...&list=RD<seed>&start_radio=1` trên m.youtube.com) để
     * nút Tiếp theo nối dài không giới hạn, không tải lại từ đầu.
     */
    fun playHomeMix(mix: HomeMix) {
        if (mix.playlist.videos.isNotEmpty()) {
            playbackController.playMix(mix.playlist)
        } else {
            playVideo(mix.seed)
        }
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
        loadMoreJob?.cancel()
        // Chip "Danh sách kết hợp" là dải lọc của feed Trang chủ: chỉ dựng từ
        // các Mix có được từ lịch sử xem, không gọi endpoint browse riêng.
        if (request.category == VideoCategory.MIXES) return@flow
        emit(FeedUpdate.Loading)

        if (request.category == VideoCategory.ALL) {
            val seeds = currentHistorySeeds()
            if (seeds.isNotEmpty()) {
                val personalized = buildPersonalizedHome(seeds, request.forceRefresh)
                if (personalized.videos.isNotEmpty()) {
                    emit(FeedUpdate.Personalized(personalized.videos, personalized.error))
                    return@flow
                }
                // Có lịch sử nhưng không lấy được gợi ý: rơi xuống feed browse.
            }
            emit(
                FeedUpdate.Loaded(
                    YouTubeDataRepository.loadTrendingFeed(
                        category = request.category,
                        forceRefresh = request.forceRefresh
                    )
                )
            )
            return@flow
        }

        emit(
            FeedUpdate.Loaded(
                YouTubeDataRepository.loadTrendingFeed(
                    category = request.category,
                    forceRefresh = request.forceRefresh
                )
            )
        )
    }

    private fun applyFeedUpdate(update: FeedUpdate) {
        when (update) {
            FeedUpdate.Loading -> _feedState.update {
                it.copy(
                    isLoading = true,
                    isLoadingMore = false,
                    loadMoreError = null
                )
            }

            is FeedUpdate.Loaded -> {
                val page = update.result.getOrNull()
                val videos = page?.videos.orEmpty()
                _feedState.value = FeedState(
                    videos = videos,
                    isLoading = false,
                    error = update.result.errorOrNull(),
                    hasMore = page?.hasMore == true
                )
                // Coordinator dùng danh sách này làm phương án cuối khi hết mix/related.
                playbackController.setTrending(videos)
            }

            is FeedUpdate.Personalized -> {
                _feedState.value = FeedState(
                    videos = update.videos,
                    isLoading = false,
                    error = update.error,
                    hasMore = false
                )
                playbackController.setTrending(update.videos)
            }
        }
    }

    // ------------------------------------------------------------------
    // Cá nhân hoá theo lịch sử
    // ------------------------------------------------------------------

    private fun observeHomePersonalization() {
        viewModelScope.launch {
            combine(historyEntries, personalizationRefresh) { entries, token ->
                entries to token
            }
                .onEach { (entries, _) ->
                    _isHistoryLoaded.value = true
                    // Lịch sử vừa sẵn sàng/đổi seed: dựng lại feed ALL cá nhân hóa.
                    val seedKey = entries.videos.distinctBy { it.videoId }
                        .take(HOME_MIX_SEED_COUNT)
                        .joinToString("|") { it.videoId }
                    if (
                        _selectedCategory.value == VideoCategory.ALL &&
                        seedKey.isNotBlank() &&
                        seedKey != lastTriggeredFeedSeedKey
                    ) {
                        lastTriggeredFeedSeedKey = seedKey
                        feedRequests.tryEmit(FeedRequest(VideoCategory.ALL))
                    }
                }
                // Ticker lịch sử phát lại mỗi 5 giây; chỉ tải lại khi seed video
                // đổi hoặc người dùng chủ động làm mới (token tăng).
                .distinctUntilChanged { old, new ->
                    old.second == new.second &&
                        old.first.videos.map { it.videoId } ==
                        new.first.videos.map { it.videoId }
                }
                .flatMapLatest { (entries, _) -> personalizationFlow(entries.videos) }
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

        val mixes = seeds.take(HOME_MIX_SEED_COUNT).mapNotNull { entry ->
            val playlist = YouTubeDataRepository.getHomeMix(entry.videoId)
                .getOrNull() ?: return@mapNotNull null
            HomeMix(seed = entry.toVideoItem(), playlist = playlist)
        }
        emit(PersonalizationUpdate.Loaded(mixes = mixes))
    }

    private fun applyPersonalizationUpdate(update: PersonalizationUpdate) {
        when (update) {
            PersonalizationUpdate.Cleared -> {
                _homeMixes.value = emptyList()
                _isLoadingPersonalization.value = false
            }

            PersonalizationUpdate.Loading -> _isLoadingPersonalization.value = true

            is PersonalizationUpdate.Loaded -> {
                _isLoadingPersonalization.value = false
                // Mạng lỗi tạm thời: giữ Mix cũ thay vì làm trang chủ nhấp nháy.
                if (update.mixes.isEmpty()) return
                _homeMixes.value = update.mixes
            }
        }
    }

    private fun currentHistorySeeds(): List<VideoEntity> =
        uiState.value.history.distinctBy { it.videoId }.take(HOME_MIX_SEED_COUNT)

    private data class PersonalizedHome(
        val videos: List<VideoItem>,
        val error: AppError? = null
    )

    /**
     * Dựng feed "Tất cả" kiểu m.youtube: cá nhân hóa từ lịch sử xem.
     *
     * - Seed = video xem gần nhất (tối đa [HOME_MIX_SEED_COUNT]).
     * - Mỗi seed đóng góp video liên quan (`next`) và mix/playlist (`RD`).
     * - Trộn round-robin theo seed để không một bài lấn át, xen mix card vào feed.
     * - Khi không có lịch sử hoặc không lấy được gợi ý, caller fallback sang browse.
     */
    private suspend fun buildPersonalizedHome(
        seeds: List<VideoEntity>,
        forceRefresh: Boolean
    ): PersonalizedHome = withContext(Dispatchers.IO) {
        val seedKey = seeds.joinToString("|") { it.videoId }
        val previousKey = lastHomeSeedKey
        lastHomeSeedKey = seedKey

        // Khi seed lịch sử thay đổi, bỏ cache feed cũ để không giữ trang chủ cũ.
        if (forceRefresh || previousKey != null && previousKey != seedKey) {
            // no-op: feed ALL không dùng feedCache khi cá nhân hóa
        }

        val seedItems = seeds.map { it.toVideoItem() }
        val watchedIds = uiState.value.history.map { it.videoId }.toSet()

        coroutineScope {
            val relatedDeferred = seedItems.map { seed ->
                async {
                    YouTubeDataRepository.getRelatedVideos(seed.id)
                        .getOrNull()
                        .orEmpty()
                        .filter { it.id.isNotBlank() && it.id != seed.id }
                        .take(RELATED_PER_SEED)
                }
            }
            val mixDeferred = seedItems.map { seed ->
                async {
                    YouTubeDataRepository.getHomeMix(seed.id).getOrNull()
                        ?.let { HomeMix(seed = seed, playlist = it) }
                }
            }

            val relatedBySeed = relatedDeferred.awaitAll()
            val mixes = mixDeferred.awaitAll().filterNotNull()

            // Cập nhật mix cho chip "Danh sách kết hợp" cùng lúc.
            if (mixes.isNotEmpty()) {
                _homeMixes.value = mixes
                _isLoadingPersonalization.value = false
                _isHistoryLoaded.value = true
            }

            // Làm mới: lấy thêm trang mix để feed đổi như m.youtube refresh.
            val refreshedMixes = if (forceRefresh && mixes.isNotEmpty()) {
                mixes.map { mix ->
                    async {
                        val anchor = mix.playlist.videos.lastOrNull()?.id ?: mix.seed.id
                        YouTubeDataRepository.getMoreHomeMix(mix.playlist.id, anchor)
                            .getOrNull()
                            ?.let { more ->
                                if (more.videos.isNotEmpty()) {
                                    mix.copy(
                                        playlist = mix.playlist.copy(
                                            videos = (mix.playlist.videos + more.videos).distinctBy { it.id },
                                            hasMore = more.hasMore
                                        )
                                    )
                                } else mix
                            } ?: mix
                    }
                }.awaitAll()
            } else mixes

            if (forceRefresh && refreshedMixes.isNotEmpty()) {
                _homeMixes.value = refreshedMixes
            }

            val candidateBySeed = seedItems.mapIndexed { index, _ ->
                val related = relatedBySeed.getOrNull(index).orEmpty()
                val mixVideos = refreshedMixes.getOrNull(index)?.playlist?.videos
                    ?.filter { it.id.isNotBlank() }
                    .orEmpty()
                    .take(RELATED_PER_SEED)
                (related + mixVideos).distinctBy { it.id }
            }

            val mixed = interleaveRelated(candidateBySeed, watchedIds)

            // Bổ sung khám phá nền từ feed browse để feed không bị ngắn/lặp.
            val discovery = YouTubeDataRepository.loadTrendingFeed(VideoCategory.ALL, forceRefresh)
                .getOrNull()?.videos.orEmpty()
                .filter { it.id.isNotBlank() && it.id !in watchedIds }

            val merged = linkedMapOf<String, VideoItem>()
            mixed.forEach { merged[it.id] = it }
            discovery.forEach { merged.putIfAbsent(it.id, it) }

            // Refresh: xoay nhẹ cụm để thấy nội dung mới nhưng vẫn giữ liên quan.
            val finalList = merged.values.toList().let { list ->
                if (!forceRefresh || list.size < 8) list
                else {
                    val offset = (System.currentTimeMillis() / 60000L % 3).toInt() * 2
                    list.drop(offset) + list.take(offset)
                }
            }

            PersonalizedHome(
                videos = finalList,
                error = if (finalList.isEmpty()) AppError.Network() else null
            )
        }
    }

    private fun interleaveRelated(
        relatedBySeed: List<List<VideoItem>>,
        watchedIds: Set<String>
    ): List<VideoItem> {
        val out = ArrayList<VideoItem>()
        val seen = HashSet<String>(watchedIds)
        val max = relatedBySeed.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) {
            for (seedList in relatedBySeed) {
                val item = seedList.getOrNull(i) ?: continue
                if (seen.add(item.id)) out += item
            }
        }
        return out
    }
}
