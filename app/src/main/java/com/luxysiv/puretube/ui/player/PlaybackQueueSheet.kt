@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.luxysiv.puretube.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.player.RepeatMode

/**
 * "Hàng đợi" kiểu YouTube: video đang phát ở trên, các video sắp phát bên dưới.
 *
 * Hàng đợi chỉ nằm trong bộ nhớ (giống YouTube khi chưa đăng nhập) nên không
 * cần lưu Room. Người dùng có thể phát, xoá, đổi thứ tự, xáo trộn và lặp.
 */
@Composable
fun PlaybackQueueSheet(
    currentVideo: VideoItem?,
    queue: List<VideoItem>,
    mixVideos: List<VideoItem>,
    repeatMode: RepeatMode,
    onPlay: (Int) -> Unit,
    onPlayMixVideo: (VideoItem) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onShuffle: () -> Unit,
    onClear: () -> Unit,
    onCycleRepeat: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetColor = if (isSystemInDarkTheme()) {
        colorScheme.surfaceContainerHigh
    } else {
        colorScheme.surface
    }

    // "Danh sách kết hợp" nằm ngay sau hàng đợi người dùng, giống YouTube:
    // chỉ lấy các video sau video đang phát và bỏ video đã có trong hàng đợi.
    val currentMixIndex = mixVideos.indexOfFirst { it.id == currentVideo?.id }
    val mixAfterCurrent = if (currentMixIndex >= 0) {
        mixVideos.drop(currentMixIndex + 1)
    } else {
        mixVideos.filter { it.id != currentVideo?.id }
    }
    val queueIds = queue.mapTo(mutableSetOf()) { it.id }
    val upNextMix = mixAfterCurrent.filter { it.id !in queueIds }
    val nextCount = queue.size + upNextMix.size

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetColor
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hàng đợi",
                        color = colorScheme.onSurface,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (nextCount == 0) {
                            "Chưa có video nào đang chờ"
                        } else {
                            "$nextCount video tiếp theo"
                        },
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                IconButton(
                    onClick = onShuffle,
                    enabled = queue.size > 1,
                    modifier = Modifier.testTag("queue_shuffle_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "Xáo trộn hàng đợi",
                        tint = if (queue.size > 1) {
                            colorScheme.onSurface
                        } else {
                            colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        }
                    )
                }
                IconButton(
                    onClick = onCycleRepeat,
                    modifier = Modifier.testTag("queue_repeat_btn")
                ) {
                    Icon(
                        imageVector = if (repeatMode == RepeatMode.ONE) {
                            Icons.Default.RepeatOne
                        } else {
                            Icons.Default.Repeat
                        },
                        contentDescription = when (repeatMode) {
                            RepeatMode.OFF -> "Bật lặp tất cả"
                            RepeatMode.ALL -> "Bật lặp một video"
                            RepeatMode.ONE -> "Tắt lặp"
                        },
                        tint = if (repeatMode == RepeatMode.OFF) {
                            colorScheme.onSurface
                        } else {
                            colorScheme.primary
                        }
                    )
                }
                IconButton(
                    onClick = onClear,
                    enabled = queue.isNotEmpty(),
                    modifier = Modifier.testTag("queue_clear_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Xoá hàng đợi",
                        tint = if (queue.isNotEmpty()) {
                            colorScheme.onSurface
                        } else {
                            colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        }
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Đóng hàng đợi",
                        tint = colorScheme.onSurface
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
            ) {
                currentVideo?.let { video ->
                    item(key = "queue_current") {
                        Text(
                            text = "ĐANG PHÁT",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = 10.dp,
                                bottom = 6.dp
                            )
                        )
                        QueueRow(
                            video = video,
                            isCurrent = true,
                            canMoveUp = false,
                            canMoveDown = false,
                            onPlay = {},
                            onRemove = null,
                            onMoveUp = {},
                            onMoveDown = {}
                        )
                    }
                }

                item(key = "queue_next_header") {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = colorScheme.outlineVariant.copy(alpha = 0.6f)
                    )
                    Text(
                        text = "TIẾP THEO",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = 4.dp
                        )
                    )
                }

                if (queue.isEmpty() && upNextMix.isEmpty()) {
                    item(key = "queue_empty") {
                        Text(
                            text = "Dùng nút ⋮ trên thẻ video để thêm vào hàng đợi.",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }

                itemsIndexed(
                    items = queue,
                    key = { index, video -> "queue_${video.id}_$index" }
                ) { index, video ->
                    QueueRow(
                        video = video,
                        isCurrent = false,
                        canMoveUp = index > 0,
                        canMoveDown = index < queue.lastIndex,
                        onPlay = { onPlay(index) },
                        onRemove = { onRemove(index) },
                        onMoveUp = { onMove(index, index - 1) },
                        onMoveDown = { onMove(index, index + 1) }
                    )
                }

                if (upNextMix.isNotEmpty()) {
                    item(key = "queue_mix_header") {
                        Text(
                            text = "DANH SÁCH KẾT HỢP",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = 12.dp,
                                bottom = 4.dp
                            )
                        )
                    }
                    itemsIndexed(
                        items = upNextMix,
                        key = { index, video -> "queue_mix_${video.id}_$index" }
                    ) { _, video ->
                        QueueRow(
                            video = video,
                            isCurrent = false,
                            canMoveUp = false,
                            canMoveDown = false,
                            showActions = false,
                            onPlay = { onPlayMixVideo(video) },
                            onRemove = null,
                            onMoveUp = {},
                            onMoveDown = {}
                        )
                    }
                }

                item(key = "queue_bottom_spacer") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    video: VideoItem,
    isCurrent: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onPlay: () -> Unit,
    onRemove: (() -> Unit)?,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    showActions: Boolean = true
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val highlight = if (isCurrent) {
        colorScheme.primary.copy(alpha = 0.10f)
    } else {
        Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(highlight)
            .clickable(enabled = !isCurrent, onClick = onPlay)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(104.dp)
                .height(58.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colorScheme.surfaceContainerHighest)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(video.thumbnailUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            if (video.duration.isNotBlank() && video.duration != "--:--") {
                Text(
                    text = video.duration,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .background(Color(0xCC000000), RoundedCornerShape(3.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                color = if (isCurrent) colorScheme.primary else colorScheme.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (isCurrent) "Đang phát" else video.channelTitle,
                color = colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!isCurrent) {
            if (showActions) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = canMoveUp,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Chuyển lên",
                            tint = colorScheme.onSurfaceVariant.copy(
                                alpha = if (canMoveUp) 1f else 0.3f
                            ),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = canMoveDown,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Chuyển xuống",
                            tint = colorScheme.onSurfaceVariant.copy(
                                alpha = if (canMoveDown) 1f else 0.3f
                            ),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (onRemove != null) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Xoá khỏi hàng đợi",
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            } else {
                // Video trong "Danh sách kết hợp" chỉ để chọn phát, không
                // xoá/đổi thứ tự như hàng đợi người dùng.
                Spacer(modifier = Modifier.width(8.dp))
            }
        } else {
            Spacer(modifier = Modifier.width(8.dp))
        }
    }
}
