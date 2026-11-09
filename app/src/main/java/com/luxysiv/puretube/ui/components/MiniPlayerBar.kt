@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.luxysiv.puretube.ui.components

import android.view.TextureView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import com.luxysiv.puretube.R
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import kotlinx.coroutines.flow.StateFlow

/**
 * Mini player kiểu YouTube: một thẻ bo tròn nổi phía trên thanh điều hướng,
 * có bóng đổ nhẹ, **video đang phát thật** (không phải ảnh thumbnail tĩnh),
 * tiêu đề/kênh và vạch tiến độ đỏ.
 */
@Composable
fun MiniPlayerBar(
    mediaPlayer: Player,
    playerState: PurePlayerState,
    positionFlow: StateFlow<PlaybackPosition>,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeek: (Float) -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val video = playerState.currentVideo ?: return
    val position by positionFlow.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val lifecycleOwner = LocalLifecycleOwner.current
    val playerViewRef = remember { arrayOfNulls<PlayerView>(1) }

    // ExoPlayer chỉ giữ MỘT video surface. Mini player nằm ở Activity phía sau
    // (ví dụ khi mở trang xem hoặc PiP) nhưng vẫn còn composition, nên nếu nó
    // tiếp tục giữ surface thì khi xoay/đổi fullscreen nó có thể giành lại
    // surface từ trình phát chính: âm thanh vẫn chạy nhưng hình đứng ở frame
    // cuối. Vì vậy chỉ gắn player khi Activity thực sự ở foreground, và nhả ra
    // ngay khi Activity pause/stop. Khi quay lại, gắn lại texture để mini player
    // nhận khung hình mới.
    DisposableEffect(lifecycleOwner, mediaPlayer) {
        fun attach() {
            val view = playerViewRef[0] ?: return
            if (view.player !== mediaPlayer) view.player = mediaPlayer
            val textureView = view.videoSurfaceView as? TextureView ?: return
            mediaPlayer.setVideoTextureView(textureView)
        }

        fun detach() {
            val view = playerViewRef[0] ?: return
            if (view.player === mediaPlayer) view.player = null
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> attach()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> detach()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mini_player_bar"),
            shape = RoundedCornerShape(12.dp),
            color = if (dark) colors.surfaceContainerHigh else colors.surface,
            contentColor = colors.onSurface,
            shadowElevation = if (dark) 0.dp else 8.dp,
            border = if (dark) {
                BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.55f))
            } else {
                null
            }
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .clickable(onClick = onExpand)
                        .padding(start = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(84.dp)
                            .height(47.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                val view = android.view.LayoutInflater.from(ctx)
                                    .inflate(R.layout.view_mini_player, null) as PlayerView
                                // Khung 84x47dp không đủ chỗ cho phụ đề; ẩn để
                                // tránh chữ nhỏ, vỡ nét khi thu nhỏ trình phát.
                                view.subtitleView?.visibility = android.view.View.GONE
                                playerViewRef[0] = view
                                view.player = mediaPlayer
                                view
                            },
                            update = { view ->
                                playerViewRef[0] = view
                                if (view.player !== mediaPlayer) {
                                    view.player = mediaPlayer
                                }
                            },
                            onRelease = { view ->
                                if (playerViewRef[0] === view) playerViewRef[0] = null
                                view.player = null
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        if (playerState.isBuffering) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = video.title,
                            color = colors.onSurface,
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = video.channelTitle,
                            color = colors.onSurfaceVariant,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("mini_player_play_pause")
                    ) {
                        Icon(
                            imageVector = if (playerState.isPlaying) {
                                Icons.Default.Pause
                            } else {
                                Icons.Default.PlayArrow
                            },
                            contentDescription = if (playerState.isPlaying) {
                                "Tạm dừng"
                            } else {
                                "Phát"
                            },
                            tint = colors.onSurface,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    IconButton(
                        onClick = onNext,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("mini_player_next")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Video tiếp theo",
                            tint = colors.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("mini_player_close")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Đóng",
                            tint = colors.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Vạch tiến độ mảnh giống YouTube, nằm sát đáy thẻ.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(colors.onSurface.copy(alpha = 0.14f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(position.progressFraction.coerceIn(0f, 1f))
                            .height(2.dp)
                            .background(colors.primary)
                    )
                }
            }
        }
    }
}
