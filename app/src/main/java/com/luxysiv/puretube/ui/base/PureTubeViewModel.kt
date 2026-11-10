package com.luxysiv.puretube.ui.base

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.luxysiv.puretube.data.database.AppDatabase
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.local.AppSettings
import com.luxysiv.puretube.data.local.SearchHistoryStore
import com.luxysiv.puretube.data.model.PlaybackPlan
import com.luxysiv.puretube.data.model.SponsorCategory
import com.luxysiv.puretube.data.model.SponsorMode
import com.luxysiv.puretube.data.model.VideoDetails
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.player.AutoPlayMode
import com.luxysiv.puretube.player.PlaybackControllerProvider
import com.luxysiv.puretube.player.PlaybackOrigin
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.player.QueueUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Trạng thái và hành động dùng chung cho mọi trang.
 *
 * Mỗi trang có ViewModel riêng, nhưng chúng cùng kế thừa lớp này để không lặp
 * lại phần đọc/ghi Room, điều khiển trình phát cấp process và các cờ thư viện.
 * Nhờ vậy không có hai nguồn sự thật: ExoPlayer, hàng đợi và cài đặt vẫn sống
 * trong [PlaybackControllerProvider] và mọi ViewModel chỉ quan sát lại.
 */
abstract class PureTubeViewModel(application: Application) : AndroidViewModel(application) {

    protected val videoDao = AppDatabase.getDatabase(application).videoDao()

    protected val searchHistoryStore = SearchHistoryStore(application)

    /** Cửa duy nhất xuống bộ điều phối phát cấp process. */
    protected val playbackController = PlaybackControllerProvider.get(application)

    /** Cài đặt dùng chung với coordinator (luôn là bản mới nhất). */
    protected val settings: AppSettings get() = playbackController.settings.value

    val player: Player get() = playbackController.player

    // ------------------------------------------------------------------
    // Trạng thái phát tổng hợp cho Compose (nguồn: PlaybackCoordinator)
    // ------------------------------------------------------------------

    private val _playerState = MutableStateFlow(PurePlayerState())
    val playerState: StateFlow<PurePlayerState> = _playerState.asStateFlow()

    val queueState: StateFlow<QueueUiState> = playbackController.queueState

    val position: StateFlow<PlaybackPosition> = playbackController.position

    val playbackPlan: StateFlow<PlaybackPlan?> = playbackController.plan

    /** Mô tả đầy đủ + lượt xem/thích/avatar kênh thật của video đang xem. */
    val videoDetails: StateFlow<VideoDetails?> = playbackController.details

    /** true = không trích/phát được video -> hiển thị màn hình lỗi có nút thử lại. */
    private val _playbackFailed = MutableStateFlow(false)
    val playbackFailed: StateFlow<Boolean> = _playbackFailed.asStateFlow()

    /** Chi tiết lỗi phát gần nhất (mã lỗi ExoPlayer hoặc bước trích xuất). */
    private val _playbackFailureDetail = MutableStateFlow<String?>(null)
    val playbackFailureDetail: StateFlow<String?> = _playbackFailureDetail.asStateFlow()

    /** Snackbar/toast ngắn cho lỗi link, clipboard, khôi phục dữ liệu... */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    // ------------------------------------------------------------------
    // Thư viện (Room) dùng chung cho trang chủ, đăng ký, tìm kiếm, bạn...
    // ------------------------------------------------------------------

    val favorites = videoDao.getFavorites()
    val history = videoDao.getHistory()
    val watchLater = videoDao.getWatchLater()
    val favoriteIds = videoDao.getFavoriteIds().map { it.toSet() }
    val watchLaterIds = videoDao.getWatchLaterIds().map { it.toSet() }
    val watchedIds = videoDao.observeWatchedVideoIds().map { it.toSet() }

    init {
        viewModelScope.launch {
            playbackController.playback.collect { syncPlaybackState() }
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
            playbackController.isMeteredNetwork.collect { syncPlaybackState() }
        }
        viewModelScope.launch {
            playbackController.messages.collect { _message.value = it }
        }

        syncPlaybackState()
    }

    /** Gom trạng thái phát + cấu hình + thư viện thành [PurePlayerState] cho UI. */
    private fun syncPlaybackState() {
        val playback = playbackController.playback.value
        val sponsor = playbackController.sponsorState.value
        val settings = playbackController.settings.value
        val library = playbackController.libraryFlags.value
        val metered = playbackController.isMeteredNetwork.value
        val failure = playback.failure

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
                sleepTimerRemainingSeconds = playback.sleepTimerRemainingSeconds,
                isFavorite = library.isFavorite,
                isWatchLater = library.isWatchLater,
                selectedQuality = playback.selectedQuality,
                qualityPreferenceHeight =
                    if (metered) settings.qualityMobileHeight else settings.qualityHeight,
                wifiQualityHeight = settings.qualityHeight,
                mobileQualityHeight = settings.qualityMobileHeight,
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
    }

    fun consumeMessage() {
        _message.value = null
    }

    /** Cho ViewModel con đẩy thông báo ngắn lên snackbar của trang. */
    protected fun postMessage(text: String) {
        _message.value = text
    }

    // ------------------------------------------------------------------
    // Phát video
    // ------------------------------------------------------------------

    fun playVideo(
        video: VideoItem,
        addToBackStack: Boolean = true
    ) {
        playbackController.play(
            video = video,
            origin = PlaybackOrigin.USER,
            addToBackStack = addToBackStack
        )
    }

    fun retryPlayback() = playbackController.retry()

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

    /** Đưa tốc độ về 1.0x như nút "Đặt lại" của YouTube. */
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

    fun playNextVideo(force: Boolean = false) = playbackController.next(force)

    fun playPreviousVideo() = playbackController.previous()

    fun skipCurrentSponsorSegment() =
        playbackController.skipCurrentSponsorSegment()

    fun unskipCurrentSponsorSegment() =
        playbackController.unskipCurrentSponsorSegment()

    // ------------------------------------------------------------------
    // Cài đặt phát
    // ------------------------------------------------------------------

    fun toggleBackgroundPlay() = playbackController.toggleBackgroundPlay()

    fun toggleAutoNext() = playbackController.toggleAutoNext()

    fun setAutoPlayMode(mode: AutoPlayMode) = playbackController.setAutoPlayMode(mode)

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

    open fun setHideComments(enabled: Boolean) =
        playbackController.setHideComments(enabled)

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
     * Gọi khi toàn bộ app vào background (không phải PiP): nếu người dùng TẮT
     * phát nền thì dừng phát; nếu BẬT thì để service tiếp tục.
     */
    fun onAppBackgrounded() = playbackController.onAppBackgrounded()

    fun setSleepTimer(minutes: Int) = playbackController.setSleepTimer(minutes)

    // ------------------------------------------------------------------
    // Hàng đợi
    // ------------------------------------------------------------------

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

    // ------------------------------------------------------------------
    // Thư viện
    // ------------------------------------------------------------------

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

    /** Xoá lịch sử tìm kiếm thật đang lưu trên thiết bị. */
    open fun clearSearchHistory() {
        searchHistoryStore.clear()
    }

    /** Xoá một từ khoá khỏi lịch sử tìm kiếm. */
    open fun removeSearchHistory(query: String) {
        searchHistoryStore.remove(query)
    }

    private fun qualityLabel(height: Int): String =
        if (height > 0) "${height}p" else "Tự động"
}
