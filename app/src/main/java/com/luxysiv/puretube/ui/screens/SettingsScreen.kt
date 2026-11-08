package com.luxysiv.puretube.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.luxysiv.puretube.BuildConfig
import com.luxysiv.puretube.data.model.SponsorCategory
import com.luxysiv.puretube.data.model.SponsorMode
import com.luxysiv.puretube.data.repository.SponsorBlockDataSource
import com.luxysiv.puretube.ui.adaptive.WindowWidthClass
import com.luxysiv.puretube.ui.adaptive.rememberWindowWidthClass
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
    isSkipSilenceEnabled: Boolean,
    sleepTimerMinutes: Int,
    playbackSpeed: Float,
    playbackPitch: Float,
    wifiQualityLabel: String,
    mobileQualityLabel: String,
    isDataSaverEnabled: Boolean,
    availableQualities: List<Int>,
    sponsorNotify: Boolean = true,
    sponsorShowSkipButton: Boolean = true,
    sponsorGracefulRewind: Boolean = true,
    sponsorApiUrl: String = "",
    sponsorCategoryModes: Map<String, SponsorMode> = emptyMap(),
    sponsorWhitelistCount: Int = 0,
    isCurrentChannelSponsorWhitelisted: Boolean = false,
    hideComments: Boolean = false,
    hideRelated: Boolean = false,
    hideDescription: Boolean = false,
    onToggleBackgroundPlay: () -> Unit,
    onToggleAutoNext: () -> Unit,
    onToggleAutoPiP: () -> Unit,
    onToggleResume: () -> Unit,
    onToggleSponsorBlock: () -> Unit,
    onToggleSkipSilence: () -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onSetPlaybackPitch: (Float) -> Unit,
    onSetWifiQuality: (Int?) -> Unit,
    onSetMobileQuality: (Int?) -> Unit,
    onToggleDataSaver: () -> Unit,
    onSetSponsorNotify: (Boolean) -> Unit = {},
    onSetSponsorShowSkipButton: (Boolean) -> Unit = {},
    onSetSponsorGracefulRewind: (Boolean) -> Unit = {},
    onSetSponsorApiUrl: (String) -> Unit = {},
    onSetSponsorCategoryMode: (SponsorCategory, SponsorMode) -> Unit = { _, _ -> },
    onClearSponsorWhitelist: () -> Unit = {},
    onToggleCurrentChannelSponsorWhitelist: () -> Unit = {},
    onSetHideComments: (Boolean) -> Unit = {},
    onSetHideRelated: (Boolean) -> Unit = {},
    onSetHideDescription: (Boolean) -> Unit = {},
    onClearHistory: () -> Unit,
    onClearSearchHistory: () -> Unit,
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val widthClass = rememberWindowWidthClass()
    val columns = if (widthClass == WindowWidthClass.Expanded) 2 else 1
    val horizontalPadding = if (widthClass == WindowWidthClass.Compact) 16.dp else 24.dp

    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showWifiQualityDialog by remember { mutableStateOf(false) }
    var showMobileQualityDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showPitchDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showClearSearchDialog by remember { mutableStateOf(false) }
    var showSponsorApiDialog by remember { mutableStateOf(false) }
    var editingSponsorCategory by remember { mutableStateOf<SponsorCategory?>(null) }
    var showClearWhitelistDialog by remember { mutableStateOf(false) }

    val qualityOptions = buildList<Pair<String, Int?>> {
        add("Tự động" to null)
        val heights = (availableQualities + listOf(1080, 720, 480, 360))
            .filter { it > 0 }
            .distinct()
            .sortedDescending()
        heights.forEach { add("${it}p" to it) }
    }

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

    if (showWifiQualityDialog) {
        ChoiceDialog(
            title = "Chất lượng trên Wi-Fi",
            subtitle = "Chất lượng phát cố định khi dùng Wi-Fi. \"Tự động\" để trình phát chọn theo băng thông.",
            options = qualityOptions,
            selectedLabel = wifiQualityLabel,
            onSelect = { height ->
                onSetWifiQuality(height)
                showWifiQualityDialog = false
            },
            onDismiss = { showWifiQualityDialog = false }
        )
    }

    if (showMobileQualityDialog) {
        ChoiceDialog(
            title = "Chất lượng trên dữ liệu di động",
            subtitle = "Chất lượng phát cố định khi dùng 4G/5G. Bật tiết kiệm dữ liệu để hạ \"Tự động\" xuống 480p.",
            options = qualityOptions,
            selectedLabel = mobileQualityLabel,
            onSelect = { height ->
                onSetMobileQuality(height)
                showMobileQualityDialog = false
            },
            onDismiss = { showMobileQualityDialog = false }
        )
    }

    if (showSpeedDialog) {
        ChoiceDialog(
            title = "Tốc độ phát",
            subtitle = "Áp dụng cho video đang phát và các video tiếp theo.",
            options = listOf(
                0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f,
                2.0f, 2.25f, 2.5f, 2.75f, 3.0f
            ).map {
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

    if (showPitchDialog) {
        ChoiceDialog(
            title = "Cao độ",
            subtitle = "Giữ nguyên 1.0x để nghe giọng tự nhiên; tăng/giảm nhẹ khi nghe nhanh.",
            options = listOf(0.85f, 0.9f, 0.95f, 1.0f, 1.05f, 1.1f, 1.15f).map {
                "${formatSpeed(it)}x" to it
            },
            selectedLabel = "${formatSpeed(playbackPitch)}x",
            onSelect = { pitch ->
                onSetPlaybackPitch(pitch)
                showPitchDialog = false
            },
            onDismiss = { showPitchDialog = false }
        )
    }

    if (showSponsorApiDialog) {
        SponsorApiDialog(
            currentUrl = sponsorApiUrl,
            onSave = {
                onSetSponsorApiUrl(it)
                showSponsorApiDialog = false
            },
            onDismiss = { showSponsorApiDialog = false }
        )
    }

    editingSponsorCategory?.let { category ->
        val currentMode = sponsorCategoryModes[category.apiName] ?: category.defaultMode
        ChoiceDialog(
            title = category.label,
            subtitle = "Cách xử lý đoạn ${category.label.lowercase()} trong video.",
            options = SponsorMode.entries.map { it.label to it },
            selectedLabel = currentMode.label,
            onSelect = { mode ->
                onSetSponsorCategoryMode(category, mode)
                editingSponsorCategory = null
            },
            onDismiss = { editingSponsorCategory = null }
        )
    }

    if (showClearWhitelistDialog) {
        ConfirmDialog(
            title = "Xoá danh sách miễn trừ?",
            message = "SponsorBlock sẽ áp dụng lại cho tất cả kênh đã miễn trừ.",
            confirmLabel = "Xoá",
            onConfirm = {
                onClearSponsorWhitelist()
                showClearWhitelistDialog = false
            },
            onDismiss = { showClearWhitelistDialog = false }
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Quay lại",
                    tint = colorScheme.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = "Cài đặt",
                color = colorScheme.onSurface,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 0.dp,
                bottom = 40.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            item(
                key = "settings_profile",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "P",
                            color = colorScheme.onPrimary,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "PureTube",
                            color = colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Tài khoản của bạn • v${BuildConfig.VERSION_NAME}",
                            color = colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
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

        item(key = "settings_section_sponsor", span = { GridItemSpan(maxLineSpan) }) {
            SettingsSectionTitle("SPONSORBLOCK")
        }

        item(key = "setting_sponsor_whitelist_current") {
            SettingToggleItem(
                icon = Icons.Default.Block,
                title = "Miễn trừ kênh đang phát",
                description = "Không tự tua đoạn tài trợ của kênh đang xem",
                checked = isCurrentChannelSponsorWhitelisted,
                onCheckedChange = { onToggleCurrentChannelSponsorWhitelist() },
                testTag = "setting_sponsor_whitelist_current_switch"
            )
        }

        item(key = "setting_sponsor_notify") {
            SettingToggleItem(
                icon = Icons.Default.Info,
                title = "Thông báo khi bỏ qua",
                description = "Hiện thông báo ngắn mỗi lần tự tua qua đoạn tài trợ",
                checked = sponsorNotify,
                onCheckedChange = { onSetSponsorNotify(it) },
                testTag = "setting_sponsor_notify_switch"
            )
        }

        item(key = "setting_sponsor_button") {
            SettingToggleItem(
                icon = Icons.Default.SkipNext,
                title = "Nút Bỏ qua / Hoàn tác",
                description = "Hiện nút bỏ qua đoạn thủ công và hoàn tác trong 5 giây",
                checked = sponsorShowSkipButton,
                onCheckedChange = { onSetSponsorShowSkipButton(it) },
                testTag = "setting_sponsor_button_switch"
            )
        }

        item(key = "setting_sponsor_graceful") {
            SettingToggleItem(
                icon = Icons.Default.Restore,
                title = "Tôn trọng thao tác tua lại",
                description = "Tua lại vào đoạn đã bỏ qua thì cho xem hết đoạn đó",
                checked = sponsorGracefulRewind,
                onCheckedChange = { onSetSponsorGracefulRewind(it) },
                testTag = "setting_sponsor_graceful_switch"
            )
        }

        item(key = "setting_sponsor_api") {
            SettingClickableItem(
                icon = Icons.Default.Code,
                title = "Máy chủ SponsorBlock",
                description = "Dùng API chính thức hoặc máy chủ tự host",
                valueText = if (sponsorApiUrl.isBlank() ||
                    sponsorApiUrl.contains("sponsor.ajay.app")
                ) {
                    "Mặc định"
                } else {
                    "Tùy chỉnh"
                },
                onClick = { showSponsorApiDialog = true }
            )
        }

        item(key = "settings_section_sponsor_categories", span = { GridItemSpan(maxLineSpan) }) {
            SettingsSectionTitle("XỬ LÝ THEO DANH MỤC")
        }

        SponsorCategory.entries.forEach { category ->
            item(key = "setting_sponsor_category_${category.apiName}") {
                val mode = sponsorCategoryModes[category.apiName] ?: category.defaultMode
                SettingClickableItem(
                    icon = Icons.Default.Block,
                    title = category.label,
                    description = "Cách xử lý đoạn do cộng đồng đánh dấu",
                    valueText = mode.label,
                    onClick = { editingSponsorCategory = category }
                )
            }
        }

        item(key = "setting_sponsor_whitelist") {
            SettingClickableItem(
                icon = Icons.Default.DeleteSweep,
                title = "Kênh miễn trừ",
                description = "Bật/tắt miễn trừ cho kênh đang xem trong trình phát",
                valueText = if (sponsorWhitelistCount > 0) {
                    "$sponsorWhitelistCount kênh"
                } else {
                    "Trống"
                },
                onClick = {
                    if (sponsorWhitelistCount > 0) showClearWhitelistDialog = true
                }
            )
        }

        item(key = "settings_section_content", span = { GridItemSpan(maxLineSpan) }) {
            SettingsSectionTitle("NỘI DUNG TRANG XEM")
        }

        item(key = "setting_hide_comments") {
            SettingToggleItem(
                icon = Icons.Default.Block,
                title = "Ẩn bình luận",
                description = "Không tải và không hiển thị phần bình luận",
                checked = hideComments,
                onCheckedChange = { onSetHideComments(it) },
                testTag = "setting_hide_comments_switch"
            )
        }

        item(key = "setting_hide_related") {
            SettingToggleItem(
                icon = Icons.Default.Block,
                title = "Ẩn video liên quan",
                description = "Ẩn video gợi ý dưới trang xem (mix vẫn mở được từ trình phát)",
                checked = hideRelated,
                onCheckedChange = { onSetHideRelated(it) },
                testTag = "setting_hide_related_switch"
            )
        }

        item(key = "setting_hide_description") {
            SettingToggleItem(
                icon = Icons.Default.Block,
                title = "Ẩn mô tả video",
                description = "Ẩn thẻ mô tả trên trang xem",
                checked = hideDescription,
                onCheckedChange = { onSetHideDescription(it) },
                testTag = "setting_hide_description_switch"
            )
        }

        item(key = "setting_quality_wifi") {
            SettingClickableItem(
                icon = Icons.Default.Wifi,
                title = "Chất lượng trên Wi-Fi",
                description = "Giới hạn độ phân giải tối đa khi dùng Wi-Fi",
                valueText = wifiQualityLabel,
                onClick = { showWifiQualityDialog = true }
            )
        }

        item(key = "setting_quality_mobile") {
            SettingClickableItem(
                icon = Icons.Default.SignalCellularAlt,
                title = "Chất lượng trên dữ liệu di động",
                description = "Giới hạn độ phân giải khi dùng 4G/5G",
                valueText = mobileQualityLabel,
                onClick = { showMobileQualityDialog = true }
            )
        }

        item(key = "setting_data_saver") {
            SettingToggleItem(
                icon = Icons.Default.DataSaverOn,
                title = "Tiết kiệm dữ liệu",
                description = "Trên mạng di động, hạ chất lượng \"Tự động\" xuống 480p",
                checked = isDataSaverEnabled,
                onCheckedChange = { onToggleDataSaver() },
                testTag = "setting_data_saver_switch"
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

        item(key = "setting_pitch") {
            SettingClickableItem(
                icon = Icons.Default.GraphicEq,
                title = "Cao độ",
                description = "Điều chỉnh giọng đọc khi xem ở tốc độ khác",
                valueText = "${formatSpeed(playbackPitch)}x",
                onClick = { showPitchDialog = true }
            )
        }

        item(key = "setting_skip_silence") {
            SettingToggleItem(
                icon = Icons.Default.VolumeOff,
                title = "Bỏ qua khoảng lặng",
                description = "Tự tua nhanh qua đoạn video không có âm thanh",
                checked = isSkipSilenceEnabled,
                onCheckedChange = { onToggleSkipSilence() },
                testTag = "setting_skip_silence_switch"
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

        item(key = "setting_backup_export") {
            SettingClickableItem(
                icon = Icons.Default.Restore,
                title = "Xuất bản sao lưu",
                description = "Lưu cài đặt, video đã lưu và lịch sử tìm kiếm ra tệp JSON",
                valueText = "Xuất",
                onClick = onExportBackup
            )
        }

        item(key = "setting_backup_import") {
            SettingClickableItem(
                icon = Icons.Default.Restore,
                title = "Khôi phục bản sao lưu",
                description = "Chọn tệp JSON đã xuất để khôi phục dữ liệu trên thiết bị này",
                valueText = "Chọn tệp",
                onClick = onImportBackup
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
                        text = "Phát video bằng luồng trực tiếp từ YouTube qua InnerTube. Dự án mã nguồn mở theo giấy phép GPL-3.0.",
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
                text = "Dữ liệu công khai lấy trực tiếp từ YouTube. PureTube không liên kết với YouTube.",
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
}

@Composable
private fun SettingsSectionTitle(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp)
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
private fun SponsorApiDialog(
    currentUrl: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var draft by remember(currentUrl) { mutableStateOf(currentUrl) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = "Máy chủ SponsorBlock",
                color = colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column {
                Text(
                    text = "Địa chỉ API skipSegments. Để trống để dùng máy chủ chính thức sponsor.ajay.app.",
                    color = colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("API URL") },
                    placeholder = { Text(SponsorBlockDataSource.DEFAULT_API_URL) }
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(draft) }) {
                Text("Lưu")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy", color = colorScheme.onSurfaceVariant)
            }
        }
    )
}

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
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                checkedBorderColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                uncheckedBorderColor = MaterialTheme.colorScheme.outline
            ),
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
            color = colorScheme.tertiary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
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
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) colorScheme.primary else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )

            Spacer(modifier = Modifier.width(20.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Normal
                )
                if (description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = description,
                        color = colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            trailing()
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 44.dp)
                .height(0.6.dp)
                .background(colorScheme.outlineVariant)
        )
    }
}
