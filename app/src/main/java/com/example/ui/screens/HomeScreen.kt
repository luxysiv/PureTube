package com.example.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.database.VideoEntity
import com.example.data.model.VideoCategory
import com.example.data.model.VideoItem
import com.example.data.model.parseDurationSeconds
import com.example.ui.adaptive.WindowWidthClass
import com.example.ui.adaptive.rememberWindowWidthClass
import com.example.ui.adaptive.rememberWindowWidthDp
import com.example.ui.adaptive.videoGridColumnsForWidth
import com.example.ui.components.BrandMark
import com.example.ui.components.VideoCard

@Composable
fun HomeScreen(
    trendingVideos: List<VideoItem>,
    history: List<VideoEntity>,
    selectedCategory: VideoCategory,
    isLoading: Boolean,
    onSelectCategory: (VideoCategory) -> Unit,
    onVideoClick: (VideoItem) -> Unit,
    onSearchClick: () -> Unit,
    onPasteFromClipboard: (String?) -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    onRefresh: () -> Unit,
    isOnline: Boolean = true,
    favoriteIds: Set<String> = emptySet(),
    watchLaterIds: Set<String> = emptySet(),
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    val colorScheme = MaterialTheme.colorScheme
    val widthClass = rememberWindowWidthClass()
    val widthDp = rememberWindowWidthDp()
    val isCompact = widthClass == WindowWidthClass.Compact
    val columns = videoGridColumnsForWidth(widthDp)
    val horizontalPadding = if (isCompact) 16.dp else 24.dp

    var showPasteDialog by remember { mutableStateOf(false) }
    var pastedInput by remember { mutableStateOf("") }

    val historyById = remember(history) { history.associateBy { it.videoId } }

    fun progressFor(video: VideoItem): Float {
        val entity = historyById[video.id] ?: return 0f
        val total = parseDurationSeconds(entity.duration)
        if (total <= 0) return 0f
        return (entity.watchProgressSeconds.toFloat() / total).coerceIn(0f, 1f)
    }

    val continueWatching = remember(history) {
        history.filter { entity ->
            val total = parseDurationSeconds(entity.duration)
            total > 0 &&
                entity.watchProgressSeconds > 10 &&
                entity.watchProgressSeconds < total * 0.95
        }.take(12)
    }

    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = colorScheme.surfaceContainerHigh,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddLink,
                            contentDescription = null,
                            tint = colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Dán liên kết YouTube",
                        color = colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Dán liên kết YouTube hoặc Shorts để xem ngay. Nội dung khác sẽ được tìm kiếm.",
                        color = colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    OutlinedTextField(
                        value = pastedInput,
                        onValueChange = { pastedInput = it },
                        placeholder = {
                            Text(
                                text = "https://www.youtube.com/watch?v=...",
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("paste_url_input"),
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colorScheme.primary,
                            unfocusedBorderColor = colorScheme.outlineVariant,
                            focusedContainerColor = colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = colorScheme.surfaceContainerLow,
                            focusedTextColor = colorScheme.onSurface,
                            unfocusedTextColor = colorScheme.onSurface
                        ),
                        trailingIcon = {
                            IconButton(onClick = {
                                val clip = clipboardManager.getText()?.text
                                if (!clip.isNullOrBlank()) pastedInput = clip
                            }) {
                                Icon(
                                    imageVector = Icons.Default.ContentPaste,
                                    contentDescription = "Dán từ clipboard",
                                    tint = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (pastedInput.isNotBlank()) {
                        onPasteFromClipboard(pastedInput)
                        showPasteDialog = false
                        pastedInput = ""
                    }
                }) {
                    Text("Xem ngay", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) {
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
        HomeHeader(
            compact = isCompact,
            selectedCategory = selectedCategory,
            onSelectCategory = onSelectCategory,
            onSearchClick = onSearchClick,
            onPasteClick = { showPasteDialog = true },
            onRefresh = onRefresh
        )

        if (!isOnline && !isLoading) {
            OfflineBanner(onRetry = onRefresh)
        }

        when {
            isLoading && trendingVideos.isEmpty() -> SkeletonGrid(
                columns = columns,
                horizontalPadding = horizontalPadding,
                modifier = Modifier.weight(1f)
            )

            trendingVideos.isEmpty() -> EmptyFeed(
                onRetry = onRefresh,
                modifier = Modifier.weight(1f)
            )

            else -> {
                val featuredVideo = if (selectedCategory == VideoCategory.ALL) {
                    trendingVideos.firstOrNull()
                } else {
                    null
                }
                val feedList = if (featuredVideo != null) {
                    trendingVideos.drop(1)
                } else {
                    trendingVideos
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = 8.dp,
                        bottom = 32.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    if (selectedCategory == VideoCategory.ALL && continueWatching.isNotEmpty()) {
                        item(
                            key = "section_continue",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            ContinueWatchingSection(
                                items = continueWatching,
                                wide = !isCompact,
                                onClick = { onVideoClick(it.toVideoItem()) }
                            )
                        }
                    }

                    if (featuredVideo != null) {
                        item(
                            key = "section_featured",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            FeaturedHeroCard(
                                video = featuredVideo,
                                progressFraction = progressFor(featuredVideo),
                                wide = !isCompact,
                                onClick = { onVideoClick(featuredVideo) }
                            )
                        }
                    }

                    items(
                        count = feedList.size,
                        key = { index -> feedList[index].id }
                    ) { index ->
                        val video = feedList[index]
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
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(
    compact: Boolean,
    selectedCategory: VideoCategory,
    onSelectCategory: (VideoCategory) -> Unit,
    onSearchClick: () -> Unit,
    onPasteClick: () -> Unit,
    onRefresh: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    Column(modifier = Modifier.fillMaxWidth()) {
        if (compact) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrandMark(
                    modifier = Modifier.weight(1f),
                    showTagline = true,
                    onClick = onRefresh
                )
                FilledTonalIconButton(
                    onClick = onPasteClick,
                    modifier = Modifier.testTag("home_paste_url_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.AddLink,
                        contentDescription = "Dán liên kết"
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("home_refresh_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Làm mới",
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            }

            SearchPill(
                onClick = onSearchClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BrandMark(
                    modifier = Modifier.widthIn(min = 210.dp),
                    showTagline = true,
                    onClick = onRefresh
                )
                SearchPill(
                    onClick = onSearchClick,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalIconButton(
                    onClick = onPasteClick,
                    modifier = Modifier.testTag("home_paste_url_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.AddLink,
                        contentDescription = "Dán liên kết"
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("home_refresh_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Làm mới",
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = if (compact) 16.dp else 24.dp,
                end = if (compact) 16.dp else 24.dp,
                top = 4.dp,
                bottom = 4.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(count = VideoCategory.entries.size, key = { index -> VideoCategory.entries[index].name }) { index ->
                val category = VideoCategory.entries[index]
                val selected = category == selectedCategory
                FilterChip(
                    selected = selected,
                    onClick = { onSelectCategory(category) },
                    label = {
                        Text(
                            text = category.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = colorScheme.surfaceContainerLow,
                        labelColor = colorScheme.onSurfaceVariant,
                        selectedContainerColor = colorScheme.secondaryContainer,
                        selectedLabelColor = colorScheme.onSecondaryContainer
                    ),
                    shape = CircleShape
                )
            }
        }
    }
}

@Composable
private fun SearchPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("home_search_pill"),
        color = colorScheme.surfaceContainerHigh,
        shape = CircleShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Tìm kiếm trên YouTube",
                color = colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun OfflineBanner(onRetry: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.tertiaryContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = null,
                tint = colorScheme.onTertiaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Ngoại tuyến • đang dùng danh sách dự phòng",
                color = colorScheme.onTertiaryContainer,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRetry) {
                Text(
                    text = "Thử lại",
                    color = colorScheme.onTertiaryContainer,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingSection(
    items: List<VideoEntity>,
    wide: Boolean,
    onClick: (VideoEntity) -> Unit
) {
    Column {
        SectionTitle(
            title = "Tiếp tục xem",
            subtitle = "${items.size} video đang xem dở"
        )
        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(count = items.size, key = { index -> items[index].videoId }) { index ->
                val entity = items[index]
                ContinueWatchingCard(
                    entity = entity,
                    width = if (wide) 232.dp else 188.dp,
                    onClick = { onClick(entity) }
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleLarge
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    entity: VideoEntity,
    width: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val total = parseDurationSeconds(entity.duration)
    val fraction = if (total > 0) {
        (entity.watchProgressSeconds.toFloat() / total).coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(
        modifier = Modifier
            .width(width)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(18.dp))
                .background(colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(entity.thumbnailUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = entity.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Color.White.copy(alpha = 0.35f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(4.dp)
                        .background(colorScheme.primary)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = entity.title,
            color = colorScheme.onSurface,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = entity.channelTitle,
            color = colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EmptyFeed(onRetry: () -> Unit, modifier: Modifier = Modifier) {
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
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CloudOff,
                    contentDescription = null,
                    tint = colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Không tải được video",
                color = colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Kiểm tra kết nối mạng rồi thử lại.",
                color = colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(onClick = onRetry) {
                Text("Thử lại", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SkeletonGrid(
    columns: Int,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeleton_alpha"
    )

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = horizontalPadding,
            end = horizontalPadding,
            top = 12.dp,
            bottom = 32.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        items(count = columns * 3) {
            Column(modifier = Modifier.alpha(alpha)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colorScheme.surfaceContainerHigh)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(colorScheme.surfaceContainerHigh)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.5f)
                        .height(11.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(colorScheme.surfaceContainerHigh)
                )
            }
        }
    }
}

@Composable
fun FeaturedHeroCard(
    video: VideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progressFraction: Float = 0f,
    wide: Boolean = false
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
            .testTag("featured_hero_card"),
        color = colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(28.dp)
    ) {
        if (wide) {
            Row(modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1.15f)
                        .fillMaxHeight()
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
                                Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.Transparent,
                                        colorScheme.surfaceContainerLow.copy(alpha = 0.65f)
                                    )
                                )
                            )
                    )
                    FeaturedBadge(modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp))
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(28.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = video.title,
                        color = colorScheme.onSurface,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = listOf(video.channelTitle, video.viewCount, video.publishedTime)
                            .filter { it.isNotBlank() }
                            .joinToString(" • "),
                        color = colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (progressFraction > 0f) {
                        Spacer(modifier = Modifier.height(16.dp))
                        ProgressBar(
                            fraction = progressFraction,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = onClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Phát ngay", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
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
                                    Color(0x66000000),
                                    Color(0xEE000000)
                                )
                            )
                        )
                )

                FeaturedBadge(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp)
                )

                if (progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(Color.White.copy(alpha = 0.3f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                                .height(4.dp)
                                .background(colorScheme.primary)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomStart)
                        .padding(18.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = video.title,
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = listOf(video.channelTitle, video.viewCount)
                                .filter { it.isNotBlank() }
                                .joinToString(" • "),
                            color = Color.White.copy(alpha = 0.78f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Phát ngay",
                            tint = colorScheme.onPrimary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedBadge(modifier: Modifier = Modifier) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        color = colorScheme.primaryContainer,
        shape = CircleShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = colorScheme.onPrimaryContainer,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "NỔI BẬT",
                color = colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(colorScheme.surfaceVariant)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colorScheme.primary)
        )
    }
}
