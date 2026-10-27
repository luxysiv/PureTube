package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.database.VideoEntity
import com.example.data.model.VideoItem
import com.example.data.model.parseDurationSeconds
import com.example.ui.components.VideoCard
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.PureBlack
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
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
        filtered
            .groupBy { entity ->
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
            title = {
                Text(
                    "Xóa toàn bộ lịch sử xem?",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "Lịch sử và tiến độ xem sẽ bị xóa. Video trong Yêu thích / Xem sau vẫn được giữ.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearHistory()
                        showClearHistoryDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary)
                ) {
                    Text("Xóa hết")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Hủy", color = TextSecondary)
                }
            },
            containerColor = SurfaceCard
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PureBlack)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.VideoLibrary,
                contentDescription = null,
                tint = CrimsonPrimary,
                modifier = Modifier.size(25.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Thư viện",
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )

            if (selectedTabIndex == 1 && history.isNotEmpty()) {
                IconButton(
                    onClick = { showClearHistoryDialog = true },
                    modifier = Modifier.testTag("clear_history_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Xóa lịch sử",
                        tint = TextSecondary
                    )
                }
            }
        }

        // Tìm trong thư viện
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 2.dp)
                .testTag("library_search_field"),
            placeholder = {
                Text("Tìm trong thư viện", color = TextMuted, fontSize = 13.sp)
            },
            singleLine = true,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Xóa",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CrimsonPrimary,
                unfocusedBorderColor = SurfaceBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedContainerColor = SurfaceCard,
                unfocusedContainerColor = SurfaceCard
            ),
            shape = RoundedCornerShape(14.dp)
        )

        Spacer(modifier = Modifier.height(6.dp))

        TabRow(
            selectedTabIndex = selectedTabIndex,
            containerColor = SurfaceCard,
            contentColor = CrimsonPrimary,
            indicator = { tabPositions ->
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTabIndex]),
                    color = CrimsonPrimary
                )
            }
        ) {
            tabs.forEachIndexed { index, (title, count, icon) ->
                Tab(
                    selected = selectedTabIndex == index,
                    onClick = { selectedTabIndex = index },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = if (selectedTabIndex == index) {
                                    CrimsonPrimary
                                } else {
                                    TextMuted
                                }
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "$title ($count)",
                                color = if (selectedTabIndex == index) {
                                    TextPrimary
                                } else {
                                    TextSecondary
                                },
                                fontWeight = if (selectedTabIndex == index) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Normal
                                },
                                fontSize = 12.sp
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
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    grouped.forEach { (label, entities) ->
                        item(key = "header_$label") {
                            Text(
                                text = label,
                                color = TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                            )
                        }

                        items(entities.size, key = { index ->
                            "video_${entities[index].videoId}"
                        }) { index ->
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
                                compact = true,
                                onRemove = if (selectedTabIndex == 1) {
                                    { onRemoveHistory(entity.videoId) }
                                } else {
                                    null
                                },
                                progressFraction = if (selectedTabIndex == 1) progress else 0f
                            )
                        }
                    }

                    // Xóa từng video khỏi lịch sử nằm trong menu của thẻ;
                    // nút xóa nhanh cho tab Lịch sử:
                    if (selectedTabIndex == 1) {
                        item {
                            TextButton(
                                onClick = { showClearHistoryDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "Xóa toàn bộ lịch sử xem",
                                    color = CrimsonPrimary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(80.dp))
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
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(70.dp)
                    .clip(CircleShape)
                    .background(SurfaceCard),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = TextSecondary,
                fontSize = 12.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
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
