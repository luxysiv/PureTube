package com.example.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.model.PlaybackPlan
import com.example.player.PurePlayerState
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Trình phát video — **chỉ dùng ExoPlayer (Media3)**.
 *
 * Nguồn phát do NewPipe Extractor trích xuất: DASH → HLS → progressive MP4,
 * thử lần lượt khi ứng viên lỗi. Hết ứng viên thì báo thất bại để UI hiện nút thử lại.
 *
 * Trạng thái dùng chung qua [PurePlayerState] (ViewModel là nguồn sự thật):
 * các hiệu ứng đồng bộ Phát/Tạm dừng/Tốc độ/Tua từ state xuống surface,
 * còn surface báo lại tiến độ và trạng thái qua onTimeUpdate/onPlayerStateChange.
 * Khi video kết thúc, báo mã 4 để ViewModel tự chuyển video kế tiếp.
 */
@Composable
fun PureVideoPlayerView(
    playerState: PurePlayerState,
    playbackPlan: PlaybackPlan?,
    playbackFailed: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Float) -> Unit,
    onForward10: () -> Unit,
    onRewind10: () -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onToggleFullscreen: () -> Unit,
    onClose: () -> Unit,
    onEnterPiP: () -> Unit,
    onRetry: () -> Unit,
    onTimeUpdate: (Float, Float) -> Unit,
    onPlayerStateChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val videoId = playerState.currentVideo?.id ?: ""
    var isControlsVisible by remember { mutableStateOf(true) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    // Index ứng viên stream đang thử (DASH -> HLS -> progressive, ...)
    var candidateIndex by remember(videoId) { mutableStateOf(0) }

    val exoPlayer = remember {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
    }

    // ------------------------------------------------------------------
    // ExoPlayer: sự kiện -> trạng thái dùng chung
    // ------------------------------------------------------------------
    DisposableEffect(videoId, playbackPlan) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> onPlayerStateChange(3)

                    Player.STATE_READY ->
                        onPlayerStateChange(if (exoPlayer.playWhenReady) 1 else 2)

                    Player.STATE_ENDED -> {
                        // Mã 4 = hết video -> ViewModel quyết định phát tiếp hay dừng
                        onPlayerStateChange(4)
                    }

                    // STATE_IDLE bỏ qua: khi chuyển sang ứng viên stream kế tiếp (sau lỗi),
                    // báo "tạm dừng" sẽ khiến video tiếp theo không tự phát.
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                // Ứng viên hiện tại lỗi -> thử ứng viên kế tiếp.
                // Hết ứng viên -> effect nạp stream báo thất bại cho UI.
                candidateIndex += 1
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    // Nạp stream cho ExoPlayer khi có kế hoạch mới / khi thử ứng viên kế tiếp
    LaunchedEffect(playbackPlan, candidateIndex, videoId) {
        val plan = playbackPlan ?: return@LaunchedEffect
        val source = plan.candidates.getOrNull(candidateIndex)
        if (source == null) {
            // Hết ứng viên: dừng lại và để UI hiện màn hình thử lại
            exoPlayer.pause()
            return@LaunchedEffect
        }
        exoPlayer.setMediaItem(
            MediaItem.Builder()
                .setUri(source.uri)
                .setMimeType(source.mimeType)
                .build()
        )
        exoPlayer.playWhenReady = playerState.isPlaying
        exoPlayer.prepare()
    }

    // Đồng bộ Phát/Tạm dừng từ trạng thái ViewModel xuống surface
    LaunchedEffect(playerState.isPlaying, videoId) {
        if (playerState.isPlaying) {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0)
            }
            exoPlayer.play()
        } else {
            exoPlayer.pause()
        }
    }

    // Đồng bộ tốc độ phát
    LaunchedEffect(playerState.playbackSpeed, videoId) {
        exoPlayer.setPlaybackParameters(PlaybackParameters(playerState.playbackSpeed))
    }

    // Tua theo trạng thái ViewModel. Ngưỡng 1.5s tránh vòng lặp với báo cáo tiến độ.
    LaunchedEffect(playerState.currentTimeSeconds, videoId) {
        val targetMs = (playerState.currentTimeSeconds * 1000f).toLong()
        val positionMs = exoPlayer.currentPosition
        if (abs(positionMs - targetMs) > 1500L) {
            exoPlayer.seekTo(targetMs)
        }
    }

    // Báo tiến độ về ViewModel (thanh tiến độ, MiniPlayerBar, lưu lịch sử xem)
    LaunchedEffect(videoId) {
        while (true) {
            val positionMs = exoPlayer.currentPosition
            val durationMs = exoPlayer.duration
            if (positionMs > 0 || durationMs > 0) {
                onTimeUpdate(
                    positionMs / 1000f,
                    if (durationMs > 0) durationMs / 1000f else 0f
                )
            }
            delay(500)
        }
    }

    // Auto-hide controls timer
    LaunchedEffect(isControlsVisible, playerState.isPlaying) {
        if (isControlsVisible && playerState.isPlaying) {
            delay(4000)
            isControlsVisible = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            exoPlayer.release()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                isControlsVisible = !isControlsVisible
            }
    ) {
        // ------------------------------------------------------------------
        // Surface chính: ExoPlayer (không dùng controller mặc định,
        // HUD tự vẽ bằng Compose ở dưới)
        // ------------------------------------------------------------------
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setBackgroundColor(android.graphics.Color.BLACK)
                    player = exoPlayer
                }
            },
            update = { playerView -> playerView.player = exoPlayer },
            modifier = Modifier.fillMaxSize()
        )

        // Đang chờ trích xuất nguồn phát -> vòng quay thay vì màn hình đen im lặng
        if (playbackPlan == null && !playbackFailed && videoId.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = CrimsonPrimary)
            }
        }

        // Không phát được video -> màn hình thử lại
        if (playbackFailed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Text(
                        text = "Không phát được video này",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Kiểm tra kết nối mạng rồi bấm thử lại",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary)
                    ) {
                        Text("Thử lại", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Overlay Controls HUD
        AnimatedVisibility(
            visible = isControlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("player_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Đóng trình phát",
                            tint = Color.White
                        )
                    }

                    Text(
                        text = playerState.currentVideo?.title ?: "Đang phát",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )

                    // Speed selector
                    Box {
                        IconButton(
                            onClick = { speedMenuExpanded = true },
                            modifier = Modifier.testTag("player_speed_btn")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Speed,
                                    contentDescription = "Tốc độ",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${playerState.playbackSpeed}x",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 2.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = speedMenuExpanded,
                            onDismissRequest = { speedMenuExpanded = false }
                        ) {
                            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                DropdownMenuItem(
                                    text = { Text("${speed}x") },
                                    onClick = {
                                        onSetPlaybackSpeed(speed)
                                        speedMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    // PiP Button
                    IconButton(
                        onClick = onEnterPiP,
                        modifier = Modifier.testTag("player_pip_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureInPictureAlt,
                            contentDescription = "Hình trong hình",
                            tint = Color.White
                        )
                    }
                }

                // Center Controls (Rewind 10s, Play/Pause, Forward 10s)
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    IconButton(
                        onClick = {
                            onRewind10()
                            val target = (playerState.currentTimeSeconds - 10f).coerceAtLeast(0f)
                            exoPlayer.seekTo((target * 1000f).toLong())
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_rewind_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay10,
                            contentDescription = "Tua lại 10 giây",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    // Play/Pause Circle
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(CrimsonPrimary)
                            .clickable {
                                onTogglePlayPause()
                            }
                            .testTag("player_play_pause_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (playerState.isBuffering && !playbackFailed) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (playerState.isPlaying) "Tạm dừng" else "Phát",
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            onForward10()
                            val target = playerState.currentTimeSeconds + 10f
                            exoPlayer.seekTo((target * 1000f).toLong())
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_forward_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Forward10,
                            contentDescription = "Tua tới 10 giây",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                // Bottom Controls & Fullscreen toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("player_fullscreen_btn")
                    ) {
                        Icon(
                            imageVector = if (playerState.isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            contentDescription = "Toàn màn hình",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}
