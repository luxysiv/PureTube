package com.luxysiv.puretube.ui.subscriptions

import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxysiv.puretube.ui.base.PageActivity
import com.luxysiv.puretube.ui.components.watchProgressMap
import com.luxysiv.puretube.ui.navigation.AppTab
import com.luxysiv.puretube.ui.navigation.PageNavigator
import com.luxysiv.puretube.ui.screens.SubscriptionsScreen

/** Trang Đăng ký - Activity riêng, dùng [SubscriptionsViewModel]. */
class SubscriptionsActivity : PageActivity() {

    override val viewModel: SubscriptionsViewModel by viewModels()

    override val currentTab: AppTab = AppTab.SUBSCRIPTIONS

    override fun pageContent(): @Composable () -> Unit = {
        val videos by viewModel.videos.collectAsStateWithLifecycle()
        val history by viewModel.history.collectAsStateWithLifecycle(initialValue = emptyList())
        val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle(
            initialValue = emptySet()
        )
        val watchLaterIds by viewModel.watchLaterIds.collectAsStateWithLifecycle(
            initialValue = emptySet()
        )
        val watchProgress = remember(history) { watchProgressMap(history) }

        SubscriptionsScreen(
            videos = videos,
            favoriteIds = favoriteIds,
            watchLaterIds = watchLaterIds,
            watchProgress = watchProgress,
            onVideoClick = { video ->
                viewModel.playVideo(video)
                PageNavigator.openPlayer(this)
            },
            onToggleFavorite = viewModel::toggleFavorite,
            onToggleWatchLater = viewModel::toggleWatchLater,
            onSearchClick = { PageNavigator.open(this, AppTab.SEARCH) },
            onExplore = { PageNavigator.open(this, AppTab.HOME) }
        )
    }
}
