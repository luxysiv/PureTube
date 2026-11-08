package com.luxysiv.puretube.ui.base

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxysiv.puretube.ui.components.PureTubeScaffold
import com.luxysiv.puretube.ui.navigation.AppTab
import com.luxysiv.puretube.ui.navigation.PageNavigator
import com.luxysiv.puretube.ui.theme.MyApplicationTheme

/**
 * Khung chung cho mọi trang có thanh điều hướng và mini player.
 *
 * Mỗi trang vẫn là một Activity riêng với ViewModel riêng; lớp này chỉ chứa
 * phần giao diện lặp lại (theme, snackbar, mini player, bottom bar/rail/drawer)
 * để các trang không phải copy cùng một khối code.
 */
abstract class PageActivity : ComponentActivity() {

    protected abstract val viewModel: PureTubeViewModel

    protected abstract val currentTab: AppTab

    /** Trả về nội dung Compose của trang; được giữ ổn định qua recomposition. */
    protected abstract fun pageContent(): @Composable () -> Unit

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Từ chối vẫn phát được, chỉ thiếu notification điều khiển */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionOnce()
        registerBackNavigation()

        setContent {
            MyApplicationTheme {
                ProvideQueueActions(viewModel) {
                    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
                    val message by viewModel.message.collectAsStateWithLifecycle()
                    val snackbarHostState = remember { SnackbarHostState() }
                    val content = remember { pageContent() }

                    LaunchedEffect(message) {
                        val text = message ?: return@LaunchedEffect
                        snackbarHostState.showSnackbar(text)
                        viewModel.consumeMessage()
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        PureTubeScaffold(
                            currentTab = currentTab,
                            player = viewModel.player,
                            playerState = playerState,
                            positionFlow = viewModel.position,
                            snackbarHostState = snackbarHostState,
                            showMiniPlayer = true,
                            onSelectTab = { tab ->
                                if (tab != currentTab) PageNavigator.open(this@PageActivity, tab)
                            },
                            onExpandPlayer = { PageNavigator.openPlayer(this@PageActivity) },
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSeek = viewModel::seekTo,
                            onNext = { viewModel.playNextVideo(force = true) },
                            onClosePlayer = viewModel::closePlayer
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                content()
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Giữ nguyên cách thoát của bản một-Activity cũ:
     * - Trang chủ: Back thoát hẳn ứng dụng (`finishAffinity` cũng dọn các trang
     *   còn nằm dưới trong task do chuyển tab bằng reorder-to-front).
     * - Cài đặt: quay về "Bạn"; các trang khác quay về Trang chủ.
     *
     * BackHandler trong từng màn (ví dụ xoá kết quả tìm kiếm) được ưu tiên vì
     * được đăng ký sau callback này.
     */
    private fun registerBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (currentTab == AppTab.HOME) {
                        finishAffinity()
                        return
                    }
                    val parentTab =
                        if (currentTab == AppTab.SETTINGS) AppTab.LIBRARY else AppTab.HOME
                    PageNavigator.open(this@PageActivity, parentTab)
                    finish()
                }
            }
        )
    }

    private fun requestNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        synchronized(notificationPermissionRequested) {
            if (notificationPermissionRequested.get()) return
            notificationPermissionRequested.set(true)
        }
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private companion object {
        /** Chỉ hỏi quyền thông báo một lần trong toàn bộ phiên app. */
        val notificationPermissionRequested = java.util.concurrent.atomic.AtomicBoolean(false)
    }
}
