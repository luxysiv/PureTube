package com.luxysiv.puretube.ui.library

import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxysiv.puretube.ui.base.PageActivity
import com.luxysiv.puretube.ui.navigation.AppTab
import com.luxysiv.puretube.ui.navigation.PageNavigator
import com.luxysiv.puretube.ui.screens.LibraryScreen

/** Trang "Bạn" - Activity riêng, dùng [LibraryViewModel]. */
class LibraryActivity : PageActivity() {

    override val viewModel: LibraryViewModel by viewModels()

    override val currentTab: AppTab = AppTab.LIBRARY

    override fun pageContent(): @Composable () -> Unit = {
        val favorites by viewModel.favorites.collectAsStateWithLifecycle(initialValue = emptyList())
        val history by viewModel.history.collectAsStateWithLifecycle(initialValue = emptyList())
        val watchLater by viewModel.watchLater.collectAsStateWithLifecycle(initialValue = emptyList())

        LibraryScreen(
            favorites = favorites,
            history = history,
            watchLater = watchLater,
            onVideoClick = { video ->
                viewModel.playVideo(video)
                PageNavigator.openPlayer(this)
            },
            onToggleFavorite = viewModel::toggleFavorite,
            onToggleWatchLater = viewModel::toggleWatchLater,
            onClearHistory = viewModel::clearWatchHistory,
            onRemoveHistory = viewModel::removeFromHistory,
            onOpenSettings = { PageNavigator.open(this, AppTab.SETTINGS) },
            onSearchClick = { PageNavigator.open(this, AppTab.SEARCH) }
        )
    }
}
