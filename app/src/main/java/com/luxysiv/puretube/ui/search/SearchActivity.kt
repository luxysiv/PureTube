package com.luxysiv.puretube.ui.search

import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxysiv.puretube.ui.base.PageActivity
import com.luxysiv.puretube.ui.components.watchProgressMap
import com.luxysiv.puretube.ui.navigation.AppTab
import com.luxysiv.puretube.ui.navigation.PageNavigator
import com.luxysiv.puretube.ui.screens.SearchScreen

/** Trang tìm kiếm - Activity riêng, dùng [SearchViewModel]. */
class SearchActivity : PageActivity() {

    override val viewModel: SearchViewModel by viewModels()

    override val currentTab: AppTab = AppTab.SEARCH

    override fun pageContent(): @Composable () -> Unit = {
        val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
        val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
        val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
        val isShowingResults by viewModel.isShowingResults.collectAsStateWithLifecycle()
        val searchError by viewModel.searchError.collectAsStateWithLifecycle()
        val searchSuggestions by viewModel.searchSuggestions.collectAsStateWithLifecycle()
        val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
        val popularSearches by viewModel.popularSearches.collectAsStateWithLifecycle()
        val history by viewModel.history.collectAsStateWithLifecycle(initialValue = emptyList())
        val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle(
            initialValue = emptySet()
        )
        val watchLaterIds by viewModel.watchLaterIds.collectAsStateWithLifecycle(
            initialValue = emptySet()
        )
        val watchedIds by viewModel.watchedIds.collectAsStateWithLifecycle(
            initialValue = emptySet()
        )
        val watchProgress = remember(history) { watchProgressMap(history) }

        SearchScreen(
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
                PageNavigator.openPlayer(this)
            },
            onClearResults = { viewModel.onSearchQueryChange("") },
            onToggleFavorite = viewModel::toggleFavorite,
            onToggleWatchLater = viewModel::toggleWatchLater,
            autoFocus = true,
            onBack = {
                PageNavigator.open(this, AppTab.HOME)
                finish()
            }
        )
    }
}
