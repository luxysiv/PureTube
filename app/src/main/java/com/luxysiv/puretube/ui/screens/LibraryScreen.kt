package com.luxysiv.puretube.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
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
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.model.parseDurationSeconds
import com.luxysiv.puretube.ui.adaptive.WindowWidthClass
import com.luxysiv.puretube.ui.adaptive.rememberWindowWidthClass
import com.luxysiv.puretube.ui.adaptive.rememberWindowWidthDp
import com.luxysiv.puretube.ui.adaptive.videoGridColumnsForWidth
import com.luxysiv.puretube.ui.components.VideoCard
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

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
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val widthClass = rememberWindowWidthClass()
    val widthDp = rememberWindowWidthDp()
    val isCompact = widthClass == WindowWidthClass.Compact
    val columns = videoGridColumnsForWidth(widthDp)
    val horizontalPadding = if (isCompact) 16.dp else 24.dp

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    val tabs = listOf(
        Triple("Yêu thích", favorites.size, Icons.Default.Favorite),
        Triple("Lịch sử", history.size, Icons.Default.History),
        Triple("Xem sau", watchLater.size, Icons.Default.Bookmark)
    )

    val allItems = when (selectedTabIndex) {
        0 -> favorites
        1 -> history
        else -> watchLater
    }

    val filtered = remember(allItems, query) {
        val term = query.trim()
        if (term.isEmpty()) {
            allItems
        } else {
            allItems.filter {
                it.title.contains(term, ignoreCase = true) ||
                    it.channelTitle.contains(term, ignoreCase = true)
            }
        }
    }

    // Nhóm theo ngày thêm vào / xem gần nhất, giống YouTube.
    val grouped = remember(filtered, selectedTabIndex) {
        filtered.groupBy { entity ->
            val timestamp = when (selectedTabIndex) {
                0 -> entity.favoriteAddedAt
                1 -> entity.lastWatchedTimestamp
                else -> entity.watchLaterAddedAt
            }
            dayLabel(timestamp)
        }
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = "Xóa toàn bộ lịch sử xem?",
                    color = colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = "Lịch sử và tiến độ xem sẽ bị xóa. Video trong Yêu thích / Xem sau vẫn được giữ.",
                    color = colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = {
                    onClearHistory()
                    showClearHistoryDialog = false
                }) {
                    Text("Xóa hết")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Hủy", color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = horizontalPadding,
                    end = if (isCompact) 8.dp else horizontalPadding,
                    top = if (isCompact) 12.dp else 20.dp,
                    bottom = 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(if (isCompact) 40.dp else 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.VideoLibrary,
                    contentDescription = null,
                    tint = colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(if (isCompact) 22.dp else 26.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Thư viện",
                    color = colorScheme.onSurface,
                    style = if (isCompact) {
                        MaterialTheme.typography.headlineSmall
                    } else {
                        MaterialTheme.typography.headlineMedium
                    }
                )
                Text(
                    text = "${favorites.size + history.size + watchLater.size} video đã lưu trên thiết bị",
                    color = colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (selectedTabIndex == 1 && history.isNotEmpty()) {
                IconButton(
                    onClick = { showClearHistoryDialog = true },
                    modifier = Modifier.testTag("clear_history_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Xóa lịch sử",
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Tìm trong thư viện — căn giữa, giới hạn bề rộng trên màn hình lớn.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .testTag("library_search_field"),
                placeholder = {
                    Text(
                        text = "Tìm trong thư viện",
                        color = colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Xóa",
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedContainerColor = colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = colorScheme.surfaceContainerHigh,
                    cursorColor = colorScheme.primary,
                    focusedTextColor = colorScheme.onSurface,
                    unfocusedTextColor = colorScheme.onSurface
                ),
                shape = RoundedCornerShape(28.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        TabRow(
            selectedTabIndex = selectedTabIndex,
            containerColor = Color.Transparent,
            contentColor = colorScheme.primary,
            indicator = { tabPositions ->
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTabIndex]),
                    color = colorScheme.primary
                )
            }
        ) {
            tabs.forEachIndexed { index, (title, count, icon) ->
                val selected = selectedTabIndex == index
                Tab(
                    selected = selected,
                    onClick = { selectedTabIndex = index },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (selected) {
                                    colorScheme.primary
                                } else {
                                    colorScheme.onSurfaceVariant
                                }
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "$title ($count)",
                                color = if (selected) {
                                    colorScheme.onSurface
                                } else {
                                    colorScheme.onSurfaceVariant
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Medium
                                }
                            )
                        }
                    }
                )
            }
        }

        when {
            allItems.isEmpty() -> LibraryEmptyState(
                icon = tabs[selectedTabIndex].third,
                title = "Chưa có video trong mục ${tabs[selectedTabIndex].first}",
                subtitle = when (selectedTabIndex) {
                    0 -> "Bấm biểu tượng trái tim khi xem video để lưu vào đây."
                    1 -> "Các video bạn đã xem sẽ xuất hiện ở đây kèm tiến độ."
                    else -> "Bấm biểu tượng dấu trang để xem lại sau."
                },
                modifier = Modifier.weight(1f)
            )

            filtered.isEmpty() -> LibraryEmptyState(
                icon = Icons.Default.Search,
                title = "Không tìm thấy video",
                subtitle = "Thử từ khóa khác trong thư viện.",
                modifier = Modifier.weight(1f)
            )

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = 12.dp,
                        bottom = 32.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    grouped.forEach { (label, entities) ->
                        item(
                            key = "header_$label",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            Text(
                                text = label,
                                color = colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                            )
                        }

                        items(
                            count = entities.size,
                            key = { index -> "video_${entities[index].videoId}" }
                        ) { index ->
                            val entity = entities[index]
                            val videoItem = entity.toVideoItem()
                            val duration = parseDurationSeconds(entity.duration)
                            val progress = if (duration > 0) {
                                (entity.watchProgressSeconds.toFloat() / duration)
                                    .coerceIn(0f, 1f)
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
                                compact = isCompact,
                                onRemove = if (selectedTabIndex == 1) {
                                    { onRemoveHistory(entity.videoId) }
                                } else {
                                    null
                                },
                                progressFraction = if (selectedTabIndex == 1) progress else 0f
                            )
                        }
                    }

                    if (selectedTabIndex == 1) {
                        item(
                            key = "clear_history_action",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            TextButton(
                                onClick = { showClearHistoryDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Xóa toàn bộ lịch sử xem",
                                    color = colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium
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
private fun LibraryEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(36.dp)
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = title,
                color = colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
        }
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
