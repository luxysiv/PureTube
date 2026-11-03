package com.luxysiv.puretube.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.luxysiv.puretube.data.model.VideoItem

/**
 * Tiêu đề mix kiểu YouTube: bỏ tiền tố "Mix -"/"Danh sách kết hợp" mà
 * NewPipe trả về rồi chuẩn hoá thành "Danh sách kết hợp – …" như ứng dụng thật.
 */
fun mixDisplayTitle(rawTitle: String, videoTitle: String): String {
    val raw = rawTitle.trim().ifBlank { videoTitle.trim() }
    val prefixes = listOf(
        "Danh sách kết hợp – ",
        "Danh sách kết hợp - ",
        "Mix – ",
        "Mix - "
    )
    val base = prefixes
        .firstOrNull { raw.startsWith(it, ignoreCase = true) }
        ?.let { raw.substring(it.length).trim() }
        ?: raw

    return when {
        base.isBlank() -> "Danh sách kết hợp"
        base.startsWith("Danh sách kết hợp", ignoreCase = true) -> base
        else -> "Danh sách kết hợp – $base"
    }
}

/** Bìa mix 2x2 giống ảnh ghép playlist của YouTube. */
@Composable
fun MixCover(
    videos: List<VideoItem>,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colorScheme.surfaceContainerHighest)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                MixCoverTile(
                    video = videos.getOrNull(0),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                MixCoverTile(
                    video = videos.getOrNull(1),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                MixCoverTile(
                    video = videos.getOrNull(2),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                MixCoverTile(
                    video = videos.getOrNull(3),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .background(Color(0xCC000000), RoundedCornerShape(4.dp))
                .padding(3.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.PlaylistPlay,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

@Composable
private fun MixCoverTile(
    video: VideoItem?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        if (video != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(video.thumbnailUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
    }
}
