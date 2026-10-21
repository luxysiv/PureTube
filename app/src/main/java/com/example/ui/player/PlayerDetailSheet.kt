package com.example.ui.player

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.PlaybackPlan
import com.example.data.model.VideoItem
import com.example.player.PurePlayerState
import com.example.ui.components.VideoCard
import com.example.ui.theme.AccentGold
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.EmeraldShield
import com.example.ui.theme.PureBlack
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun PlayerDetailSheet(
    playerState: PurePlayerState,
    relatedVideos: List<VideoItem>,
    playbackPlan: PlaybackPlan?,
    playbackFailed: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Float) -> Unit,
    onForward10: () -> Unit,
    onRewind10: () -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onToggleFullscreen: () -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    onEnterPiP: () -> Unit,
    onRetry: () -> Unit,
    onTimeUpdate: (Float, Float) -> Unit,
    onPlayerStateChange: (Int) -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    onToggleBackgroundPlay: () -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onSelectRelatedVideo: (VideoItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val video = playerState.currentVideo ?: return

    var isDescExpanded by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }

    // Intercept back to collapse/minimize player instead of exiting app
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PureBlack)
    ) {
        // Player container: fills screen if fullscreen, otherwise 16:9
        Box(
            modifier = if (playerState.isFullscreen) {
                Modifier.fillMaxSize().background(Color.Black)
            } else {
                Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
            }
        ) {
            PureVideoPlayerView(
                playerState = playerState,
                playbackPlan = playbackPlan,
                playbackFailed = playbackFailed,
                onTogglePlayPause = onTogglePlayPause,
                onSeekTo = onSeekTo,
                onForward10 = onForward10,
                onRewind10 = onRewind10,
                onSetPlaybackSpeed = onSetPlaybackSpeed,
                onToggleFullscreen = onToggleFullscreen,
                onClose = {
                    if (playerState.isFullscreen) onToggleFullscreen() else onMinimize()
                },
                onEnterPiP = onEnterPiP,
                onRetry = onRetry,
                onTimeUpdate = onTimeUpdate,
                onPlayerStateChange = onPlayerStateChange,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Only show details and related videos when NOT fullscreen
        if (!playerState.isFullscreen) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 14.dp)
            ) {
                item {
                    Spacer(modifier = Modifier.height(12.dp))

                    // Title
                    Text(
                        text = video.title,
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 22.sp
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Meta: Lượt xem + ngày đăng
                    Text(
                        text = listOf(video.viewCount, video.publishedTime)
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")
                            .ifBlank { video.channelTitle },
                        color = TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Kênh (gọn, không nút Đăng ký — YouTube đặt nút trong hàng hành động)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(SurfaceBorder),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = video.channelTitle.firstOrNull()?.uppercase() ?: "P",
                                color = CrimsonPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Text(
                            text = video.channelTitle,
                            color = TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Hàng hành động gọn: cuộn ngang, không bọc trong card/banner
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerActionChip(
                            icon = if (playerState.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            label = if (playerState.isFavorite) "Đã thích" else "Thích",
                            tint = if (playerState.isFavorite) CrimsonPrimary else TextPrimary,
                            onClick = { onToggleFavorite(video) }
                        )

                        PlayerActionChip(
                            icon = if (playerState.isWatchLater) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            label = if (playerState.isWatchLater) "Đã lưu" else "Xem sau",
                            tint = if (playerState.isWatchLater) EmeraldShield else TextPrimary,
                            onClick = { onToggleWatchLater(video) }
                        )

                        PlayerActionChip(
                            icon = Icons.Default.Headphones,
                            label = if (playerState.isBackgroundPlayEnabled) "Phát nền: Bật" else "Phát nền",
                            tint = if (playerState.isBackgroundPlayEnabled) AccentGold else TextPrimary,
                            onClick = onToggleBackgroundPlay
                        )

                        PlayerActionChip(
                            icon = Icons.Default.Timer,
                            label = if (playerState.sleepTimerMinutes > 0) "${playerState.sleepTimerMinutes}p" else "Hẹn giờ",
                            tint = if (playerState.sleepTimerMinutes > 0) CrimsonPrimary else TextPrimary,
                            onClick = { showSleepTimerDialog = true }
                        )

                        PlayerActionChip(
                            icon = Icons.Default.Share,
                            label = "Chia sẻ",
                            tint = TextPrimary,
                            onClick = {
                                val sendIntent = Intent().apply {
                                    action = Intent.ACTION_SEND
                                    putExtra(Intent.EXTRA_TEXT, "${video.title}\n${video.shareUrl}")
                                    type = "text/plain"
                                }
                                val shareIntent = Intent.createChooser(sendIntent, "Chia sẻ video")
                                context.startActivity(shareIntent)
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Mô tả gọn (không đóng khung) — bấm để mở rộng/thu gọn
                    Text(
                        text = "Mô tả",
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { isDescExpanded = !isDescExpanded }
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = if (video.description.isNotBlank()) video.description else "Không có mô tả chi tiết cho video này.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        maxLines = if (isDescExpanded) 20 else 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 16.sp,
                        modifier = Modifier.clickable { isDescExpanded = !isDescExpanded }
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // Related videos section header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Video tiếp theo",
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }

                // Related videos cards
                items(relatedVideos.filter { it.id != video.id }) { relVideo ->
                    VideoCard(
                        video = relVideo,
                        onClick = { onSelectRelatedVideo(relVideo) },
                        onToggleFavorite = { onToggleFavorite(relVideo) },
                        onToggleWatchLater = { onToggleWatchLater(relVideo) },
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(30.dp))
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
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceCard)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
fun SleepTimerDialog(
    currentMinutes: Int,
    onSelectMinutes: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AccessTime,
                    contentDescription = null,
                    tint = CrimsonPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Hẹn giờ tắt ứng dụng", fontWeight = FontWeight.Bold, color = TextPrimary)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Tự động dừng phát nhạc/video khi hết thời gian, giúp bạn ngủ ngon không tốn pin.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                listOf(0 to "Tắt hẹn giờ", 15 to "15 phút", 30 to "30 phút", 45 to "45 phút", 60 to "60 phút").forEach { (min, title) ->
                    val isSelected = currentMinutes == min
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectMinutes(min) },
                        color = if (isSelected) CrimsonPrimary else SurfaceCard
                    ) {
                        Text(
                            text = title,
                            color = if (isSelected) Color.White else TextPrimary,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 14.dp),
                            fontSize = 14.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Đóng", color = CrimsonPrimary)
            }
        },
        containerColor = SurfaceCard
    )
}
