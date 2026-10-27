package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.VideoItem
import com.example.ui.components.VideoCard
import com.example.ui.theme.AccentGold
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.EmeraldShield
import com.example.ui.theme.PureBlack
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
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
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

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
            .background(PureBlack)
            .imePadding()
    ) {
        // Ô tìm kiếm
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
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
                        "Tìm video hoặc dán link...",
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (searchQuery.isNotBlank()) submitSearch(searchQuery)
                }),
                leadingIcon = {
                    IconButton(
                        onClick = { if (searchQuery.isNotBlank()) submitSearch(searchQuery) },
                        enabled = searchQuery.isNotBlank()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Tìm kiếm",
                            tint = CrimsonPrimary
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
                                    tint = TextSecondary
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
                                    tint = TextSecondary
                                )
                            }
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

            IconButton(
                onClick = { launchVoiceSearch() },
                modifier = Modifier.testTag("search_mic_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = "Tìm bằng giọng nói",
                    tint = TextSecondary
                )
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
                    CircularProgressIndicator(color = CrimsonPrimary)
                }
            }

            searchQuery.isBlank() -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    val clip = clipboardManager.getText()?.text
                                    onPasteFromClipboard(clip)
                                }
                                .testTag("search_quick_paste_card"),
                            color = SurfaceCard,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(CrimsonPrimary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Dán link từ bộ nhớ tạm",
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "Link YouTube phát ngay, nội dung khác sẽ tìm kiếm",
                                        color = EmeraldShield,
                                        fontSize = 11.5.sp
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
                                tint = TextSecondary
                            ) {
                                TextButton(onClick = onClearRecentSearches) {
                                    Text(
                                        text = "Xoá tất cả",
                                        color = TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                        items(recentSearches) { search ->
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
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Xoá khỏi lịch sử",
                                            tint = TextMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            )
                        }
                    }

                    if (popularSearches.isNotEmpty()) {
                        item {
                            SectionHeader(
                                icon = Icons.Default.TrendingUp,
                                title = "Gợi ý từ kênh đang xem",
                                tint = CrimsonPrimary
                            )
                        }
                        items(popularSearches) { suggestion ->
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
                        Spacer(modifier = Modifier.height(80.dp))
                    }
                }
            }

            !isShowingResults -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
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
                        items(suggestions) { suggestion ->
                            Column {
                                SuggestionRow(
                                    text = suggestion,
                                    icon = Icons.Default.Search,
                                    highlighted = searchQuery,
                                    onClick = {
                                        onQueryChange(suggestion)
                                        submitSearch(suggestion)
                                    }
                                )
                                DividerLine()
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(80.dp))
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

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Text(
                            text = "Kết quả cho \"$searchQuery\"",
                            color = TextSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SearchSort.entries.forEachIndexed { index, option ->
                                val selected = sort == index
                                FilterChip(
                                    selected = selected,
                                    onClick = { sort = index },
                                    label = {
                                        Text(
                                            option.label,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (selected) {
                                                FontWeight.Bold
                                            } else {
                                                FontWeight.Normal
                                            }
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = SurfaceCard,
                                        labelColor = TextSecondary,
                                        selectedContainerColor = CrimsonPrimary,
                                        selectedLabelColor = Color.White
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        borderColor = if (selected) {
                                            CrimsonPrimary
                                        } else {
                                            SurfaceBorder
                                        },
                                        enabled = true,
                                        selected = selected
                                    ),
                                    shape = RoundedCornerShape(18.dp)
                                )
                            }
                        }
                    }

                    if (searchError && searchResults.isEmpty()) {
                        item {
                            SearchErrorState(
                                onRetry = { submitSearch(searchQuery) }
                            )
                        }
                    } else if (searchResults.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Không tìm thấy video nào",
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Thử từ khóa khác hoặc kiểm tra kết nối mạng",
                                    color = TextMuted,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                    }

                    items(sortedResults, key = { it.id }) { video ->
                        VideoCard(
                            video = video,
                            onClick = { onVideoClick(video) },
                            onToggleFavorite = { onToggleFavorite(video) },
                            onToggleWatchLater = { onToggleWatchLater(video) },
                            isFavorite = favoriteIds.contains(video.id),
                            isWatchLater = watchLaterIds.contains(video.id),
                            compact = true
                        )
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
private fun SearchErrorState(onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 28.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.CloudOff,
            contentDescription = null,
            tint = AccentGold,
            modifier = Modifier.size(40.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Không kết nối được YouTube",
            color = TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Kiểm tra mạng rồi thử lại.",
            color = TextSecondary,
            fontSize = 12.5.sp
        )
        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary)
        ) {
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
            .padding(top = 10.dp, bottom = 2.dp),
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
            color = TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = highlightMatch(text, highlighted),
            color = TextPrimary,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

/** In đậm + tô màu phần khớp với từ khóa (giống autocomplete của YouTube). */
private fun highlightMatch(text: String, query: String): AnnotatedString {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return AnnotatedString(text)

    val start = text.indexOf(trimmed, ignoreCase = true)
    if (start < 0) return AnnotatedString(text)

    return buildAnnotatedString {
        append(text)
        addStyle(
            SpanStyle(fontWeight = FontWeight.Bold, color = CrimsonPrimary),
            start,
            start + trimmed.length
        )
    }
}

@Composable
private fun DividerLine() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(SurfaceBorder.copy(alpha = 0.4f))
    )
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
