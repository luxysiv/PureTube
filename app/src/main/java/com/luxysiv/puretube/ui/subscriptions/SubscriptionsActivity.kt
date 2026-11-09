package com.luxysiv.puretube.ui.subscriptions

import android.content.res.Configuration
import android.view.View
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.luxysiv.puretube.ui.base.PageActivity
import com.luxysiv.puretube.ui.components.watchProgressMap
import com.luxysiv.puretube.ui.navigation.AppTab
import com.luxysiv.puretube.ui.navigation.PageNavigator
import com.luxysiv.puretube.ui.views.SubscriptionsNativeView
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Trang Đăng ký - Activity riêng, dùng [SubscriptionsViewModel] và giao diện XML native. */
class SubscriptionsActivity : PageActivity() {

    override val viewModel: SubscriptionsViewModel by viewModels()

    override val currentTab: AppTab = AppTab.SUBSCRIPTIONS

    private lateinit var subscriptionsView: SubscriptionsNativeView

    override fun createPageView(): View {
        val view = SubscriptionsNativeView(this)
        subscriptionsView = view
        view.onVideoClick = { video ->
            viewModel.playVideo(video)
            PageNavigator.openPlayer(this)
        }
        view.onToggleFavorite = viewModel::toggleFavorite
        view.onToggleWatchLater = viewModel::toggleWatchLater
        view.onSearchClick = { PageNavigator.open(this, AppTab.SEARCH) }
        view.onExplore = { PageNavigator.open(this, AppTab.HOME) }
        return view
    }

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        observeSubscriptionsState()
    }

    private fun observeSubscriptionsState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    viewModel.videos,
                    viewModel.favoriteIds,
                    viewModel.watchLaterIds,
                    viewModel.history
                ) { videos, favorites, watchLater, history ->
                    SubscriptionsState(
                        videos = videos,
                        favorites = favorites,
                        watchLater = watchLater,
                        progress = watchProgressMap(history)
                    )
                }.collect { state ->
                    subscriptionsView.setContent(
                        videos = state.videos,
                        favoriteIds = state.favorites,
                        watchLaterIds = state.watchLater,
                        watchProgress = state.progress
                    )
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::subscriptionsView.isInitialized) subscriptionsView.updateLayoutMetrics()
    }

    private data class SubscriptionsState(
        val videos: List<com.luxysiv.puretube.data.model.VideoItem>,
        val favorites: Set<String>,
        val watchLater: Set<String>,
        val progress: Map<String, Float>
    )
}
