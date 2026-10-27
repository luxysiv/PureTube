package com.example

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.repository.YouTubeDataRepository
import com.example.ui.AppTab
import com.example.ui.MainViewModel
import com.example.ui.components.MiniPlayerBar
import com.example.ui.player.PlayerDetailSheet
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.PureBlack
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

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
        handleDeepLink(intent)

        setContent {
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
                val relatedVideos by viewModel.relatedVideos.collectAsStateWithLifecycle()
                val trendingVideos by viewModel.trendingVideos.collectAsStateWithLifecycle()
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
                val watchLater by viewModel.watchLater.collectAsStateWithLifecycle(initialValue = emptyList())
                val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle(
                    initialValue = emptySet()
                )
                val watchLaterIds by viewModel.watchLaterIds.collectAsStateWithLifecycle(
                    initialValue = emptySet()
                )

                val snackbarHostState = remember { SnackbarHostState() }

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

                // Back: đóng trình phát mở rộng, hoặc quay về Trang chủ
                BackHandler(enabled = !isPlayerExpanded && currentTab != AppTab.HOME) {
                    viewModel.selectTab(AppTab.HOME)
                }

                Box(modifier = Modifier.fillMaxSize().background(PureBlack)) {
                    if (!isInPiP) {
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            containerColor = PureBlack,
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            bottomBar = {
                                if (!playerState.isFullscreen && !isPlayerExpanded) {
                                    Column(
                                        modifier = Modifier
                                            .background(PureBlack)
                                    ) {
                                        if (playerState.currentVideo != null) {
                                            MiniPlayerBar(
                                                playerState = playerState,
                                                positionFlow = viewModel.position,
                                                onExpand = { isPlayerExpanded = true },
                                                onTogglePlayPause = viewModel::togglePlayPause,
                                                onSeek = viewModel::seekTo,
                                                onNext = { viewModel.playNextVideo(force = true) },
                                                onClose = viewModel::closePlayer
                                            )
                                        }

                                        NavigationBar(
                                            containerColor = SurfaceCard,
                                            contentColor = TextPrimary,
                                            tonalElevation = 6.dp
                                        ) {
                                            NavItem(
                                                selected = currentTab == AppTab.HOME,
                                                filledIcon = Icons.Filled.Home,
                                                outlinedIcon = Icons.Outlined.Home,
                                                label = "Trang chủ",
                                                testTag = "nav_home",
                                                onClick = { viewModel.selectTab(AppTab.HOME) }
                                            )
                                            NavItem(
                                                selected = currentTab == AppTab.SEARCH,
                                                filledIcon = Icons.Filled.Search,
                                                outlinedIcon = Icons.Outlined.Search,
                                                label = "Tìm kiếm",
                                                testTag = "nav_search",
                                                onClick = { viewModel.selectTab(AppTab.SEARCH) }
                                            )
                                            NavItem(
                                                selected = currentTab == AppTab.LIBRARY,
                                                filledIcon = Icons.Filled.VideoLibrary,
                                                outlinedIcon = Icons.Outlined.VideoLibrary,
                                                label = "Thư viện",
                                                testTag = "nav_library",
                                                onClick = { viewModel.selectTab(AppTab.LIBRARY) }
                                            )
                                            NavItem(
                                                selected = currentTab == AppTab.SETTINGS,
                                                filledIcon = Icons.Filled.Settings,
                                                outlinedIcon = Icons.Outlined.Settings,
                                                label = "Cài đặt",
                                                testTag = "nav_settings",
                                                onClick = { viewModel.selectTab(AppTab.SETTINGS) }
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                when (currentTab) {
                                    AppTab.HOME -> HomeScreen(
                                        trendingVideos = trendingVideos,
                                        history = history,
                                        selectedCategory = selectedCategory,
                                        isLoading = isLoadingFeed,
                                        isOnline = isFeedOnline,
                                        favoriteIds = favoriteIds,
                                        watchLaterIds = watchLaterIds,
                                        onSelectCategory = viewModel::selectCategory,
                                        onVideoClick = { video ->
                                            viewModel.playVideo(video)
                                            isPlayerExpanded = true
                                        },
                                        onSearchClick = { viewModel.selectTab(AppTab.SEARCH) },
                                        onPasteFromClipboard = { text ->
                                            val value = text?.trim().orEmpty()
                                            val isVideoLink = value.isNotEmpty() &&
                                                YouTubeDataRepository.extractVideoId(value) != null
                                            viewModel.pasteFromClipboard(text)
                                            when {
                                                isVideoLink -> isPlayerExpanded = true
                                                // Nội dung không phải link: chuyển sang tab
                                                // Tìm kiếm để thấy ngay kết quả.
                                                value.isNotEmpty() ->
                                                    viewModel.selectTab(AppTab.SEARCH)
                                            }
                                        },
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onToggleWatchLater = viewModel::toggleWatchLater,
                                        onRefresh = { viewModel.refreshFeed() }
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
                                        onQueryChange = viewModel::onSearchQueryChange,
                                        onSearchSubmit = viewModel::performSearch,
                                        onClearRecentSearches = viewModel::clearSearchHistory,
                                        onRemoveHistory = viewModel::removeSearchHistory,
                                        onVideoClick = { video ->
                                            viewModel.playVideo(video)
                                            isPlayerExpanded = true
                                        },
                                        onPasteFromClipboard = { text ->
                                            viewModel.pasteFromClipboard(text)
                                            if (text != null &&
                                                YouTubeDataRepository.extractVideoId(text) != null
                                            ) {
                                                isPlayerExpanded = true
                                            }
                                        },
                                        onClearResults = {
                                            viewModel.onSearchQueryChange("")
                                        },
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onToggleWatchLater = viewModel::toggleWatchLater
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
                                        onRemoveHistory = viewModel::removeFromHistory
                                    )

                                    AppTab.SETTINGS -> SettingsScreen(
                                        isBackgroundPlayEnabled = playerState.isBackgroundPlayEnabled,
                                        isAutoNextEnabled = playerState.isAutoNextEnabled,
                                        isAutoPiPEnabled = playerState.isAutoPiPEnabled,
                                        isResumeEnabled = playerState.isResumeEnabled,
                                        isSponsorBlockEnabled = playerState.isSponsorBlockEnabled,
                                        sleepTimerMinutes = playerState.sleepTimerMinutes,
                                        playbackSpeed = playerState.playbackSpeed,
                                        qualityLabel = playerState.selectedQuality,
                                        availableQualities = playerState.availableQualities,
                                        onToggleBackgroundPlay = viewModel::toggleBackgroundPlay,
                                        onToggleAutoNext = viewModel::toggleAutoNext,
                                        onToggleAutoPiP = viewModel::toggleAutoPiP,
                                        onToggleResume = viewModel::toggleResumePlayback,
                                        onToggleSponsorBlock = viewModel::toggleSponsorBlock,
                                        onSetSleepTimer = viewModel::setSleepTimer,
                                        onSetPlaybackSpeed = viewModel::setPlaybackSpeed,
                                        onSetQuality = viewModel::setQuality,
                                        onClearHistory = viewModel::clearWatchHistory,
                                        onClearSearchHistory = viewModel::clearSearchHistory
                                    )
                                }
                            }
                        }
                    }

                    // Trình phát mở rộng (hoặc toàn bộ UI trong PiP)
                    AnimatedVisibility(
                        visible = (isPlayerExpanded || isInPiP) &&
                            playerState.currentVideo != null,
                        enter = slideInVertically(initialOffsetY = { it }),
                        exit = slideOutVertically(targetOffsetY = { it }),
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
                            playbackPlan = playbackPlan,
                            playbackFailed = playbackFailed,
                            failureDetail = playbackFailureDetail,
                            favoriteIds = favoriteIds,
                            watchLaterIds = watchLaterIds,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSeekTo = viewModel::seekTo,
                            onForward10 = viewModel::forward10Seconds,
                            onRewind10 = viewModel::rewind10Seconds,
                            onSetPlaybackSpeed = viewModel::setPlaybackSpeed,
                            onSetQuality = viewModel::setQuality,
                            onToggleFullscreen = viewModel::toggleFullscreen,
                            onMinimize = { isPlayerExpanded = false },
                            onEnterPiP = { enterPiPMode() },
                            onNext = { viewModel.playNextVideo(force = true) },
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

    @Composable
    private fun RowScope.NavItem(
        selected: Boolean,
        filledIcon: ImageVector,
        outlinedIcon: ImageVector,
        label: String,
        testTag: String,
        onClick: () -> Unit
    ) {
        NavigationBarItem(
            selected = selected,
            onClick = onClick,
            icon = {
                Icon(
                    imageVector = if (selected) filledIcon else outlinedIcon,
                    contentDescription = label
                )
            },
            label = { Text(label, fontSize = 11.sp) },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = CrimsonPrimary,
                selectedTextColor = CrimsonPrimary,
                indicatorColor = SurfaceBorder,
                unselectedIconColor = TextSecondary,
                unselectedTextColor = TextSecondary
            ),
            modifier = Modifier.testTag(testTag)
        )
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun handleDeepLink(intent: Intent?) {
        val data: Uri = intent?.data ?: return
        val url = when {
            data.scheme.equals("puretube", ignoreCase = true) -> {
                val id = data.getQueryParameter("v").orEmpty()
                if (id.isBlank()) return
                "https://www.youtube.com/watch?v=$id"
            }

            else -> data.toString()
        }

        if (YouTubeDataRepository.extractVideoId(url) == null) return

        viewModel.playFromUrl(url)
        isPlayerExpanded = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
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
