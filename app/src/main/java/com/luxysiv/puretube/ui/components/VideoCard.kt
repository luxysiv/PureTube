package com.luxysiv.puretube.ui.components

import android.content.Intent
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.luxysiv.puretube.data.model.VideoItem

/** Hành động hàng đợi dùng chung cho mọi thẻ video (trang chủ, tìm kiếm, liên quan...). */
data class QueueActions(
    val currentVideoId: String?,
    val onPlayNext: (VideoItem) -> Unit,
    val onAddToQueue: (VideoItem) -> Unit
)

val LocalQueueActions = staticCompositionLocalOf<QueueActions?> { null }

/**
 * Thẻ video theo phong cách YouTube.
 *
 * [compact] dùng cho danh sách ngang (thumbnail bên trái) như trang tìm kiếm,
 * trang xem và màn hình Bạn. Kiểu đầy đủ dùng cho feed dạng lưới/dọc.
 */
@Composable
fun VideoCard(
    video: VideoItem,
    onClick: () -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
    onToggleWatchLater: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    removeLabel: String = "Xóa khỏi lịch sử",
    isFavorite: Boolean = false,
    isWatchLater: Boolean = false,
    compact: Boolean = false,
    progressFraction: Float = 0f,
    showSnippet: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    var menuExpanded by remember { mutableStateOf(false) }
    val queueActions = LocalQueueActions.current

    val shareAction: () -> Unit = onShare ?: {
        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, "${video.title}\n${video.shareUrl}")
            type = "text/plain"
        }
        context.startActivity(Intent.createChooser(sendIntent, "Chia sẻ video"))
    }

    val videoMenu: @Composable () -> Unit = {
        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier
                    .size(32.dp)
                    .testTag("video_menu_btn_${video.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Tùy chọn",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = colors.surfaceContainerHigh
            ) {
                if (onToggleFavorite != null) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (isFavorite) "Xóa khỏi Yêu thích" else "Lưu vào Yêu thích",
                                color = colors.onSurface
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isFavorite) {
                                    Icons.Default.Favorite
                                } else {
                                    Icons.Default.FavoriteBorder
                                },
                                contentDescription = null,
                                tint = colors.primary
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleFavorite()
                        }
                    )
                }
                if (onToggleWatchLater != null) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (isWatchLater) "Xóa khỏi Xem sau" else "Lưu vào Xem sau",
                                color = colors.onSurface
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isWatchLater) {
                                    Icons.Default.Bookmark
                                } else {
                                    Icons.Default.BookmarkBorder
                                },
                                contentDescription = null,
                                tint = colors.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleWatchLater()
                        }
                    )
                }
                if (queueActions != null && video.id != queueActions.currentVideoId) {
                    DropdownMenuItem(
                        text = { Text("Phát tiếp theo", color = colors.onSurface) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.PlaylistPlay,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            queueActions.onPlayNext(video)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Thêm vào hàng đợi", color = colors.onSurface) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.QueueMusic,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            queueActions.onAddToQueue(video)
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Chia sẻ", color = colors.onSurface) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        shareAction()
                    }
                )
                if (onRemove != null) {
                    DropdownMenuItem(
                        text = { Text(removeLabel, color = colors.onSurface) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRemove()
                        }
                    )
                }
            }
        }
    }

    if (compact) {
        // YouTube 21.44.528: watch_card_list_item_thumbnail_width = 128dp (điện thoại),
        // 188dp (sw600dp) và 196dp (landscape); compact_video_thumbnail_margin = 16dp.
        val configuration = LocalConfiguration.current
        val thumbnailWidth = when {
            configuration.screenWidthDp >= 600 &&
                configuration.screenWidthDp > configuration.screenHeightDp -> 196.dp
            configuration.screenWidthDp >= 600 -> 188.dp
            else -> 128.dp
        }

        Row(
            modifier = modifier
                .fillMaxWidth()
                .pressScale(interactionSource)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick
                )
                .testTag("video_card_${video.id}")
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Thumbnail(
                video = video,
                progressFraction = progressFraction,
                modifier = Modifier.width(thumbnailWidth),
                corner = 8.dp
            )

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row {
                    Text(
                        text = video.title,
                        color = colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 20.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    videoMenu()
                }
                Spacer(modifier = Modifier.height(2.dp))
                if (showSnippet) {
                    // Kết quả tìm kiếm của YouTube gộp kênh + lượt xem + thời gian
                    // vào một dòng, rồi mới đến đoạn mô tả.
                    Text(
                        text = listOf(video.channelTitle, video.viewCount, video.publishedTime)
                            .filter { it.isNotBlank() }
                            .joinToString(" • "),
                        color = colors.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (video.description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = video.description,
                            color = colors.onSurfaceVariant,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Text(
                        text = video.channelTitle,
                        color = colors.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOf(video.viewCount, video.publishedTime)
                            .filter { it.isNotBlank() }
                            .joinToString(" • "),
                        color = colors.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .pressScale(interactionSource)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick
                )
                .testTag("video_card_${video.id}")
        ) {
            Thumbnail(
                video = video,
                progressFraction = progressFraction,
                modifier = Modifier.fillMaxWidth(),
                corner = 12.dp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.Top
            ) {
                ChannelAvatar(
                    name = video.channelTitle,
                    size = 36.dp,
                    avatarUrl = video.channelAvatarUrl
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        color = colors.onSurface,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    // YouTube tách tên kênh và "lượt xem • thời gian" thành hai dòng.
                    Text(
                        text = video.channelTitle,
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOf(video.viewCount, video.publishedTime)
                            .filter { it.isNotBlank() }
                            .joinToString(" • "),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(modifier = Modifier.padding(top = 0.dp)) {
                    videoMenu()
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(
    video: VideoItem,
    progressFraction: Float,
    modifier: Modifier = Modifier,
    corner: androidx.compose.ui.unit.Dp = 12.dp
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(corner))
            .background(colors.surfaceContainerHighest)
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

        if (video.duration.isNotBlank() && video.duration != "--:--") {
            val isLive = video.duration.contains("TRỰC TIẾP", ignoreCase = true) ||
                video.duration.contains("LIVE", ignoreCase = true)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .background(
                        color = if (isLive) colors.primary else Color(0xE6000000),
                        shape = RoundedCornerShape(4.dp)
                    )
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = video.duration,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (progressFraction > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.White.copy(alpha = 0.4f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(colors.primary)
                )
            }
        }
    }
}
