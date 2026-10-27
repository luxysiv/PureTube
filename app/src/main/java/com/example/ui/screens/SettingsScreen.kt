package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.ui.player.SleepTimerDialog
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.PureBlack
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PureBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = null,
                tint = CrimsonPrimary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "Cài đặt",
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Thông tin ứng dụng
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF1A1B24), Color(0xFF181B24))
                        )
                    )
                    .padding(18.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(CrimsonPrimary.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = CrimsonPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "PureTube",
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Trình phát YouTube gọn nhẹ, không quảng cáo, tôn trọng quyền riêng tư. Toàn bộ dữ liệu xem được lưu trên thiết bị.",
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        }

        Text(
            text = "PHÁT VIDEO",
            color = TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )

        SettingToggleItem(
            icon = Icons.Default.Headphones,
            title = "Phát trong nền",
            description = "Tiếp tục nghe khi chuyển ứng dụng hoặc tắt màn hình",
            checked = isBackgroundPlayEnabled,
            onCheckedChange = { onToggleBackgroundPlay() },
            testTag = "setting_background_play_switch"
        )

        SettingToggleItem(
            icon = Icons.Default.SkipNext,
            title = "Tự phát video kế tiếp",
            description = "Khi video kết thúc, tự động phát video liên quan đầu tiên",
            checked = isAutoNextEnabled,
            onCheckedChange = { onToggleAutoNext() },
            testTag = "setting_auto_next_switch"
        )

        SettingToggleItem(
            icon = Icons.Default.PictureInPictureAlt,
            title = "Tự chuyển hình trong hình",
            description = "Thu nhỏ vào cửa sổ nổi khi bạn rời ứng dụng lúc đang phát",
            checked = isAutoPiPEnabled,
            onCheckedChange = { onToggleAutoPiP() },
            testTag = "setting_auto_pip_switch"
        )

        SettingToggleItem(
            icon = Icons.Default.Restore,
            title = "Tiếp tục xem từ vị trí đã dừng",
            description = "Tự tua đến chỗ đang xem dở khi mở lại video",
            checked = isResumeEnabled,
            onCheckedChange = { onToggleResume() },
            testTag = "setting_resume_switch"
        )

        SettingToggleItem(
            icon = Icons.Default.Block,
            title = "Bỏ qua đoạn tài trợ",
            description = "Tự tua qua quảng cáo/tài trợ nhờ dữ liệu cộng đồng SponsorBlock (chỉ video có người đánh dấu)",
            checked = isSponsorBlockEnabled,
            onCheckedChange = { onToggleSponsorBlock() },
            testTag = "setting_sponsor_block_switch"
        )

        SettingClickableItem(
            icon = Icons.Default.HighQuality,
            title = "Chất lượng video",
            description = "Giới hạn độ phân giải tối đa của trình phát",
            valueText = qualityLabel,
            onClick = { showQualityDialog = true }
        )

        SettingClickableItem(
            icon = Icons.Default.PlayCircle,
            title = "Tốc độ phát",
            description = "Tăng/giảm tốc độ phát video",
            valueText = "${formatSpeed(playbackSpeed)}x",
            onClick = { showSpeedDialog = true }
        )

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

        Text(
            text = "DỮ LIỆU & LỊCH SỬ",
            color = TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )

        SettingClickableItem(
            icon = Icons.Default.Delete,
            title = "Xóa lịch sử xem",
            description = "Dọn dẹp video đã xem và tiến độ trên thiết bị",
            valueText = "Xóa",
            onClick = { showClearHistoryDialog = true }
        )

        SettingClickableItem(
            icon = Icons.Default.DeleteSweep,
            title = "Xóa lịch sử tìm kiếm",
            description = "Xóa các từ khóa đã tìm gần đây",
            valueText = "Xóa",
            onClick = { showClearSearchDialog = true }
        )

        Text(
            text = "VỀ PURETUBE",
            color = TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = CrimsonPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "PureTube Android v${BuildConfig.VERSION_NAME}",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Phát video bằng luồng trực tiếp từ YouTube qua NewPipe Extractor. Dự án mã nguồn mở theo giấy phép GPL-3.0.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedActionButton(
                        icon = Icons.Default.Code,
                        label = "Mã nguồn",
                        onClick = { openUrl(GITHUB_URL) },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedActionButton(
                        icon = Icons.Default.Info,
                        label = "Giấy phép GPL-3.0",
                        onClick = { openUrl(LICENSE_URL) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Text(
            text = "NewPipe Extractor © Team NewPipe, giấy phép GPL-3.0. PureTube không liên kết với YouTube.",
            color = TextMuted,
            fontSize = 10.5.sp,
            lineHeight = 14.sp
        )

        Spacer(modifier = Modifier.height(80.dp))
    }
}

@Composable
private fun OutlinedActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        color = SurfaceBorder.copy(alpha = 0.4f),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(subtitle, color = TextSecondary, fontSize = 12.5.sp)
                Spacer(modifier = Modifier.height(4.dp))
                options.forEach { (label, value) ->
                    val selected = label == selectedLabel
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(value) },
                        color = if (selected) CrimsonPrimary else SurfaceCard,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.White else TextPrimary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Đóng", color = CrimsonPrimary)
            }
        },
        containerColor = SurfaceCard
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = { Text(message, color = TextSecondary) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary)
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy", color = TextSecondary)
            }
        },
        containerColor = SurfaceCard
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
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = SurfaceCard,
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(SurfaceBorder),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(
                    text = description,
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = CrimsonPrimary,
                    uncheckedThumbColor = TextMuted,
                    uncheckedTrackColor = SurfaceBorder
                ),
                modifier = Modifier.testTag(testTag)
            )
        }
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
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = SurfaceCard,
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(SurfaceBorder),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(
                    text = description,
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = valueText,
                color = CrimsonPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
    }
}
