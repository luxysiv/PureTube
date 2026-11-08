package com.luxysiv.puretube.ui.player

import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxysiv.puretube.player.AutoPlayMode
import com.luxysiv.puretube.player.RepeatMode
import com.luxysiv.puretube.ui.base.ProvideQueueActions
import com.luxysiv.puretube.ui.components.watchProgressMap
import com.luxysiv.puretube.ui.theme.MyApplicationTheme

/**
 * Trang xem video - Activity riêng với [PlayerViewModel].
 *
 * Activity này sở hữu toàn bộ hành vi đặc thù của trình phát: toàn màn hình
 * (xoay ngang, ẩn thanh hệ thống), giữ màn hình sáng và PiP. Các trang khác chỉ
 * hiển thị mini player và mở lại Activity này khi người dùng chạm vào video.
 */
class PlayerActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels()

    private var isInPiP by mutableStateOf(false)

    /** Đã yêu cầu vào PiP nhưng callback trạng thái chưa kịp bắn. */
    private var pipRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Trang xem là một lớp nổi: cửa sổ hoàn toàn trong suốt để trang
        // phía sau còn hiển thị, không bị Activity dim đen. Phần nền tối và
        // tấm xem được vẽ bên trong Compose.
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        setContent {
            MyApplicationTheme {
                val playerState by viewModel.playerState.collectAsStateWithLifecycle()
                val history by viewModel.history.collectAsStateWithLifecycle(
                    initialValue = emptyList()
                )
                val comments by viewModel.comments.collectAsStateWithLifecycle()
                val commentsLoading by viewModel.commentsLoading.collectAsStateWithLifecycle()
                val commentsHasMore by viewModel.commentsHasMore.collectAsStateWithLifecycle()
                val commentsTotal by viewModel.commentsTotal.collectAsStateWithLifecycle()
                val commentsDisabled by viewModel.commentsDisabled.collectAsStateWithLifecycle()
                val commentsError by viewModel.commentsError.collectAsStateWithLifecycle()
                val commentReplies by viewModel.commentReplies.collectAsStateWithLifecycle()
                val replyLoading by viewModel.replyLoading.collectAsStateWithLifecycle()
                val replyHasMore by viewModel.replyHasMore.collectAsStateWithLifecycle()
                val replyError by viewModel.replyError.collectAsStateWithLifecycle()
                val videoDetails by viewModel.videoDetails.collectAsStateWithLifecycle()
                val playbackPlan by viewModel.playbackPlan.collectAsStateWithLifecycle()
                val playbackFailed by viewModel.playbackFailed.collectAsStateWithLifecycle()
                val failureDetail by viewModel.playbackFailureDetail.collectAsStateWithLifecycle()
                val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle(
                    initialValue = emptySet()
                )
                val watchLaterIds by viewModel.watchLaterIds.collectAsStateWithLifecycle(
                    initialValue = emptySet()
                )
                val queueState by viewModel.queueState.collectAsStateWithLifecycle()
                val message by viewModel.message.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }
                val watchProgress = remember(history) { watchProgressMap(history) }

                LaunchedEffect(message) {
                    val text = message ?: return@LaunchedEffect
                    snackbarHostState.showSnackbar(text)
                    viewModel.consumeMessage()
                }

                // Hàng đợi + mix + related do trình phát sở hữu; UI chỉ đọc lại.
                val relatedVideos = queueState.related
                val mixPlaylist = queueState.mix
                // Chế độ tự động phát gộp từ cài đặt autoNext và chế độ lặp của
                // hàng đợi để nút trong HUD hiển thị đúng lựa chọn hiện tại.
                val autoPlayMode = when {
                    queueState.repeatMode == RepeatMode.ONE -> AutoPlayMode.ONE
                    playerState.isAutoNextEnabled -> AutoPlayMode.NEXT
                    else -> AutoPlayMode.OFF
                }

                // Không còn video (đã đóng từ nơi khác) thì rời trang xem.
                LaunchedEffect(playerState.currentVideo?.id) {
                    if (playerState.currentVideo == null) finish()
                }

                // Giữ màn hình sáng khi đang xem video trong trình phát/PiP.
                LaunchedEffect(playerState.isPlaying, playerState.isFullscreen, isInPiP) {
                    applyKeepScreenOn()
                }

                // Thanh hệ thống + xoay ngang khi toàn màn hình
                LaunchedEffect(playerState.isFullscreen) {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    if (playerState.isFullscreen) {
                        controller.hide(WindowInsetsCompat.Type.systemBars())
                        controller.systemBarsBehavior =
                            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        controller.show(WindowInsetsCompat.Type.systemBars())
                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                }

                ProvideQueueActions(viewModel) {
                Box(
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (playerState.currentVideo != null) {
                        PlayerDetailSheet(
                            player = viewModel.player,
                            playerState = if (isInPiP) {
                                playerState.copy(isFullscreen = true)
                            } else {
                                playerState
                            },
                            positionFlow = viewModel.position,
                            relatedVideos = relatedVideos,
                            mixPlaylist = mixPlaylist,
                            hasPrevious = queueState.hasPrevious,
                            videoDetails = videoDetails,
                            comments = comments,
                            commentsLoading = commentsLoading,
                            commentsHasMore = commentsHasMore,
                            commentsTotal = commentsTotal,
                            commentsDisabled = commentsDisabled,
                            commentsError = commentsError,
                            commentReplies = commentReplies,
                            replyLoading = replyLoading,
                            replyHasMore = replyHasMore,
                            replyError = replyError,
                            onLoadMoreComments = viewModel::loadMoreComments,
                            onRetryComments = viewModel::retryComments,
                            onLoadReplies = viewModel::loadReplies,
                            onRetryReplies = viewModel::retryReplies,
                            autoPlayMode = autoPlayMode,
                            onSetAutoPlayMode = viewModel::setAutoPlayMode,
                            playbackPlan = playbackPlan,
                            playbackFailed = playbackFailed,
                            failureDetail = failureDetail,
                            favoriteIds = favoriteIds,
                            watchLaterIds = watchLaterIds,
                            watchProgress = watchProgress,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSeekTo = viewModel::seekTo,
                            onForward10 = viewModel::forward10Seconds,
                            onRewind10 = viewModel::rewind10Seconds,
                            onSetPlaybackSpeed = viewModel::setPlaybackSpeed,
                            onToggleSkipSilence = viewModel::toggleSkipSilence,
                            onResetPlaybackParameters = viewModel::resetPlaybackParameters,
                            onSetQuality = viewModel::setQuality,
                            onToggleCaptions = viewModel::toggleCaptions,
                            onSelectCaptionLanguage = viewModel::setCaptionLanguage,
                            onToggleFullscreen = viewModel::toggleFullscreen,
                            onMinimize = { finish() },
                            onEnterPiP = { enterPiPMode() },
                            onPrevious = viewModel::playPreviousVideo,
                            onNext = { viewModel.playNextVideo(force = true) },
                            onSkipSponsor = viewModel::skipCurrentSponsorSegment,
                            onUnskipSponsor = viewModel::unskipCurrentSponsorSegment,
                            onRetry = viewModel::retryPlayback,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onToggleWatchLater = viewModel::toggleWatchLater,
                            onToggleBackgroundPlay = viewModel::toggleBackgroundPlay,
                            onSetSleepTimer = viewModel::setSleepTimer,
                            onSelectRelatedVideo = { rel -> viewModel.playVideo(rel) }
                        )
                    }

                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                    )
                }
                }
            }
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
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()

        val playing = viewModel.playerState.value.isPlaying &&
            viewModel.playerState.value.currentVideo != null

        if (playing && viewModel.shouldAutoEnterPiP() && !isInPiP) {
            enterPiPMode()
        }
    }

    override fun onStart() {
        super.onStart()
        applyKeepScreenOn()
    }

    override fun onStop() {
        super.onStop()
        // App không còn hiển thị: nhả cờ giữ sáng (sẽ bật lại ở onStart).
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /**
     * Giữ màn hình sáng khi đang phát video trong trình phát hoặc PiP
     * (giống YouTube), tránh màn hình tự tắt giữa chừng.
     */
    private fun applyKeepScreenOn() {
        val state = viewModel.playerState.value
        val keepOn = state.isPlaying
        if (keepOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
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
