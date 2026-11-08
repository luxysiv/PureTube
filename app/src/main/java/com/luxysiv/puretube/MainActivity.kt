package com.luxysiv.puretube

import android.Manifest
import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxysiv.puretube.player.AutoPlayMode
import com.luxysiv.puretube.player.RepeatMode
import com.luxysiv.puretube.ui.AppTab
import com.luxysiv.puretube.ui.MainViewModel
import com.luxysiv.puretube.ui.components.PureTubeScaffold
import com.luxysiv.puretube.ui.components.LocalQueueActions
import com.luxysiv.puretube.ui.components.QueueActions
import com.luxysiv.puretube.ui.components.watchProgressMap
import com.luxysiv.puretube.ui.player.PlayerDetailSheet
import com.luxysiv.puretube.ui.screens.HomeScreen
import com.luxysiv.puretube.ui.screens.LibraryScreen
import com.luxysiv.puretube.ui.screens.SearchScreen
import com.luxysiv.puretube.ui.screens.SettingsScreen
import com.luxysiv.puretube.ui.screens.SubscriptionsScreen
import com.luxysiv.puretube.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private var isInPiP by mutableStateOf(false)
    private var isPlayerExpanded by mutableStateOf(false)

    /** Đã yêu cầu vào PiP nhưng callback trạng thái chưa kịp bắn. */
    private var pipRequested = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Từ chối vẫn phát được, chỉ thiếu notification điều khiển */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        requestNotificationPermission()

        setContent {
            val backupExportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/json")
            ) { uri ->
                uri?.let { viewModel.exportBackup(applicationContext, it) }
            }
            val backupImportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                uri?.let { viewModel.importBackup(applicationContext, it) }
            }

            MyApplicationTheme {
                val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
                val playerState by viewModel.playerState.collectAsStateWithLifecycle()
                val playbackPlan by viewModel.playbackPlan.collectAsStateWithLifecycle()
                val playbackFailed by viewModel.playbackFailed.collectAsStateWithLifecycle()
                val playbackFailureDetail by viewModel.playbackFailureDetail
                    .collectAsStateWithLifecycle()

                // Giữ màn hình sáng khi đang xem video trong trình phát mở rộng/PiP.
                LaunchedEffect(
                    playerState.isPlaying,
                    isPlayerExpanded,
                    isInPiP,
                    playerState.isFullscreen
                ) {
                    applyKeepScreenOn()
                }
                // Hàng đợi + mix + related do trình phát sở hữu; UI chỉ đọc lại.
                val queueState by viewModel.queueState.collectAsStateWithLifecycle()
                val relatedVideos = queueState.related
                val mixPlaylist = queueState.mix
                // Chế độ tự động phát gộp từ cài đặt autoNext và chế độ lặp của
                // hàng đợi để nút trong HUD hiển thị đúng lựa chọn hiện tại.
                val autoPlayMode = when {
                    queueState.repeatMode == RepeatMode.ONE -> AutoPlayMode.ONE
                    playerState.isAutoNextEnabled -> AutoPlayMode.NEXT
                    else -> AutoPlayMode.OFF
                }
                val videoDetails by viewModel.videoDetails.collectAsStateWithLifecycle()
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
                val trendingVideos by viewModel.trendingVideos.collectAsStateWithLifecycle()
                val homeMixes by viewModel.homeMixes.collectAsStateWithLifecycle()
                val homeSuggestions by viewModel.homeSuggestions.collectAsStateWithLifecycle()
                val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
                val isLoadingFeed by viewModel.isLoadingFeed.collectAsStateWithLifecycle()
                val isFeedOnline by viewModel.isFeedOnline.collectAsStateWithLifecycle()
                val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
                val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
                val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
                val isShowingResults by viewModel.isShowingResults.collectAsStateWithLifecycle()
                val searchError by viewModel.searchError.collectAsStateWithLifecycle()
                val searchSuggestions by viewModel.searchSuggestions.collectAsStateWithLifecycle()
                val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
                val popularSearches by viewModel.popularSearches.collectAsStateWithLifecycle()
                val message by viewModel.message.collectAsStateWithLifecycle()

                val favorites by viewModel.favorites.collectAsStateWithLifecycle(initialValue = emptyList())
                val history by viewModel.history.collectAsStateWithLifecycle(initialValue = emptyList())
                val watchProgress = remember(history) { watchProgressMap(history) }
                val watchLater by viewModel.watchLater.collectAsStateWithLifecycle(initialValue = emptyList())
                val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle(
                    initialValue = emptySet()
                )
                val watchLaterIds by viewModel.watchLaterIds.collectAsStateWithLifecycle(
                    initialValue = emptySet()
                )
                val watchedIds by viewModel.watchedIds.collectAsStateWithLifecycle(
                    initialValue = emptySet()
                )

                val snackbarHostState = remember { SnackbarHostState() }
                val backgroundColor = MaterialTheme.colorScheme.background
                val focusManager = LocalFocusManager.current
                // Giữ vị trí cuộn của từng tab khi quay lại, giống YouTube.
                val tabStateHolder = rememberSaveableStateHolder()

                // Mở trình phát hoặc đổi toàn màn hình (kéo theo xoay ngang) thì
                // bỏ focus ô tìm kiếm và đóng bàn phím. Nếu chỉ ẩn bàn phím mà
                // BasicTextField vẫn giữ focus, IME sẽ tự bật lại sau khi Compose
                // dựng lại màn hình tìm kiếm do đổi kích thước cửa sổ.
                LaunchedEffect(isPlayerExpanded, playerState.isFullscreen) {
                    if (isPlayerExpanded || playerState.isFullscreen) {
                        focusManager.clearFocus(force = true)
                        WindowCompat.getInsetsController(window, window.decorView)
                            .hide(WindowInsetsCompat.Type.ime())
                    }
                }

                LaunchedEffect(message) {
                    val text = message ?: return@LaunchedEffect
                    snackbarHostState.showSnackbar(text)
                    viewModel.consumeMessage()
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

                // Back: đóng trình phát mở rộng, hoặc quay về Trang chủ.
                BackHandler(enabled = !isPlayerExpanded && currentTab != AppTab.HOME) {
                    viewModel.selectTab(
                        if (currentTab == AppTab.SETTINGS) AppTab.LIBRARY else AppTab.HOME
                    )
                }

                val subscriptionVideos = remember(favorites, watchLater) {
                    (if (favorites.isNotEmpty()) favorites else watchLater)
                        .map { it.toVideoItem() }
                }

                CompositionLocalProvider(
                    LocalQueueActions provides QueueActions(
                        currentVideoId = playerState.currentVideo?.id,
                        onPlayNext = viewModel::playNextInQueue,
                        onAddToQueue = viewModel::addToQueue
                    )
                ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(backgroundColor)
                ) {
                    if (!isInPiP) {
                        PureTubeScaffold(
                            currentTab = currentTab,
                            player = viewModel.player,
                            playerState = playerState,
                            positionFlow = viewModel.position,
                            snackbarHostState = snackbarHostState,
                            showMiniPlayer = !isPlayerExpanded && !playerState.isFullscreen,
                            onSelectTab = viewModel::selectTab,
                            onExpandPlayer = { isPlayerExpanded = true },
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSeek = viewModel::seekTo,
                            onNext = { viewModel.playNextVideo(force = true) },
                            onClosePlayer = viewModel::closePlayer
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                // Chuyển tab mượt nhẹ, không gây cảm giác "giật" như đổi tức thì.
                                Crossfade(
                                    targetState = currentTab,
                                    animationSpec = tween(durationMillis = 180),
                                    label = "tab_content"
                                ) { tab ->
                                tabStateHolder.SaveableStateProvider(tab.name) {
                                when (tab) {
                                    AppTab.HOME -> HomeScreen(
                                        trendingVideos = trendingVideos,
                                        history = history,
                                        selectedCategory = selectedCategory,
                                        isLoading = isLoadingFeed,
                                        isOnline = isFeedOnline,
                                        favoriteIds = favoriteIds,
                                        watchLaterIds = watchLaterIds,
                                        watchProgress = watchProgress,
                                        homeMixes = homeMixes,
                                        homeSuggestions = homeSuggestions,
                                        onSelectCategory = viewModel::selectCategory,
                                        onVideoClick = { video ->
                                            viewModel.playVideo(video)
                                            isPlayerExpanded = true
                                        },
                                        onHomeMixClick = { mix ->
                                            viewModel.playHomeMix(mix)
                                            isPlayerExpanded = true
                                        },
                                        onSearchClick = { viewModel.selectTab(AppTab.SEARCH) },
                                        onYouClick = { viewModel.selectTab(AppTab.LIBRARY) },
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onToggleWatchLater = viewModel::toggleWatchLater,
                                        onRefresh = { viewModel.refreshFeed() }
                                    )

                                    AppTab.SUBSCRIPTIONS -> SubscriptionsScreen(
                                        videos = subscriptionVideos,
                                        favoriteIds = favoriteIds,
                                        watchLaterIds = watchLaterIds,
                                        watchProgress = watchProgress,
                                        onVideoClick = { video ->
                                            viewModel.playVideo(video)
                                            isPlayerExpanded = true
                                        },
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onToggleWatchLater = viewModel::toggleWatchLater,
                                        onSearchClick = { viewModel.selectTab(AppTab.SEARCH) },
                                        onExplore = { viewModel.selectTab(AppTab.HOME) }
                                    )

                                    AppTab.SEARCH -> SearchScreen(
                                        searchQuery = searchQuery,
                                        searchResults = searchResults,
                                        isSearching = isSearching,
                                        isShowingResults = isShowingResults,
                                        searchError = searchError,
                                        suggestions = searchSuggestions,
                                        recentSearches = recentSearches,
                                        popularSearches = popularSearches,
                                        favoriteIds = favoriteIds,
                                        watchLaterIds = watchLaterIds,
                                        watchedIds = watchedIds,
                                        watchProgress = watchProgress,
                                        onQueryChange = viewModel::onSearchQueryChange,
                                        onSearchSubmit = viewModel::performSearch,
                                        onClearRecentSearches = viewModel::clearSearchHistory,
                                        onRemoveHistory = viewModel::removeSearchHistory,
                                        onVideoClick = { video ->
                                            viewModel.playVideo(video)
                                            isPlayerExpanded = true
                                        },
                                        onClearResults = {
                                            viewModel.onSearchQueryChange("")
                                        },
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onToggleWatchLater = viewModel::toggleWatchLater,
                                        autoFocus = !isPlayerExpanded &&
                                            !playerState.isFullscreen,
                                        onBack = { viewModel.selectTab(AppTab.HOME) }
                                    )

                                    AppTab.LIBRARY -> LibraryScreen(
                                        favorites = favorites,
                                        history = history,
                                        watchLater = watchLater,
                                        onVideoClick = { video ->
                                            viewModel.playVideo(video)
                                            isPlayerExpanded = true
                                        },
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onToggleWatchLater = viewModel::toggleWatchLater,
                                        onClearHistory = viewModel::clearWatchHistory,
                                        onRemoveHistory = viewModel::removeFromHistory,
                                        onOpenSettings = { viewModel.selectTab(AppTab.SETTINGS) },
                                        onSearchClick = { viewModel.selectTab(AppTab.SEARCH) }
                                    )

                                    AppTab.SETTINGS -> SettingsScreen(
                                        isBackgroundPlayEnabled = playerState.isBackgroundPlayEnabled,
                                        isAutoNextEnabled = playerState.isAutoNextEnabled,
                                        isAutoPiPEnabled = playerState.isAutoPiPEnabled,
                                        isResumeEnabled = playerState.isResumeEnabled,
                                        isSponsorBlockEnabled = playerState.isSponsorBlockEnabled,
                                        isSkipSilenceEnabled = playerState.isSkipSilenceEnabled,
                                        sleepTimerMinutes = playerState.sleepTimerMinutes,
                                        playbackSpeed = playerState.playbackSpeed,
                                        playbackPitch = playerState.playbackPitch,
                                        wifiQualityLabel = playerState.wifiQualityLabel,
                                        mobileQualityLabel = playerState.mobileQualityLabel,
                                        isDataSaverEnabled = playerState.isDataSaverEnabled,
                                        availableQualities = playerState.availableQualities,
                                        sponsorNotify = playerState.sponsorNotify,
                                        sponsorShowSkipButton = playerState.sponsorShowSkipButton,
                                        sponsorGracefulRewind = playerState.sponsorGracefulRewind,
                                        sponsorApiUrl = playerState.sponsorApiUrl,
                                        sponsorCategoryModes = playerState.sponsorCategoryModes,
                                        sponsorWhitelistCount = playerState.sponsorWhitelistCount,
                                        isCurrentChannelSponsorWhitelisted =
                                            playerState.isCurrentChannelSponsorWhitelisted,
                                        hideComments = playerState.hideComments,
                                        hideRelated = playerState.hideRelated,
                                        hideDescription = playerState.hideDescription,
                                        onToggleBackgroundPlay = viewModel::toggleBackgroundPlay,
                                        onToggleAutoNext = viewModel::toggleAutoNext,
                                        onToggleAutoPiP = viewModel::toggleAutoPiP,
                                        onToggleResume = viewModel::toggleResumePlayback,
                                        onToggleSponsorBlock = viewModel::toggleSponsorBlock,
                                        onToggleSkipSilence = viewModel::toggleSkipSilence,
                                        onSetSleepTimer = viewModel::setSleepTimer,
                                        onSetPlaybackSpeed = viewModel::setPlaybackSpeed,
                                        onSetPlaybackPitch = viewModel::setPlaybackPitch,
                                        onSetWifiQuality = viewModel::setWifiQuality,
                                        onSetMobileQuality = viewModel::setMobileQuality,
                                        onToggleDataSaver = viewModel::toggleDataSaver,
                                        onSetSponsorNotify = viewModel::setSponsorNotify,
                                        onSetSponsorShowSkipButton = viewModel::setSponsorShowSkipButton,
                                        onSetSponsorGracefulRewind = viewModel::setSponsorGracefulRewind,
                                        onSetSponsorApiUrl = viewModel::setSponsorApiUrl,
                                        onSetSponsorCategoryMode = viewModel::setSponsorCategoryMode,
                                        onClearSponsorWhitelist = viewModel::clearSponsorWhitelist,
                                        onToggleCurrentChannelSponsorWhitelist =
                                            viewModel::toggleCurrentChannelSponsorWhitelist,
                                        onSetHideComments = viewModel::setHideComments,
                                        onSetHideRelated = viewModel::setHideRelated,
                                        onSetHideDescription = viewModel::setHideDescription,
                                        onClearHistory = viewModel::clearWatchHistory,
                                        onClearSearchHistory = viewModel::clearSearchHistory,
                                        onExportBackup = {
                                            backupExportLauncher.launch("puretube-backup.json")
                                        },
                                        onImportBackup = {
                                            backupImportLauncher.launch(
                                                arrayOf("application/json", "text/plain", "*/*")
                                            )
                                        },
                                        onBack = { viewModel.selectTab(AppTab.LIBRARY) }
                                    )
                                }
                                }
                                }
                            }
                        }
                    }

                    // Trình phát mở rộng (hoặc toàn bộ UI trong PiP)
                    AnimatedVisibility(
                        visible = (isPlayerExpanded || isInPiP) &&
                            playerState.currentVideo != null,
                        enter = slideInVertically(
                            animationSpec = tween(260),
                            initialOffsetY = { it }
                        ) + fadeIn(tween(200)),
                        exit = slideOutVertically(
                            animationSpec = tween(200),
                            targetOffsetY = { it }
                        ) + fadeOut(tween(140)),
                        modifier = Modifier.fillMaxSize()
                    ) {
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
                            failureDetail = playbackFailureDetail,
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
                            onMinimize = { isPlayerExpanded = false },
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
                }
                }
            }
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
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
        pipRequested = false
        if (!isInPictureInPictureMode) {
            isPlayerExpanded = true
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()

        val playing = viewModel.playerState.value.isPlaying &&
            viewModel.playerState.value.currentVideo != null

        if (playing && viewModel.shouldAutoEnterPiP() && !isInPiP) {
            enterPiPMode()
        } else if (!playing || !viewModel.shouldAutoEnterPiP()) {
            // Không vào PiP: tôn trọng cài đặt phát nền.
            viewModel.onAppBackgrounded()
        }
    }

    override fun onStop() {
        super.onStop()
        // App không còn hiển thị: nhả cờ giữ sáng (sẽ bật lại ở onStart).
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!isInPictureInPictureMode && !pipRequested) {
            viewModel.onAppBackgrounded()
        }
    }

    override fun onStart() {
        super.onStart()
        applyKeepScreenOn()
    }

    /**
     * Giữ màn hình sáng khi đang phát video trong trình phát mở rộng hoặc PiP
     * (giống YouTube), tránh màn hình tự tắt giữa chừng.
     */
    private fun applyKeepScreenOn() {
        val state = viewModel.playerState.value
        val keepOn = state.isPlaying && (isPlayerExpanded || isInPiP || state.isFullscreen)
        if (keepOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onDestroy() {
        // Thoát hẳn app (Back ở màn hình gốc / vuốt khỏi đa nhiệm) -> dừng video.
        // Nhấn Home không đi qua đây nên vẫn tôn trọng cài đặt "Phát trong nền".
        if (isFinishing && !isChangingConfigurations) {
            viewModel.stopPlaybackOnExit()
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        super.onDestroy()
    }
}
