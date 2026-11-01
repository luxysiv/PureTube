package com.luxysiv.puretube.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.ui.AppTab
import com.luxysiv.puretube.ui.adaptive.WindowWidthClass
import com.luxysiv.puretube.ui.adaptive.rememberWindowWidthClass
import kotlinx.coroutines.flow.StateFlow

private data class NavDestination(
    val tab: AppTab,
    val label: String,
    val filledIcon: ImageVector,
    val outlinedIcon: ImageVector,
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
        tab = AppTab.SEARCH,
        label = "Tìm kiếm",
        filledIcon = Icons.Filled.Search,
        outlinedIcon = Icons.Outlined.Search,
        testTag = "nav_search"
    ),
    NavDestination(
        tab = AppTab.LIBRARY,
        label = "Thư viện",
        filledIcon = Icons.Filled.VideoLibrary,
        outlinedIcon = Icons.Outlined.VideoLibrary,
        testTag = "nav_library"
    ),
    NavDestination(
        tab = AppTab.SETTINGS,
        label = "Cài đặt",
        filledIcon = Icons.Filled.Settings,
        outlinedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings"
    )
)

/**
 * Khung ứng dụng thích ứng:
 * - Compact: thanh điều hướng dưới (mini player nằm ngay trên).
 * - Medium: navigation rail bên trái.
 * - Expanded: ngăn kéo điều hướng cố định bên trái, thoáng và dễ chạm.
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

    when (widthClass) {
        WindowWidthClass.Compact -> {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        miniPlayer(Modifier)
                        NavigationBar(
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            tonalElevation = 0.dp
                        ) {
                            navDestinations.forEach { destination ->
                                CompactNavigationItem(
                                    destination = destination,
                                    selected = currentTab == destination.tab,
                                    onClick = { onSelectTab(destination.tab) }
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                content(innerPadding)
            }
        }

        WindowWidthClass.Medium -> {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                AppNavigationRail(
                    currentTab = currentTab,
                    onSelectTab = onSelectTab
                )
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

        WindowWidthClass.Expanded -> {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                AppNavigationDrawer(
                    currentTab = currentTab,
                    onSelectTab = onSelectTab
                )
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
private fun RowScope.CompactNavigationItem(
    destination: NavDestination,
    selected: Boolean,
    onClick: () -> Unit
) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = {
            Icon(
                imageVector = if (selected) destination.filledIcon else destination.outlinedIcon,
                contentDescription = destination.label
            )
        },
        label = {
            Text(
                text = destination.label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onSurface,
            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        modifier = Modifier.testTag(destination.testTag)
    )
}

@Composable
private fun AppNavigationRail(
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit
) {
    NavigationRail(
        modifier = Modifier.fillMaxHeight(),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        header = {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp, bottom = 20.dp)
                    .clickable { onSelectTab(AppTab.HOME) },
                contentAlignment = Alignment.Center
            ) {
                BrandLogo(size = 46.dp)
            }
        }
    ) {
        navDestinations.forEach { destination ->
            val selected = currentTab == destination.tab
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(destination.tab) },
                icon = {
                    Icon(
                        imageVector = if (selected) {
                            destination.filledIcon
                        } else {
                            destination.outlinedIcon
                        },
                        contentDescription = destination.label
                    )
                },
                label = {
                    Text(
                        text = destination.label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                alwaysShowLabel = true,
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.testTag(destination.testTag)
            )
        }
    }
}

@Composable
private fun AppNavigationDrawer(
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit
) {
    Surface(
        modifier = Modifier
            .width(280.dp)
            .fillMaxHeight(),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 16.dp)
        ) {
            BrandMark(
                modifier = Modifier.padding(horizontal = 8.dp),
                showTagline = true,
                onClick = { onSelectTab(AppTab.HOME) }
            )

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = "DANH MỤC",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            navDestinations.forEach { destination ->
                val selected = currentTab == destination.tab
                NavigationDrawerItem(
                    label = {
                        Text(
                            text = destination.label,
                            style = MaterialTheme.typography.labelLarge
                        )
                    },
                    selected = selected,
                    onClick = { onSelectTab(destination.tab) },
                    icon = {
                        Icon(
                            imageVector = if (selected) {
                                destination.filledIcon
                            } else {
                                destination.outlinedIcon
                            },
                            contentDescription = null
                        )
                    },
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .testTag(destination.testTag)
                        .padding(vertical = 2.dp)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Text(
                text = "PureTube • Material You",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }
}
