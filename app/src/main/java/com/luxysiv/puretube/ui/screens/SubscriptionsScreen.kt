package com.luxysiv.puretube.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.ui.adaptive.WindowWidthClass
import com.luxysiv.puretube.ui.adaptive.rememberWindowWidthClass
import com.luxysiv.puretube.ui.adaptive.rememberWindowWidthDp
import com.luxysiv.puretube.ui.adaptive.videoGridColumnsForWidth
import com.luxysiv.puretube.ui.components.VideoCard
import com.luxysiv.puretube.ui.components.YouTubeChip
import com.luxysiv.puretube.ui.theme.YouTubeRed

/**
 * Tab Đăng ký: feed lấy từ các video đã lưu (PureTube không có tài khoản
 * YouTube thật), kèm dải chip lọc theo kênh giống YouTube.
 */
@Composable
fun SubscriptionsScreen(
    videos: List<VideoItem>,
    favoriteIds: Set<String>,
    watchLaterIds: Set<String>,
    onVideoClick: (VideoItem) -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    onSearchClick: () -> Unit,
    onExplore: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val widthClass = rememberWindowWidthClass()
    val widthDp = rememberWindowWidthDp()
    val isCompact = widthClass == WindowWidthClass.Compact
    val columns = videoGridColumnsForWidth(widthDp)
    val horizontalPadding = if (isCompact) 8.dp else 24.dp

    var selectedChannel by remember { mutableStateOf<String?>(null) }
    val channels = remember(videos) {
        videos.map { it.channelTitle }.filter { it.isNotBlank() }.distinct().take(10)
    }
    val filtered = remember(videos, selectedChannel) {
        selectedChannel?.let { channel -> videos.filter { it.channelTitle == channel } } ?: videos
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Đăng ký",
                color = colors.onSurface,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onSearchClick,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Tìm kiếm",
                    tint = colors.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(YouTubeRed),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "P",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        if (videos.isEmpty()) {
            SubscriptionsEmptyState(onExplore = onExplore)
            return@Column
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
                key = "subscriptions_channels",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    YouTubeChip(
                        text = "Tất cả",
                        selected = selectedChannel == null,
                        onClick = { selectedChannel = null }
                    )
                    channels.forEach { channel ->
                        YouTubeChip(
                            text = channel,
                            selected = selectedChannel == channel,
                            onClick = {
                                selectedChannel = if (selectedChannel == channel) null else channel
                            }
                        )
                    }
                }
            }

            items(count = filtered.size, key = { index -> filtered[index].id }) { index ->
                val video = filtered[index]
                VideoCard(
                    video = video,
                    onClick = { onVideoClick(video) },
                    onToggleFavorite = { onToggleFavorite(video) },
                    onToggleWatchLater = { onToggleWatchLater(video) },
                    isFavorite = favoriteIds.contains(video.id),
                    isWatchLater = watchLaterIds.contains(video.id)
                )
            }
        }
    }
}

@Composable
private fun SubscriptionsEmptyState(onExplore: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.VideoLibrary,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "Chưa có kênh đăng ký",
            color = colors.onSurface,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "PureTube dùng các video bạn đã lưu làm nguồn feed Đăng ký. Hãy lưu vài video để xem tại đây.",
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onExplore,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.onSurface,
                contentColor = colors.surface
            ),
            shape = CircleShape
        ) {
            Text("Khám phá video", fontWeight = FontWeight.Medium, fontSize = 14.sp)
        }
    }
}
