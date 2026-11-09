package com.luxysiv.puretube.ui.library

import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.luxysiv.puretube.R
import com.luxysiv.puretube.ui.base.PageActivity
import com.luxysiv.puretube.ui.navigation.AppTab
import com.luxysiv.puretube.ui.navigation.PageNavigator
import com.luxysiv.puretube.ui.views.LibraryNativeView
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Trang "Bạn" - Activity riêng, dùng [LibraryViewModel] và giao diện XML native. */
class LibraryActivity : PageActivity() {

    override val viewModel: LibraryViewModel by viewModels()

    override val currentTab: AppTab = AppTab.LIBRARY

    private lateinit var libraryView: LibraryNativeView

    override fun createPageView(): View {
        val view = LibraryNativeView(this)
        libraryView = view
        view.onVideoClick = { video ->
            viewModel.playVideo(video)
            PageNavigator.openPlayer(this)
        }
        view.onToggleFavorite = viewModel::toggleFavorite
        view.onToggleWatchLater = viewModel::toggleWatchLater
        view.onClearHistory = { showClearHistoryDialog() }
        view.onRemoveHistory = viewModel::removeFromHistory
        view.onOpenSettings = { PageNavigator.open(this, AppTab.SETTINGS) }
        view.onSearchClick = { PageNavigator.open(this, AppTab.SEARCH) }
        return view
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        observeLibraryState()
    }

    private fun observeLibraryState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    viewModel.favorites,
                    viewModel.history,
                    viewModel.watchLater
                ) { favorites, history, watchLater ->
                    Triple(favorites, history, watchLater)
                }.collect { (favorites, history, watchLater) ->
                    libraryView.setContent(favorites, history, watchLater)
                }
            }
        }
    }

    private fun showClearHistoryDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.library_clear_dialog_title)
            .setMessage(R.string.library_clear_dialog_message)
            .setPositiveButton(R.string.library_clear_dialog_confirm) { _, _ ->
                viewModel.clearWatchHistory()
            }
            .setNegativeButton(R.string.library_clear_dialog_dismiss, null)
            .show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::libraryView.isInitialized) {
            outState.putInt(KEY_SELECTED_TAB, libraryView.selectedTab())
        }
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        if (::libraryView.isInitialized) {
            libraryView.selectTab(savedInstanceState.getInt(KEY_SELECTED_TAB, 0))
        }
    }

    private companion object {
        const val KEY_SELECTED_TAB = "library_selected_tab"
    }
}
