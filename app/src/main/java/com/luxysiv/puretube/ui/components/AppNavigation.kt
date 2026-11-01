package com.luxysiv.puretube.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.ui.AppTab
import com.luxysiv.puretube.ui.adaptive.WindowWidthClass
import com.luxysiv.puretube.ui.adaptive.rememberWindowWidthClass
import kotlinx.coroutines.flow.StateFlow

private data class NavDestination(
    val tab: AppTab,
    val label: String,
    val filledIcon: ImageVector?,
    val outlinedIcon: ImageVector?,
    val testTag: String
)

private val navDestinations = listOf(
    NavDestination(
        tab = AppTab.HOME,
        label = "Trang chủ",
        filledIcon = Icons.Filled.Home,
        outlinedIcon = Icons.Outlined.Home,
        testTag = "nav_home"
    ),
    NavDestination(
        tab = AppTab.SHORTS,
        label = "Shorts",
        filledIcon = null,
        outlinedIcon = null,
        testTag = "nav_shorts"
    ),
    NavDestination(
        tab = AppTab.SUBSCRIPTIONS,
        label = "Đăng ký",
        filledIcon = null,
        outlinedIcon = null,
        testTag = "nav_subscriptions"
    ),
    NavDestination(
        tab = AppTab.LIBRARY,
        label = "Bạn",
        filledIcon = Icons.Filled.AccountCircle,
        outlinedIcon = Icons.Outlined.AccountCircle,
        testTag = "nav_library"
    )
)

@Composable
private fun NavIcon(tab: AppTab, selected: Boolean) {
    when (tab) {
        AppTab.SHORTS -> ShortsGlyph(size = 24.dp, filled = selected)
        AppTab.SUBSCRIPTIONS -> {
            Icon(
                imageVector = if (selected) {
                    Icons.Filled.VideoLibrary
                } else {
                    Icons.Outlined.VideoLibrary
                },
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
        }

        else -> {
            val destination = navDestinations.firstOrNull { it.tab == tab }
            Icon(
                imageVector = if (selected) {
                    destination?.filledIcon ?: Icons.Filled.Home
                } else {
                    destination?.outlinedIcon ?: Icons.Outlined.Home
                },
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/**
 * Khung ứng dụng kiểu YouTube:
 * - Điện thoại: thanh điều hướng dưới gồm Trang chủ, Shorts, +, Đăng ký, Bạn.
 * - Tablet: rail/drawer bên trái, mini player vẫn nằm dưới cùng.
 */
@Composable
fun PureTubeScaffold(
    currentTab: AppTab,
    playerState: PurePlayerState,
    positionFlow: StateFlow<PlaybackPosition>,
    snackbarHostState: SnackbarHostState,
    showMiniPlayer: Boolean,
    onSelectTab: (AppTab) -> Unit,
    onExpandPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeek: (Float) -> Unit,
    onNext: () -> Unit,
    onClosePlayer: () -> Unit,
    content: @Composable (PaddingValues) -> Unit
) {
    val widthClass = rememberWindowWidthClass()
    val hasVideo = playerState.currentVideo != null
    val showPlayer = showMiniPlayer && hasVideo
    var showCreateSheet by remember { mutableStateOf(false) }

    val miniPlayer: @Composable (Modifier) -> Unit = { playerModifier ->
        if (showPlayer) {
            MiniPlayerBar(
                playerState = playerState,
                positionFlow = positionFlow,
                onExpand = onExpandPlayer,
                onTogglePlayPause = onTogglePlayPause,
                onSeek = onSeek,
                onNext = onNext,
                onClose = onClosePlayer,
                modifier = playerModifier
            )
        }
    }

    if (showCreateSheet) {
        CreateSheet(onDismiss = { showCreateSheet = false })
    }

    when (widthClass) {
        WindowWidthClass.Compact -> {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        miniPlayer(Modifier)
                        YouTubeBottomBar(
                            currentTab = currentTab,
                            onSelectTab = onSelectTab,
                            onCreateClick = { showCreateSheet = true }
                        )
                    }
                }
            ) { innerPadding ->
                content(innerPadding)
            }
        }

        WindowWidthClass.Medium, WindowWidthClass.Expanded -> {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                if (widthClass == WindowWidthClass.Medium) {
                    YouTubeRail(
                        currentTab = currentTab,
                        onSelectTab = onSelectTab,
                        onCreateClick = { showCreateSheet = true }
                    )
                } else {
                    YouTubeDrawer(
                        currentTab = currentTab,
                        onSelectTab = onSelectTab,
                        onCreateClick = { showCreateSheet = true }
                    )
                }
                Scaffold(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = { miniPlayer(Modifier.navigationBarsPadding()) }
                ) { innerPadding ->
                    content(innerPadding)
                }
            }
        }
    }
}

@Composable
private fun YouTubeBottomBar(
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    onCreateClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background)
    ) {
        YouTubeDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            navDestinations.forEach { destination ->
                if (destination.tab == AppTab.SUBSCRIPTIONS) {
                    // Nút "+" nằm chính giữa, giống YouTube.
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("nav_create")
                            .clickable(onClick = onCreateClick),
                        contentAlignment = Alignment.Center
                    ) {
                        CreateGlyph(size = 30.dp)
                    }
                }
                BottomNavItem(
                    destination = destination,
                    selected = currentTab == destination.tab,
                    onClick = { onSelectTab(destination.tab) }
                )
            }
        }
    }
}

@Composable
private fun RowScope.BottomNavItem(
    destination: NavDestination,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .testTag(destination.testTag)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides colors.onSurface
        ) {
            NavIcon(tab = destination.tab, selected = selected)
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = destination.label,
            color = colors.onSurface,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            maxLines = 1
        )
    }
}

@Composable
private fun YouTubeRail(
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    onCreateClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .width(80.dp)
            .fillMaxHeight(),
        color = colors.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectTab(AppTab.HOME) },
                contentAlignment = Alignment.Center
            ) {
                BrandLogo(size = 28.dp)
            }

            navDestinations.forEach { destination ->
                val selected = currentTab == destination.tab
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectTab(destination.tab) }
                        .padding(vertical = 14.dp)
                        .testTag(destination.testTag),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.material3.LocalContentColor provides
                            if (selected) colors.onSurface else colors.onSurfaceVariant
                    ) {
                        NavIcon(tab = destination.tab, selected = selected)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = destination.label,
                        color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onCreateClick)
                    .padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CreateGlyph(size = 28.dp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Tạo",
                    color = colors.onSurface,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectTab(AppTab.SETTINGS) }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = "Cài đặt",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun YouTubeDrawer(
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    onCreateClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .width(240.dp)
            .fillMaxHeight(),
        color = colors.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            BrandMark(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                onClick = { onSelectTab(AppTab.HOME) }
            )

            YouTubeDivider(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp))

            navDestinations.forEach { destination ->
                val selected = currentTab == destination.tab
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) colors.surfaceContainerHigh else colors.background
                        )
                        .clickable { onSelectTab(destination.tab) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag(destination.testTag),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.material3.LocalContentColor provides
                            if (selected) colors.onSurface else colors.onSurfaceVariant
                    ) {
                        NavIcon(tab = destination.tab, selected = selected)
                    }
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(
                        text = destination.label,
                        color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onCreateClick)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CreateGlyph(size = 24.dp)
                Spacer(modifier = Modifier.width(20.dp))
                Text(
                    text = "Tạo",
                    color = colors.onSurface,
                    style = MaterialTheme.typography.titleSmall
                )
            }

            YouTubeDivider(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectTab(AppTab.SETTINGS) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(20.dp))
                Text(
                    text = "Cài đặt",
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.titleSmall
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Text(
                text = "PureTube • giao diện YouTube",
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateSheet(onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceContainer,
        contentColor = colors.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
        ) {
            Text(
                text = "Tạo",
                color = colors.onSurface,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "PureTube chưa hỗ trợ đăng tải video. Các lựa chọn dưới đây mô phỏng giao diện YouTube.",
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(16.dp))

            listOf(
                Icons.Outlined.VideoLibrary to "Tạo video",
                Icons.Outlined.AccountCircle to "Phát trực tiếp",
                Icons.Outlined.Home to "Tạo bài đăng"
            ).forEach { (icon, label) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colors.onSurface,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = label,
                        color = colors.onSurface,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }
}
