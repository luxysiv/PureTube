package com.example

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.PlaybackPlan
import com.example.ui.player.PureVideoPlayerView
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            MyApplicationTheme {
                val currentTab by viewModel.currentTab.collectAsState()
                val playerState by viewModel.playerState.collectAsState()
                val playbackPlan by viewModel.playbackPlan.collectAsState()
                val playbackFailed by viewModel.playbackFailed.collectAsState()
                val relatedVideos by viewModel.relatedVideos.collectAsState()
                val trendingVideos by viewModel.trendingVideos.collectAsState()
                val selectedCategory by viewModel.selectedCategory.collectAsState()
                val isLoadingFeed by viewModel.isLoadingFeed.collectAsState()
                val isFeedOnline by viewModel.isFeedOnline.collectAsState()
                val searchQuery by viewModel.searchQuery.collectAsState()
                val searchResults by viewModel.searchResults.collectAsState()
                val isSearching by viewModel.isSearching.collectAsState()
                val isShowingResults by viewModel.isShowingResults.collectAsState()
                val searchSuggestions by viewModel.searchSuggestions.collectAsState()
                val recentSearches by viewModel.recentSearches.collectAsState()
                val popularSearches by viewModel.popularSearches.collectAsState()
                val favorites by viewModel.favorites.collectAsState(initial = emptyList())
                val history by viewModel.history.collectAsState(initial = emptyList())
                val watchLater by viewModel.watchLater.collectAsState(initial = emptyList())

                Box(modifier = Modifier.fillMaxSize().background(PureBlack)) {
                    if (!isInPiP) {
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            containerColor = PureBlack,
                            bottomBar = {
                                if (!playerState.isFullscreen && !isPlayerExpanded) {
                                    Column(
                                        modifier = Modifier
                                            .background(PureBlack)
                                            .navigationBarsPadding()
                                    ) {
                                        // Mini Player sitting right above bottom bar
                                        if (playerState.currentVideo != null) {
                                            MiniPlayerBar(
                                                playerState = playerState,
                                                onExpand = { isPlayerExpanded = true },
                                                onTogglePlayPause = viewModel::togglePlayPause,
                                                onClose = viewModel::closePlayer
                                            )
                                        }

                                        // Navigation Bar
                                        NavigationBar(
                                            containerColor = SurfaceCard,
                                            contentColor = TextPrimary,
                                            tonalElevation = 6.dp
                                        ) {
                                            NavigationBarItem(
                                                selected = currentTab == AppTab.HOME,
                                                onClick = { viewModel.selectTab(AppTab.HOME) },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (currentTab == AppTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                                                        contentDescription = "Trang chủ"
                                                    )
                                                },
                                                label = { Text("Trang chủ", fontSize = 11.sp) },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = CrimsonPrimary,
                                                    selectedTextColor = CrimsonPrimary,
                                                    indicatorColor = SurfaceBorder,
                                                    unselectedIconColor = TextSecondary,
                                                    unselectedTextColor = TextSecondary
                                                ),
                                                modifier = Modifier.testTag("nav_home")
                                            )

                                            NavigationBarItem(
                                                selected = currentTab == AppTab.SEARCH,
                                                onClick = { viewModel.selectTab(AppTab.SEARCH) },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (currentTab == AppTab.SEARCH) Icons.Filled.Search else Icons.Outlined.Search,
                                                        contentDescription = "Tìm kiếm"
                                                    )
                                                },
                                                label = { Text("Tìm kiếm", fontSize = 11.sp) },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = CrimsonPrimary,
                                                    selectedTextColor = CrimsonPrimary,
                                                    indicatorColor = SurfaceBorder,
                                                    unselectedIconColor = TextSecondary,
                                                    unselectedTextColor = TextSecondary
                                                ),
                                                modifier = Modifier.testTag("nav_search")
                                            )

                                            NavigationBarItem(
                                                selected = currentTab == AppTab.LIBRARY,
                                                onClick = { viewModel.selectTab(AppTab.LIBRARY) },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (currentTab == AppTab.LIBRARY) Icons.Filled.VideoLibrary else Icons.Outlined.VideoLibrary,
                                                        contentDescription = "Thư viện"
                                                    )
                                                },
                                                label = { Text("Thư viện", fontSize = 11.sp) },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = CrimsonPrimary,
                                                    selectedTextColor = CrimsonPrimary,
                                                    indicatorColor = SurfaceBorder,
                                                    unselectedIconColor = TextSecondary,
                                                    unselectedTextColor = TextSecondary
                                                ),
                                                modifier = Modifier.testTag("nav_library")
                                            )

                                            NavigationBarItem(
                                                selected = currentTab == AppTab.SETTINGS,
                                                onClick = { viewModel.selectTab(AppTab.SETTINGS) },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (currentTab == AppTab.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                                                        contentDescription = "Cài đặt"
                                                    )
                                                },
                                                label = { Text("Cài đặt", fontSize = 11.sp) },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = CrimsonPrimary,
                                                    selectedTextColor = CrimsonPrimary,
                                                    indicatorColor = SurfaceBorder,
                                                    unselectedIconColor = TextSecondary,
                                                    unselectedTextColor = TextSecondary
                                                ),
                                                modifier = Modifier.testTag("nav_settings")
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
                                    .statusBarsPadding()
                            ) {
                                when (currentTab) {
                                    AppTab.HOME -> {
                                        HomeScreen(
                                            trendingVideos = trendingVideos,
                                            selectedCategory = selectedCategory,
                                            isLoading = isLoadingFeed,
                                            onSelectCategory = viewModel::selectCategory,
                                            isOnline = isFeedOnline,
                                            onVideoClick = { video ->
                                                viewModel.playVideo(video)
                                                isPlayerExpanded = true
                                            },
                                            onSearchClick = { viewModel.selectTab(AppTab.SEARCH) },
                                            onPasteUrlPlay = { url ->
                                                viewModel.playFromUrl(url)
                                                isPlayerExpanded = true
                                            },
                                            onToggleFavorite = viewModel::toggleFavorite,
                                            onToggleWatchLater = viewModel::toggleWatchLater,
                                            onRefresh = { viewModel.loadTrendingFeed() }
                                        )
                                    }

                                    AppTab.SEARCH -> {
                                        SearchScreen(
                                            searchQuery = searchQuery,
                                            searchResults = searchResults,
                                            isSearching = isSearching,
                                            isShowingResults = isShowingResults,
                                            suggestions = searchSuggestions,
                                            recentSearches = recentSearches,
                                            popularSearches = popularSearches,
                                            onQueryChange = viewModel::onSearchQueryChange,
                                            onSearchSubmit = viewModel::performSearch,
                                            onClearRecentSearches = viewModel::clearSearchHistory,
                                            onVideoClick = { video ->
                                                viewModel.playVideo(video)
                                                isPlayerExpanded = true
                                            },
                                            onPasteUrlPlay = { url ->
                                                viewModel.playFromUrl(url)
                                                isPlayerExpanded = true
                                            },
                                            onToggleFavorite = viewModel::toggleFavorite,
                                            onToggleWatchLater = viewModel::toggleWatchLater
                                        )
                                    }

                                    AppTab.LIBRARY -> {
                                        LibraryScreen(
                                            favorites = favorites,
                                            history = history,
                                            watchLater = watchLater,
                                            onVideoClick = { video ->
                                                viewModel.playVideo(video)
                                                isPlayerExpanded = true
                                            },
                                            onRemoveFavorite = viewModel::removeFromFavorites,
                                            onRemoveWatchLater = viewModel::removeFromWatchLater,
                                            onClearHistory = viewModel::clearWatchHistory
                                        )
                                    }

                                    AppTab.SETTINGS -> {
                                        SettingsScreen(
                                            isBackgroundPlayEnabled = playerState.isBackgroundPlayEnabled,
                                            isAutoNextEnabled = playerState.isAutoNextEnabled,
                                            sleepTimerMinutes = playerState.sleepTimerMinutes,
                                            onToggleBackgroundPlay = viewModel::toggleBackgroundPlay,
                                            onToggleAutoNext = viewModel::toggleAutoNext,
                                            onSetSleepTimer = viewModel::setSleepTimer,
                                            onClearHistory = viewModel::clearWatchHistory
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Full Expanded Player Screen Overlay (or full screen in PiP)
                    AnimatedVisibility(
                        visible = (isPlayerExpanded || isInPiP) && playerState.currentVideo != null,
                        enter = slideInVertically(initialOffsetY = { it }),
                        exit = slideOutVertically(targetOffsetY = { it }),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        PlayerDetailSheet(
                            playerState = if (isInPiP) playerState.copy(isFullscreen = true) else playerState,
                            relatedVideos = relatedVideos,
                            playbackPlan = playbackPlan,
                            playbackFailed = playbackFailed,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onSeekTo = viewModel::seekTo,
                                onForward10 = viewModel::forward10Seconds,
                                onRewind10 = viewModel::rewind10Seconds,
                                onSetPlaybackSpeed = viewModel::setPlaybackSpeed,
                                onToggleFullscreen = viewModel::toggleFullscreen,
                                onMinimize = { isPlayerExpanded = false },
                                onClose = {
                                    isPlayerExpanded = false
                                    viewModel.closePlayer()
                                },
                                onEnterPiP = { enterPiPMode() },
                                onRetry = {
                                    playerState.currentVideo?.let { viewModel.playVideo(it) }
                                },
                                onTimeUpdate = viewModel::onTimeUpdate,
                                onPlayerStateChange = viewModel::onPlayerStateChange,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onToggleWatchLater = viewModel::toggleWatchLater,
                                onToggleBackgroundPlay = viewModel::toggleBackgroundPlay,
                                onSetSleepTimer = viewModel::setSleepTimer,
                                onSelectRelatedVideo = { rel ->
                                    viewModel.playVideo(rel)
                                }
                            )
                        }
                    }
                }
            }
        }

    private fun enterPiPMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val aspectRatio = Rational(16, 9)
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(aspectRatio)
                    .build()
                enterPictureInPictureMode(params)
            } catch (_: Exception) {
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPiP = isInPictureInPictureMode
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (viewModel.playerState.value.isPlaying && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            enterPiPMode()
        }
    }
}
