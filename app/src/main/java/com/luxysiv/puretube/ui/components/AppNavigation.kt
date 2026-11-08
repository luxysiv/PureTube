package com.luxysiv.puretube.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.ui.navigation.AppTab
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
        tab = AppTab.SUBSCRIPTIONS,
        label = "Đăng ký",
        filledIcon = Icons.Filled.Subscriptions,
        outlinedIcon = Icons.Outlined.Subscriptions,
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
    val destination = navDestinations.firstOrNull { it.tab == tab }
    if (tab == AppTab.LIBRARY) {
        // YouTube dùng ảnh đại diện của bạn làm biểu tượng tab "Bạn".
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "P",
                color = MaterialTheme.colorScheme.onPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
        return
    }
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.94f,
        animationSpec = tween(durationMillis = 180),
        label = "nav_icon_scale"
    )
    // Biểu tượng đổi mượt giữa bản viền và bản đặc khi chọn tab.
    Crossfade(
        targetState = selected,
        animationSpec = tween(durationMillis = 160),
        label = "nav_icon"
    ) { isSelected ->
        Icon(
            imageVector = if (isSelected) {
                destination?.filledIcon ?: Icons.Filled.Home
            } else {
                destination?.outlinedIcon ?: Icons.Outlined.Home
            },
            contentDescription = null,
            modifier = Modifier
                .size(24.dp)
                .scale(scale)
        )
    }
}

/**
 * Khung ứng dụng kiểu YouTube:
 * - Điện thoại: thanh điều hướng dưới gồm Trang chủ, Đăng ký, Bạn.
 * - Tablet: rail/drawer bên trái, mini player vẫn nằm dưới cùng.
 */
@Composable
fun PureTubeScaffold(
    currentTab: AppTab,
    player: Player,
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

    // Mini player trượt lên/xuống thay vì xuất hiện đột ngột. Dùng expand/shrink
    // để chiều cao thanh dưới cũng giãn ra mượt, không bị "nhảy" một nhịp.
    val miniPlayer: @Composable (Modifier) -> Unit = { playerModifier ->
        AnimatedVisibility(
            visible = showPlayer,
            enter = expandVertically(
                animationSpec = tween(220),
                expandFrom = Alignment.Bottom
            ) + fadeIn(tween(160)),
            exit = shrinkVertically(
                animationSpec = tween(180),
                shrinkTowards = Alignment.Bottom
            ) + fadeOut(tween(120))
        ) {
            MiniPlayerBar(
                mediaPlayer = player,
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
                            onSelectTab = onSelectTab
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
                        onSelectTab = onSelectTab
                    )
                } else {
                    YouTubeDrawer(
                        currentTab = currentTab,
                        onSelectTab = onSelectTab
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
    onSelectTab: (AppTab) -> Unit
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
    // Tab chưa chọn dùng màu xám, tab đang chọn đậm hơn — giống YouTube.
    val tint by animateColorAsState(
        targetValue = if (selected) colors.onSurface else colors.onSurfaceVariant,
        animationSpec = tween(durationMillis = 180),
        label = "nav_tint"
    )
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .padding(horizontal = 4.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(12.dp))
            .testTag(destination.testTag)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides tint
        ) {
            NavIcon(tab = destination.tab, selected = selected)
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = destination.label,
            color = tint,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
private fun YouTubeRail(
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit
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
                val tint by animateColorAsState(
                    targetValue = if (selected) colors.onSurface else colors.onSurfaceVariant,
                    animationSpec = tween(durationMillis = 180),
                    label = "rail_tint"
                )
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
                        androidx.compose.material3.LocalContentColor provides tint
                    ) {
                        NavIcon(tab = destination.tab, selected = selected)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = destination.label,
                        color = tint,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectTab(AppTab.SETTINGS) }
                    .padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = "Cài đặt",
                    tint = if (currentTab == AppTab.SETTINGS) {
                        colors.onSurface
                    } else {
                        colors.onSurfaceVariant
                    },
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Cài đặt",
                    color = if (currentTab == AppTab.SETTINGS) {
                        colors.onSurface
                    } else {
                        colors.onSurfaceVariant
                    },
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun YouTubeDrawer(
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit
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
                val tint by animateColorAsState(
                    targetValue = if (selected) colors.onSurface else colors.onSurfaceVariant,
                    animationSpec = tween(durationMillis = 180),
                    label = "drawer_tint"
                )
                val rowBackground by animateColorAsState(
                    targetValue = if (selected) colors.surfaceContainerHigh else colors.background,
                    animationSpec = tween(durationMillis = 180),
                    label = "drawer_background"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(rowBackground)
                        .clickable { onSelectTab(destination.tab) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag(destination.testTag),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.material3.LocalContentColor provides tint
                    ) {
                        NavIcon(tab = destination.tab, selected = selected)
                    }
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(
                        text = destination.label,
                        color = tint,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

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

            Text(
                text = "PureTube • giao diện YouTube",
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}
