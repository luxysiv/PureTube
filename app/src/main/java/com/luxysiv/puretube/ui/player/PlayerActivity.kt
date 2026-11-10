package com.luxysiv.puretube.ui.player

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.CommentItem
import com.luxysiv.puretube.data.model.PlaybackPlan
import com.luxysiv.puretube.data.model.VideoDetails
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.player.AutoPlayMode
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.player.QueueUiState
import com.luxysiv.puretube.player.RepeatMode
import com.luxysiv.puretube.ui.components.watchProgressMap
import kotlinx.coroutines.launch

/**
 * Trang xem video - Activity riêng với [PlayerViewModel].
 *
 * Giao diện là XML View native ([PlayerNativeView] + [PlayerHudView]); Activity
 * chỉ quan sát StateFlow của ViewModel, chuyển thao tác người dùng thành lời gọi
 * ViewModel và xử lý các hành vi đặc thù: toàn màn hình, giữ màn hình sáng, PiP.
 */
class PlayerActivity : AppCompatActivity() {

    private val viewModel: PlayerViewModel by viewModels()

    private lateinit var playerView: PlayerNativeView

    private var currentState = PurePlayerState()
    private var currentPosition = PlaybackPosition()
    private var currentPlan: PlaybackPlan? = null
    private var currentQueue = QueueUiState()
    private var currentDetails: VideoDetails? = null

    private var playbackFailed = false
    private var failureDetail: String? = null

    private var favoriteIds: Set<String> = emptySet()
    private var watchLaterIds: Set<String> = emptySet()
    private var watchProgress: Map<String, Float> = emptyMap()

    private var comments: List<CommentItem> = emptyList()
    private var commentsLoading = false
    private var commentsHasMore = false
    private var commentsTotal = 0
    private var commentsDisabled = false
    private var commentsError = false
    private var commentReplies: Map<String, List<CommentItem>> = emptyMap()
    private var replyLoading: Set<String> = emptySet()
    private var replyHasMore: Set<String> = emptySet()
    private var replyError: Set<String> = emptySet()

    private var isInPiP = false
    private var lastFullscreen = false

    /** Đã yêu cầu vào PiP nhưng callback trạng thái chưa kịp bắn. */
    private var pipRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Trang xem là một lớp nổi: cửa sổ trong suốt để trang phía sau còn
        // hiển thị, không bị Activity dim đen.
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        // Cho video tràn vào vùng tai thỏ ở landscape; inset trái/phải sẽ được
        // chuyển cho HUD và nội dung cuộn để không che nút.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        // Video nằm ngay dưới thanh trạng thái nên luôn dùng icon sáng.
        WindowCompat.getInsetsController(window, window.decorView)
            .isAppearanceLightStatusBars = false

        playerView = PlayerNativeView(this)
        setContentView(playerView)
        applyWindowInsets()

        bindCallbacks()
        registerBackNavigation()
        observeState()
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(playerView) { _, insets ->
            playerView.applyWindowInsets(insets)
            insets
        }
        ViewCompat.requestApplyInsets(playerView)
    }

    private fun bindCallbacks() {
        playerView.onTogglePlayPause = viewModel::togglePlayPause
        playerView.onSeekTo = viewModel::seekTo
        playerView.onForward10 = viewModel::forward10Seconds
        playerView.onRewind10 = viewModel::rewind10Seconds
        playerView.onToggleFullscreen = viewModel::toggleFullscreen
        playerView.onSkipSponsor = viewModel::skipCurrentSponsorSegment
        playerView.onUnskipSponsor = viewModel::unskipCurrentSponsorSegment
        playerView.onClose = { finish() }
        playerView.onEnterPiP = { enterPiPMode() }
        playerView.onPrevious = viewModel::playPreviousVideo
        playerView.onNext = { viewModel.playNextVideo(force = true) }
        playerView.onRetry = viewModel::retryPlayback
        playerView.onSetAutoPlayMode = viewModel::setAutoPlayMode

        playerView.onToggleFavorite = viewModel::toggleFavorite
        playerView.onToggleWatchLater = viewModel::toggleWatchLater
        playerView.onPlayNext = viewModel::playNextInQueue
        playerView.onAddToQueue = viewModel::addToQueue
        playerView.onPlayQueueItem = viewModel::playQueueItem
        playerView.onRemoveQueueItem = viewModel::removeQueueItem
        playerView.onMoveQueueItem = viewModel::moveQueueItem
        playerView.onShuffleQueue = viewModel::shuffleQueue
        playerView.onClearQueue = viewModel::clearQueue
        playerView.onToggleBackgroundPlay = viewModel::toggleBackgroundPlay
        playerView.onShowSleepTimer = { showSleepTimerDialog() }
        playerView.onSetSleepTimer = viewModel::setSleepTimer
        playerView.onSelectVideo = { video -> viewModel.playVideo(video) }

        playerView.onLoadMoreComments = viewModel::loadMoreComments
        playerView.onRetryComments = viewModel::retryComments
        playerView.onLoadReplies = viewModel::loadReplies
        playerView.onRetryReplies = viewModel::retryReplies
        playerView.onOpenCommentsOnYouTube = { commentId ->
            openOnYouTube(commentId)
        }

        playerView.onSetPlaybackSpeed = viewModel::setPlaybackSpeed
        playerView.onSetPlaybackPitch = viewModel::setPlaybackPitch
        playerView.onToggleSkipSilence = viewModel::toggleSkipSilence
        playerView.onResetPlaybackParameters = viewModel::resetPlaybackParameters
        playerView.onSetQuality = viewModel::setQuality
        playerView.onToggleCaptions = viewModel::toggleCaptions
        playerView.onSelectCaptionLanguage = viewModel::setCaptionLanguage
    }

    // ------------------------------------------------------------------
    // Quan sát trạng thái
    // ------------------------------------------------------------------

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.playerState.collect { state ->
                        currentState = state
                        // Player có thể được tạo lại khi engine khởi động.
                        playerView.bindPlayer(viewModel.player)
                        if (state.currentVideo == null) {
                            finish()
                            return@collect
                        }
                        renderPlayer()
                        applyKeepScreenOn()
                        applyFullscreenUi(state.isFullscreen)
                    }
                }
                launch {
                    viewModel.position.collect { position ->
                        currentPosition = position
                        playerView.updatePosition(position)
                    }
                }
                launch {
                    viewModel.playbackPlan.collect { plan ->
                        currentPlan = plan
                        renderPlayer()
                    }
                }
                launch {
                    viewModel.playbackFailed.collect { failed ->
                        playbackFailed = failed
                        renderPlayer()
                    }
                }
                launch {
                    viewModel.playbackFailureDetail.collect { detail ->
                        failureDetail = detail
                        renderPlayer()
                    }
                }
                launch {
                    viewModel.queueState.collect { queue ->
                        currentQueue = queue
                        playerView.updateQueue(
                            queue = queue,
                            favoriteIds = favoriteIds,
                            watchLaterIds = watchLaterIds,
                            watchProgress = watchProgress
                        )
                    }
                }
                launch {
                    viewModel.videoDetails.collect { details ->
                        currentDetails = details
                        playerView.updateDetails(details)
                    }
                }
                launch {
                    viewModel.favoriteIds.collect { ids ->
                        favoriteIds = ids
                        syncLibraryState()
                    }
                }
                launch {
                    viewModel.watchLaterIds.collect { ids ->
                        watchLaterIds = ids
                        syncLibraryState()
                    }
                }
                launch {
                    viewModel.history.collect { history ->
                        watchProgress = watchProgressMap(history)
                        syncLibraryState()
                    }
                }
                launch { viewModel.comments.collect { comments = it; renderComments() } }
                launch { viewModel.commentsLoading.collect { commentsLoading = it; renderComments() } }
                launch { viewModel.commentsHasMore.collect { commentsHasMore = it; renderComments() } }
                launch { viewModel.commentsTotal.collect { commentsTotal = it; renderComments() } }
                launch { viewModel.commentsDisabled.collect { commentsDisabled = it; renderComments() } }
                launch { viewModel.commentsError.collect { commentsError = it; renderComments() } }
                launch { viewModel.commentReplies.collect { commentReplies = it; renderComments() } }
                launch { viewModel.replyLoading.collect { replyLoading = it; renderComments() } }
                launch { viewModel.replyHasMore.collect { replyHasMore = it; renderComments() } }
                launch { viewModel.replyError.collect { replyError = it; renderComments() } }
                launch {
                    viewModel.message.collect { text ->
                        if (text != null) {
                            Snackbar.make(playerView, text, Snackbar.LENGTH_SHORT).show()
                            viewModel.consumeMessage()
                        }
                    }
                }
            }
        }
    }

    private fun renderPlayer() {
        playerView.updatePlayerState(
            state = currentState,
            position = currentPosition,
            plan = currentPlan,
            playbackFailed = playbackFailed,
            failureDetail = failureDetail
        )
    }

    private fun syncLibraryState() {
        playerView.updateQueue(
            queue = currentQueue,
            favoriteIds = favoriteIds,
            watchLaterIds = watchLaterIds,
            watchProgress = watchProgress
        )
    }

    private fun renderComments() {
        playerView.updateComments(
            comments = comments,
            loading = commentsLoading,
            hasMore = commentsHasMore,
            total = commentsTotal,
            disabled = commentsDisabled,
            error = commentsError,
            replies = commentReplies,
            replyLoading = replyLoading,
            replyHasMore = replyHasMore,
            replyError = replyError
        )
    }

    // ------------------------------------------------------------------
    // Hộp thoại
    // ------------------------------------------------------------------

    private fun showSleepTimerDialog() {
        val options = listOf(
            0 to getString(R.string.settings_off),
            15 to "15 phút",
            30 to "30 phút",
            45 to "45 phút",
            60 to "60 phút"
        )
        val selected = options.indexOfFirst { it.first == currentState.sleepTimerMinutes }
            .coerceAtLeast(0)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_sleep_title)
            .setSingleChoiceItems(
                options.map { it.second }.toTypedArray(),
                selected
            ) { dialog, which ->
                viewModel.setSleepTimer(options[which].first)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.settings_close, null)
            .show()
    }

    private fun openOnYouTube(commentId: String?) {
        val video = currentState.currentVideo ?: return
        val url = if (commentId.isNullOrBlank()) {
            video.shareUrl
        } else {
            "${video.shareUrl}&lc=$commentId"
        }
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    // ------------------------------------------------------------------
    // Toàn màn hình / PiP / giữ màn hình sáng
    // ------------------------------------------------------------------

    private fun applyFullscreenUi(fullscreen: Boolean) {
        if (fullscreen == lastFullscreen) return
        lastFullscreen = fullscreen
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun applyKeepScreenOn() {
        if (currentState.isPlaying) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun enterPiPMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isInPictureInPictureMode) {
            pipRequested = true
            val entered = runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }.getOrDefault(false)
            if (!entered) pipRequested = false
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPiP = isInPictureInPictureMode
        isInPipMode = isInPictureInPictureMode
        pipRequested = false
        playerView.setPipMode(isInPictureInPictureMode)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()

        val playing = viewModel.playerState.value.isPlaying &&
            viewModel.playerState.value.currentVideo != null

        if (playing && viewModel.shouldAutoEnterPiP() && !isInPiP) {
            enterPiPMode()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        playerView.updateLayoutMetrics()
    }

    override fun onStart() {
        super.onStart()
        applyKeepScreenOn()
        playerView.onResume()
    }

    override fun onStop() {
        super.onStop()
        // App không còn hiển thị: nhả cờ giữ sáng (sẽ bật lại ở onStart).
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onDestroy() {
        playerView.release()
        super.onDestroy()
    }

    private fun registerBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (currentState.isFullscreen) {
                        viewModel.toggleFullscreen()
                    } else {
                        finish()
                    }
                }
            }
        )
    }

    companion object {
        /**
         * Cờ để [com.luxysiv.puretube.PureTubeApplication] không coi việc vào
         * PiP là app chuyển xuống nền (tránh dừng phát khi "Phát trong nền" tắt).
         */
        @Volatile
        var isInPipMode: Boolean = false
            private set
    }
}
