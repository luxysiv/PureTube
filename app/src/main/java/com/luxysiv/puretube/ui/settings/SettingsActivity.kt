package com.luxysiv.puretube.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxysiv.puretube.ui.base.PageActivity
import com.luxysiv.puretube.ui.navigation.AppTab
import com.luxysiv.puretube.ui.navigation.PageNavigator
import com.luxysiv.puretube.ui.screens.SettingsScreen

/** Trang cài đặt - Activity riêng, dùng [SettingsViewModel]. */
class SettingsActivity : PageActivity() {

    override val viewModel: SettingsViewModel by viewModels()

    override val currentTab: AppTab = AppTab.SETTINGS

    override fun pageContent(): @Composable () -> Unit = {
        val playerState by viewModel.playerState.collectAsStateWithLifecycle()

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

        SettingsScreen(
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
            onBack = {
                PageNavigator.open(this, AppTab.LIBRARY)
                finish()
            }
        )
    }
}
