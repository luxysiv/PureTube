package com.luxysiv.puretube.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.ui.components.VideoCard
import com.luxysiv.puretube.ui.components.YouTubeChip
import com.luxysiv.puretube.ui.components.youtubeChipContainerColor
import com.luxysiv.puretube.ui.theme.YouTubeRed
import kotlinx.coroutines.delay

private enum class SearchSort(val label: String) {
    RELEVANCE("Liên quan"),
    NEWEST("Mới nhất"),
    VIEWS("Lượt xem")
}

private enum class SearchViewState {
    LOADING,
    IDLE,
    SUGGESTIONS,
    RESULTS
}

/**
 * Trang tìm kiếm toàn màn hình giống YouTube: nút back, ô tìm bo nhẹ, mic,
 * gợi ý và danh sách kết quả dạng hàng ngang.
 */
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
    onClearResults: () -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    favoriteIds: Set<String> = emptySet(),
    watchLaterIds: Set<String> = emptySet(),
    watchedIds: Set<String> = emptySet(),
    watchProgress: Map<String, Float> = emptyMap(),
    autoFocus: Boolean = true,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    var sort by remember { mutableIntStateOf(0) }

    // Chỉ tự bật bàn phím khi thực sự mở màn tìm kiếm. Khi trình phát đang mở
    // (autoFocus = false) hoặc đang xem kết quả, bỏ focus để IME không tự hiện
    // lại sau khi vào toàn màn hình / xoay màn hình.
    LaunchedEffect(autoFocus) {
        if (autoFocus && !isShowingResults) {
            delay(150)
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        } else {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    BackHandler(enabled = searchQuery.isNotEmpty() || isShowingResults) {
        onClearResults()
        focusManager.clearFocus()
    }

    val submitSearch: (String) -> Unit = { query ->
        focusManager.clearFocus()
        keyboardController?.hide()
        onSearchSubmit(query)
    }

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
            .background(colors.background)
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Quay lại",
                    tint = colors.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }

            // Ô tìm kiếm bo tròn hoàn toàn, nền xám nhạt giống YouTube.
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(youtubeChipContainerColor())
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )

                Spacer(modifier = Modifier.width(8.dp))

                BasicTextField(
                    value = searchQuery,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .testTag("search_text_field"),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.tertiary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        if (searchQuery.isNotBlank()) submitSearch(searchQuery)
                    }),
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Tìm kiếm",
                                    color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                            innerTextField()
                        }
                    }
                )

                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            onQueryChange("")
                            runCatching { focusRequester.requestFocus() }
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Xóa",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                IconButton(
                    onClick = { launchVoiceSearch() },
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("search_mic_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Tìm bằng giọng nói",
                        tint = colors.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        val viewState = when {
            isSearching -> SearchViewState.LOADING
            searchQuery.isBlank() -> SearchViewState.IDLE
            !isShowingResults -> SearchViewState.SUGGESTIONS
            else -> SearchViewState.RESULTS
        }

        AnimatedContent(
            targetState = viewState,
            transitionSpec = {
                fadeIn(tween(180)) togetherWith fadeOut(tween(120))
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            label = "search_state"
        ) { state ->
            when (state) {
            SearchViewState.LOADING -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = YouTubeRed,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            SearchViewState.IDLE -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (recentSearches.isNotEmpty()) {
                        item(key = "recent_header") {
                            SearchSectionHeader(
                                title = "Tìm kiếm gần đây",
                                actionLabel = "Xoá tất cả",
                                onAction = onClearRecentSearches
                            )
                        }
                        items(
                            count = recentSearches.size,
                            key = { index -> "recent_${recentSearches[index]}" }
                        ) { index ->
                            val search = recentSearches[index]
                            SearchSuggestionRow(
                                text = search,
                                icon = Icons.Default.History,
                                onClick = {
                                    onQueryChange(search)
                                    submitSearch(search)
                                },
                                trailing = {
                                    IconButton(
                                        onClick = { onRemoveHistory(search) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Xoá khỏi lịch sử",
                                            tint = colors.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            )
                        }
                    }

                    if (popularSearches.isNotEmpty()) {
                        item(key = "popular_header") {
                            SearchSectionHeader(
                                title = "Gợi ý cho bạn",
                                icon = Icons.AutoMirrored.Filled.TrendingUp
                            )
                        }
                        items(
                            count = popularSearches.size,
                            key = { index -> "popular_${popularSearches[index]}" }
                        ) { index ->
                            val suggestion = popularSearches[index]
                            SearchSuggestionRow(
                                text = suggestion,
                                icon = Icons.Default.Search,
                                onClick = {
                                    onQueryChange(suggestion)
                                    submitSearch(suggestion)
                                }
                            )
                        }
                    }
                }
            }

            SearchViewState.SUGGESTIONS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (suggestions.isEmpty()) {
                        item(key = "suggestion_fallback") {
                            SearchSuggestionRow(
                                text = "Tìm \"$searchQuery\"",
                                icon = Icons.Default.Search,
                                highlighted = searchQuery,
                                onClick = { submitSearch(searchQuery) }
                            )
                        }
                    } else {
                        items(
                            count = suggestions.size,
                            key = { index -> "suggestion_${suggestions[index]}" }
                        ) { index ->
                            SearchSuggestionRow(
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
                }
            }

            SearchViewState.RESULTS -> {
                // Chốt danh sách "đã phát" tại thời điểm có kết quả để thứ tự
                // không tự đổi ngay sau khi người dùng vừa xem một video rồi quay lại.
                val prioritizedIds = remember(searchResults) { watchedIds }
                val sortedResults = remember(searchResults, sort, prioritizedIds) {
                    val sorted = when (sort) {
                        1 -> searchResults.sortedBy { parseAgeHours(it.publishedTime) }
                        2 -> searchResults.sortedByDescending { parseViewCount(it.viewCount) }
                        else -> searchResults
                    }
                    // Video đã phát luôn đứng đầu, kể cả khi người dùng đổi kiểu
                    // sắp xếp; sortedBy ổn định nên thứ tự trong từng nhóm giữ nguyên.
                    sorted.sortedBy { if (it.id in prioritizedIds) 0 else 1 }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
                ) {
                    item(key = "filter_chips") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SearchSort.entries.forEachIndexed { index, option ->
                                YouTubeChip(
                                    text = option.label,
                                    selected = sort == index,
                                    onClick = { sort = index }
                                )
                            }
                        }
                    }

                    if (searchError && searchResults.isEmpty()) {
                        item(key = "search_error") {
                            SearchErrorState(onRetry = { submitSearch(searchQuery) })
                        }
                    } else if (searchResults.isEmpty()) {
                        item(key = "search_empty") {
                            EmptySearchState(query = searchQuery)
                        }
                    }

                    items(count = sortedResults.size, key = { index -> sortedResults[index].id }) { index ->
                        val video = sortedResults[index]
                        VideoCard(
                            video = video,
                            onClick = {
                                focusManager.clearFocus(force = true)
                                keyboardController?.hide()
                                onVideoClick(video)
                            },
                            onToggleFavorite = { onToggleFavorite(video) },
                            onToggleWatchLater = { onToggleWatchLater(video) },
                            isFavorite = favoriteIds.contains(video.id),
                            isWatchLater = watchLaterIds.contains(video.id),
                            compact = true,
                            showSnippet = true,
                            progressFraction = watchProgress[video.id] ?: 0f,
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun SearchSectionHeader(
    title: String,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Text(
            text = title,
            color = colors.onSurface,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(
                    text = actionLabel,
                    color = colors.tertiary,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun SearchSuggestionRow(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    highlighted: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = if (highlighted.isNullOrBlank()) {
                AnnotatedString(text)
            } else {
                highlightMatch(text, highlighted, colors.onSurface)
            },
            color = colors.onSurface,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 12.dp)
        )
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
private fun EmptySearchState(query: String) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Không tìm thấy kết quả cho \"$query\"",
            color = colors.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Hãy thử từ khóa khác hoặc kiểm tra chính tả.",
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun SearchErrorState(onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Không thể tìm kiếm",
            color = colors.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Kiểm tra kết nối mạng rồi thử lại.",
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.height(16.dp))
        TextButton(onClick = onRetry) {
            Text("Thử lại", color = colors.tertiary)
        }
    }
}

private fun highlightMatch(text: String, query: String, accent: Color) = buildAnnotatedString {
    append(text)
    if (query.isNotBlank()) {
        val start = text.indexOf(query, ignoreCase = true)
        if (start >= 0) {
            addStyle(
                SpanStyle(color = accent, fontWeight = FontWeight.Bold),
                start,
                start + query.length
            )
        }
    }
}

private fun parseViewCount(raw: String): Long {
    val cleaned = raw.lowercase()
    val number = Regex("([0-9]+(?:[.,][0-9]+)?)").find(cleaned)?.value
        ?.replace(",", ".") ?: return 0
    val value = number.toDoubleOrNull() ?: return 0
    return when {
        cleaned.contains("tỷ") || cleaned.contains("b") -> (value * 1_000_000_000).toLong()
        cleaned.contains("triệu") || cleaned.contains("m") -> (value * 1_000_000).toLong()
        cleaned.contains("nghìn") || cleaned.contains("k") -> (value * 1_000).toLong()
        else -> value.toLong()
    }
}

private fun parseAgeHours(raw: String): Long {
    val cleaned = raw.lowercase()
    val number = Regex("([0-9]+)").find(cleaned)?.value?.toLongOrNull() ?: return Long.MAX_VALUE
    return when {
        cleaned.contains("giây") -> 0
        cleaned.contains("phút") -> number
        cleaned.contains("giờ") -> number * 24
        cleaned.contains("ngày") -> number * 24 * 24
        cleaned.contains("tuần") -> number * 7 * 24 * 24
        cleaned.contains("tháng") -> number * 30 * 24 * 24
        cleaned.contains("năm") -> number * 365 * 24 * 24
        else -> number
    }
}
