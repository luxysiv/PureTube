package com.luxysiv.puretube.ui.home

import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxysiv.puretube.ui.base.PageActivity
import com.luxysiv.puretube.ui.components.watchProgressMap
import com.luxysiv.puretube.ui.navigation.AppTab
import com.luxysiv.puretube.ui.navigation.PageNavigator
import com.luxysiv.puretube.ui.screens.HomeScreen

/** Trang chủ - Activity riêng, dùng [HomeViewModel]. */
class HomeActivity : PageActivity() {

    override val viewModel: HomeViewModel by viewModels()

    override val currentTab: AppTab = AppTab.HOME

    override fun pageContent(): @Composable () -> Unit = {
        val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
        val trendingVideos by viewModel.trendingVideos.collectAsStateWithLifecycle()
        val history by viewModel.history.collectAsStateWithLifecycle(initialValue = emptyList())
        val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
        val isLoadingFeed by viewModel.isLoadingFeed.collectAsStateWithLifecycle()
        val isLoadingPersonalization by
            viewModel.isLoadingPersonalization.collectAsStateWithLifecycle()
        val isHistoryLoaded by viewModel.isHistoryLoaded.collectAsStateWithLifecycle()
        val isFeedOnline by viewModel.isFeedOnline.collectAsStateWithLifecycle()
        val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle(
            initialValue = emptySet()
        )
        val watchLaterIds by viewModel.watchLaterIds.collectAsStateWithLifecycle(
            initialValue = emptySet()
        )
        val homeMixes by viewModel.homeMixes.collectAsStateWithLifecycle()
        val homeSuggestions by viewModel.homeSuggestions.collectAsStateWithLifecycle()
        val watchProgress = remember(history) { watchProgressMap(history) }

        HomeScreen(
            selectedTab = selectedTab,
            trendingVideos = trendingVideos,
            history = history,
            selectedCategory = selectedCategory,
            isLoading = isLoadingFeed,
            isLoadingPersonalization = isLoadingPersonalization,
            isHistoryLoaded = isHistoryLoaded,
            isOnline = isFeedOnline,
            favoriteIds = favoriteIds,
            watchLaterIds = watchLaterIds,
            watchProgress = watchProgress,
            homeMixes = homeMixes,
            homeSuggestions = homeSuggestions,
            onSelectTab = viewModel::selectTab,
            onSelectCategory = viewModel::selectCategory,
            onVideoClick = { video ->
                viewModel.playVideo(video)
                PageNavigator.openPlayer(this)
            },
            onHomeMixClick = { mix ->
                viewModel.playHomeMix(mix)
                PageNavigator.openPlayer(this)
            },
            onSearchClick = { PageNavigator.open(this, AppTab.SEARCH) },
            onYouClick = { PageNavigator.open(this, AppTab.LIBRARY) },
            onToggleFavorite = viewModel::toggleFavorite,
            onToggleWatchLater = viewModel::toggleWatchLater,
            onRefresh = viewModel::refreshFeed
        )
    }

    override fun onDestroy() {
        // Thoát hẳn app từ trang gốc: dừng phát và xoá now-playing.
        if (isFinishing && !isChangingConfigurations) {
            viewModel.stopPlaybackOnExit()
        }
        super.onDestroy()
    }
}
