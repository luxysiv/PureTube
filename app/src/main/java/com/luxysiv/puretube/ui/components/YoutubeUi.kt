package com.luxysiv.puretube.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Nút icon mặc định của thanh tiêu đề YouTube. */
@Composable
fun YouTubeIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(40.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
    }
}

/** Chip danh mục: chip đang chọn đảo màu đen/trắng giống YouTube. */
@Composable
fun YouTubeChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        color = if (selected) colors.onSurface else colors.surfaceContainerHigh,
        contentColor = if (selected) colors.surface else colors.onSurface,
        shape = CircleShape
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

private val avatarPalette = listOf(
    Color(0xFFB3261E),
    Color(0xFF1565C0),
    Color(0xFF2E7D32),
    Color(0xFF6A1B9A),
    Color(0xFFEF6C00),
    Color(0xFF00838F),
    Color(0xFF4E342E),
    Color(0xFF37474F)
)

/**
 * Avatar kênh dạng chữ cái (nguồn video hiện không trả về ảnh đại diện kênh).
 * Màu được chọn ổn định theo tên kênh.
 */
@Composable
fun ChannelAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp
) {
    val color = avatarPalette[(name.hashCode() and Int.MAX_VALUE) % avatarPalette.size]
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name.trim().firstOrNull()?.uppercase() ?: "Y",
            color = Color.White,
            fontWeight = FontWeight.Medium,
            fontSize = (size.value * 0.42f).sp
        )
    }
}

/** Biểu tượng Shorts: hình chữ nhật bo tròn kèm tam giác phát. */
@Composable
fun ShortsGlyph(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    filled: Boolean = false
) {
    val color = LocalContentColor.current
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = this.size.minDimension * 0.075f
        val inset = stroke
        val corner = this.size.minDimension * 0.3f
        drawRoundRect(
            color = color,
            topLeft = Offset(inset, inset),
            size = Size(w - inset * 2, h - inset * 2),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = stroke)
        )
        val path = Path().apply {
            moveTo(w * 0.44f, h * 0.34f)
            lineTo(w * 0.44f, h * 0.66f)
            lineTo(w * 0.68f, h * 0.5f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

/** Biểu tượng dấu cộng trong vòng tròn của thanh điều hướng. */
@Composable
fun CreateGlyph(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp
) {
    val color = LocalContentColor.current
    Canvas(modifier = modifier.size(size)) {
        val stroke = this.size.minDimension * 0.075f
        drawCircle(
            color = color,
            radius = this.size.minDimension / 2f - stroke,
            style = Stroke(width = stroke)
        )
        val arm = this.size.minDimension * 0.22f
        drawLine(
            color = color,
            start = Offset(this.size.width / 2f - arm, this.size.height / 2f),
            end = Offset(this.size.width / 2f + arm, this.size.height / 2f),
            strokeWidth = stroke
        )
        drawLine(
            color = color,
            start = Offset(this.size.width / 2f, this.size.height / 2f - arm),
            end = Offset(this.size.width / 2f, this.size.height / 2f + arm),
            strokeWidth = stroke
        )
    }
}

/** Đường kẻ mảnh phân tách, giống divider của YouTube. */
@Composable
fun YouTubeDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

/** Tiêu đề mục kèm hành động bên phải. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        if (action != null) {
            Spacer(modifier = Modifier.width(8.dp))
            action()
        }
    }
}
