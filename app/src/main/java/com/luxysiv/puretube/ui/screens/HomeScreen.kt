package com.luxysiv.puretube.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.HomeMix
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.model.parseDurationSeconds
import com.luxysiv.puretube.ui.adaptive.WindowWidthClass
import com.luxysiv.puretube.ui.adaptive.rememberWindowWidthClass
import com.luxysiv.puretube.ui.adaptive.rememberWindowWidthDp
import com.luxysiv.puretube.ui.adaptive.videoGridColumnsForWidth
import com.luxysiv.puretube.ui.components.BrandMark
import com.luxysiv.puretube.ui.components.MixCover
import com.luxysiv.puretube.ui.components.SectionHeader
import com.luxysiv.puretube.ui.components.VideoCard
import com.luxysiv.puretube.ui.components.YouTubeChip
import com.luxysiv.puretube.ui.components.YouTubeIconButton
import com.luxysiv.puretube.ui.components.mixDisplayTitle
import com.luxysiv.puretube.ui.home.HomeTab
import com.luxysiv.puretube.ui.theme.YouTubeRed

/**
 * Trang chủ hai tab kiểu YouTube:
 * - **Thịnh hành**: feed thịnh hành kèm dải chip danh mục; đây là tab mặc định
 *   khi chưa có lịch sử xem.
 * - **Dành cho bạn**: Xem tiếp, Danh sách kết hợp và Đề xuất cho bạn; đây là
 *   tab mặc định khi đã có lịch sử xem.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    selectedTab: HomeTab,
    trendingVideos: List<VideoItem>,
    history: List<VideoEntity>,
    selectedCategory: VideoCategory,
    isLoading: Boolean,
    isLoadingPersonalization: Boolean,
    isHistoryLoaded: Boolean = true,
    onSelectTab: (HomeTab) -> Unit,
    onSelectCategory: (VideoCategory) -> Unit,
    onVideoClick: (VideoItem) -> Unit,
    onSearchClick: () -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    onRefresh: () -> Unit,
    isOnline: Boolean = true,
    favoriteIds: Set<String> = emptySet(),
    watchLaterIds: Set<String> = emptySet(),
    watchProgress: Map<String, Float> = emptyMap(),
    homeMixes: List<HomeMix> = emptyList(),
    homeSuggestions: List<VideoItem> = emptyList(),
    onHomeMixClick: (HomeMix) -> Unit = {},
    onYouClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val widthClass = rememberWindowWidthClass()
    val widthDp = rememberWindowWidthDp()
    val isCompact = widthClass == WindowWidthClass.Compact
    val columns = videoGridColumnsForWidth(widthDp)
    // YouTube dùng lề 16dp cho thumbnail trên điện thoại.
    val horizontalPadding = if (isCompact) 16.dp else 24.dp

    // Giữ vị trí cuộn riêng cho từng tab khi chuyển qua lại.
    val trendingGridState = rememberLazyGridState()
    val forYouGridState = rememberLazyGridState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        HomeTopBar(
            onSearchClick = onSearchClick,
            onYouClick = onYouClick
        )

        HomeTabRow(
            selectedTab = selectedTab,
            horizontalPadding = horizontalPadding,
            onSelectTab = onSelectTab
        )

        when (selectedTab) {
            HomeTab.TRENDING -> TrendingTab(
                videos = trendingVideos,
                selectedCategory = selectedCategory,
                isLoading = isLoading,
                isOnline = isOnline,
                favoriteIds = favoriteIds,
                watchLaterIds = watchLaterIds,
                watchProgress = watchProgress,
                columns = columns,
                horizontalPadding = horizontalPadding,
                gridState = trendingGridState,
                onSelectCategory = onSelectCategory,
                onVideoClick = onVideoClick,
                onToggleFavorite = onToggleFavorite,
                onToggleWatchLater = onToggleWatchLater,
                onRefresh = onRefresh,
                modifier = Modifier.weight(1f)
            )

            HomeTab.FOR_YOU -> ForYouTab(
                history = history,
                isLoading = isLoadingPersonalization,
                isHistoryLoaded = isHistoryLoaded,
                isOnline = isOnline,
                homeMixes = homeMixes,
                homeSuggestions = homeSuggestions,
                favoriteIds = favoriteIds,
                watchLaterIds = watchLaterIds,
                watchProgress = watchProgress,
                columns = columns,
                horizontalPadding = horizontalPadding,
                isCompact = isCompact,
                gridState = forYouGridState,
                onVideoClick = onVideoClick,
                onToggleFavorite = onToggleFavorite,
                onToggleWatchLater = onToggleWatchLater,
                onHomeMixClick = onHomeMixClick,
                onRefresh = onRefresh,
                onExploreTrending = { onSelectTab(HomeTab.TRENDING) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Hai tab cấp cao, đặt ngay dưới thanh logo. Gạch chân đỏ đánh dấu tab đang
 * chọn và trượt mượt khi đổi tab.
 */
@Composable
private fun HomeTabRow(
    selectedTab: HomeTab,
    horizontalPadding: Dp,
    onSelectTab: (HomeTab) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        HomeTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .testTag("home_tab_${tab.name.lowercase()}")
                    .clickable { onSelectTab(tab) }
                    .padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = tab.label,
                    color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                )
                Spacer(modifier = Modifier.height(6.dp))
                val indicatorWidth by animateDpAsState(
                    targetValue = if (selected) 28.dp else 0.dp,
                    animationSpec = tween(180),
                    label = "home_tab_indicator"
                )
                Box(
                    modifier = Modifier
                        .width(indicatorWidth)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(if (selected) YouTubeRed else Color.Transparent)
                )
            }
        }
    }
}

/**
 * Tab Thịnh hành: chip danh mục + lưới video. Không còn tiêu đề "Video thịnh
 * hành" vì tên tab đã nói rõ nội dung.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrendingTab(
    videos: List<VideoItem>,
    selectedCategory: VideoCategory,
    isLoading: Boolean,
    isOnline: Boolean,
    favoriteIds: Set<String>,
    watchLaterIds: Set<String>,
    watchProgress: Map<String, Float>,
    columns: Int,
    horizontalPadding: Dp,
    gridState: LazyGridState,
    onSelectCategory: (VideoCategory) -> Unit,
    onVideoClick: (VideoItem) -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = horizontalPadding, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VideoCategory.entries.forEach { category ->
                YouTubeChip(
                    text = category.displayName,
                    selected = category == selectedCategory,
                    onClick = { onSelectCategory(category) }
                )
            }
        }

        // Kéo xuống để làm mới, đúng thao tác quen thuộc của YouTube.
        PullToRefreshBox(
            isRefreshing = isLoading && videos.isNotEmpty(),
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = 0.dp,
                    bottom = 32.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!isOnline && !isLoading) {
                    item(
                        key = "offline_banner",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        OfflineBanner(onRetry = onRefresh)
                    }
                }

                when {
                    isLoading && videos.isEmpty() -> {
                        items(count = columns * 3) {
                            SkeletonCard()
                        }
                    }

                    videos.isEmpty() -> {
                        item(
                            key = "empty_feed",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            EmptyFeed(isOnline = isOnline, onRetry = onRefresh)
                        }
                    }

                    else -> {
                        videos.forEach { video ->
                            item(key = "video_${video.id}") {
                                VideoCard(
                                    video = video,
                                    onClick = { onVideoClick(video) },
                                    onToggleFavorite = { onToggleFavorite(video) },
                                    onToggleWatchLater = { onToggleWatchLater(video) },
                                    isFavorite = favoriteIds.contains(video.id),
                                    isWatchLater = watchLaterIds.contains(video.id),
                                    progressFraction = watchProgress[video.id] ?: 0f,
                                    modifier = Modifier.animateItem()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tab Dành cho bạn: chỉ nội dung cá nhân hoá. Khi chưa có lịch sử, hiển thị
 * lời mời khám phá tab Thịnh hành thay vì feed rỗng.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForYouTab(
    history: List<VideoEntity>,
    isLoading: Boolean,
    isHistoryLoaded: Boolean,
    isOnline: Boolean,
    homeMixes: List<HomeMix>,
    homeSuggestions: List<VideoItem>,
    favoriteIds: Set<String>,
    watchLaterIds: Set<String>,
    watchProgress: Map<String, Float>,
    columns: Int,
    horizontalPadding: Dp,
    isCompact: Boolean,
    gridState: LazyGridState,
    onVideoClick: (VideoItem) -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    onHomeMixClick: (HomeMix) -> Unit,
    onRefresh: () -> Unit,
    onExploreTrending: () -> Unit,
    modifier: Modifier = Modifier
) {
    val continueWatching = remember(history) {
        history
            .filter { entity ->
                if (entity.watchProgressSeconds <= 0L) return@filter false
                val total = parseDurationSeconds(entity.duration)
                total <= 0 || entity.watchProgressSeconds < total - 5L
            }
            .take(10)
            .map { it.toVideoItem() }
    }
    val hasHistory = history.isNotEmpty()
    val continueCardWidth = if (isCompact) 236.dp else 300.dp
    val mixCardWidth = if (isCompact) 264.dp else 320.dp
    val hasPersonalizedContent =
        continueWatching.isNotEmpty() || homeMixes.isNotEmpty() || homeSuggestions.isNotEmpty()

    fun progressFor(video: VideoItem): Float = watchProgress[video.id] ?: 0f

    PullToRefreshBox(
        isRefreshing = isLoading && hasHistory,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxWidth()
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 8.dp,
                bottom = 32.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!isOnline && !isLoading) {
                item(
                    key = "offline_banner",
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    OfflineBanner(onRetry = onRefresh)
                }
            }

            if (!hasHistory) {
                if (!isHistoryLoaded || isLoading) {
                    // Lịch sử/mix chưa nạp xong: hiện skeleton thay vì trạng thái
                    // rỗng để trang chủ không nháy sai khi vừa mở ứng dụng.
                    items(count = columns * 3) {
                        SkeletonCard()
                    }
                } else {
                    item(
                        key = "for_you_empty",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        HomeEmptyState(
                            icon = Icons.Outlined.History,
                            title = "Chưa có lịch sử xem",
                            message = "Xem vài video để PureTube gợi ý nội dung dành riêng cho bạn.",
                            actionLabel = "Khám phá thịnh hành",
                            onAction = onExploreTrending
                        )
                    }
                }
            } else {
                if (continueWatching.isNotEmpty()) {
                    item(
                        key = "continue_header",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        SectionHeader(title = "Xem tiếp")
                    }
                    item(
                        key = "continue_row",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        ContinueWatchingRow(
                            videos = continueWatching,
                            cardWidth = continueCardWidth,
                            progressFor = { video -> progressFor(video) },
                            favoriteIds = favoriteIds,
                            watchLaterIds = watchLaterIds,
                            onVideoClick = onVideoClick,
                            onToggleFavorite = onToggleFavorite,
                            onToggleWatchLater = onToggleWatchLater
                        )
                    }
                }

                if (homeMixes.isNotEmpty()) {
                    item(
                        key = "home_mixes_header",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        SectionHeader(title = "Danh sách kết hợp")
                    }
                    item(
                        key = "home_mixes_row",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        HomeMixShelf(
                            mixes = homeMixes,
                            cardWidth = mixCardWidth,
                            onMixClick = onHomeMixClick
                        )
                    }
                }

                if (homeSuggestions.isNotEmpty()) {
                    item(
                        key = "home_suggestions_header",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        SectionHeader(title = "Đề xuất cho bạn")
                    }
                    items(
                        count = homeSuggestions.size,
                        key = { index -> "suggestion_${homeSuggestions[index].id}" }
                    ) { index ->
                        val video = homeSuggestions[index]
                        VideoCard(
                            video = video,
                            onClick = { onVideoClick(video) },
                            onToggleFavorite = { onToggleFavorite(video) },
                            onToggleWatchLater = { onToggleWatchLater(video) },
                            isFavorite = favoriteIds.contains(video.id),
                            isWatchLater = watchLaterIds.contains(video.id),
                            progressFraction = progressFor(video),
                            modifier = Modifier.animateItem()
                        )
                    }
                } else if (isLoading) {
                    item(
                        key = "home_suggestions_loading_header",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        SectionHeader(title = "Đề xuất cho bạn")
                    }
                    items(count = columns * 2) {
                        SkeletonCard()
                    }
                } else if (!hasPersonalizedContent) {
                    item(
                        key = "for_you_no_suggestions",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        HomeEmptyState(
                            icon = if (isOnline) {
                                Icons.Outlined.Explore
                            } else {
                                Icons.Outlined.CloudOff
                            },
                            title = if (isOnline) "Chưa có đề xuất" else "Không thể tải đề xuất",
                            message = if (isOnline) {
                                "Kéo xuống để làm mới hoặc xem thêm video để PureTube hiểu bạn hơn."
                            } else {
                                "Kiểm tra kết nối mạng rồi thử lại."
                            },
                            actionLabel = "Thử lại",
                            onAction = onRefresh
                        )
                    }
                }
            }
        }
    }
}

/** Trạng thái rỗng dùng chung cho hai tab, có nút hành động rõ ràng. */
@Composable
private fun HomeEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            color = colors.onSurface,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = message,
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onAction,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.onSurface,
                contentColor = colors.surface
            ),
            shape = CircleShape
        ) {
            Text(actionLabel, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ContinueWatchingRow(
    videos: List<VideoItem>,
    cardWidth: Dp,
    progressFor: (VideoItem) -> Float,
    favoriteIds: Set<String>,
    watchLaterIds: Set<String>,
    onVideoClick: (VideoItem) -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 4.dp)
    ) {
        items(
            count = videos.size,
            key = { index -> videos[index].id }
        ) { index ->
            val video = videos[index]
            VideoCard(
                video = video,
                onClick = { onVideoClick(video) },
                onToggleFavorite = { onToggleFavorite(video) },
                onToggleWatchLater = { onToggleWatchLater(video) },
                isFavorite = favoriteIds.contains(video.id),
                isWatchLater = watchLaterIds.contains(video.id),
                progressFraction = progressFor(video),
                modifier = Modifier.width(cardWidth)
            )
        }
    }
}

/**
 * Kệ "Danh sách kết hợp" của trang chủ: mỗi thẻ là bìa ghép 2x2, tiêu đề mix
 * và dòng phụ đề do YouTube tạo — giống hệt thẻ mix trong ứng dụng YouTube.
 */
@Composable
private fun HomeMixShelf(
    mixes: List<HomeMix>,
    cardWidth: Dp,
    onMixClick: (HomeMix) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 4.dp)
    ) {
        items(
            count = mixes.size,
            key = { index -> mixes[index].playlist.id }
        ) { index ->
            val mix = mixes[index]
            HomeMixCard(
                mix = mix,
                onClick = { onMixClick(mix) },
                modifier = Modifier.width(cardWidth)
            )
        }
    }
}

@Composable
private fun HomeMixCard(
    mix: HomeMix,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        MixCover(
            videos = mix.playlist.videos.take(4),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = mixDisplayTitle(mix.playlist.title, mix.seed.title),
            color = colors.onSurface,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = "YouTube tạo danh sách phát này cho riêng bạn",
            color = colors.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun HomeTopBar(
    onSearchClick: () -> Unit,
    onYouClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BrandMark()
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = "VN",
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 2.dp)
        )

        Spacer(modifier = Modifier.weight(1f))

        YouTubeIconButton(
            icon = Icons.Default.Cast,
            contentDescription = "Truyền phát",
            onClick = {},
            modifier = Modifier.size(42.dp)
        )
        YouTubeIconButton(
            icon = Icons.Default.NotificationsNone,
            contentDescription = "Thông báo",
            onClick = {},
            modifier = Modifier.size(42.dp)
        )
        YouTubeIconButton(
            icon = Icons.Default.Search,
            contentDescription = "Tìm kiếm",
            onClick = onSearchClick,
            modifier = Modifier
                .size(42.dp)
                .testTag("home_search_pill")
        )
        Box(
            modifier = Modifier
                .size(40.dp)
                .padding(4.dp)
                .clip(CircleShape)
                .background(YouTubeRed)
                .clickable(onClick = onYouClick),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "P",
                color = Color.White,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun OfflineBanner(onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.CloudOff,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "Bạn đang ngoại tuyến",
            color = colors.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onRetry) {
            Text(
                text = "Thử lại",
                color = colors.tertiary,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun SkeletonCard() {
    val colors = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton_alpha"
    )

    Column(modifier = Modifier.alpha(alpha)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceContainerHigh)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerHigh)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(colors.surfaceContainerHigh)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(11.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surfaceContainerHigh)
                )
            }
        }
    }
}

@Composable
private fun EmptyFeed(isOnline: Boolean, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.CloudOff,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (isOnline) "Chưa có video" else "Không thể tải video",
            color = colors.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isOnline) {
                "YouTube chưa trả về video cho danh mục này. Kéo xuống để làm mới."
            } else {
                "Kiểm tra kết nối mạng rồi thử lại."
            },
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.onSurface,
                contentColor = colors.surface
            ),
            shape = CircleShape
        ) {
            Text("Thử lại", fontWeight = FontWeight.Medium)
        }
    }
}

/** Giữ lại cho tương thích với các màn hình cũ nếu có tham chiếu. */
@Composable
fun FeaturedHeroCard(
    video: VideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progressFraction: Float = 0f,
    wide: Boolean = false
) {
    VideoCard(
        video = video,
        onClick = onClick,
        progressFraction = progressFraction,
        modifier = modifier
    )
}
