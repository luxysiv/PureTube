@file:OptIn(
    androidx.media3.common.util.UnstableApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.luxysiv.puretube.ui.player

import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.filled.KeyboardDoubleArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.SponsorSegment
import com.luxysiv.puretube.player.AutoPlayMode
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.ui.theme.YouTubeRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * Lớp hiển thị video — **không** tạo hay giải phóng ExoPlayer.
 *
 * Player duy nhất do [com.luxysiv.puretube.player.PlaybackEngine] sở hữu, nên khi thu nhỏ
 * trình phát (Composable bị remove) audio vẫn tiếp tục. View này chỉ gắn player
 * vào `PlayerView`, vẽ HUD điều khiển và báo thao tác ngược lên ViewModel.
 *
 * HUD được thiết kế theo trình phát YouTube:
 *  - lớp mờ gradient trên/dưới;
 *  - thanh tiến trình đỏ tràn hai mép, thời gian hiện tại/tổng và còn lại;
 *  - cụm giữa: video trước • play/pause lớn • video kế tiếp (video trước mờ
 *    khi không còn bài trước);
 *  - hàng trên: thu nhỏ, tiêu đề/kênh, tự động phát, PiP;
 *  - hàng dưới: danh sách kết hợp, phụ đề, cài đặt, toàn màn hình;
 *    nút tua 10 giây xuất hiện khi toàn màn hình;
 *  - cài đặt chất lượng, tốc độ phát và phụ đề;
 *  - phụ đề canh giữa, cỡ chữ co giãn theo khung hình, nền đen mờ dễ đọc;
 *  - khóa điều khiển khi xem toàn màn hình, tự ẩn HUD, chạm để hiện lại;
 *  - chạm đúp bên trái/phải để tua 10 giây, chạm đúp giữa để play/pause;
 *  - kéo ngang trên video để tua nhanh (có xem trước thời gian).
 *
 * [positionFlow] được truyền riêng để chỉ phần HUD recompose mỗi 500 ms, không kéo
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
    onToggleSkipSilence: () -> Unit,
    onResetPlaybackParameters: () -> Unit,
    onSetQuality: (Int?) -> Unit,
    onToggleCaptions: () -> Unit,
    onSelectCaptionLanguage: (String) -> Unit,
    onToggleFullscreen: () -> Unit,
    onSkipSponsor: () -> Unit,
    onUnskipSponsor: () -> Unit,
    onClose: () -> Unit,
    onEnterPiP: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    /** Có video trước để quay lại hay không (bài đầu tiên thì nút bị mờ). */
    hasPrevious: Boolean = false,
    /** Chế độ tự động phát hiện tại: tắt, phát bài kế tiếp hoặc lặp 1 bài. */
    autoPlayMode: AutoPlayMode = AutoPlayMode.NEXT,
    /** Chọn chế độ tự động phát từ menu của nút trên HUD. */
    onSetAutoPlayMode: (AutoPlayMode) -> Unit = {},
    onRetry: () -> Unit,
    failureDetail: String?,
    modifier: Modifier = Modifier,
    /** Vuốt xuống trên vùng video: báo tổng quãng kéo để màn hình thu nhỏ dần. */
    onSwipeDown: (Float) -> Unit = {},
    /** Thả tay sau khi vuốt xuống: cha quyết định thu nhỏ hay bật lại. */
    onSwipeDownEnd: () -> Unit = {},
    /** Có "Danh sách kết hợp" để mở từ HUD hay không. */
    hasMix: Boolean = false,
    /** Mở danh sách kết hợp ngay trong trình phát (không cần thẻ trên trang xem). */
    onOpenMix: () -> Unit = {}
) {
    val video = playerState.currentVideo
    val position by positionFlow.collectAsStateWithLifecycle()
    val latestPosition by rememberUpdatedState(position)

    // Kiểu chữ phụ đề dùng chung: trắng, viền bóng nhẹ, nền đen mờ để đọc
    // được trên cả cảnh sáng lẫn tối mà không bị chói như nền đen đặc.
    val captionStyle = remember {
        CaptionStyleCompat(
            android.graphics.Color.WHITE,
            android.graphics.Color.TRANSPARENT,
            android.graphics.Color.argb(0xB3, 0, 0, 0),
            CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
            android.graphics.Color.BLACK,
            Typeface.create("sans-serif-medium", Typeface.NORMAL)
        )
    }
    val playerViewRef = remember { arrayOfNulls<PlayerView>(1) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Tăng mỗi khi app quay lại sau khi màn hình tắt. Đổi key sẽ tạo lại
    // AndroidView với TextureView hoàn toàn mới, vì texture cũ có thể đã bị
    // huỷ và không còn nhận frame (âm thanh vẫn phát, hình đứng yên).
    var surfaceEpoch by remember { mutableStateOf(0) }

    // ExoPlayer chỉ nhớ một TextureView cho mỗi player. Sau khi tắt/mở màn
    // hình (hoặc quay lại từ mini player), texture của trang xem có thể không
    // tự được gắn lại. Gắn lại texture mỗi lần Activity resume, giống mini
    // player; nếu Activity vừa đi qua trạng thái stop thì tạo lại surface.
    DisposableEffect(lifecycleOwner, player) {
        var wasStopped = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> wasStopped = true

                Lifecycle.Event.ON_START -> {
                    if (wasStopped) {
                        wasStopped = false
                        surfaceEpoch++
                    }
                }

                Lifecycle.Event.ON_RESUME -> {
                    val view = playerViewRef[0] ?: return@LifecycleEventObserver
                    val textureView = view.videoSurfaceView as? TextureView
                        ?: return@LifecycleEventObserver
                    player.setVideoTextureView(textureView)
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Đổi toàn màn hình làm cửa sổ xoay/đổi kích thước, và texture có thể bị
    // tái tạo. Gắn lại texture sau khi layout ổn định để trình phát chính luôn
    // giữ surface, kể cả khi mini player ở Activity phía sau từng giành mất.
    val configuration = LocalConfiguration.current
    LaunchedEffect(
        playerState.isFullscreen,
        configuration.orientation,
        configuration.screenWidthDp,
        configuration.screenHeightDp
    ) {
        val view = playerViewRef[0] ?: return@LaunchedEffect
        view.post {
            val textureView = view.videoSurfaceView as? TextureView
            if (textureView != null) player.setVideoTextureView(textureView)
        }
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableStateOf(0) }
    var settingsOpen by remember { mutableStateOf(false) }
    var isLocked by remember { mutableStateOf(false) }

    // Kéo thanh tua: giữ vị trí đang kéo để thanh không bị ticker giật lại.
    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableStateOf(0f) }

    // Phản hồi double-tap kiểu YouTube (tua 10 giây / play-pause).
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

    // Phụ đề: lấy danh sách track thật của Media3 để hiển thị đúng ngôn ngữ.
    // Việc chọn track nằm ở PlaybackEngine để lựa chọn được nhớ qua các video.
    var captionTracks by remember(player) {
        mutableStateOf(player.currentTracks.captionTrackOptions())
    }
    var selectedCaptionLanguage by remember(player) {
        mutableStateOf(player.currentTracks.selectedTextLanguage().orEmpty())
    }
    var activeVideoHeight by remember(player) {
        mutableStateOf(player.currentTracks.selectedVideoHeight())
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                captionTracks = tracks.captionTrackOptions()
                selectedCaptionLanguage = tracks.selectedTextLanguage().orEmpty()
                activeVideoHeight = tracks.selectedVideoHeight()
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // Phụ đề YouTube (WebVTT) mang theo thiết lập `align:start position:0%`
    // nên Media3 vẽ chữ dạt sang trái thay vì canh giữa. Chuẩn hoá lại cue
    // sau khi PlayerView xử lý để phụ đề luôn nằm giữa và đúng cỡ chữ của
    // ứng dụng. Dùng post() để chắc chắn chạy sau listener nội bộ của
    // PlayerView, tránh bị ghi đè bởi cue gốc.
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onCues(cueGroup: CueGroup) {
                val subtitleView = playerViewRef[0]?.subtitleView ?: return
                subtitleView.post {
                    subtitleView.setCues(cueGroup.cues.centeredCues())
                }
            }
        }
        player.addListener(listener)
        if (player.isCommandAvailable(Player.COMMAND_GET_TEXT)) {
            playerViewRef[0]?.subtitleView?.setCues(
                player.currentCues.cues.centeredCues()
            )
        }
        onDispose { player.removeListener(listener) }
    }

    val hasCaptions = captionTracks.isNotEmpty()
    val captionsEnabled = playerState.captionsEnabled
    // Ưu tiên track đang thực sự được chọn; nếu chưa có thì dùng ngôn ngữ đã nhớ.
    val activeCaptionLanguage = selectedCaptionLanguage.ifBlank {
        playerState.captionLanguageTag
    }

    fun touchControls() {
        controlsVisible = true
        interactionTick++
    }

    // Tự ẩn HUD sau 3,5 giây khi đang phát (giống YouTube).
    LaunchedEffect(
        controlsVisible,
        playerState.isPlaying,
        settingsOpen,
        isLocked,
        interactionTick
    ) {
        if (controlsVisible && playerState.isPlaying && !settingsOpen && !isLocked) {
            delay(3500)
            controlsVisible = false
        }
    }

    // Video dừng (hết bài, mất focus...) thì luôn hiện lại điều khiển.
    LaunchedEffect(playerState.isPlaying) {
        if (!playerState.isPlaying) controlsVisible = true
    }

    // Khóa chỉ dành cho toàn màn hình; thoát toàn màn hình thì tự mở khóa.
    LaunchedEffect(playerState.isFullscreen) {
        if (!playerState.isFullscreen) isLocked = false
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(isLive, playbackFailed, isLocked) {
                detectTapGestures(
                    onTap = {
                        if (!playbackFailed && !isLocked) {
                            if (controlsVisible) {
                                controlsVisible = false
                            } else {
                                touchControls()
                            }
                        }
                    },
                    onDoubleTap = { offset ->
                        if (!playbackFailed && !isLocked) {
                            val third = size.width / 3f
                            when {
                                offset.x < third && !isLive -> {
                                    onRewind10()
                                    tapFlash = TapFlash.Rewind
                                    tapFlashId++
                                    touchControls()
                                }

                                offset.x > third * 2 && !isLive -> {
                                    onForward10()
                                    tapFlash = TapFlash.Forward
                                    tapFlashId++
                                    touchControls()
                                }

                                offset.x in third..(third * 2) -> {
                                    onTogglePlayPause()
                                    tapFlash = TapFlash.Toggle
                                    tapFlashId++
                                    touchControls()
                                }
                            }
                        }
                    }
                )
            }
            // Kéo ngang trên video để tua, giống thao tác vuốt của YouTube.
            .pointerInput(isLive, playbackFailed, isLocked, position.durationSeconds) {
                if (!isLive && !playbackFailed && !isLocked) {
                    var dragSeconds = 0f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragSeconds = latestPosition.currentSeconds
                            isSeeking = true
                            seekFraction = latestPosition.progressFraction
                            touchControls()
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val duration = latestPosition.durationSeconds
                            if (duration > 0f) {
                                dragSeconds = (dragSeconds + dragAmount / size.width * duration)
                                    .coerceIn(0f, duration)
                                seekFraction = dragSeconds / duration
                            }
                        },
                        onDragEnd = {
                            if (latestPosition.durationSeconds > 0f) {
                                onSeekTo(dragSeconds)
                            }
                            isSeeking = false
                        },
                        onDragCancel = { isSeeking = false }
                    )
                }
            }
            // Vuốt xuống trên video để thu nhỏ trình phát như YouTube. Chỉ bật
            // khi đang xem thường (không khóa điều khiển, không toàn màn hình).
            .pointerInput(isLocked, playerState.isFullscreen, playbackFailed) {
                if (!isLocked && !playerState.isFullscreen && !playbackFailed) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { change, dragAmount ->
                            if (dragAmount > 0f) {
                                change.consume()
                                onSwipeDown(dragAmount)
                            }
                        },
                        onDragEnd = { onSwipeDownEnd() },
                        onDragCancel = { onSwipeDownEnd() }
                    )
                }
            }
    ) {
        // Nút play giữa co lại ở khung 16:9 thấp để không chạm thanh tua.
        val compactCenter = maxHeight < 220.dp
        val centerPlaySize = if (compactCenter) 56.dp else 72.dp
        val centerIconSize = if (compactCenter) 32.dp else 42.dp

        // Phụ đề co giãn theo chiều cao khung hình: đủ đọc ở khung 16:9 trên
        // điện thoại nhưng không phình quá to khi xem toàn màn hình.
        val captionTextSizeSp = (maxHeight.value * 0.08f).coerceIn(16f, 22f)
        // Đặt phụ đề sát đáy: mục tiêu cách đáy 24dp ở khung lớn và không
        // vượt quá 10% chiều cao. Các mức trước (72dp/64dp, tới 20–35%)
        // vẫn bị đẩy lên quá cao ở khung 16:9 dọc trên điện thoại.
        val captionBottomPadding = if (maxHeight.value > 0f) {
            (24f / maxHeight.value).coerceIn(0.04f, 0.10f)
        } else {
            0.08f
        }

        // ------------------------------------------------------------------
        // Surface: gắn player dùng chung. Không release ở đây.
        // ------------------------------------------------------------------
        key(surfaceEpoch) {
            AndroidView(
                factory = { ctx ->
                    // TextureView (khai báo trong view_player.xml) thay cho
                    // SurfaceView mặc định: SurfaceView có thể mất surface khi tắt
                    // màn hình và không gắn lại sau khi mở khoá, khiến video đen dù
                    // âm thanh vẫn phát.
                    val view = LayoutInflater.from(ctx)
                        .inflate(R.layout.view_player, null) as PlayerView
                    view.apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setBackgroundColor(android.graphics.Color.BLACK)
                        playerViewRef[0] = this
                        this.player = player
                        subtitleView?.apply {
                            setApplyEmbeddedStyles(false)
                            setApplyEmbeddedFontSizes(false)
                            setStyle(captionStyle)
                            setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, captionTextSizeSp)
                            setBottomPaddingFraction(captionBottomPadding)
                            // Chừa lề hai bên để câu phụ đề dài không dính sát mép.
                            val side = (16 * resources.displayMetrics.density).toInt()
                            setPadding(side, 0, side, 0)
                        }
                    }
                },
                update = { playerView ->
                    playerViewRef[0] = playerView
                    if (playerView.player !== player) playerView.player = player
                    playerView.subtitleView?.apply {
                        setStyle(captionStyle)
                        setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, captionTextSizeSp)
                        setBottomPaddingFraction(captionBottomPadding)
                    }
                },
                onRelease = { playerView ->
                    // Chỉ nhả khi đây vẫn là view đang hoạt động. Khi đổi
                    // surfaceEpoch, view mới có thể đã gắn player trước; nếu
                    // view cũ gọi player = null sau đó thì ExoPlayer sẽ nhả
                    // luôn texture mới và hình lại đứng yên.
                    if (playerViewRef[0] === playerView) {
                        playerViewRef[0] = null
                        playerView.player = null
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Phản hồi khi double-tap: ‹‹‹ 10 giây / ››› 10 giây / play-pause.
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

        // Vòng xoay đệm dữ liệu luôn hiển thị (kể cả khi HUD đang ẩn).
        if (playerState.isBuffering && !playbackFailed) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp),
                strokeWidth = 3.dp
            )
        }

        // ------------------------------------------------------------------
        // HUD điều khiển
        // ------------------------------------------------------------------
        AnimatedVisibility(
            visible = controlsVisible && !isLocked && !playbackFailed,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Lớp mờ trên: đảm bảo tiêu đề/nút luôn đọc được trên video sáng.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(112.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.82f),
                                    Color.Black.copy(alpha = 0.36f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                // Lớp mờ dưới: nền cho thanh tiến trình và cụm điều khiển.
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(152.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.52f),
                                    Color.Black.copy(alpha = 0.88f)
                                )
                            )
                        )
                )

                // Hàng trên kiểu YouTube: thu nhỏ • tiêu đề/kênh • hành động.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(start = 4.dp, end = 4.dp, top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            touchControls()
                            onClose()
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("player_close_btn")
                    ) {
                        Icon(
                            imageVector = if (playerState.isFullscreen) {
                                Icons.AutoMirrored.Filled.ArrowBack
                            } else {
                                Icons.Default.KeyboardArrowDown
                            },
                            contentDescription = "Thu nhỏ trình phát",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp, end = 6.dp)
                    ) {
                        Text(
                            text = video?.title ?: "Đang phát",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!video?.channelTitle.isNullOrBlank()) {
                            Text(
                                text = video?.channelTitle.orEmpty(),
                                color = Color.White.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Tự động phát nằm ngay trong trình phát (thay chỗ nút
                    // danh sách kết hợp cũ). Chạm để xoay vòng: tắt → phát bài
                    // kế tiếp → chỉ lặp 1 bài → tắt.
                    PlayerIconButton(
                        icon = if (autoPlayMode == AutoPlayMode.ONE) {
                            Icons.Default.RepeatOne
                        } else {
                            Icons.Default.Autorenew
                        },
                        contentDescription = "Tự động phát: ${autoPlayMode.label()}",
                        tint = if (autoPlayMode == AutoPlayMode.OFF) {
                            Color.White.copy(alpha = 0.62f)
                        } else {
                            YouTubeRed
                        },
                        testTag = "player_autoplay_btn",
                        onClick = {
                            touchControls()
                            onSetAutoPlayMode(autoPlayMode.next())
                        }
                    )

                    PlayerIconButton(
                        icon = Icons.Default.PictureInPictureAlt,
                        contentDescription = "Hình trong hình",
                        testTag = "player_pip_btn",
                        onClick = {
                            touchControls()
                            onEnterPiP()
                        }
                    )
                }

                // Cụm điều khiển giữa kiểu YouTube: video trước • play/pause
                // lớn • video kế tiếp. Nút video trước bị mờ khi đang ở bài
                // đầu tiên để người dùng biết không còn gì phía trước.
                if (!playerState.isBuffering) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerIconButton(
                            icon = Icons.Default.SkipPrevious,
                            contentDescription = "Video trước",
                            tint = if (hasPrevious) {
                                Color.White
                            } else {
                                Color.White.copy(alpha = 0.3f)
                            },
                            testTag = "player_previous_btn",
                            buttonSize = 52.dp,
                            iconSize = 34.dp,
                            onClick = {
                                if (hasPrevious) {
                                    touchControls()
                                    onPrevious()
                                }
                            }
                        )

                        Box(
                            modifier = Modifier
                                .size(centerPlaySize)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.46f))
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = {
                                            touchControls()
                                            onTogglePlayPause()
                                        }
                                    )
                                }
                                .testTag("player_center_play_btn"),
                            contentAlignment = Alignment.Center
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
                                tint = Color.White,
                                modifier = Modifier.size(centerIconSize)
                            )
                        }

                        PlayerIconButton(
                            icon = Icons.Default.SkipNext,
                            contentDescription = "Video tiếp theo",
                            testTag = "player_next_btn",
                            buttonSize = 52.dp,
                            iconSize = 34.dp,
                            onClick = {
                                touchControls()
                                onNext()
                            }
                        )
                    }
                }

                // Cụm điều khiển dưới
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                ) {
                    // Thời gian kiểu YouTube: hiện tại / tổng ở trái, còn lại ở phải.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isLive) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(YouTubeRed)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = "TRỰC TIẾP",
                                color = YouTubeRed,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = if (isSeeking) {
                                    PlaybackPosition.formatTime(
                                        (seekFraction * position.durationSeconds).toLong()
                                    )
                                } else {
                                    position.formattedCurrentTime
                                },
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = " / ${position.formattedDuration}",
                                color = Color.White.copy(alpha = 0.64f),
                                fontSize = 12.sp
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        if (!isLive && position.durationSeconds > 0f) {
                            val remaining = (
                                position.durationSeconds -
                                    if (isSeeking) {
                                        seekFraction * position.durationSeconds
                                    } else {
                                        position.currentSeconds
                                    }
                                ).coerceAtLeast(0f)
                            Text(
                                text = "-${PlaybackPosition.formatTime(remaining.toLong())}",
                                color = Color.White.copy(alpha = 0.64f),
                                fontSize = 12.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    if (isLive) {
                        // Thanh "live edge": không tua được, giống YouTube.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color.White.copy(alpha = 0.28f))
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(64.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(YouTubeRed)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(YouTubeRed)
                                )
                            }
                        }
                    } else {
                        // Thanh tua tràn hai mép như YouTube mobile.
                        PlayerTimeline(
                            position = position,
                            isSeeking = isSeeking,
                            seekFraction = seekFraction,
                            sponsorSegments = playerState.sponsorSegments,
                            onSeekStart = { fraction ->
                                isSeeking = true
                                seekFraction = fraction
                                touchControls()
                            },
                            onSeekChange = { fraction ->
                                seekFraction = fraction
                            },
                            onSeekEnd = {
                                if (position.durationSeconds > 0f) {
                                    onSeekTo(seekFraction * position.durationSeconds)
                                }
                                isSeeking = false
                                touchControls()
                            }
                        )
                    }

                    // Hàng nút kiểu YouTube: danh sách kết hợp ở trái, phụ đề +
                    // cài đặt + toàn màn hình ở phải. Play/pause và video
                    // trước/kế tiếp đã nằm ở cụm giữa. Nút tua 10 giây chỉ hiện
                    // khi toàn màn hình; ở chế độ thường vẫn tua bằng chạm đúp
                    // hoặc kéo ngang.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasMix) {
                            PlayerIconButton(
                                icon = Icons.Filled.PlaylistPlay,
                                contentDescription = "Danh sách kết hợp",
                                testTag = "player_mix_btn",
                                onClick = {
                                    touchControls()
                                    onOpenMix()
                                }
                            )
                        }

                        if (playerState.isFullscreen) {
                            PlayerIconButton(
                                icon = Icons.Default.Replay10,
                                contentDescription = "Tua lại 10 giây",
                                onClick = {
                                    touchControls()
                                    onRewind10()
                                }
                            )

                            PlayerIconButton(
                                icon = Icons.Default.Forward10,
                                contentDescription = "Tua tới 10 giây",
                                onClick = {
                                    touchControls()
                                    onForward10()
                                }
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        if (hasCaptions) {
                            PlayerIconButton(
                                icon = Icons.Default.Subtitles,
                                contentDescription = if (captionsEnabled) {
                                    "Tắt phụ đề"
                                } else {
                                    "Bật phụ đề"
                                },
                                tint = if (captionsEnabled) YouTubeRed else Color.White,
                                testTag = "player_captions_btn",
                                onClick = {
                                    touchControls()
                                    onToggleCaptions()
                                }
                            )
                        }

                        PlayerIconButton(
                            icon = Icons.Default.Settings,
                            contentDescription = "Cài đặt trình phát",
                            testTag = "player_settings_btn",
                            onClick = {
                                touchControls()
                                settingsOpen = true
                            }
                        )

                        PlayerIconButton(
                            icon = if (playerState.isFullscreen) {
                                Icons.Default.FullscreenExit
                            } else {
                                Icons.Default.Fullscreen
                            },
                            contentDescription = if (playerState.isFullscreen) {
                                "Thoát toàn màn hình"
                            } else {
                                "Toàn màn hình"
                            },
                            testTag = "player_fullscreen_btn",
                            onClick = {
                                touchControls()
                                onToggleFullscreen()
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                }

                // Khóa điều khiển chỉ xuất hiện khi xem toàn màn hình.
                if (playerState.isFullscreen) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, bottom = 88.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.42f))
                            .clickable {
                                isLocked = true
                                controlsVisible = false
                            }
                            .testTag("player_lock_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Khóa điều khiển",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // SponsorBlock: nút Bỏ qua/Hoàn tác luôn hiển thị, kể cả khi HUD đã ẩn.
        val sponsorAction = when {
            isLocked || playbackFailed -> null
            !playerState.sponsorShowSkipButton -> null
            playerState.sponsorCanUnskip -> "Hoàn tác" to onUnskipSponsor
            playerState.sponsorManualSegment != null -> {
                val label = playerState.sponsorManualSegment?.categoryInfo?.label
                (if (label.isNullOrBlank()) "Bỏ qua đoạn" else "Bỏ qua $label") to
                    onSkipSponsor
            }
            else -> null
        }
        if (sponsorAction != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 96.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { sponsorAction.second() }
                    .testTag("player_sponsor_skip_btn"),
                color = Color.White
            ) {
                Text(
                    text = sponsorAction.first,
                    color = Color.Black,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                )
            }
        }

        // Khi khóa: chỉ còn nút mở khóa, tránh chạm nhầm.
        if (isLocked) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, bottom = 20.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable {
                        isLocked = false
                        touchControls()
                    }
                    .testTag("player_unlock_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.LockOpen,
                    contentDescription = "Mở khóa điều khiển",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        if (playbackFailed) {
            PlaybackError(
                onRetry = onRetry,
                detail = failureDetail,
                waitingForNetwork = playerState.isWaitingForNetwork
            )
        }
    }

    if (settingsOpen) {
        PlayerSettingsSheet(
            playerState = playerState,
            captionTracks = captionTracks,
            activeCaptionLanguage = activeCaptionLanguage,
            activeVideoHeight = activeVideoHeight,
            onToggleCaptions = onToggleCaptions,
            onSelectCaptionLanguage = onSelectCaptionLanguage,
            onSetQuality = onSetQuality,
            onSetPlaybackSpeed = onSetPlaybackSpeed,
            onToggleSkipSilence = onToggleSkipSilence,
            onResetPlaybackParameters = onResetPlaybackParameters,
            onDismiss = { settingsOpen = false }
        )
    }
}

/* ------------------------------------------------------------------------- */
/* Thanh tiến trình                                                           */
/* ------------------------------------------------------------------------- */

@Composable
private fun PlayerTimeline(
    position: PlaybackPosition,
    isSeeking: Boolean,
    seekFraction: Float,
    sponsorSegments: List<SponsorSegment> = emptyList(),
    onSeekStart: (Float) -> Unit,
    onSeekChange: (Float) -> Unit,
    onSeekEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Nội suy giữa các lần ticker cập nhật để vạch đỏ chạy mượt như YouTube.
    val played by animateFloatAsState(
        targetValue = if (isSeeking) seekFraction else position.progressFraction,
        animationSpec = if (isSeeking) {
            snap()
        } else {
            tween(durationMillis = 500, easing = LinearEasing)
        },
        label = "timeline_progress"
    )
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(22.dp)
            .testTag("player_seekbar")
            .pointerInput(position.durationSeconds) {
                if (position.durationSeconds > 0f) {
                    detectTapGestures { offset ->
                        val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onSeekStart(fraction)
                        onSeekEnd()
                    }
                }
            }
            .pointerInput(position.durationSeconds) {
                if (position.durationSeconds > 0f) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            onSeekStart(
                                (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            )
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            onSeekChange(
                                (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            )
                        },
                        onDragEnd = { onSeekEnd() },
                        onDragCancel = { onSeekEnd() }
                    )
                }
            }
    ) {
        val trackHeight = 2.5.dp.toPx()
        val centerY = size.height / 2f
        val buffered = position.bufferedFraction.coerceIn(0f, 1f)

        drawRoundRect(
            color = Color.White.copy(alpha = 0.28f),
            topLeft = Offset(0f, centerY - trackHeight / 2f),
            size = Size(size.width, trackHeight),
            cornerRadius = CornerRadius(trackHeight / 2f)
        )
        if (buffered > 0f) {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.44f),
                topLeft = Offset(0f, centerY - trackHeight / 2f),
                size = Size(size.width * buffered, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f)
            )
        }

        // SponsorBlock: tô màu đoạn trực tiếp lên rãnh tua thay vì vẽ một
        // thanh marker riêng phía trên. Đoạn được vẽ dày hơn rãnh một chút
        // để khi phần đã phát (màu đỏ) phủ lên vẫn còn thấy viền màu category.
        if (position.durationSeconds > 0f && sponsorSegments.isNotEmpty()) {
            val durationMs = position.durationSeconds * 1000f
            val segmentHeight = 5.dp.toPx()
            sponsorSegments.forEach { segment ->
                val start = (segment.startMs / durationMs).coerceIn(0f, 1f)
                val end = (segment.endMs / durationMs).coerceIn(0f, 1f)
                if (end <= start) return@forEach
                val color = segment.categoryInfo?.colorArgb
                    ?.let { Color(it) }
                    ?: Color.White.copy(alpha = 0.7f)
                drawRoundRect(
                    color = color,
                    topLeft = Offset(size.width * start, centerY - segmentHeight / 2f),
                    size = Size(
                        (size.width * (end - start)).coerceAtLeast(2.dp.toPx()),
                        segmentHeight
                    ),
                    cornerRadius = CornerRadius(segmentHeight / 2f)
                )
            }
        }

        drawRoundRect(
            color = YouTubeRed,
            topLeft = Offset(0f, centerY - trackHeight / 2f),
            size = Size(size.width * played.coerceIn(0f, 1f), trackHeight),
            cornerRadius = CornerRadius(trackHeight / 2f)
        )
        drawCircle(
            color = YouTubeRed,
            radius = if (isSeeking) 8.dp.toPx() else 5.dp.toPx(),
            center = Offset(size.width * played.coerceIn(0f, 1f), centerY)
        )
    }
}

/* ------------------------------------------------------------------------- */
/* Bảng cài đặt trình phát                                                    */
/* ------------------------------------------------------------------------- */

private val speedOptions = listOf(
    0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f,
    2.0f, 2.25f, 2.5f, 2.75f, 3.0f
)

/** Ba nhóm cài đặt, mỗi nhóm là một tab/chế độ thay vì một thẻ dài. */
private enum class PlayerSettingsTab(val label: String, val icon: ImageVector) {
    Quality(label = "Chất lượng", icon = Icons.Default.HighQuality),
    Speed(label = "Tốc độ", icon = Icons.Default.Speed),
    Captions(label = "Phụ đề", icon = Icons.Default.Subtitles)
}

/**
 * Bảng cài đặt thích ứng, tối giản chữ:
 *
 * - Điện thoại: bottom sheet với ba tab ngang, nội dung chỉ gồm các chip lựa
 *   chọn và công tắc. Không còn khối mô tả dài hay trạng thái mạng.
 * - Màn hình rộng (>= 600dp, gồm cả điện thoại nằm ngang): hộp thoại nổi với
 *   danh sách tab dọc bên trái và nội dung bên phải, dùng được chiều ngang.
 * - Màu lấy hoàn toàn từ [MaterialTheme] nên tự đổi theo Sáng/Tối.
 */
@Composable
private fun PlayerSettingsSheet(
    playerState: PurePlayerState,
    captionTracks: List<CaptionTrackOption>,
    activeCaptionLanguage: String,
    activeVideoHeight: Int?,
    onToggleCaptions: () -> Unit,
    onSelectCaptionLanguage: (String) -> Unit,
    onSetQuality: (Int?) -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onToggleSkipSilence: () -> Unit,
    onResetPlaybackParameters: () -> Unit,
    onDismiss: () -> Unit
) {
    var activeTab by rememberSaveable { mutableStateOf(PlayerSettingsTab.Quality) }
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val colors = MaterialTheme.colorScheme

    if (wide) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .widthIn(min = 560.dp, max = 780.dp)
                        .fillMaxWidth(0.94f)
                        .heightIn(max = maxHeight),
                    shape = RoundedCornerShape(24.dp),
                    color = colors.surfaceContainerHigh,
                    contentColor = colors.onSurface,
                    tonalElevation = 3.dp
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 8.dp)
                    ) {
                        PlayerSettingsHeader(
                            playbackSpeed = playerState.playbackSpeed,
                            onResetPlaybackParameters = onResetPlaybackParameters,
                            onDismiss = onDismiss
                        )
                        HorizontalDivider(color = colors.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(236.dp)
                                    .fillMaxHeight()
                                    .background(colors.surfaceContainer)
                                    .padding(vertical = 10.dp)
                            ) {
                                SettingsRail(
                                    activeTab = activeTab,
                                    playerState = playerState,
                                    captionTracks = captionTracks,
                                    activeCaptionLanguage = activeCaptionLanguage,
                                    activeVideoHeight = activeVideoHeight,
                                    onSelect = { activeTab = it }
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 22.dp, vertical = 20.dp)
                            ) {
                                PlayerSettingsBody(
                                    activeTab = activeTab,
                                    playerState = playerState,
                                    captionTracks = captionTracks,
                                    activeCaptionLanguage = activeCaptionLanguage,
                                    activeVideoHeight = activeVideoHeight,
                                    onToggleCaptions = onToggleCaptions,
                                    onSelectCaptionLanguage = onSelectCaptionLanguage,
                                    onSetQuality = onSetQuality,
                                    onSetPlaybackSpeed = onSetPlaybackSpeed,
                                    onToggleSkipSilence = onToggleSkipSilence
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            sheetMaxWidth = 680.dp,
            containerColor = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            scrimColor = colors.scrim.copy(alpha = 0.55f),
            dragHandle = {
                BottomSheetDefaults.DragHandle(
                    color = colors.onSurfaceVariant.copy(alpha = 0.4f)
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                PlayerSettingsHeader(
                    playbackSpeed = playerState.playbackSpeed,
                    onResetPlaybackParameters = onResetPlaybackParameters,
                    onDismiss = onDismiss
                )
                SettingsTabStrip(
                    activeTab = activeTab,
                    onSelect = { activeTab = it }
                )
                Spacer(modifier = Modifier.height(16.dp))
                PlayerSettingsBody(
                    activeTab = activeTab,
                    playerState = playerState,
                    captionTracks = captionTracks,
                    activeCaptionLanguage = activeCaptionLanguage,
                    activeVideoHeight = activeVideoHeight,
                    onToggleCaptions = onToggleCaptions,
                    onSelectCaptionLanguage = onSelectCaptionLanguage,
                    onSetQuality = onSetQuality,
                    onSetPlaybackSpeed = onSetPlaybackSpeed,
                    onToggleSkipSilence = onToggleSkipSilence
                )
            }
        }
    }
}

@Composable
private fun PlayerSettingsHeader(
    playbackSpeed: Float,
    onResetPlaybackParameters: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Cài đặt",
            color = colors.onSurface,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        if (playbackSpeed != 1f) {
            IconButton(
                onClick = onResetPlaybackParameters,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.RestartAlt,
                    contentDescription = "Đặt lại tốc độ phát",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Đóng cài đặt",
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

/** Tab ngang cho điện thoại: icon + nhãn ngắn, không cần cuộn. */
@Composable
private fun SettingsTabStrip(
    activeTab: PlayerSettingsTab,
    onSelect: (PlayerSettingsTab) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainer)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        PlayerSettingsTab.entries.forEach { tab ->
            val selected = tab == activeTab
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .clickable { onSelect(tab) },
                color = if (selected) colors.primaryContainer else Color.Transparent,
                contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Danh sách tab dọc kèm giá trị hiện tại cho màn hình rộng. */
@Composable
private fun SettingsRail(
    activeTab: PlayerSettingsTab,
    playerState: PurePlayerState,
    captionTracks: List<CaptionTrackOption>,
    activeCaptionLanguage: String,
    activeVideoHeight: Int?,
    onSelect: (PlayerSettingsTab) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        PlayerSettingsTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val summary = when (tab) {
                PlayerSettingsTab.Quality -> qualityValue(playerState, activeVideoHeight)
                PlayerSettingsTab.Speed -> "${formatSpeed(playerState.playbackSpeed)}x"
                PlayerSettingsTab.Captions -> captionValue(
                    playerState = playerState,
                    captionTracks = captionTracks,
                    activeCaptionLanguage = activeCaptionLanguage
                )
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(tab) },
                color = if (selected) colors.primaryContainer else Color.Transparent,
                contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tab.label,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = summary,
                            color = if (selected) {
                                colors.onPrimaryContainer.copy(alpha = 0.78f)
                            } else {
                                colors.onSurfaceVariant
                            },
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerSettingsBody(
    activeTab: PlayerSettingsTab,
    playerState: PurePlayerState,
    captionTracks: List<CaptionTrackOption>,
    activeCaptionLanguage: String,
    activeVideoHeight: Int?,
    onToggleCaptions: () -> Unit,
    onSelectCaptionLanguage: (String) -> Unit,
    onSetQuality: (Int?) -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onToggleSkipSilence: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        when (activeTab) {
            PlayerSettingsTab.Quality -> QualitySettingsContent(
                playerState = playerState,
                activeVideoHeight = activeVideoHeight,
                onSetQuality = onSetQuality
            )

            PlayerSettingsTab.Speed -> SpeedSettingsContent(
                playerState = playerState,
                onSetPlaybackSpeed = onSetPlaybackSpeed,
                onToggleSkipSilence = onToggleSkipSilence
            )

            PlayerSettingsTab.Captions -> CaptionSettingsContent(
                playerState = playerState,
                captionTracks = captionTracks,
                activeCaptionLanguage = activeCaptionLanguage,
                onToggleCaptions = onToggleCaptions,
                onSelectCaptionLanguage = onSelectCaptionLanguage
            )
        }
    }
}

@Composable
private fun QualitySettingsContent(
    playerState: PurePlayerState,
    activeVideoHeight: Int?,
    onSetQuality: (Int?) -> Unit
) {
    val autoLabel = if (
        playerState.selectedQuality == "Tự động" &&
        activeVideoHeight != null
    ) {
        "Tự động (${activeVideoHeight}p)"
    } else {
        "Tự động"
    }
    SettingsChipFlow {
        SettingsOptionChip(
            label = autoLabel,
            selected = playerState.selectedQuality == "Tự động",
            onClick = { onSetQuality(null) }
        )
        playerState.availableQualities.forEach { height ->
            val label = "${height}p"
            SettingsOptionChip(
                label = label,
                selected = playerState.selectedQuality == label,
                onClick = { onSetQuality(height) }
            )
        }
    }
}

@Composable
private fun SpeedSettingsContent(
    playerState: PurePlayerState,
    onSetPlaybackSpeed: (Float) -> Unit,
    onToggleSkipSilence: () -> Unit
) {
    SettingsChipFlow {
        speedOptions.forEach { speed ->
            SettingsOptionChip(
                label = "${formatSpeed(speed)}x",
                selected = playerState.playbackSpeed == speed,
                onClick = { onSetPlaybackSpeed(speed) }
            )
        }
    }

    Spacer(modifier = Modifier.height(14.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(modifier = Modifier.height(6.dp))

    SettingsToggleRow(
        title = "Bỏ qua khoảng lặng",
        icon = Icons.Default.VolumeUp,
        checked = playerState.isSkipSilenceEnabled,
        onCheckedChange = { onToggleSkipSilence() }
    )
}

@Composable
private fun CaptionSettingsContent(
    playerState: PurePlayerState,
    captionTracks: List<CaptionTrackOption>,
    activeCaptionLanguage: String,
    onToggleCaptions: () -> Unit,
    onSelectCaptionLanguage: (String) -> Unit
) {
    if (captionTracks.isEmpty()) {
        SettingsEmptyHint(
            icon = Icons.Default.Subtitles,
            text = "Video này không có phụ đề"
        )
        return
    }

    SettingsToggleRow(
        title = "Hiện phụ đề",
        icon = Icons.Default.Subtitles,
        checked = playerState.captionsEnabled,
        onCheckedChange = { onToggleCaptions() }
    )

    // Danh sách ngôn ngữ luôn hiển thị, kể cả khi phụ đề đang tắt: track text
    // vẫn nằm trong `currentTracks` nên người dùng thấy ngay video có phụ đề gì
    // và chọn ngôn ngữ sẽ tự bật phụ đề.
    Spacer(modifier = Modifier.height(14.dp))
    Text(
        text = "Ngôn ngữ",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    )
    Spacer(modifier = Modifier.height(8.dp))
    SettingsChipFlow {
        captionTracks.forEach { track ->
            val selected = track.languageTag == activeCaptionLanguage ||
                (activeCaptionLanguage.isBlank() &&
                    track.languageTag == playerState.captionLanguageTag)
            SettingsOptionChip(
                label = track.label,
                selected = selected,
                onClick = { onSelectCaptionLanguage(track.languageTag) }
            )
        }
    }
}

/** Giá trị ngắn gọn hiển thị cạnh tên tab trên màn hình rộng. */
private fun qualityValue(
    playerState: PurePlayerState,
    activeVideoHeight: Int?
): String = if (playerState.selectedQuality == "Tự động") {
    if (activeVideoHeight != null) "Tự động · ${activeVideoHeight}p" else "Tự động"
} else {
    playerState.selectedQuality
}

private fun captionValue(
    playerState: PurePlayerState,
    captionTracks: List<CaptionTrackOption>,
    activeCaptionLanguage: String
): String = when {
    captionTracks.isEmpty() -> "Không có"
    !playerState.captionsEnabled -> "Tắt"
    else -> captionTracks.firstOrNull { it.languageTag == activeCaptionLanguage }?.label
        ?: "Bật"
}

/** Một ngôn ngữ phụ đề lấy từ track text thật của Media3. */
private data class CaptionTrackOption(
    val languageTag: String,
    val label: String
)

private fun Tracks.captionTrackOptions(): List<CaptionTrackOption> {
    val options = mutableListOf<CaptionTrackOption>()
    groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }.forEach { group ->
        val index = (0 until group.length).firstOrNull { group.isTrackSupported(it) }
            ?: return@forEach
        val format = group.getTrackFormat(index)
        val tag = captionKey(format)
        if (tag.isBlank() || options.any { it.languageTag == tag }) return@forEach
        val label = format.label?.toString()?.takeIf { it.isNotBlank() }
            ?: format.language?.takeIf { it.isNotBlank() }?.uppercase()
            ?: "Phụ đề"
        options += CaptionTrackOption(tag, label)
    }
    return options
}

private fun Tracks.selectedTextLanguage(): String? {
    val group = groups.firstOrNull {
        it.type == C.TRACK_TYPE_TEXT && it.isSelected
    } ?: return null
    val index = (0 until group.length).firstOrNull { group.isTrackSelected(it) }
        ?: return null
    return captionKey(group.getTrackFormat(index)).takeIf { it.isNotBlank() }
}

/** Chiều cao track video đang phát thật (để hiện "Tự động (1080p)"). */
private fun Tracks.selectedVideoHeight(): Int? {
    val group = groups.firstOrNull {
        it.type == C.TRACK_TYPE_VIDEO && it.isSelected
    } ?: return null
    val index = (0 until group.length).firstOrNull { group.isTrackSelected(it) }
        ?: return null
    return group.getTrackFormat(index).height.takeIf { it > 0 }
}

/**
 * WebVTT của YouTube thường kèm `align:start position:0%`, khiến Media3 neo
 * phụ đề ở mép trái. Bỏ các thuộc tính vị trí/kích thước nhúng để chữ được
 * canh giữa và dùng đúng cỡ chữ, nền do ứng dụng quy định. Cue ảnh và cue
 * dọc được giữ nguyên vì chúng cần vị trí gốc.
 */
private fun List<Cue>.centeredCues(): List<Cue> =
    map { cue ->
        if (cue.bitmap != null || cue.verticalType != Cue.TYPE_UNSET) {
            cue
        } else {
            cue.buildUpon()
                .setPosition(Cue.DIMEN_UNSET)
                .setPositionAnchor(Cue.TYPE_UNSET)
                .setLine(Cue.DIMEN_UNSET, Cue.TYPE_UNSET)
                .setLineAnchor(Cue.TYPE_UNSET)
                .setSize(Cue.DIMEN_UNSET)
                .setTextAlignment(null)
                .build()
        }
    }

private fun captionKey(format: androidx.media3.common.Format): String =
    format.language?.takeIf { it.isNotBlank() }
        ?: format.id?.takeIf { it.isNotBlank() }
        ?: format.label?.toString().orEmpty()

@Composable
private fun SettingsToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        if (checked && enabled) {
                            colors.primary.copy(alpha = 0.12f)
                        } else {
                            colors.surfaceContainer
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = when {
                        !enabled -> colors.onSurfaceVariant.copy(alpha = 0.38f)
                        checked -> colors.primary
                        else -> colors.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
        }

        Text(
            text = title,
            color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(10.dp))

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@Composable
private fun SettingsChipFlow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
    }
}

@Composable
private fun SettingsOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceContainerLowest,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SettingsEmptyHint(
    icon: ImageVector,
    text: String
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainer)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = text,
            color = colors.onSurfaceVariant,
            fontSize = 14.sp
        )
    }
}

/* ------------------------------------------------------------------------- */
/* Thành phần phụ                                                             */
/* ------------------------------------------------------------------------- */

private fun AutoPlayMode.label(): String = when (this) {
    AutoPlayMode.OFF -> "Không tự động phát"
    AutoPlayMode.NEXT -> "Tự động phát bài kế tiếp"
    AutoPlayMode.ONE -> "Chỉ 1 bài"
}

@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    testTag: String? = null,
    buttonSize: Dp = 44.dp,
    iconSize: Dp = 24.dp
) {
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(buttonSize)
            .then(
                if (testTag != null) Modifier.testTag(testTag) else Modifier
            )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun PlaybackError(
    onRetry: () -> Unit,
    detail: String?,
    waitingForNetwork: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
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
            if (waitingForNetwork) {
                CircularProgressIndicator(
                    color = colorScheme.primary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = if (waitingForNetwork) {
                    "Đang chờ mạng…"
                } else {
                    "Không phát được video này"
                },
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (waitingForNetwork) {
                    "Video sẽ tự phát lại khi có kết nối mạng."
                } else {
                    "Kiểm tra kết nối mạng rồi bấm thử lại."
                },
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 13.sp
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    text = "Chi tiết: $detail",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary
                )
            ) {
                Text(
                    text = if (waitingForNetwork) "Thử lại ngay" else "Thử lại",
                    fontWeight = FontWeight.Bold
                )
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
