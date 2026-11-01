package com.luxysiv.puretube.ui.screens

import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.model.parseDurationSeconds
import com.luxysiv.puretube.ui.adaptive.WindowWidthClass
import com.luxysiv.puretube.ui.adaptive.rememberWindowWidthClass
import com.luxysiv.puretube.ui.adaptive.rememberWindowWidthDp
import com.luxysiv.puretube.ui.adaptive.videoGridColumnsForWidth
import com.luxysiv.puretube.ui.components.BrandMark
import com.luxysiv.puretube.ui.components.ChannelAvatar
import com.luxysiv.puretube.ui.components.ShortsGlyph
import com.luxysiv.puretube.ui.components.VideoCard
import com.luxysiv.puretube.ui.components.YouTubeChip
import com.luxysiv.puretube.ui.components.YouTubeIconButton
import com.luxysiv.puretube.ui.theme.YouTubeRed

/**
 * Trang chủ kiểu YouTube: thanh logo + hành động, dải chip danh mục và feed
 * thumbnail tràn viền. Không còn hero/continue-watching để giống app thật.
 */
@Composable
fun HomeScreen(
    trendingVideos: List<VideoItem>,
    history: List<VideoEntity>,
    selectedCategory: VideoCategory,
    isLoading: Boolean,
    onSelectCategory: (VideoCategory) -> Unit,
    onVideoClick: (VideoItem) -> Unit,
    onSearchClick: () -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    onRefresh: () -> Unit,
    isOnline: Boolean = true,
    favoriteIds: Set<String> = emptySet(),
    watchLaterIds: Set<String> = emptySet(),
    onYouClick: () -> Unit = {},
    onOpenShorts: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val widthClass = rememberWindowWidthClass()
    val widthDp = rememberWindowWidthDp()
    val isCompact = widthClass == WindowWidthClass.Compact
    val columns = videoGridColumnsForWidth(widthDp)
    val horizontalPadding = if (isCompact) 8.dp else 24.dp

    val historyById = remember(history) { history.associateBy { it.videoId } }

    fun progressFor(video: VideoItem): Float {
        val entity = historyById[video.id] ?: return 0f
        val total = parseDurationSeconds(entity.duration)
        if (total <= 0) return 0f
        return (entity.watchProgressSeconds.toFloat() / total).coerceIn(0f, 1f)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        HomeTopBar(
            onSearchClick = onSearchClick,
            onYouClick = onYouClick
        )

        val shorts = remember(trendingVideos) {
            trendingVideos.filter { it.duration.isNotBlank() }.take(8)
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 0.dp,
                bottom = 32.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item(
                key = "category_chips",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 8.dp),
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
            }

            if (!isOnline && !isLoading) {
                item(
                    key = "offline_banner",
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    OfflineBanner(onRetry = onRefresh)
                }
            }

            when {
                isLoading && trendingVideos.isEmpty() -> {
                    items(count = columns * 3) {
                        SkeletonCard()
                    }
                }

                trendingVideos.isEmpty() -> {
                    item(
                        key = "empty_feed",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        EmptyFeed(onRetry = onRefresh)
                    }
                }

                else -> {
                    trendingVideos.forEachIndexed { index, video ->
                        item(key = "video_${video.id}") {
                            VideoCard(
                                video = video,
                                onClick = { onVideoClick(video) },
                                onToggleFavorite = { onToggleFavorite(video) },
                                onToggleWatchLater = { onToggleWatchLater(video) },
                                isFavorite = favoriteIds.contains(video.id),
                                isWatchLater = watchLaterIds.contains(video.id),
                                progressFraction = progressFor(video)
                            )
                        }

                        if (index == 1 && selectedCategory == VideoCategory.ALL &&
                            shorts.size >= 3
                        ) {
                            item(
                                key = "shorts_shelf",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                ShortsShelf(
                                    videos = shorts,
                                    onOpenShorts = onOpenShorts,
                                    onVideoClick = onVideoClick
                                )
                            }
                        }
                    }
                }
            }
        }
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
            modifier = Modifier.size(38.dp)
        )
        YouTubeIconButton(
            icon = Icons.Default.NotificationsNone,
            contentDescription = "Thông báo",
            onClick = {},
            modifier = Modifier.size(38.dp)
        )
        YouTubeIconButton(
            icon = Icons.Default.Search,
            contentDescription = "Tìm kiếm",
            onClick = onSearchClick,
            modifier = Modifier
                .size(38.dp)
                .testTag("home_search_pill")
        )
        Box(
            modifier = Modifier
                .size(38.dp)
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
private fun ShortsShelf(
    videos: List<VideoItem>,
    onOpenShorts: () -> Unit,
    onVideoClick: (VideoItem) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenShorts),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(24.dp),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides YouTubeRed
                ) {
                    ShortsGlyph(size = 22.dp)
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Shorts",
                color = colors.onSurface,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(count = videos.size, key = { index -> "short_${videos[index].id}" }) { index ->
                ShortsShelfCard(
                    video = videos[index],
                    onClick = { onVideoClick(videos[index]) }
                )
            }
        }
    }
}

@Composable
private fun ShortsShelfCard(
    video: VideoItem,
    onClick: () -> Unit
) {
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .width(154.dp)
            .height(240.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(video.thumbnailUrl)
                .crossfade(true)
                .build(),
            contentDescription = video.title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            Color.Transparent,
                            Color(0xCC000000)
                        )
                    )
                )
        )

        Text(
            text = video.title,
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        )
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
private fun EmptyFeed(onRetry: () -> Unit) {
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
            text = "Không thể tải video",
            color = colors.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Kiểm tra kết nối mạng rồi thử lại.",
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
