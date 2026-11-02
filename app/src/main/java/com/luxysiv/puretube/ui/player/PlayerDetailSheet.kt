package com.luxysiv.puretube.ui.player

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.luxysiv.puretube.data.model.PlaybackPlan
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.ui.components.ChannelAvatar
import com.luxysiv.puretube.ui.components.VideoCard
import kotlinx.coroutines.flow.StateFlow

/**
 * Trang xem video: trình phát + thông tin + video liên quan.
 *
 * Thích ứng theo màn hình:
 * - Điện thoại: trình phát 16:9 phía trên, nội dung cuộn bên dưới.
 * - Tablet/desktop: hai cột — trình phát + thông tin bên trái, video liên quan bên phải.
 *
 * Toàn bộ trạng thái phát nằm trong ViewModel; Composable này chỉ nhận player
 * dùng chung và [positionFlow] đã tách riêng.
 */
@Composable
fun PlayerDetailSheet(
    player: Player,
    playerState: PurePlayerState,
    positionFlow: StateFlow<PlaybackPosition>,
    relatedVideos: List<VideoItem>,
    playbackPlan: PlaybackPlan?,
    playbackFailed: Boolean,
    failureDetail: String?,
    favoriteIds: Set<String>,
    watchLaterIds: Set<String>,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Float) -> Unit,
    onForward10: () -> Unit,
    onRewind10: () -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onSetQuality: (Int?) -> Unit,
    onToggleFullscreen: () -> Unit,
    onMinimize: () -> Unit,
    onEnterPiP: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    onToggleBackgroundPlay: () -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onSelectRelatedVideo: (VideoItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val video = playerState.currentVideo ?: return
    val colorScheme = MaterialTheme.colorScheme

    var isDescExpanded by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }

    // Nút back: thoát toàn màn hình trước, rồi thu nhỏ trình phát.
    BackHandler {
        if (playerState.isFullscreen) {
            onToggleFullscreen()
        } else {
            onMinimize()
        }
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            currentMinutes = playerState.sleepTimerMinutes,
            onSelectMinutes = { minutes ->
                onSetSleepTimer(minutes)
                showSleepTimerDialog = false
            },
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    val related = relatedVideos.filter { it.id != video.id }

    val playerContent: @Composable () -> Unit = {
        PureVideoPlayerView(
            player = player,
            playerState = playerState,
            positionFlow = positionFlow,
            isLive = playbackPlan?.isLive == true,
            playbackFailed = playbackFailed,
            failureDetail = failureDetail,
            onTogglePlayPause = onTogglePlayPause,
            onSeekTo = onSeekTo,
            onForward10 = onForward10,
            onRewind10 = onRewind10,
            onSetPlaybackSpeed = onSetPlaybackSpeed,
            onSetQuality = onSetQuality,
            onSetSleepTimer = onSetSleepTimer,
            onToggleFullscreen = onToggleFullscreen,
            onClose = {
                // Nút X trên HUD: thoát toàn màn hình hoặc thu nhỏ (giữ phát),
                // đóng hẳn trình phát bằng nút X ở mini player.
                if (playerState.isFullscreen) onToggleFullscreen() else onMinimize()
            },
            onEnterPiP = onEnterPiP,
            onNext = onNext,
            onRetry = onRetry,
            modifier = Modifier.fillMaxSize()
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        if (playerState.isFullscreen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                playerContent()
            }
            return@BoxWithConstraints
        }

        // Tablet/desktop: hai cột. Điện thoại nằm ngang cũng tách cột để
        // trình phát 16:9 không chiếm hết chiều cao màn hình.
        val splitLayout = maxWidth >= 840.dp ||
            (maxWidth >= 600.dp && maxWidth > maxHeight)

        if (splitLayout) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.65f)
                        .fillMaxHeight()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(Color.Black)
                    ) {
                        playerContent()
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp)
                    ) {
                        item(key = "info") {
                            VideoInfoSection(
                                video = video,
                                playerState = playerState,
                                large = true,
                                isDescExpanded = isDescExpanded,
                                onToggleDescription = { isDescExpanded = !isDescExpanded },
                                onToggleFavorite = { onToggleFavorite(video) },
                                onToggleWatchLater = { onToggleWatchLater(video) },
                                onToggleBackgroundPlay = onToggleBackgroundPlay,
                                onShowSleepTimer = { showSleepTimerDialog = true }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(colorScheme.outlineVariant.copy(alpha = 0.5f))
                )

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "related_title") {
                        Text(
                            text = "Video tiếp theo",
                            color = colorScheme.onSurface,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }

                    items(
                        count = related.size,
                        key = { index -> related[index].id }
                    ) { index ->
                        val relVideo = related[index]
                        VideoCard(
                            video = relVideo,
                            onClick = { onSelectRelatedVideo(relVideo) },
                            onToggleFavorite = { onToggleFavorite(relVideo) },
                            onToggleWatchLater = { onToggleWatchLater(relVideo) },
                            isFavorite = favoriteIds.contains(relVideo.id),
                            isWatchLater = watchLaterIds.contains(relVideo.id),
                            compact = true
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                ) {
                    playerContent()
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(horizontal = 16.dp)
                ) {
                    item(key = "info") {
                        VideoInfoSection(
                            video = video,
                            playerState = playerState,
                            large = false,
                            isDescExpanded = isDescExpanded,
                            onToggleDescription = { isDescExpanded = !isDescExpanded },
                            onToggleFavorite = { onToggleFavorite(video) },
                            onToggleWatchLater = { onToggleWatchLater(video) },
                            onToggleBackgroundPlay = onToggleBackgroundPlay,
                            onShowSleepTimer = { showSleepTimerDialog = true }
                        )

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = "Video tiếp theo",
                            color = colorScheme.onSurface,
                            style = MaterialTheme.typography.titleLarge
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    items(
                        count = related.size,
                        key = { index -> related[index].id }
                    ) { index ->
                        val relVideo = related[index]
                        VideoCard(
                            video = relVideo,
                            onClick = { onSelectRelatedVideo(relVideo) },
                            onToggleFavorite = { onToggleFavorite(relVideo) },
                            onToggleWatchLater = { onToggleWatchLater(relVideo) },
                            isFavorite = favoriteIds.contains(relVideo.id),
                            isWatchLater = watchLaterIds.contains(relVideo.id),
                            compact = true,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                    }

                    item(key = "bottom_spacer") {
                        Spacer(modifier = Modifier.height(28.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoInfoSection(
    video: VideoItem,
    playerState: PurePlayerState,
    large: Boolean,
    isDescExpanded: Boolean,
    onToggleDescription: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleWatchLater: () -> Unit,
    onToggleBackgroundPlay: () -> Unit,
    onShowSleepTimer: () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = video.title,
            color = colorScheme.onSurface,
            style = if (large) {
                MaterialTheme.typography.headlineSmall
            } else {
                MaterialTheme.typography.titleLarge
            },
            lineHeight = if (large) MaterialTheme.typography.headlineSmall.lineHeight
            else MaterialTheme.typography.titleLarge.lineHeight
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = listOf(video.viewCount, video.publishedTime)
                .filter { it.isNotBlank() }
                .joinToString(" • ")
                .ifBlank { video.channelTitle },
            color = colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Kênh
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChannelAvatar(name = video.channelTitle, size = 40.dp)

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = video.channelTitle,
                color = colorScheme.onSurface,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                modifier = Modifier.clip(CircleShape),
                color = colorScheme.onSurface,
                shape = CircleShape
            ) {
                Text(
                    text = "Đăng ký",
                    color = colorScheme.surface,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Hàng hành động (cuộn ngang)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerActionChip(
                icon = if (playerState.isFavorite) {
                    Icons.Default.Favorite
                } else {
                    Icons.Default.FavoriteBorder
                },
                label = if (playerState.isFavorite) "Đã thích" else "Thích",
                tint = colorScheme.primary,
                active = playerState.isFavorite,
                onClick = onToggleFavorite
            )

            PlayerActionChip(
                icon = if (playerState.isWatchLater) {
                    Icons.Default.Bookmark
                } else {
                    Icons.Default.BookmarkBorder
                },
                label = if (playerState.isWatchLater) "Đã lưu" else "Xem sau",
                tint = colorScheme.tertiary,
                active = playerState.isWatchLater,
                onClick = onToggleWatchLater
            )

            PlayerActionChip(
                icon = Icons.Default.Headphones,
                label = if (playerState.isBackgroundPlayEnabled) {
                    "Phát nền: Bật"
                } else {
                    "Phát nền"
                },
                tint = colorScheme.primary,
                active = playerState.isBackgroundPlayEnabled,
                onClick = onToggleBackgroundPlay
            )

            PlayerActionChip(
                icon = Icons.Default.Timer,
                label = if (playerState.sleepTimerMinutes > 0) {
                    "${playerState.sleepTimerMinutes}p"
                } else {
                    "Hẹn giờ"
                },
                tint = colorScheme.primary,
                active = playerState.sleepTimerMinutes > 0,
                onClick = onShowSleepTimer
            )

            PlayerActionChip(
                icon = Icons.Default.Share,
                label = "Chia sẻ",
                tint = colorScheme.onSurfaceVariant,
                onClick = {
                    val sendIntent = Intent().apply {
                        action = Intent.ACTION_SEND
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "${video.title}\n${video.shareUrl}"
                        )
                        type = "text/plain"
                    }
                    context.startActivity(
                        Intent.createChooser(sendIntent, "Chia sẻ video")
                    )
                }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Mô tả gọn, bấm để mở rộng
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = colorScheme.secondaryContainer,
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Mô tả",
                    color = colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.clickable(onClick = onToggleDescription)
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (video.description.isNotBlank()) {
                        video.description
                    } else {
                        "Không có mô tả chi tiết cho video này."
                    },
                    color = colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (isDescExpanded) 30 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(onClick = onToggleDescription)
                )

                TextButton(onClick = onToggleDescription) {
                    Text(
                        text = if (isDescExpanded) "Ẩn bớt" else "Hiện thêm",
                        color = colorScheme.tertiary,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
fun PlayerActionChip(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        color = if (active) {
            colorScheme.onSurface
        } else {
            colorScheme.secondaryContainer
        },
        shape = CircleShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) colorScheme.surface else tint,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = if (active) {
                    colorScheme.surface
                } else {
                    colorScheme.onSurface
                },
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
        }
    }
}

@Composable
fun SleepTimerDialog(
    currentMinutes: Int,
    onSelectMinutes: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = colorScheme.surfaceContainerHigh,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AccessTime,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Hẹn giờ tắt ứng dụng",
                    color = colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Tự động dừng phát nhạc/video khi hết thời gian, giúp bạn ngủ ngon không tốn pin.",
                    color = colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(6.dp))
                listOf(
                    0 to "Tắt hẹn giờ",
                    15 to "15 phút",
                    30 to "30 phút",
                    45 to "45 phút",
                    60 to "60 phút"
                ).forEach { (min, title) ->
                    val isSelected = currentMinutes == min
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectMinutes(min) },
                        color = if (isSelected) {
                            colorScheme.secondaryContainer
                        } else {
                            Color.Transparent
                        },
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = title,
                            color = if (isSelected) {
                                colorScheme.onSecondaryContainer
                            } else {
                                colorScheme.onSurface
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) {
                                FontWeight.SemiBold
                            } else {
                                FontWeight.Normal
                            },
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Đóng", color = colorScheme.primary)
            }
        }
    )
}
