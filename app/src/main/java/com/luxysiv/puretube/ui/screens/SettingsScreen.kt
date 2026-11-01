package com.luxysiv.puretube.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luxysiv.puretube.BuildConfig
import com.luxysiv.puretube.ui.adaptive.WindowWidthClass
import com.luxysiv.puretube.ui.adaptive.rememberWindowWidthClass
import com.luxysiv.puretube.ui.components.BrandLogo
import com.luxysiv.puretube.ui.player.SleepTimerDialog

private const val GITHUB_URL = "https://github.com/luxysiv/PureTube"
private const val LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html"

@Composable
fun SettingsScreen(
    isBackgroundPlayEnabled: Boolean,
    isAutoNextEnabled: Boolean,
    isAutoPiPEnabled: Boolean,
    isResumeEnabled: Boolean,
    isSponsorBlockEnabled: Boolean,
    sleepTimerMinutes: Int,
    playbackSpeed: Float,
    qualityLabel: String,
    availableQualities: List<Int>,
    onToggleBackgroundPlay: () -> Unit,
    onToggleAutoNext: () -> Unit,
    onToggleAutoPiP: () -> Unit,
    onToggleResume: () -> Unit,
    onToggleSponsorBlock: () -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onSetQuality: (Int?) -> Unit,
    onClearHistory: () -> Unit,
    onClearSearchHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val widthClass = rememberWindowWidthClass()
    val columns = if (widthClass == WindowWidthClass.Expanded) 2 else 1
    val horizontalPadding = if (widthClass == WindowWidthClass.Compact) 16.dp else 24.dp

    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showClearSearchDialog by remember { mutableStateOf(false) }

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            currentMinutes = sleepTimerMinutes,
            onSelectMinutes = { minutes ->
                onSetSleepTimer(minutes)
                showSleepTimerDialog = false
            },
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    if (showQualityDialog) {
        ChoiceDialog(
            title = "Chất lượng video",
            subtitle = "Giới hạn độ phân giải tối đa. \"Tự động\" để trình phát chọn.",
            options = buildList<Pair<String, Int?>> {
                add("Tự động" to null)
                val heights = (availableQualities + listOf(1080, 720, 480, 360))
                    .filter { it > 0 }
                    .distinct()
                    .sortedDescending()
                heights.forEach { add("${it}p" to it) }
            },
            selectedLabel = qualityLabel,
            onSelect = { height ->
                onSetQuality(height)
                showQualityDialog = false
            },
            onDismiss = { showQualityDialog = false }
        )
    }

    if (showSpeedDialog) {
        ChoiceDialog(
            title = "Tốc độ phát",
            subtitle = "Áp dụng cho video đang phát và các video tiếp theo.",
            options = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).map {
                "${formatSpeed(it)}x" to it
            },
            selectedLabel = "${formatSpeed(playbackSpeed)}x",
            onSelect = { speed ->
                onSetPlaybackSpeed(speed)
                showSpeedDialog = false
            },
            onDismiss = { showSpeedDialog = false }
        )
    }

    if (showClearHistoryDialog) {
        ConfirmDialog(
            title = "Xóa toàn bộ lịch sử xem?",
            message = "Lịch sử và tiến độ xem sẽ bị xóa. Video trong Yêu thích / Xem sau vẫn được giữ.",
            confirmLabel = "Xóa hết",
            onConfirm = {
                onClearHistory()
                showClearHistoryDialog = false
            },
            onDismiss = { showClearHistoryDialog = false }
        )
    }

    if (showClearSearchDialog) {
        ConfirmDialog(
            title = "Xóa lịch sử tìm kiếm?",
            message = "Các từ khóa đã tìm sẽ bị xóa khỏi thiết bị.",
            confirmLabel = "Xóa",
            onConfirm = {
                onClearSearchHistory()
                showClearSearchDialog = false
            },
            onDismiss = { showClearSearchDialog = false }
        )
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background),
        contentPadding = PaddingValues(
            start = horizontalPadding,
            end = horizontalPadding,
            top = if (widthClass == WindowWidthClass.Compact) 12.dp else 20.dp,
            bottom = 40.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(
            key = "settings_header",
            span = { GridItemSpan(maxLineSpan) }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        tint = colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Cài đặt",
                        color = colorScheme.onSurface,
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Tùy chỉnh trải nghiệm xem của bạn",
                        color = colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Thông tin ứng dụng
        item(
            key = "settings_app_card",
            span = { GridItemSpan(maxLineSpan) }
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = colorScheme.surfaceContainerHigh
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BrandLogo(size = 46.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "PureTube",
                                color = colorScheme.onSurface,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                color = colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Trình phát YouTube gọn nhẹ, không quảng cáo, tôn trọng quyền riêng tư. Toàn bộ dữ liệu xem được lưu trên thiết bị.",
                        color = colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        InfoPill("Không quảng cáo")
                        InfoPill("Mã nguồn mở")
                        InfoPill("Dữ liệu cục bộ")
                    }
                }
            }
        }

        item(
            key = "settings_section_playback",
            span = { GridItemSpan(maxLineSpan) }
        ) {
            SettingsSectionTitle("PHÁT VIDEO")
        }

        item(key = "setting_background") {
            SettingToggleItem(
                icon = Icons.Default.Headphones,
                title = "Phát trong nền",
                description = "Tiếp tục nghe khi chuyển ứng dụng hoặc tắt màn hình",
                checked = isBackgroundPlayEnabled,
                onCheckedChange = { onToggleBackgroundPlay() },
                testTag = "setting_background_play_switch"
            )
        }

        item(key = "setting_auto_next") {
            SettingToggleItem(
                icon = Icons.Default.SkipNext,
                title = "Tự phát video kế tiếp",
                description = "Khi video kết thúc, tự động phát video liên quan đầu tiên",
                checked = isAutoNextEnabled,
                onCheckedChange = { onToggleAutoNext() },
                testTag = "setting_auto_next_switch"
            )
        }

        item(key = "setting_pip") {
            SettingToggleItem(
                icon = Icons.Default.PictureInPictureAlt,
                title = "Tự chuyển hình trong hình",
                description = "Thu nhỏ vào cửa sổ nổi khi bạn rời ứng dụng lúc đang phát",
                checked = isAutoPiPEnabled,
                onCheckedChange = { onToggleAutoPiP() },
                testTag = "setting_auto_pip_switch"
            )
        }

        item(key = "setting_resume") {
            SettingToggleItem(
                icon = Icons.Default.Restore,
                title = "Tiếp tục xem từ vị trí đã dừng",
                description = "Tự tua đến chỗ đang xem dở khi mở lại video",
                checked = isResumeEnabled,
                onCheckedChange = { onToggleResume() },
                testTag = "setting_resume_switch"
            )
        }

        item(key = "setting_sponsorblock") {
            SettingToggleItem(
                icon = Icons.Default.Block,
                title = "Bỏ qua đoạn tài trợ",
                description = "Tự tua qua quảng cáo/tài trợ nhờ dữ liệu cộng đồng SponsorBlock (chỉ video có người đánh dấu)",
                checked = isSponsorBlockEnabled,
                onCheckedChange = { onToggleSponsorBlock() },
                testTag = "setting_sponsor_block_switch"
            )
        }

        item(key = "setting_quality") {
            SettingClickableItem(
                icon = Icons.Default.HighQuality,
                title = "Chất lượng video",
                description = "Giới hạn độ phân giải tối đa của trình phát",
                valueText = qualityLabel,
                onClick = { showQualityDialog = true }
            )
        }

        item(key = "setting_speed") {
            SettingClickableItem(
                icon = Icons.Default.PlayCircle,
                title = "Tốc độ phát",
                description = "Tăng/giảm tốc độ phát video",
                valueText = "${formatSpeed(playbackSpeed)}x",
                onClick = { showSpeedDialog = true }
            )
        }

        item(key = "setting_sleep_timer") {
            SettingClickableItem(
                icon = Icons.Default.Timer,
                title = "Hẹn giờ tắt",
                description = if (sleepTimerMinutes > 0) {
                    "Đang hẹn giờ: $sleepTimerMinutes phút"
                } else {
                    "Tự dừng phát sau một khoảng thời gian"
                },
                valueText = if (sleepTimerMinutes > 0) "${sleepTimerMinutes}p" else "Tắt",
                onClick = { showSleepTimerDialog = true }
            )
        }

        item(
            key = "settings_section_data",
            span = { GridItemSpan(maxLineSpan) }
        ) {
            SettingsSectionTitle("DỮ LIỆU & LỊCH SỬ")
        }

        item(key = "setting_clear_history") {
            SettingClickableItem(
                icon = Icons.Default.Delete,
                title = "Xóa lịch sử xem",
                description = "Dọn dẹp video đã xem và tiến độ trên thiết bị",
                valueText = "Xóa",
                onClick = { showClearHistoryDialog = true }
            )
        }

        item(key = "setting_clear_search") {
            SettingClickableItem(
                icon = Icons.Default.DeleteSweep,
                title = "Xóa lịch sử tìm kiếm",
                description = "Xóa các từ khóa đã tìm gần đây",
                valueText = "Xóa",
                onClick = { showClearSearchDialog = true }
            )
        }

        item(
            key = "settings_section_about",
            span = { GridItemSpan(maxLineSpan) }
        ) {
            SettingsSectionTitle("VỀ PURETUBE")
        }

        item(
            key = "settings_about_card",
            span = { GridItemSpan(maxLineSpan) }
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = colorScheme.surfaceContainerLow
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "PureTube Android v${BuildConfig.VERSION_NAME}",
                            color = colorScheme.onSurface,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Phát video bằng luồng trực tiếp từ YouTube qua NewPipe Extractor. Dự án mã nguồn mở theo giấy phép GPL-3.0.",
                        color = colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { openUrl(GITHUB_URL) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Code,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Mã nguồn", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { openUrl(LICENSE_URL) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("GPL-3.0", maxLines = 1)
                        }
                    }
                }
            }
        }

        item(
            key = "settings_disclaimer",
            span = { GridItemSpan(maxLineSpan) }
        ) {
            Text(
                text = "NewPipe Extractor © Team NewPipe, giấy phép GPL-3.0. PureTube không liên kết với YouTube.",
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun InfoPill(text: String) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = colorScheme.secondaryContainer,
        shape = CircleShape
    ) {
        Text(
            text = text,
            color = colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun SettingsSectionTitle(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)
    )
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    subtitle: String,
    options: List<Pair<String, T>>,
    selectedLabel: String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = title,
                color = colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = subtitle,
                    color = colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(6.dp))
                options.forEach { (label, value) ->
                    val selected = label == selectedLabel
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelect(value) },
                        color = if (selected) {
                            colorScheme.secondaryContainer
                        } else {
                            Color.Transparent
                        },
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = null
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = label,
                                color = if (selected) {
                                    colorScheme.onSecondaryContainer
                                } else {
                                    colorScheme.onSurface
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Đóng", color = colorScheme.primary)
            }
        }
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = title,
                color = colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Text(
                text = message,
                color = colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy", color = colorScheme.onSurfaceVariant)
            }
        }
    )
}

private fun formatSpeed(speed: Float): String =
    if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()

@Composable
fun SettingToggleItem(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String = ""
) {
    SettingRow(
        icon = icon,
        title = title,
        description = description,
        active = checked,
        onClick = { onCheckedChange(!checked) }
    ) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
fun SettingClickableItem(
    icon: ImageVector,
    title: String,
    description: String,
    valueText: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    SettingRow(
        icon = icon,
        title = title,
        description = description,
        active = false,
        onClick = onClick
    ) {
        Text(
            text = valueText,
            color = colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        color = colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (active) {
                            colorScheme.primaryContainer
                        } else {
                            colorScheme.surfaceContainerHighest
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (active) {
                        colorScheme.onPrimaryContainer
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(21.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = description,
                    color = colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            trailing()
        }
    }
}
