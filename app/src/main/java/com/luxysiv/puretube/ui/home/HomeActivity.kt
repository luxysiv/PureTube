package com.luxysiv.puretube.ui.home

import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.luxysiv.puretube.ui.base.PageActivity
import com.luxysiv.puretube.ui.navigation.AppTab
import com.luxysiv.puretube.ui.navigation.PageNavigator
import com.luxysiv.puretube.ui.views.HomeNativeView
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Trang chủ - Activity riêng, dùng [HomeViewModel] và giao diện XML native. */
class HomeActivity : PageActivity() {

    override val viewModel: HomeViewModel by viewModels()

    override val currentTab: AppTab = AppTab.HOME

    private lateinit var homeView: HomeNativeView

    override fun createPageView(): View {
        val view = HomeNativeView(this)
        homeView = view
        view.onSearchClick = { PageNavigator.open(this, AppTab.SEARCH) }
        view.onYouClick = { PageNavigator.open(this, AppTab.LIBRARY) }
        view.onSelectTab = viewModel::selectTab
        view.onSelectCategory = viewModel::selectCategory
        view.onVideoClick = { video ->
            viewModel.playVideo(video)
            PageNavigator.openPlayer(this)
        }
        view.onHomeMixClick = { mix ->
            viewModel.playHomeMix(mix)
            PageNavigator.openPlayer(this)
        }
        view.onToggleFavorite = viewModel::toggleFavorite
        view.onToggleWatchLater = viewModel::toggleWatchLater
        view.onPlayNext = viewModel::playNextInQueue
        view.onAddToQueue = viewModel::addToQueue
        view.onRefresh = viewModel::refreshFeed
        return view
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        observeHomeState()
    }

    private fun observeHomeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.selectedTab.collect { homeView.setTab(it) }
                }
                launch {
                    viewModel.selectedCategory.collect { homeView.setCategory(it) }
                }
                launch {
                    combine(
                        viewModel.trendingVideos,
                        viewModel.isLoadingFeed,
                        viewModel.isFeedOnline
                    ) { videos, loading, online -> Triple(videos, loading, online) }
                        .collect { (videos, loading, online) ->
                            homeView.setTrending(videos, loading, online)
                        }
                }
                launch {
                    combine(
                        viewModel.history,
                        viewModel.homeMixes,
                        viewModel.homeSuggestions
                    ) { history, mixes, suggestions ->
                        Triple(history, mixes, suggestions)
                    }.combine(
                        combine(
                            viewModel.isLoadingPersonalization,
                            viewModel.isHistoryLoaded,
                            viewModel.isFeedOnline
                        ) { loading, loaded, online -> Triple(loading, loaded, online) }
                    ) { content, flags ->
                        homeView.setPersonalization(
                            history = content.first,
                            mixes = content.second,
                            suggestions = content.third,
                            isLoading = flags.first,
                            historyLoaded = flags.second,
                            online = flags.third
                        )
                    }.collect { }
                }
                launch {
                    combine(
                        viewModel.favoriteIds,
                        viewModel.watchLaterIds
                    ) { favorites, watchLater -> favorites to watchLater }
                        .collect { (favorites, watchLater) ->
                            homeView.setLibrary(favorites, watchLater)
                        }
                }
                launch {
                    viewModel.playerState
                        .map { it.currentVideo?.id }
                        .distinctUntilChanged()
                        .collect { homeView.setCurrentVideo(it) }
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::homeView.isInitialized) homeView.updateLayoutMetrics()
    }

    override fun onDestroy() {
        // Thoát hẳn app từ trang gốc: dừng phát và xoá now-playing.
        if (isFinishing && !isChangingConfigurations) {
            viewModel.stopPlaybackOnExit()
        }
        super.onDestroy()
    }
}
