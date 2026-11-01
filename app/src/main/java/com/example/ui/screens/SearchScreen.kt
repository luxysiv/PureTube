package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.VideoItem
import com.example.ui.adaptive.WindowWidthClass
import com.example.ui.adaptive.rememberWindowWidthClass
import com.example.ui.adaptive.rememberWindowWidthDp
import com.example.ui.adaptive.videoGridColumnsForWidth
import com.example.ui.components.VideoCard
import kotlinx.coroutines.delay

private enum class SearchSort(val label: String) {
    RELEVANCE("Liên quan"),
    NEWEST("Mới nhất"),
    VIEWS("Lượt xem")
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SearchScreen(
    searchQuery: String,
    searchResults: List<VideoItem>,
    isSearching: Boolean,
    isShowingResults: Boolean,
    searchError: Boolean,
    suggestions: List<String>,
    recentSearches: List<String>,
    popularSearches: List<String>,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onRemoveHistory: (String) -> Unit,
    onVideoClick: (VideoItem) -> Unit,
    onPasteFromClipboard: (String?) -> Unit,
    onClearResults: () -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    favoriteIds: Set<String> = emptySet(),
    watchLaterIds: Set<String> = emptySet(),
    autoFocus: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    val widthClass = rememberWindowWidthClass()
    val widthDp = rememberWindowWidthDp()
    val isCompact = widthClass == WindowWidthClass.Compact
    val columns = videoGridColumnsForWidth(widthDp)
    val horizontalPadding = if (isCompact) 16.dp else 24.dp

    var sort by remember { mutableIntStateOf(0) }

    // Tự focus ô tìm kiếm khi mở tab, giống YouTube.
    LaunchedEffect(Unit) {
        if (autoFocus) {
            delay(150)
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    // Back: thoát kết quả/gợi ý trước khi rời tab.
    BackHandler(enabled = searchQuery.isNotEmpty() || isShowingResults) {
        onClearResults()
        focusManager.clearFocus()
    }

    val submitSearch: (String) -> Unit = { query ->
        focusManager.clearFocus()
        keyboardController?.hide()
        onSearchSubmit(query)
    }

    // Nhập bằng giọng nói (RecognizerIntent của hệ thống).
    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val text = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!text.isNullOrEmpty()) {
                onQueryChange(text)
                submitSearch(text)
            }
        }
    }

    fun launchVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Nói nội dung bạn muốn tìm")
        }
        runCatching { voiceLauncher.launch(intent) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .imePadding()
    ) {
        // Ô tìm kiếm — dạng viên thuốc Material You, căn giữa trên màn hình lớn.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 900.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .testTag("search_text_field"),
                    placeholder = {
                        Text(
                            text = "Tìm video hoặc dán link...",
                            color = colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        if (searchQuery.isNotBlank()) submitSearch(searchQuery)
                    }),
                    leadingIcon = {
                        IconButton(
                            onClick = {
                                if (searchQuery.isNotBlank()) submitSearch(searchQuery)
                            },
                            enabled = searchQuery.isNotBlank()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Tìm kiếm",
                                tint = colorScheme.primary
                            )
                        }
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = {
                                    onQueryChange("")
                                    runCatching { focusRequester.requestFocus() }
                                }) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Xóa",
                                        tint = colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                IconButton(onClick = {
                                    val clip = clipboardManager.getText()?.text
                                    if (!clip.isNullOrBlank()) {
                                        onQueryChange(clip)
                                        submitSearch(clip)
                                    }
                                }) {
                                    Icon(
                                        imageVector = Icons.Default.ContentPaste,
                                        contentDescription = "Dán link",
                                        tint = colorScheme.onSurfaceVariant
                                    )
                                }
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

                Spacer(modifier = Modifier.width(8.dp))

                FilledTonalIconButton(
                    onClick = { launchVoiceSearch() },
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("search_mic_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Tìm bằng giọng nói"
                    )
                }
            }
        }

        when {
            isSearching -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = colorScheme.primary)
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Đang tìm kiếm...",
                            color = colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            searchQuery.isBlank() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = 820.dp)
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        item {
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp))
                                    .clickable {
                                        val clip = clipboardManager.getText()?.text
                                        onPasteFromClipboard(clip)
                                    }
                                    .testTag("search_quick_paste_card"),
                                color = colorScheme.primaryContainer,
                                shape = RoundedCornerShape(24.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(CircleShape)
                                            .background(colorScheme.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            tint = colorScheme.onPrimary
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Dán link từ bộ nhớ tạm",
                                            color = colorScheme.onPrimaryContainer,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Link YouTube phát ngay, nội dung khác sẽ tìm kiếm",
                                            color = colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }

                        if (recentSearches.isNotEmpty()) {
                            item {
                                SectionHeader(
                                    icon = Icons.Default.History,
                                    title = "Tìm kiếm gần đây",
                                    tint = colorScheme.onSurfaceVariant
                                ) {
                                    TextButton(onClick = onClearRecentSearches) {
                                        Text(
                                            text = "Xoá tất cả",
                                            color = colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }
                            }
                            items(count = recentSearches.size, key = { index -> "recent_${recentSearches[index]}" }) { index ->
                                val search = recentSearches[index]
                                SuggestionRow(
                                    text = search,
                                    icon = Icons.Default.History,
                                    onClick = {
                                        onQueryChange(search)
                                        submitSearch(search)
                                    },
                                    trailing = {
                                        IconButton(
                                            onClick = { onRemoveHistory(search) },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Clear,
                                                contentDescription = "Xoá khỏi lịch sử",
                                                tint = colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                )
                            }
                        }

                        if (popularSearches.isNotEmpty()) {
                            item {
                                SectionHeader(
                                    icon = Icons.AutoMirrored.Filled.TrendingUp,
                                    title = "Gợi ý từ kênh đang xem",
                                    tint = colorScheme.primary
                                )
                            }
                            items(count = popularSearches.size, key = { index -> "popular_${popularSearches[index]}" }) { index ->
                                val suggestion = popularSearches[index]
                                SuggestionRow(
                                    text = suggestion,
                                    icon = Icons.Default.Search,
                                    onClick = {
                                        onQueryChange(suggestion)
                                        submitSearch(suggestion)
                                    }
                                )
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(32.dp))
                        }
                    }
                }
            }

            !isShowingResults -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .widthIn(max = 820.dp)
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding)
                    ) {
                        if (suggestions.isEmpty()) {
                            item {
                                SuggestionRow(
                                    text = "Tìm \"$searchQuery\"",
                                    icon = Icons.Default.Search,
                                    highlighted = searchQuery,
                                    onClick = { submitSearch(searchQuery) }
                                )
                            }
                        } else {
                            items(count = suggestions.size, key = { index -> "suggestion_${suggestions[index]}" }) { index ->
                                SuggestionRow(
                                    text = suggestions[index],
                                    icon = Icons.Default.Search,
                                    highlighted = searchQuery,
                                    onClick = {
                                        onQueryChange(suggestions[index])
                                        submitSearch(suggestions[index])
                                    }
                                )
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(32.dp))
                        }
                    }
                }
            }

            else -> {
                val sortedResults = remember(searchResults, sort) {
                    when (sort) {
                        1 -> searchResults.sortedBy { parseAgeHours(it.publishedTime) }
                        2 -> searchResults.sortedByDescending { parseViewCount(it.viewCount) }
                        else -> searchResults
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = 4.dp,
                        bottom = 32.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item(
                        key = "search_results_header",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        Column {
                            Text(
                                text = "Kết quả cho \"$searchQuery\"",
                                color = colorScheme.onSurface,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${sortedResults.size} video • Sắp xếp theo",
                                color = colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SearchSort.entries.forEachIndexed { index, option ->
                                    val selected = sort == index
                                    FilterChip(
                                        selected = selected,
                                        onClick = { sort = index },
                                        label = {
                                            Text(
                                                text = option.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) {
                                                    FontWeight.Bold
                                                } else {
                                                    FontWeight.Normal
                                                }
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

                    if (searchError && searchResults.isEmpty()) {
                        item(
                            key = "search_error",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            SearchErrorState(onRetry = { submitSearch(searchQuery) })
                        }
                    } else if (searchResults.isEmpty()) {
                        item(
                            key = "search_empty",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            EmptySearchState()
                        }
                    }

                    items(
                        count = sortedResults.size,
                        key = { index -> sortedResults[index].id }
                    ) { index ->
                        val video = sortedResults[index]
                        VideoCard(
                            video = video,
                            onClick = { onVideoClick(video) },
                            onToggleFavorite = { onToggleFavorite(video) },
                            onToggleWatchLater = { onToggleWatchLater(video) },
                            isFavorite = favoriteIds.contains(video.id),
                            isWatchLater = watchLaterIds.contains(video.id),
                            compact = isCompact
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySearchState() {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 32.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Không tìm thấy video nào",
            color = colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Thử từ khóa khác hoặc kiểm tra kết nối mạng",
            color = colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SearchErrorState(onRetry: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 32.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(colorScheme.tertiaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = null,
                tint = colorScheme.onTertiaryContainer,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Không kết nối được YouTube",
            color = colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Kiểm tra mạng rồi thử lại.",
            color = colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.height(18.dp))
        Button(onClick = onRetry) {
            Text("Thử lại", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String,
    tint: Color,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = title,
            color = tint,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

/** Một dòng gợi ý dạng chữ, đúng kiểu danh sách gợi ý của YouTube. */
@Composable
private fun SuggestionRow(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    highlighted: String = "",
    trailing: (@Composable () -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = highlightMatch(text, highlighted, colorScheme.primary),
            color = colorScheme.onSurface,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

/** In đậm + tô màu phần khớp với từ khóa (giống autocomplete của YouTube). */
private fun highlightMatch(text: String, query: String, accent: Color): AnnotatedString {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return AnnotatedString(text)

    val start = text.indexOf(trimmed, ignoreCase = true)
    if (start < 0) return AnnotatedString(text)

    return buildAnnotatedString {
        append(text)
        addStyle(
            SpanStyle(fontWeight = FontWeight.Bold, color = accent),
            start,
            start + trimmed.length
        )
    }
}

private fun parseViewCount(raw: String): Long {
    val text = raw.lowercase()
    val number = Regex("([0-9]+(?:[.,][0-9]+)?)").find(text)
        ?.groupValues
        ?.getOrNull(1)
        ?: return 0L
    val base = number.replace(',', '.').toDoubleOrNull() ?: return 0L
    val multiplier = when {
        // "tỷ" / "billion": dữ liệu YouTube tiếng Việt dùng "tỷ".
        text.contains("tỷ") || text.contains("ty") || text.contains("billion") ||
            text.endsWith("b") -> 1_000_000_000.0
        text.contains("triệu") || text.contains("tr") || text.contains("million") ||
            text.contains("m ") || text.endsWith("m") -> 1_000_000.0
        text.contains("nghìn") || text.contains("thousand") || text.contains("k") ||
            text.contains("n ") || text.endsWith("n") -> 1_000.0
        else -> 1.0
    }
    return (base * multiplier).toLong()
}

private fun parseAgeHours(raw: String): Long {
    val text = raw.lowercase()
    val value = Regex("([0-9]+)").find(text)
        ?.groupValues
        ?.getOrNull(1)
        ?.toLongOrNull()
        ?: return Long.MAX_VALUE / 4

    return when {
        text.contains("giây") || text.contains("second") -> value / 3600
        text.contains("phút") || text.contains("minute") -> value / 60
        text.contains("giờ") || text.contains("hour") -> value
        text.contains("ngày") || text.contains("day") -> value * 24
        text.contains("tuần") || text.contains("week") -> value * 24 * 7
        text.contains("tháng") || text.contains("month") -> value * 24 * 30
        text.contains("năm") || text.contains("year") -> value * 24 * 365
        else -> Long.MAX_VALUE / 4
    }
}
