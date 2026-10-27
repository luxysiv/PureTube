@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.example.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.filled.KeyboardDoubleArrowRight
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.player.PlaybackPosition
import com.example.player.PurePlayerState
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * Lớp hiển thị video — **không** tạo hay giải phóng ExoPlayer.
 *
 * Player duy nhất do [com.example.player.PlaybackEngine] sở hữu, nên khi thu nhỏ
 * trình phát (Composable bị remove) audio vẫn tiếp tục. View này chỉ gắn player
 * vào `PlayerView`, vẽ HUD điều khiển và báo thao tác ngược lên ViewModel.
 *
 * [position] được truyền riêng để chỉ phần HUD recompose mỗi 500 ms, không kéo
 * theo toàn bộ màn hình.
 */
@Composable
fun PureVideoPlayerView(
    player: Player,
    playerState: PurePlayerState,
    positionFlow: StateFlow<PlaybackPosition>,
    isLive: Boolean,
    playbackFailed: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Float) -> Unit,
    onForward10: () -> Unit,
    onRewind10: () -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onSetQuality: (Int?) -> Unit,
    onToggleFullscreen: () -> Unit,
    onClose: () -> Unit,
    onEnterPiP: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit,
    failureDetail: String?,
    modifier: Modifier = Modifier
) {
    val video = playerState.currentVideo
    val position by positionFlow.collectAsStateWithLifecycle()
    var isControlsVisible by remember { mutableStateOf(true) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    var qualityMenuExpanded by remember { mutableStateOf(false) }

    // Kéo thanh tua: giữ vị trí đang kéo để thanh không bị ticker giật lại.
    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableStateOf(0f) }

    // Phản hồi double-tap kiểu YouTube (tua 10 giây / play-pause)
    var tapFlash by remember { mutableStateOf(TapFlash.Rewind) }
    var tapFlashId by remember { mutableStateOf(0) }
    var tapFlashVisible by remember { mutableStateOf(false) }
    LaunchedEffect(tapFlashId) {
        if (tapFlashId > 0) {
            tapFlashVisible = true
            delay(700)
            tapFlashVisible = false
        }
    }

    val currentOnRewind10 by rememberUpdatedState(onRewind10)
    val currentOnForward10 by rememberUpdatedState(onForward10)
    val currentOnTogglePlayPause by rememberUpdatedState(onTogglePlayPause)

    // Tự ẩn HUD sau 4 giây khi đang phát (giống YouTube).
    LaunchedEffect(isControlsVisible, playerState.isPlaying) {
        if (isControlsVisible && playerState.isPlaying) {
            delay(4000)
            isControlsVisible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(isLive, playbackFailed) {
                detectTapGestures(
                    onTap = { isControlsVisible = !isControlsVisible },
                    onDoubleTap = { offset ->
                        if (!playbackFailed) {
                            val third = size.width / 3f
                            when {
                                offset.x < third && !isLive -> {
                                    currentOnRewind10()
                                    tapFlash = TapFlash.Rewind
                                    tapFlashId++
                                }

                                offset.x > third * 2 && !isLive -> {
                                    currentOnForward10()
                                    tapFlash = TapFlash.Forward
                                    tapFlashId++
                                }

                                offset.x in third..(third * 2) -> {
                                    currentOnTogglePlayPause()
                                    tapFlash = TapFlash.Toggle
                                    tapFlashId++
                                }
                            }
                        }
                    }
                )
            }
    ) {
        // ------------------------------------------------------------------
        // Surface: gắn player dùng chung. Không release ở đây.
        // ------------------------------------------------------------------
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setBackgroundColor(android.graphics.Color.BLACK)
                    this.player = player
                }
            },
            update = { playerView ->
                if (playerView.player !== player) playerView.player = player
            },
            onRelease = { playerView -> playerView.player = null },
            modifier = Modifier.fillMaxSize()
        )

        // Phản hồi khi double-tap: ‹‹‹ 10 giây / ››› 10 giây / play-pause
        AnimatedVisibility(
            visible = tapFlashVisible,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f))
            ) {
                when (tapFlash) {
                    TapFlash.Rewind -> SeekFlash(
                        forward = false,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )

                    TapFlash.Forward -> SeekFlash(
                        forward = true,
                        modifier = Modifier.align(Alignment.CenterEnd)
                    )

                    TapFlash.Toggle -> PlayPauseFlash(
                        playing = playerState.isPlaying,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }

        if (playbackFailed) {
            PlaybackError(onRetry = onRetry, detail = failureDetail)
        }

        // ------------------------------------------------------------------
        // HUD điều khiển
        // ------------------------------------------------------------------
        AnimatedVisibility(
            visible = isControlsVisible || playbackFailed,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x33000000))
            ) {
                // Hàng trên: đóng • tiêu đề • chất lượng • PiP • toàn màn hình
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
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
                        text = video?.title ?: "Đang phát",
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp)
                    )

                    // Chất lượng
                    Box {
                        Text(
                            text = playerState.selectedQuality,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { qualityMenuExpanded = true }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("player_quality_btn")
                        )
                        DropdownMenu(
                            expanded = qualityMenuExpanded,
                            onDismissRequest = { qualityMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Tự động") },
                                onClick = {
                                    onSetQuality(null)
                                    qualityMenuExpanded = false
                                }
                            )
                            playerState.availableQualities.forEach { height ->
                                DropdownMenuItem(
                                    text = { Text("${height}p") },
                                    onClick = {
                                        onSetQuality(height)
                                        qualityMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onEnterPiP,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("player_pip_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureInPictureAlt,
                            contentDescription = "Hình trong hình",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("player_fullscreen_btn")
                    ) {
                        Icon(
                            imageVector = if (playerState.isFullscreen) {
                                Icons.Default.FullscreenExit
                            } else {
                                Icons.Default.Fullscreen
                            },
                            contentDescription = "Toàn màn hình",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Vòng xoay khi đệm dữ liệu
                if (playerState.isBuffering && !playbackFailed) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(44.dp),
                        strokeWidth = 3.dp
                    )
                }

                // Nút play lớn giữa màn hình đã bỏ: double-tap giữa để play/pause
                // giống YouTube, tránh trùng với nút play ở thanh điều khiển dưới.

                // Cụm điều khiển dưới
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Color(0x77000000))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    if (isLive) {
                        Row(
                            modifier = Modifier.padding(bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(CrimsonPrimary)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = "TRỰC TIẾP",
                                color = CrimsonPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Slider(
                            value = if (isSeeking) seekFraction else position.progressFraction,
                            onValueChange = { fraction ->
                                isSeeking = true
                                seekFraction = fraction
                            },
                            onValueChangeFinished = {
                                if (position.durationSeconds > 0f) {
                                    onSeekTo(seekFraction * position.durationSeconds)
                                }
                                isSeeking = false
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = CrimsonPrimary,
                                activeTrackColor = CrimsonPrimary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(24.dp)
                                .testTag("player_seekbar")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isLive) {
                                "Trực tiếp"
                            } else {
                                "${position.formattedCurrentTime} / ${position.formattedDuration}"
                            },
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )

                        Spacer(modifier = Modifier.weight(1f))

                        IconButton(
                            onClick = onRewind10,
                            enabled = !isLive,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("player_rewind_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay10,
                                contentDescription = "Tua lại 10 giây",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        IconButton(
                            onClick = onTogglePlayPause,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("player_play_pause_btn")
                        ) {
                            Icon(
                                imageVector = if (playerState.isPlaying) {
                                    Icons.Default.Pause
                                } else {
                                    Icons.Default.PlayArrow
                                },
                                contentDescription = if (playerState.isPlaying) "Tạm dừng" else "Phát",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        IconButton(
                            onClick = onForward10,
                            enabled = !isLive,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("player_forward_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Forward10,
                                contentDescription = "Tua tới 10 giây",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        IconButton(
                            onClick = onNext,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("player_next_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = "Video tiếp theo",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        Box {
                            Text(
                                text = "${formatSpeed(playerState.playbackSpeed)}x",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { speedMenuExpanded = true }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("player_speed_btn")
                            )

                            DropdownMenu(
                                expanded = speedMenuExpanded,
                                onDismissRequest = { speedMenuExpanded = false }
                            ) {
                                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                    DropdownMenuItem(
                                        text = { Text("${formatSpeed(speed)}x") },
                                        onClick = {
                                            onSetPlaybackSpeed(speed)
                                            speedMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaybackError(onRetry: () -> Unit, detail: String?) {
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
                text = "Kiểm tra kết nối mạng rồi bấm thử lại.",
                color = TextSecondary,
                fontSize = 13.sp
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    text = "Chi tiết: $detail",
                    color = TextSecondary,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary)
            ) {
                Text("Thử lại", fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun formatSpeed(speed: Float): String =
    if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()

/** Loại phản hồi hiển thị sau khi double-tap vào vùng video. */
private enum class TapFlash { Rewind, Forward, Toggle }

/** Ba mũi tên + "10 giây", giống hiệu ứng tua của YouTube. */
@Composable
private fun SeekFlash(forward: Boolean, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.padding(horizontal = 26.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            repeat(3) { index ->
                Icon(
                    imageVector = if (forward) {
                        Icons.Default.KeyboardDoubleArrowRight
                    } else {
                        Icons.Default.KeyboardDoubleArrowLeft
                    },
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.4f + 0.2f * (index + 1)),
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Text(
            text = "10 giây",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/** Biểu tượng play/pause thoáng qua khi double-tap giữa màn hình. */
@Composable
private fun PlayPauseFlash(playing: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(76.dp)
            .clip(CircleShape)
            .background(Color(0x66000000)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(42.dp)
        )
    }
}
