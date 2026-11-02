package com.luxysiv.puretube.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.model.parseDurationSeconds
import com.luxysiv.puretube.ui.components.VideoCard
import com.luxysiv.puretube.ui.components.YouTubeChip
import com.luxysiv.puretube.ui.theme.YouTubeRed
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Màn hình "Bạn" kiểu YouTube: hồ sơ, các chip bộ sưu tập và danh sách video
 * dạng hàng ngang. Cài đặt được mở từ biểu tượng bánh răng.
 */
@Composable
fun LibraryScreen(
    favorites: List<VideoEntity>,
    history: List<VideoEntity>,
    watchLater: List<VideoEntity>,
    onVideoClick: (VideoItem) -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    onClearHistory: () -> Unit,
    onRemoveHistory: (String) -> Unit,
    onOpenSettings: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    val tabs = listOf(
        Triple("Lịch sử", history, Icons.Default.History),
        Triple("Video đã thích", favorites, Icons.Default.FavoriteBorder),
        Triple("Xem sau", watchLater, Icons.Default.BookmarkBorder)
    )
    val allItems = tabs[selectedTabIndex].second
    val grouped = remember(allItems, selectedTabIndex) {
        allItems.groupBy { entity ->
            val timestamp = when (selectedTabIndex) {
                0 -> entity.lastWatchedTimestamp
                1 -> entity.favoriteAddedAt
                else -> entity.watchLaterAddedAt
            }
            dayLabel(timestamp)
        }
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = colors.surfaceContainerHigh,
            title = {
                Text(
                    text = "Xóa toàn bộ lịch sử xem?",
                    color = colors.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = "Lịch sử và tiến độ xem sẽ bị xóa. Video trong Yêu thích / Xem sau vẫn được giữ.",
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearHistory()
                        showClearHistoryDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.tertiary,
                        contentColor = Color.White
                    )
                ) {
                    Text("Xóa hết")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Hủy", color = colors.onSurfaceVariant)
                }
            }
        )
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
                text = "Bạn",
                color = colors.onSurface,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (selectedTabIndex == 0 && history.isNotEmpty()) {
                IconButton(
                    onClick = { showClearHistoryDialog = true },
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("clear_history_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteSweep,
                        contentDescription = "Xóa lịch sử",
                        tint = colors.onSurface,
                        modifier = Modifier.size(23.dp)
                    )
                }
            }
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
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Cài đặt",
                    tint = colors.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item(key = "profile") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(YouTubeRed),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "P",
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                            fontSize = 28.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PureTube",
                            color = colors.onSurface,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "@puretube • Kênh của bạn",
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { },
                        color = colors.surfaceContainerHigh,
                        shape = CircleShape
                    ) {
                        Text(
                            text = "Xem kênh",
                            color = colors.onSurface,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            item(key = "collection_chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tabs.forEachIndexed { index, tab ->
                        YouTubeChip(
                            text = tab.first,
                            selected = selectedTabIndex == index,
                            onClick = { selectedTabIndex = index }
                        )
                    }
                }
            }

            if (allItems.isEmpty()) {
                item(key = "empty_collection") {
                    YouEmptyState(
                        icon = tabs[selectedTabIndex].third,
                        title = when (selectedTabIndex) {
                            0 -> "Chưa có lịch sử xem"
                            1 -> "Chưa có video yêu thích"
                            else -> "Chưa có video xem sau"
                        },
                        subtitle = when (selectedTabIndex) {
                            0 -> "Video bạn xem sẽ xuất hiện ở đây cùng tiến độ."
                            1 -> "Bấm Thích khi xem video để lưu vào đây."
                            else -> "Bấm Xem sau khi xem video để lưu lại."
                        }
                    )
                }
            } else {
                grouped.forEach { (label, entities) ->
                    item(key = "day_header_$label") {
                        Text(
                            text = label,
                            color = colors.onSurface,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
                        )
                    }

                    items(
                        count = entities.size,
                        key = { index ->
                            "you_${selectedTabIndex}_${entities[index].videoId}"
                        }
                    ) { index ->
                        val entity = entities[index]
                        val videoItem = entity.toVideoItem()
                        val duration = parseDurationSeconds(entity.duration)
                        val progress = if (duration > 0) {
                            (entity.watchProgressSeconds.toFloat() / duration).coerceIn(0f, 1f)
                        } else {
                            0f
                        }

                        VideoCard(
                            video = videoItem,
                            onClick = { onVideoClick(videoItem) },
                            onToggleFavorite = { onToggleFavorite(videoItem) },
                            onToggleWatchLater = { onToggleWatchLater(videoItem) },
                            isFavorite = entity.isFavorite,
                            isWatchLater = entity.isWatchLater,
                            compact = true,
                            onRemove = if (selectedTabIndex == 0) {
                                { onRemoveHistory(entity.videoId) }
                            } else {
                                null
                            },
                            progressFraction = if (selectedTabIndex == 0) progress else 0f,
                            modifier = Modifier
                                .animateItem()
                                .padding(horizontal = 16.dp)
                        )
                    }
                }

                if (selectedTabIndex == 0) {
                    item(key = "clear_history_action") {
                        TextButton(
                            onClick = { showClearHistoryDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Xóa toàn bộ lịch sử xem",
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YouEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(colors.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            color = colors.onSurface,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
    }
}

/** "Hôm nay" / "Hôm qua" / "dd/MM/yyyy" cho timestamp. */
internal fun dayLabel(timestamp: Long): String {
    if (timestamp <= 0L) return "Trước đó"

    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = timestamp }

    val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    if (sameYear && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)) {
        return "Hôm nay"
    }

    val yesterday = (now.clone() as Calendar).apply {
        add(Calendar.DAY_OF_YEAR, -1)
    }
    if (sameYear && yesterday.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        yesterday.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    ) {
        return "Hôm qua"
    }

    return SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(then.time)
}
