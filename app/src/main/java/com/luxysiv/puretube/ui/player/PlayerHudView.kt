package com.luxysiv.puretube.ui.player

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.provider.Settings
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import coil.load
import com.google.android.material.imageview.ShapeableImageView
import com.luxysiv.puretube.R
import com.luxysiv.puretube.player.AutoPlayMode
import com.luxysiv.puretube.player.PlaybackFailure
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.ui.design.PureDesign
import com.luxysiv.puretube.ui.views.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Trình phát native: surface Media3 dùng chung + lớp HUD điều khiển.
 *
 * Surface (PlayerView/TextureView) do [PlayerSurfaceHost] sở hữu và di chuyển
 * vào HUD này khi trang xem hiển thị; mini player/PiP dùng lại đúng surface đó.
 * HUD chỉ vẽ lớp điều khiển phía trên nên chuyển màn hình không tạo texture mới.
 *
 * HUD dựng ĐÚNG hai biến thể đã đối chiếu từ hai file watch `.mht`, chọn theo
 * chiều rộng thực của khung video (không đè control lên bản lề gập):
 * - **Mobile** (`ytm-watch-player-controls`, khung < 600dp): ba dải riêng —
 *   trên CC+settings, giữa prev / play-pause 56px / next, dưới time pill +
 *   fullscreen; thanh tua 3px lề 30px sát đáy có scrim riêng và overlay mũi tên
 *   khi vuốt tua ngang. Cả ba dải hiện/ẩn cùng nhau khi tap đơn, kể cả đang phát.
 * - **PC Delhi** (`ytp-delhi-modern`, khung ≥ 600dp): không scrim gradient,
 *   thanh tua 6px ngay mép trên chrome 72dp (xsmall 64dp), trái play tròn +
 *   prev/next pill + volume + thời gian, phải pill CC/settings | fullscreen,
 *   thanh trên tiêu đề/kênh/PiP.
 *
 * Toàn bộ logic phát nằm ở player module; view chỉ hiển thị trạng thái và
 * chuyển thao tác người dùng thành callback.
 */
class PlayerHudView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    /** Surface dùng chung cho player/fullscreen/mini player/PiP. */
    private val playerView: PlayerView

    /** Container tạm của HUD; surface được host di chuyển vào/ra khỏi đây. */
    private val surfaceContainer: FrameLayout

    // ------------------------------------------------------------------
    // Biến thể mobile: ytm-watch-player-controls (3 dải riêng)
    // ------------------------------------------------------------------
    private val mobileVariant: View
    private val mobileScrim: View
    private val mobileTop: View
    private val mobileCaptionsButton: ImageButton
    private val mobileSettingsButton: ImageButton
    private val mobileMiddle: View
    private val mobilePreviousButton: ImageButton
    private val mobilePlayPauseButton: ImageButton
    private val mobileNextButton: ImageButton
    private val mobileBottom: View
    private val mobileTimeCurrent: TextView
    private val mobileTimeDelimiter: TextView
    private val mobileTimeTotal: TextView
    private val mobileLiveBadge: TextView
    private val mobileFullscreenButton: ImageButton
    private val mobileProgress: View
    private val mobileSeekBar: PlayerSeekBar
    private val mobileSeekPreview: TextView
    private val mobileSeekOverlay: View
    private val mobileSeekBackGroup: View
    private val mobileSeekForwardGroup: View
    private val mobileSeekArrowBack: ImageView
    private val mobileSeekArrowForward: ImageView
    private val mobileSeekDurationBack: TextView
    private val mobileSeekDurationForward: TextView

    // ------------------------------------------------------------------
    // Biến thể PC: ytp-delhi-modern (không gradient scrim)
    // ------------------------------------------------------------------
    private val desktopVariant: View
    private val topBar: View
    private val closeButton: ImageButton
    private val titleView: TextView
    private val channelView: TextView
    private val pipButton: ImageButton

    private val centerControls: View
    private val centerPlayButton: ImageButton
    private val playPauseButton: ImageButton
    private val previousButton: ImageButton
    private val nextButton: ImageButton
    private val bufferingView: View

    private val bottomControls: View
    private val transportPill: View
    private val timePill: View
    private val rightControls: View
    private val currentTimeView: TextView
    private val timeDelimiter: TextView
    private val totalTimeView: TextView
    private val remainingTimeView: TextView
    private val liveBadge: TextView
    private val seekContainer: View
    private val seekBar: PlayerSeekBar
    private val seekPreview: TextView
    private val buttonRow: View
    private val mixButton: View
    private val mixIcon: ShapeableImageView
    private val captionsButton: ImageButton
    private val settingsButton: ImageButton
    private val fullscreenButton: ImageButton
    private val muteButton: ImageButton
    private val volumeSeekBar: SeekBar

    private val sponsorSkipButton: TextView
    private val lockButton: ImageButton
    private val unlockButton: ImageButton

    private val errorOverlay: View
    private val errorTitle: TextView
    private val errorDetail: TextView
    private val errorRetry: View

    private val flashOverlay: View
    private val flashPill: View
    private val flashIcon: ImageView
    private val flashText: TextView

    var onTogglePlayPause: () -> Unit = {}
    var onSeekTo: (Float) -> Unit = {}
    var onForward10: () -> Unit = {}
    var onRewind10: () -> Unit = {}
    var onToggleFullscreen: () -> Unit = {}
    /**
     * Cho phép view cha (PlayerNativeView) xử lý trước các sự kiện chạm. Trả về
     * `true` khi đã tiêu thụ sự kiện — dùng cho cử chỉ vuốt lên thoát fullscreen
     * trên chính vùng HUD/video.
     */
    var onInterceptTouch: ((MotionEvent) -> Boolean)? = null
    var onSkipSponsor: () -> Unit = {}
    var onUnskipSponsor: () -> Unit = {}
    var onClose: () -> Unit = {}

    /**
     * Hiệu ứng thu nhỏ kiểu YouTube. View cha ([PlayerNativeView]) sở hữu
     * khung video nên nó dựng chuyển động; HUD chỉ báo tiến độ kéo và thời
     * điểm thả tay.
     */
    var onMinimizeBegin: (() -> Unit)? = null
    var onMinimizeProgress: ((Float) -> Unit)? = null
    /**
     * Quãng đường thật (px) từ vị trí khung hình tới mini player, do
     * [PlayerNativeView] chốt khi bắt đầu kéo. Nhờ vậy khung hình đi xuống
     * đúng 1:1 với ngón tay thay vì lao nhanh gấp nhiều lần.
     */
    var minimizeDragDistancePx = 0f
    /**
     * Kết thúc thao tác thu nhỏ. Tham số thứ hai là vận tốc tiến trình
     * (0..1 mỗi giây, dương = đang thu nhỏ) để animation nối tiếp chuyển động
     * của ngón tay thay vì dừng lại rồi chạy lại từ đầu.
     */
    var onMinimizeEnd: ((Boolean, Float) -> Unit)? = null

    /** Bấm nút chevron xuống: chạy đúng hiệu ứng của thao tác vuốt xuống. */
    var onMinimize: (() -> Unit)? = null
    var onEnterPiP: () -> Unit = {}
    var onPrevious: () -> Unit = {}
    var onNext: () -> Unit = {}
    var onSetAutoPlayMode: (AutoPlayMode) -> Unit = {}
    var onOpenSettings: () -> Unit = {}
    var onOpenMix: () -> Unit = {}
    var onRetry: () -> Unit = {}
    var onToggleCaptions: () -> Unit = {}
    var onTracksChanged: (() -> Unit)? = null
    var onVideoAspectRatioChanged: (() -> Unit)? = null

    /** Báo view cha đổi biến thể để neo menu cài đặt cho đúng. */
    var onVariantChanged: ((Boolean) -> Unit)? = null

    private var player: Player? = null
    private var state: PurePlayerState? = null
    private var position = PlaybackPosition()
    private var isLive = false
    private var autoPlayMode = AutoPlayMode.NEXT
    private var hasMix = false
    private var hasPrevious = false
    private var playbackFailed = false
    private var inPip = false
    private var mixThumbnailUrl: String? = null
    private var mixThumbnailLoadedUrl: String? = null
    private var mixThumbnailFailed = false
    private var lastNonZeroVolume = 1f

    /** Chỉ ở fullscreen: tên danh sách thay tiêu đề và grid thay bộ điều khiển. */
    private var playlistOverlayTitle: String? = null

    private val playlistOverlayActive: Boolean
        get() = playlistOverlayTitle != null && state?.isFullscreen == true

    /**
     * Chế độ thông minh: double-tap để tua chỉ hiện feedback (mũi tên + số giây),
     * không bật thanh tiến trình hay nút điều khiển — kể cả khi HUD đang hiện.
     */
    var smartDoubleTapSeek = true

    /** Thời điểm hết hiệu lực khoá ẩn HUD sau chuỗi double-tap tua (ms). */
    private var doubleTapSeekSuppressUntilMs = 0L

    private var controlsVisible = true
    private var isLocked = false
    private var settingsOpen = false
    private var isSeeking = false
    private var seekFraction = 0f
    private var compact = false
    private var desktopVariantActive = true
    private var variantResolved = false

    private var captionTracks: List<PlayerCaptionTrack> = emptyList()
    private var selectedCaptionLanguage: String = ""
    private var activeVideoHeight: Int? = null
    private var activeAspectRatio: Float? = null

    /** Padding gốc của các thanh, dùng để cộng thêm window insets. */
    private val topBarBasePadding = IntArray(4)
    private val bottomControlsBasePadding = IntArray(4)
    private var mobileBottomBaseStart = 0
    private var mobileBottomBaseEnd = 0
    private var mobileBottomBaseBottom = 0
    private var mobileProgressBaseStart = 0
    private var mobileProgressBaseEnd = 0
    private var mobileProgressBaseBottom = 0
    private var windowInsetsPx = IntArray(4)

    private var subtitleWidth = 0
    private var subtitleHeight = 0
    private var appliedSubtitleFraction = -1f

    /** Ngôn ngữ phụ đề thật của Media3, dùng cho sheet cài đặt. */
    val captionOptions: List<PlayerCaptionTrack> get() = captionTracks
    val currentCaptionLanguage: String get() = selectedCaptionLanguage
    val currentVideoHeight: Int? get() = activeVideoHeight

    /** Tỉ lệ rộng/cao thật của video, dùng cho cửa sổ PiP; null khi chưa có. */
    val videoAspectRatio: Float? get() = activeAspectRatio
    val hasCaptions: Boolean get() = captionTracks.isNotEmpty()
    val isDesktopVariant: Boolean get() = desktopVariantActive

    private val hideRunnable = Runnable {
        if (controlsVisible && !isLocked && !settingsOpen && !isSeeking &&
            state?.isPlaying == true
        ) {
            controlsVisible = false
            applyControlsVisibility()
        }
    }

    private val flashRunnable = Runnable {
        flashPill.animate()
            .alpha(0f)
            .setDuration(motionDuration(160L))
            .withEndAction {
                if (flashPill.alpha == 0f) {
                    flashOverlay.visibility = View.GONE
                    resetFlashIcon()
                }
            }
            .start()
    }

    private val hideSeekOverlayRunnable = Runnable {
        hideSeekOverlayImmediate()
    }

    private fun hideSeekOverlayImmediate() {
        mobileSeekArrowBack.animate().cancel()
        mobileSeekArrowForward.animate().cancel()
        resetSeekArrow(mobileSeekArrowBack)
        resetSeekArrow(mobileSeekArrowForward)
        mobileSeekOverlay.visibility = View.GONE
        doubleTapAccumulatedSeconds = 0
    }

    private fun resetSeekArrow(arrow: ImageView) {
        arrow.animate().cancel()
        arrow.translationX = 0f
        arrow.alpha = 1f
    }

    private fun animateSeekArrow(arrow: ImageView, forward: Boolean) {
        val distance = context.dp(14f).toFloat() * if (forward) 1f else -1f
        val duration = motionDuration(420L)
        arrow.animate().cancel()
        arrow.translationX = 0f
        arrow.alpha = 1f
        if (duration == 0L) return
        arrow.animate()
            .translationX(distance)
            .alpha(0f)
            .setDuration(duration)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .withEndAction {
                // Giữ mờ cho đến khi ẩn overlay; lần tap cộng dồn tiếp theo sẽ reset.
                arrow.translationX = 0f
            }
            .start()
    }

    private val gestureDetector: GestureDetector
    private val scaleDetector: ScaleGestureDetector
    private var zoomBase = 1f

    init {
        // HUD được inflate trước; surface dùng chung được host chèn xuống dưới
        // cùng để lớp điều khiển luôn nằm trên hình video.
        LayoutInflater.from(context).inflate(R.layout.view_player_hud, this, true)
        playerView = PlayerSurfaceHost.obtain(context)
        surfaceContainer = FrameLayout(context).apply {
            isClickable = false
            isFocusable = false
            // Giữ nền đen khi surface tạm thời được mini player mượn.
            setBackgroundColor(ContextCompat.getColor(context, R.color.pure_player_scrim_solid))
        }
        addView(
            surfaceContainer,
            0,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        mobileVariant = findViewById(R.id.hud_mobile_variant)
        mobileScrim = findViewById(R.id.hud_mobile_scrim)
        mobileTop = findViewById(R.id.hud_mobile_top)
        mobileCaptionsButton = findViewById(R.id.hud_mobile_captions)
        mobileSettingsButton = findViewById(R.id.hud_mobile_settings)
        mobileMiddle = findViewById(R.id.hud_mobile_middle)
        mobilePreviousButton = findViewById(R.id.hud_mobile_previous)
        mobilePlayPauseButton = findViewById(R.id.hud_mobile_play_pause)
        mobileNextButton = findViewById(R.id.hud_mobile_next)
        mobileBottom = findViewById(R.id.hud_mobile_bottom)
        mobileTimeCurrent = findViewById(R.id.hud_mobile_time_current)
        mobileTimeDelimiter = findViewById(R.id.hud_mobile_time_delimiter)
        mobileTimeTotal = findViewById(R.id.hud_mobile_time_total)
        mobileLiveBadge = findViewById(R.id.hud_mobile_live_badge)
        mobileFullscreenButton = findViewById(R.id.hud_mobile_fullscreen)
        mobileProgress = findViewById(R.id.hud_mobile_progress)
        mobileSeekBar = findViewById(R.id.hud_mobile_seek)
        mobileSeekPreview = findViewById(R.id.hud_mobile_seek_preview)
        mobileSeekOverlay = findViewById(R.id.hud_mobile_seek_overlay)
        mobileSeekBackGroup = findViewById(R.id.hud_mobile_seek_back_group)
        mobileSeekForwardGroup = findViewById(R.id.hud_mobile_seek_forward_group)
        mobileSeekArrowBack = findViewById(R.id.hud_mobile_seek_arrow_back)
        mobileSeekArrowForward = findViewById(R.id.hud_mobile_seek_arrow_forward)
        mobileSeekDurationBack = findViewById(R.id.hud_mobile_seek_duration_back)
        mobileSeekDurationForward = findViewById(R.id.hud_mobile_seek_duration_forward)

        desktopVariant = findViewById(R.id.hud_desktop_variant)
        topBar = findViewById(R.id.hud_top_bar)
        closeButton = findViewById(R.id.hud_close)
        titleView = findViewById(R.id.hud_title)
        channelView = findViewById(R.id.hud_channel)
        pipButton = findViewById(R.id.hud_pip)

        centerControls = findViewById(R.id.hud_center_controls)
        centerPlayButton = findViewById(R.id.hud_center_play)
        playPauseButton = findViewById(R.id.hud_play_pause)
        previousButton = findViewById(R.id.hud_previous)
        nextButton = findViewById(R.id.hud_next)
        bufferingView = findViewById(R.id.hud_buffering)

        bottomControls = findViewById(R.id.hud_bottom_controls)
        transportPill = findViewById(R.id.hud_transport_pill)
        timePill = findViewById(R.id.hud_time_pill)
        rightControls = findViewById(R.id.hud_right_controls)
        currentTimeView = findViewById(R.id.hud_time_current)
        timeDelimiter = findViewById(R.id.hud_time_delimiter)
        totalTimeView = findViewById(R.id.hud_time_total)
        remainingTimeView = findViewById(R.id.hud_time_remaining)
        liveBadge = findViewById(R.id.hud_live_badge)
        seekContainer = findViewById(R.id.hud_seek_container)
        seekBar = findViewById(R.id.hud_seek)
        seekPreview = findViewById(R.id.hud_seek_preview)
        buttonRow = findViewById(R.id.hud_button_row)
        mixButton = findViewById(R.id.hud_mix)
        mixIcon = findViewById(R.id.hud_mix_icon)
        captionsButton = findViewById(R.id.hud_captions)
        settingsButton = findViewById(R.id.hud_settings)
        fullscreenButton = findViewById(R.id.hud_fullscreen)
        muteButton = findViewById(R.id.hud_mute)
        volumeSeekBar = findViewById(R.id.hud_volume_seek)

        sponsorSkipButton = findViewById(R.id.hud_sponsor_skip)
        lockButton = findViewById(R.id.hud_lock)
        unlockButton = findViewById(R.id.hud_unlock)

        errorOverlay = findViewById(R.id.hud_error)
        errorTitle = findViewById(R.id.hud_error_title)
        errorDetail = findViewById(R.id.hud_error_detail)
        errorRetry = findViewById(R.id.hud_error_retry)

        flashOverlay = findViewById(R.id.hud_flash)
        flashPill = findViewById(R.id.hud_flash_pill)
        flashIcon = findViewById(R.id.hud_flash_icon)
        flashText = findViewById(R.id.hud_flash_text)

        topBarBasePadding[0] = topBar.paddingLeft
        topBarBasePadding[1] = topBar.paddingTop
        topBarBasePadding[2] = topBar.paddingRight
        topBarBasePadding[3] = topBar.paddingBottom
        bottomControlsBasePadding[0] = bottomControls.paddingLeft
        bottomControlsBasePadding[1] = bottomControls.paddingTop
        bottomControlsBasePadding[2] = bottomControls.paddingRight
        bottomControlsBasePadding[3] = bottomControls.paddingBottom
        mobileBottomBaseStart = (mobileBottom.layoutParams as FrameLayout.LayoutParams).leftMargin
        mobileBottomBaseEnd = (mobileBottom.layoutParams as FrameLayout.LayoutParams).rightMargin
        mobileBottomBaseBottom = (mobileBottom.layoutParams as FrameLayout.LayoutParams).bottomMargin
        mobileProgressBaseStart = (mobileProgress.layoutParams as FrameLayout.LayoutParams).leftMargin
        mobileProgressBaseEnd = (mobileProgress.layoutParams as FrameLayout.LayoutParams).rightMargin
        mobileProgressBaseBottom = (mobileProgress.layoutParams as FrameLayout.LayoutParams).bottomMargin

        playerView.apply {
            useController = false
            setBackgroundColor(ContextCompat.getColor(context, R.color.pure_player_scrim_solid))
            @Suppress("DEPRECATION")
            subtitleView?.apply {
                setApplyEmbeddedStyles(false)
                setApplyEmbeddedFontSizes(false)
                setStyle(captionStyle())
                val side = context.dp(16f)
                setPadding(side, 0, side, 0)
            }
        }
        // Pinch-to-zoom phóng texture vượt khung 16:9; tắt clip để không bị cắt.
        (playerView.videoSurfaceView?.parent as? ViewGroup)?.clipChildren = false

        closeButton.setOnClickListener {
            // Toàn màn hình: chevron chỉ thoát toàn màn hình, vì khung mini
            // player nằm ở bố cục dọc nên không thể ánh xạ đúng vào cửa sổ
            // ngang. Khi đã ở bố cục dọc, chevron thu nhỏ trang bằng đúng cơ
            // chế của Back và kéo xuống.
            if (state?.isFullscreen == true) {
                showControls()
                onToggleFullscreen()
            } else if (onMinimize != null) {
                onMinimize?.invoke()
            } else {
                showControls()
                onClose()
            }
        }
        bindToggle(centerPlayButton, centerControls) { onTogglePlayPause() }
        bindToggle(playPauseButton, mobilePlayPauseButton) { onTogglePlayPause() }
        bindToggle(previousButton, mobilePreviousButton) { onPrevious() }
        bindToggle(nextButton, mobileNextButton) { onNext() }
        bindToggle(captionsButton, mobileCaptionsButton) { onToggleCaptions() }
        bindToggle(settingsButton, mobileSettingsButton) { onOpenSettings() }
        bindToggle(fullscreenButton, mobileFullscreenButton) { onToggleFullscreen() }
        pipButton.setOnClickListener {
            showControls()
            onEnterPiP()
        }
        mixButton.setOnClickListener {
            showControls()
            onOpenMix()
        }
        muteButton.setOnClickListener {
            showControls()
            val current = player?.volume ?: 1f
            if (current > 0.001f) {
                lastNonZeroVolume = current
                setPlayerVolume(0f)
            } else {
                setPlayerVolume(lastNonZeroVolume.coerceIn(0.05f, 1f))
            }
        }
        volumeSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(seekBar: SeekBar?) = showControls()
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val volume = (progress / 100f).coerceIn(0f, 1f)
                if (volume > 0f) lastNonZeroVolume = volume
                setPlayerVolume(volume)
            }
            override fun onStopTrackingTouch(seekBar: SeekBar?) = scheduleAutoHide()
        })
        sponsorSkipButton.setOnClickListener {
            val data = state ?: return@setOnClickListener
            if (data.sponsorCanUnskip) onUnskipSponsor() else onSkipSponsor()
        }
        lockButton.setOnClickListener {
            isLocked = true
            controlsVisible = false
            applyControlsVisibility()
        }
        unlockButton.setOnClickListener {
            isLocked = false
            showControls()
        }
        errorRetry.setOnClickListener { onRetry() }

        seekBar.setOnSeekBarChangeListener(seekListener(mobile = false))
        mobileSeekBar.setOnSeekBarChangeListener(seekListener(mobile = true))

        // Pinch-to-zoom giống Just Player: phóng to khung hình đang phát mà
        // không đổi kích thước PlayerView, nhờ vậy HUD vẫn đứng yên.
        scaleDetector = ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    if (isLocked || playbackFailed) return false
                    zoomBase = playerView.videoSurfaceView?.scaleX ?: 1f
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    // scaleFactor là tỉ lệ so với sự kiện trước, nên phải nhân
                    // dồn vào zoomBase thay vì luôn nhân với mức ban đầu.
                    zoomBase = (zoomBase * detector.scaleFactor)
                        .coerceIn(1f, MAX_ZOOM)
                    applyZoom(zoomBase)
                    showLevelIndicator(
                        R.drawable.ic_fullscreen,
                        "${(zoomBase * 100f).roundToInt()}%"
                    )
                    return true
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    if (zoomBase <= 1.02f) resetZoom()
                }
            }
        )

        gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                dragMode = DragMode.NONE
                dragTotalX = 0f
                dragTotalY = 0f
                seekDragSeconds = 0f
                minimizeFling = false
                minimizeVelocityY = 0f
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!isLocked && !playbackFailed) {
                    if (controlsVisible) {
                        controlsVisible = false
                        applyControlsVisibility()
                    } else {
                        showControls()
                    }
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (isLocked || playbackFailed) return false
                // Double-tap chỉ là cử chỉ tua: hiển thị feedback nhưng không
                // bật HUD (giống YouTube). Tap đơn mới hiện/ẩn điều khiển.
                val third = width / 3f
                val seekForward = e.x > third * 2 && !isLive
                val seekBackward = e.x < third && !isLive
                when {
                    seekBackward -> {
                        suppressControlsForDoubleTapSeek()
                        showSeekFeedback(forward = false, deltaSeconds = SEEK_DOUBLE_TAP_SECONDS)
                    }

                    seekForward -> {
                        suppressControlsForDoubleTapSeek()
                        showSeekFeedback(forward = true, deltaSeconds = SEEK_DOUBLE_TAP_SECONDS)
                    }

                    else -> {
                        val wasPlaying = state?.isPlaying == true
                        onTogglePlayPause()
                        // `state` chỉ cập nhật bất đồng bộ sau toggle, nên suy
                        // trạng thái kết quả để icon flash luôn khớp video.
                        // Double-tap không bật thanh điều khiển/tiến trình.
                        showFlash(
                            if (wasPlaying) R.drawable.ic_play_arrow else R.drawable.ic_pause,
                            0f
                        )
                    }
                }
                return true
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (dragMode != DragMode.SWIPE_DOWN) return false
                // Lưu vận tốc thật (kể cả khi chưa đủ nhanh để commit) để
                // spring animation nối tiếp đúng chuyển động của ngón tay.
                minimizeVelocityY =
                    if (abs(velocityY) > abs(velocityX)) velocityY else 0f
                // Vuốt xuống nhanh cũng thu nhỏ dù chưa đi đủ quãng đường.
                if (onMinimizeEnd != null &&
                    velocityY > minimizeFlingVelocityPx.toFloat() &&
                    abs(velocityY) > abs(velocityX)
                ) {
                    // Không nhảy thẳng tới đích: để endMinimizeDrag chạy nốt
                    // phần còn lại cho mượt như khi kéo đủ quãng.
                    minimizeFling = true
                    return true
                }
                return false
            }

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                if (isLocked || playbackFailed) return false
                // Đang pinch-to-zoom thì không nhận vuốt thu nhỏ bằng ngón thứ nhất.
                if (scaleDetector.isInProgress) return false
                dragTotalX += distanceX
                dragTotalY += distanceY
                when (dragMode) {
                    DragMode.NONE -> {
                        // `ytwPlayerSeekOverlayHost`: vuốt ngang trên HUD mobile
                        // tua theo quãng kéo và hiện mũi tên + số giây.
                        val canSeek = !desktopVariantActive && !isLive &&
                            position.durationSeconds > 0f
                        if (canSeek && abs(dragTotalX) > touchSlop &&
                            abs(dragTotalX) > abs(dragTotalY)
                        ) {
                            dragMode = DragMode.SEEK
                            showControls()
                        } else if (abs(dragTotalY) > touchSlop &&
                            state?.isFullscreen != true && dragTotalY < 0f &&
                            abs(dragTotalY) >= abs(dragTotalX)
                        ) {
                            // Bắt đầu thu nhỏ. PlayerNativeView tự ẩn HUD trong
                            // beginMinimizeDrag(), nên mọi lối vào dùng chung
                            // đúng một lần ẩn và một phép biến đổi.
                            if (onMinimizeBegin != null) {
                                onMinimizeBegin?.invoke()
                            }
                            dragMode = DragMode.SWIPE_DOWN
                        }
                        if (dragMode == DragMode.SEEK) {
                            updateSeekDrag(distanceX)
                        }
                    }

                    DragMode.SEEK -> updateSeekDrag(distanceX)

                    DragMode.SWIPE_DOWN -> {
                        // Tính theo toạ độ thô (toạ độ cửa sổ) chứ không dùng
                        // delta cục bộ: cả trang đang scale/translate nên delta
                        // cục bộ bị chia cho hệ số scale, khiến cùng một quãng
                        // vuốt chạy nhanh dần và hiệu ứng bị "vọt".
                        minimizeDragPx = (e2.rawY - minimizeStartRawY)
                            .coerceAtLeast(0f)
                        val progress =
                            (minimizeDragPx / minimizeDistanceForDrag())
                                .coerceIn(0f, 1f)
                        onMinimizeProgress?.invoke(progress)
                    }
                }
                return dragMode != DragMode.NONE
            }

            override fun onLongPress(e: MotionEvent) {
                // Chạm giữ để khoá/mở khoá điều khiển khi đang xem toàn màn
                // hình — cùng thao tác với Just Player, không cần mở HUD.
                if (playbackFailed || state?.isFullscreen != true) return
                isLocked = !isLocked
                if (isLocked) {
                    controlsVisible = false
                    applyControlsVisibility()
                } else {
                    showControls()
                }
                showLevelIndicator(
                    if (isLocked) R.drawable.ic_lock else R.drawable.ic_lock_open,
                    getString(
                        if (isLocked) {
                            R.string.player_lock_controls
                        } else {
                            R.string.player_unlock_controls
                        }
                    )
                )
            }
        })

        // Gắn gesture vào HUD, KHÔNG gắn vào PlayerView dùng chung: surface có
        // thể đang được mini player mượn, listener ở đây sẽ nuốt chạm của mini
        // player nếu gắn trực tiếp lên view.
        setOnTouchListener { _, event ->
            if (onInterceptTouch?.invoke(event) == true) return@setOnTouchListener true
            scaleDetector.onTouchEvent(event)
            gestureDetector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // Toạ độ thô làm mốc cho thao tác thu nhỏ: HUD nằm trong
                    // khối đang scale nên toạ độ cục bộ bị khuếch đại dần.
                    minimizeStartRawY = event.rawY
                    minimizeDragPx = 0f
                }
                MotionEvent.ACTION_UP -> finishDrag(cancelled = false)
                MotionEvent.ACTION_CANCEL -> finishDrag(cancelled = true)
            }
            true
        }

        seekPreview.translationY = -context.dp(30f).toFloat()
        mobileSeekPreview.translationY = -context.dp(30f).toFloat()
        // Chấm tua mobile ẩn khi không kéo (`.ytProgressBarPlayheadProgressBarPlayheadDotHide`).
        mobileSeekBar.setThumbVisible(false)
        updateVariant()
    }

    private fun bindToggle(vararg buttons: View, action: () -> Unit) {
        buttons.forEach { button ->
            button.setOnClickListener {
                // Nút play/pause giữa/dưới chỉ thực hiện action, không tự bật HUD
                // (tránh "chớp" thanh điều khiển khi đang ẩn).
                val isPlayPause = button === playPauseButton ||
                    button === mobilePlayPauseButton ||
                    button === centerPlayButton
                if (!isPlayPause) showControls()
                action()
            }
        }
    }

    private fun seekListener(mobile: Boolean) = object : SeekBar.OnSeekBarChangeListener {
        override fun onStartTrackingTouch(bar: SeekBar?) {
            isSeeking = true
            seekFraction = position.progressFraction
            if (mobile) {
                mobileSeekBar.thumb = ContextCompat.getDrawable(
                    context,
                    R.drawable.thumb_player_seek_mobile_large
                )
                mobileSeekBar.setThumbVisible(true)
            }
            showSeekPreview(mobile, seekFraction, seekFraction * position.durationSeconds)
        }

        override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
            if (!fromUser) return
            seekFraction = progress.toFloat() / (bar?.max ?: 1).coerceAtLeast(1)
            val seconds = seekFraction * position.durationSeconds
            updateSeekTimeLabels(seconds)
            showSeekPreview(mobile, seekFraction, seconds)
        }

        override fun onStopTrackingTouch(bar: SeekBar?) {
            hideSeekPreview(mobile)
            if (mobile) {
                mobileSeekBar.thumb = ContextCompat.getDrawable(
                    context,
                    R.drawable.thumb_player_seek_mobile
                )
                mobileSeekBar.setThumbVisible(false)
            }
            if (!isLive && position.durationSeconds > 0f) {
                onSeekTo(seekFraction * position.durationSeconds)
            }
            isSeeking = false
            updatePosition(position)
            scheduleAutoHide()
        }
    }

    private fun setPlayerVolume(volume: Float) {
        val p = player ?: return
        if (p.isCommandAvailable(Player.COMMAND_SET_VOLUME)) {
            p.volume = volume.coerceIn(0f, 1f)
        }
        syncVolumeUi()
    }

    private fun syncVolumeUi() {
        val volume = player?.volume ?: 1f
        if (volume > 0.001f) lastNonZeroVolume = volume
        volumeSeekBar.progress = (volume * 100f).roundToInt().coerceIn(0, 100)
        muteButton.setImageResource(
            if (volume > 0.001f) R.drawable.ic_player_volume else R.drawable.ic_player_volume_off
        )
        muteButton.contentDescription = getString(
            if (volume > 0.001f) R.string.player_mute else R.string.player_unmute
        )
    }

    private var dragMode = DragMode.NONE
    private var dragTotalX = 0f
    private var dragTotalY = 0f
    private var seekDragSeconds = 0f
    private var lastDoubleTapTimeMs = 0L
    private var doubleTapAccumulatedSeconds = 0
    private var doubleTapBaseSeconds = 0f
    private var lastDoubleTapForward = true
    private var minimizeFling = false
    /** Vận tốc dọc lúc thả tay (px/s, dương = đi xuống). */
    private var minimizeVelocityY = 0f
    /** Toạ độ Y thô (toạ độ cửa sổ) lúc bắt đầu chạm. */
    private var minimizeStartRawY = 0f
    /** Quãng đã vuốt xuống theo toạ độ cửa sổ (px). */
    private var minimizeDragPx = 0f
    private val touchSlop: Int get() = ViewConfiguration.get(context).scaledTouchSlop

    /** Quãng vuốt xuống (px) để thu nhỏ hoàn toàn, giống ngưỡng cũ 120dp. */
    private val minimizeDistancePx: Int get() = context.dp(120f)

    /**
     * Quãng kéo thực tế để khung hình đi hết đường tới mini player. Trước khi
     * [PlayerNativeView] chốt được vị trí đích thì tạm dùng ngưỡng cũ.
     */
    private fun minimizeDistanceForDrag(): Float =
        minimizeDragDistancePx.takeIf { it > 0f } ?: minimizeDistancePx.toFloat()

    /** Vận tốc vuốt xuống tối thiểu (px/s) để thu nhỏ ngay cả khi quãng ngắn. */
    private val minimizeFlingVelocityPx: Int get() = context.dp(900f)

    private enum class DragMode { NONE, SWIPE_DOWN, SEEK }

    // ------------------------------------------------------------------
    // Vòng đời player
    // ------------------------------------------------------------------

    /** Gắn player dùng chung và lắng nghe track phụ đề. */
    fun bindPlayer(player: Player) {
        // Nguồn phát duy nhất: host chỉ giữ Player, không tạo player mới.
        PlayerSurfaceHost.bind(player)
        if (this.player !== player) {
            this.player?.removeListener(playerListener)
            this.player = player
            player.addListener(playerListener)
            updateTracks(player.currentTracks)
            player.videoSize.let { size ->
                if (size.width > 0 && size.height > 0) {
                    activeAspectRatio =
                        size.width * size.pixelWidthHeightRatio / size.height
                }
            }
            if (player.isCommandAvailable(Player.COMMAND_GET_TEXT)) {
                @Suppress("DEPRECATION")
                playerView.subtitleView?.setCues(player.currentCues.cues.centerCues())
            }
            syncVolumeUi()
        }
        attachSurface()
    }

    /** Gọi ở onResume để surface dùng chung luôn quay về HUD của trang xem. */
    fun onResume() {
        if (player == null) return
        attachSurface()
    }

    /**
     * Huỷ các gesture đang theo dõi khi view cha đã tiêu thụ cú vuốt (thoát
     * fullscreen). Không làm vậy thì long-press/tap có thể kích hoạt giữa lúc
     * khung hình đang đi về chế độ nhúng.
     */
    fun cancelGestureDetection(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        gestureDetector.onTouchEvent(cancel)
        scaleDetector.onTouchEvent(cancel)
        cancel.recycle()
        dragMode = DragMode.NONE
        dragTotalX = 0f
        dragTotalY = 0f
        seekDragSeconds = 0f
        minimizeFling = false
        minimizeVelocityY = 0f
        minimizeDragPx = 0f
    }

    /** Gọi ở onDestroy khi Activity kết thúc để nhả surface cho mini player. */
    fun release() {
        player?.removeListener(playerListener)
        PlayerSurfaceHost.detach(surfaceContainer)
        resetZoom()
        player = null
        removeCallbacks(hideRunnable)
        removeCallbacks(flashRunnable)
        removeCallbacks(hideSeekOverlayRunnable)
        flashPill.animate().cancel()
    }

    /**
     * Đưa surface dùng chung vào HUD. Hàm này chạy cả khi HUD chưa attach vào
     * window; lúc đó view nằm trong container và sẽ hiện ngay khi HUD được gắn.
     */
    @Suppress("DEPRECATION")
    private fun attachSurface() {
        if (player == null) return
        PlayerSurfaceHost.attach(surfaceContainer)
        playerView.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        playerView.subtitleView?.visibility = View.VISIBLE
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (player != null) attachSurface()
    }

    override fun onDetachedFromWindow() {
        // Chỉ gỡ nếu HUD còn sở hữu surface; nếu mini player vừa nhận thì
        // detach() tự bỏ qua.
        PlayerSurfaceHost.detach(surfaceContainer)
        resetZoom()
        removeCallbacks(hideRunnable)
        removeCallbacks(flashRunnable)
        removeCallbacks(hideSeekOverlayRunnable)
        flashPill.animate().cancel()
        super.onDetachedFromWindow()
    }

    private fun getString(id: Int, vararg args: Any): String = context.getString(id, *args)

    // ------------------------------------------------------------------
    // Render trạng thái
    // ------------------------------------------------------------------

    /** Cập nhật toàn bộ trạng thái cấu trúc của HUD. */
    fun render(
        state: PurePlayerState,
        autoPlayMode: AutoPlayMode,
        hasMix: Boolean,
        isLive: Boolean,
        failure: PlaybackFailure?,
        hasPrevious: Boolean = false,
        queueThumbnailUrl: String? = null
    ) {
        val previousPlaying = this.state?.isPlaying
        val previousVideoId = this.state?.currentVideo?.id
        this.state = state
        this.autoPlayMode = autoPlayMode
        this.hasMix = hasMix
        this.hasPrevious = hasPrevious
        this.isLive = isLive
        this.playbackFailed = failure != null
        this.mixThumbnailUrl = queueThumbnailUrl

        updateTitleViews()

        updatePlayPauseButtons(state.isPlaying)
        updateFullscreenButton(state.isFullscreen)

        // HUD chỉ giữ các control cho phép (§6.2): play/pause, prev/next, seek,
        // captions, playlist, settings, fullscreen/PiP, lock. Tua 10s là gesture.
        val showTransport = !isLive
        previousButton.visibility = if (showTransport) View.VISIBLE else View.GONE
        nextButton.visibility = if (showTransport) View.VISIBLE else View.GONE
        mobilePreviousButton.visibility = if (showTransport) View.VISIBLE else View.GONE
        mobileNextButton.visibility = if (showTransport) View.VISIBLE else View.GONE
        // Playlist/danh sách kết hợp chỉ nằm trong khung player khi đã vào
        // fullscreen; ở chế độ nhúng chỉ có entry-point "Tiếp theo:" bên dưới.
        updateMixButtonVisibility()
        updateMixButtonIcon()

        captionsButton.visibility = if (hasCaptions) View.VISIBLE else View.GONE
        mobileCaptionsButton.visibility = if (hasCaptions) View.VISIBLE else View.GONE
        // `[aria-pressed]::after`: gạch đỏ 3px khi phụ đề bật, giữ icon trắng.
        val captionBg = if (state.captionsEnabled) {
            R.drawable.bg_player_control_pressed
        } else {
            R.drawable.bg_player_control_ripple
        }
        captionsButton.setBackgroundResource(captionBg)
        mobileCaptionsButton.setBackgroundResource(captionBg)
        listOf(captionsButton, mobileCaptionsButton).forEach { button ->
            ImageViewCompat.setImageTintList(
                button,
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.pure_player_on_scrim))
            )
        }

        if (!state.isFullscreen) isLocked = false
        lockButton.visibility =
            if (state.isFullscreen && controlsVisible && !isLocked && !playbackFailed) {
                View.VISIBLE
            } else {
                View.GONE
            }
        unlockButton.visibility = if (isLocked) View.VISIBLE else View.GONE

        // Khi đang tải, spinner thay chỗ nút play lớn để không chồng hai biểu tượng.
        val showBuffering = state.isBuffering && !playbackFailed && !inPip
        playPauseButton.visibility = if (showBuffering) View.INVISIBLE else View.VISIBLE
        mobilePlayPauseButton.visibility = if (showBuffering) View.INVISIBLE else View.VISIBLE
        setBufferingVisible(showBuffering)

        errorOverlay.visibility = if (failure != null) View.VISIBLE else View.GONE
        if (failure != null) {
            errorTitle.text = failure.message
            if (failure.detail.isNullOrBlank()) {
                errorDetail.visibility = View.GONE
            } else {
                errorDetail.visibility = View.VISIBLE
                errorDetail.text = failure.detail
            }
        }

        updateSponsorButton(state)
        // Cập nhật chế độ thanh tua trước, rồi mới áp quyền ẩn/hiện của HUD:
        // updateSeekBarMode() đổi visibility các view con, không được ghi đè
        // trạng thái ẩn của container do applyControlsVisibility() quản lý.
        updateSeekBarMode()
        applyControlsVisibility()
        // Chỉ đặt lại hẹn giờ ẩn khi trạng thái phát hoặc video đổi. Nếu đặt
        // lại ở mọi lần render, bộ đếm ngược hẹn giờ ngủ (cập nhật mỗi giây)
        // sẽ khiến thanh điều khiển không bao giờ tự ẩn.
        if (state.isPlaying != previousPlaying || state.currentVideo?.id != previousVideoId) {
            if (state.currentVideo?.id != previousVideoId) resetZoom()
            // Không tự bật HUD khi pause/seek/buffering đổi state (double-tap
            // play/pause sẽ làm chớp thanh điều khiển/tiến trình). Chỉ gia hạn
            // tự ẩn khi đang phát và HUD đã hiện.
            removeCallbacks(hideRunnable)
            if (state.isPlaying && controlsVisible && !isLocked && !settingsOpen && !isSeeking) {
                postDelayed(hideRunnable, CONTROLS_TIMEOUT_MS)
            }
        }
    }

    /** Cập nhật vị trí phát (được gọi 2 lần/giây, không dựng lại nội dung). */
    fun renderPosition(position: PlaybackPosition) {
        this.position = position
        if (!isSeeking) updatePosition(position)
        else updateBufferedProgress(position)
    }

    private fun setBufferingVisible(visible: Boolean) {
        bufferingView.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun updateMixButtonVisibility() {
        mixButton.visibility =
            if (hasMix && !isLive && !inPip && state?.isFullscreen == true) {
                View.VISIBLE
            } else {
                View.GONE
            }
    }

    /**
     * Lớp playlist chỉ có hiệu lực ở fullscreen. Khi chưa vào fullscreen, sheet
     * danh sách vẫn là BottomSheetDialog như cũ và HUD giữ nguyên tiêu đề/điều
     * khiển.
     */
    fun setPlaylistOverlay(title: String?) {
        if (playlistOverlayTitle == title) return
        val wasActive = playlistOverlayActive
        playlistOverlayTitle = title
        val active = playlistOverlayActive
        if (active) {
            controlsVisible = true
            removeCallbacks(hideRunnable)
        } else if (wasActive) {
            scheduleAutoHide()
        }
        updateTitleViews()
        applyControlsVisibility(animate = false)
    }

    private fun updateTitleViews() {
        val fullscreen = state?.isFullscreen == true
        val overlay = playlistOverlayTitle?.takeIf { fullscreen }
        titleView.text = overlay ?: state?.currentVideo?.title ?: getString(R.string.player_now_playing)
        // Top chrome của YouTube hiện tiêu đề 18sp + tên kênh 14sp ở fullscreen;
        // khi mở playlist thì tiêu đề đổi thành tên danh sách.
        titleView.visibility = View.VISIBLE
        channelView.text = state?.currentVideo?.channelTitle.orEmpty()
        channelView.visibility = if (compact || channelView.text.isNullOrBlank()) {
            View.GONE
        } else {
            View.VISIBLE
        }
        // Chevron xuống chỉ dùng ở chế độ nhúng để thu nhỏ trình phát.
        closeButton.visibility = if (fullscreen) View.GONE else View.VISIBLE
    }

    fun setSettingsOpen(open: Boolean) {
        settingsOpen = open
        if (open) {
            controlsVisible = true
            removeCallbacks(hideRunnable)
            applyControlsVisibility()
        } else {
            scheduleAutoHide()
        }
    }

    fun setPipMode(inPip: Boolean) {
        this.inPip = inPip
        if (inPip) {
            controlsVisible = false
            isLocked = false
            resetZoom()
            applyControlsVisibility()
            // PiP tách Activity sang task riêng và có thể dựng lại cửa sổ. Gắn
            // lại surface sau khi bố cục ổn định để chắc chắn video không đen.
            post { attachSurface() }
        } else {
            showControls()
        }
        updateMixButtonVisibility()
        setBufferingVisible(state?.isBuffering == true && !playbackFailed && !inPip)
        playPauseButton.visibility =
            if (state?.isBuffering == true && !playbackFailed && !inPip) {
                View.INVISIBLE
            } else {
                View.VISIBLE
            }
        mobilePlayPauseButton.visibility = playPauseButton.visibility
    }

    // ------------------------------------------------------------------
    // Biến thể / chế độ gọn / inset
    // ------------------------------------------------------------------

    /**
     * Chọn biến thể HUD theo chiều rộng THỰT của khung video. Nhờ đọc [width]
     * thay vì chiều rộng màn hình, pane book của màn hình gập (đã đẩy sang phải
     * bản lề) luôn dùng đúng bố cục mobile, còn tabletop/unfolded rộng dùng
     * PC Delhi — control không bao giờ nằm đè lên hinge.
     */
    private fun updateVariant(widthPx: Int = width) {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val effectiveWidth = widthPx.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val wide = (effectiveWidth / density).toInt() >= PureDesign.Breakpoint.CompactMax
        val changed = !variantResolved || wide != desktopVariantActive
        desktopVariantActive = wide
        variantResolved = true
        desktopVariant.visibility = if (wide) View.VISIBLE else View.GONE
        mobileVariant.visibility = if (wide) View.GONE else View.VISIBLE
        applyCompactMetrics()
        applyWindowInsets(
            windowInsetsPx[0], windowInsetsPx[1], windowInsetsPx[2], windowInsetsPx[3]
        )
        if (changed) onVariantChanged?.invoke(wide)
        applyControlsVisibility(animate = false)
        updateSubtitleLayout(subtitleWidth, subtitleHeight)
    }

    /** Gọi lại khi view cha muốn đồng bộ biến thể sau khi đổi bố cục. */
    fun refreshVariant() = updateVariant()

    /**
     * Bật/tắt chế độ gọn cho trình phát nằm trong trang xem.
     *
     * Biến thể mobile giữ nguyên kích thước chuẩn của `new-controls bigbar`
     * (56px play giữa, time pill 24px, thanh tua 3px lề 30px) nên vẫn vừa khung
     * 16:9 nhúng; biến thể PC thu gọn theo `ytp-xsmall-width-mode` (chrome 64dp).
     */
    fun setCompactMode(compact: Boolean) {
        if (this.compact == compact) return
        this.compact = compact
        applyCompactMetrics()
        updateTitleViews()
        val showTransport = !isLive
        previousButton.visibility = if (showTransport) View.VISIBLE else View.GONE
        nextButton.visibility = if (showTransport) View.VISIBLE else View.GONE
        mobilePreviousButton.visibility = if (showTransport) View.VISIBLE else View.GONE
        mobileNextButton.visibility = if (showTransport) View.VISIBLE else View.GONE
        updateMixButtonVisibility()
        remainingTimeView.visibility = if (compact || isLive) View.GONE else View.VISIBLE
        applyControlsVisibility()
        updateSubtitleLayout(subtitleWidth, subtitleHeight)
    }

    private fun applyCompactMetrics() {
        val s = PureDesign.Space
        val p = PureDesign.Player

        // --- PC Delhi ---
        val chrome = context.dp((if (compact) p.chromeBottomCompact else p.chromeBottomFull).toFloat())
        val pill = context.dp((if (compact) p.pillHeightCompact else p.pillHeightFull).toFloat())
        val iconPadding = ((pill - context.dp(24f)) / 2).coerceAtLeast(0)
        val topIconSize = context.dp(s.touchTarget.toFloat())
        val topIconPadding = context.dp(s.md.toFloat())

        setPixelHeight(topBar, context.dp(p.topBar.toFloat()))
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        channelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        listOf(closeButton, pipButton).forEach { button ->
            setPixelSize(button, topIconSize, topIconSize)
            button.setPadding(topIconPadding, topIconPadding, topIconPadding, topIconPadding)
        }

        setPixelHeight(buttonRow, chrome)
        setPixelHeight(seekContainer, context.dp(p.progressTouchHeight.toFloat()))
        setPixelHeight(seekBar, context.dp(p.progressTouchHeight.toFloat()))
        // Rãnh 6dp sát mép dưới vùng chạm 48dp (`bottom: 72px` của chrome).
        val desktopTrackTop = p.progressTouchHeight - p.progressHeight
        seekBar.setPadding(0, context.dp(desktopTrackTop.toFloat()), 0, 0)
        seekPreview.translationY = -context.dp(30f).toFloat()

        listOf(playPauseButton, previousButton, nextButton, mixButton,
            captionsButton, settingsButton, fullscreenButton, muteButton).forEach { button ->
            setPixelSize(button, pill, pill)
        }
        listOf(playPauseButton, previousButton, nextButton,
            captionsButton, settingsButton, fullscreenButton, muteButton).forEach { button ->
            button.setPadding(iconPadding, iconPadding, iconPadding, iconPadding)
        }
        listOf(transportPill, timePill, rightControls).forEach { group ->
            setPixelHeight(group, pill)
        }
        transportPill.visibility = if (compact) View.GONE else View.VISIBLE
        val timePadding = context.dp((if (compact) s.md else p.pillHeightFull / 3).toFloat())
        timePill.setPadding(timePadding, 0, timePadding, 0)
        currentTimeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 12f else 14f)
        timeDelimiter.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 12f else 14f)
        totalTimeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 12f else 14f)

        // Nút play lớn giữa khung chỉ hiện khi tạm dừng (68x48dp như YouTube).
        setPixelSize(
            centerControls,
            context.dp((if (compact) 60 else p.centerButtonWidth).toFloat()),
            context.dp((if (compact) 42 else p.centerButtonHeight).toFloat())
        )
        val centerPadding = context.dp((if (compact) 9 else s.md).toFloat())
        centerPlayButton.setPadding(centerPadding, centerPadding, centerPadding, centerPadding)

        // --- Mobile 3 dải (new-controls bigbar) ---
        setPixelHeight(mobileTop, context.dp(p.mobileTopIcon.toFloat()))
        val topIconPad = context.dp(p.mobileTopIconPadding.toFloat())
        listOf(mobileCaptionsButton, mobileSettingsButton).forEach { button ->
            setDpSize(button, p.mobileTopIcon)
            button.setPadding(topIconPad, topIconPad, topIconPad, topIconPad)
        }
        val prevNextPad = context.dp(p.mobilePrevNextIconPadding.toFloat())
        setDpSize(mobilePreviousButton, p.mobilePrevNext)
        setDpSize(mobileNextButton, p.mobilePrevNext)
        listOf(mobilePreviousButton, mobileNextButton, mobileFullscreenButton).forEach { button ->
            button.setPadding(prevNextPad, prevNextPad, prevNextPad, prevNextPad)
        }
        setDpSize(mobilePlayPauseButton, p.mobileCenterPlay)
        val playPadding = context.dp(
            ((p.mobileCenterPlay - 36) / 2).coerceAtLeast(p.mobileCenterPlayPadding).toFloat()
        )
        mobilePlayPauseButton.setPadding(playPadding, playPadding, playPadding, playPadding)
        val lpPlay = mobilePlayPauseButton.layoutParams as? ViewGroup.MarginLayoutParams
        lpPlay?.let {
            it.leftMargin = context.dp(p.mobileCenterSpacing.toFloat())
            it.rightMargin = context.dp(p.mobileCenterSpacing.toFloat())
            mobilePlayPauseButton.layoutParams = it
        }
        setDpSize(mobileFullscreenButton, p.mobileTopIcon)
        setPixelHeight(mobileBottom, context.dp(p.mobileBottomHeight.toFloat()))
        setPixelHeight(mobileProgress, context.dp(p.mobileProgressHeight.toFloat()))
        // Rãnh 3px nằm đúng giữa vùng chạm 44px (`.ytPlayerProgressBarDragContainer`).
        val mobileTrackTop = (p.mobileProgressHeight - p.mobileProgressTrack) / 2
        val mobileTrackBottom = p.mobileProgressHeight - p.mobileProgressTrack - mobileTrackTop
        mobileSeekBar.setPadding(
            0,
            context.dp(mobileTrackTop.toFloat()),
            0,
            context.dp(mobileTrackBottom.toFloat())
        )
        mobileSeekPreview.translationY = -context.dp(30f).toFloat()

        // Nút nổi nằm trên cụm điều khiển dưới.
        val floatingBottom = if (desktopVariantActive) {
            context.dp((p.progressTouchHeight +
                (if (compact) p.chromeBottomCompact else p.chromeBottomFull) + s.md).toFloat())
        } else {
            context.dp((p.mobileBottomInset + p.mobileBottomHeight + s.md).toFloat())
        }
        setBottomMargin(sponsorSkipButton, floatingBottom)
        setBottomMargin(lockButton, floatingBottom)
        setBottomMargin(unlockButton, context.dp(s.lg.toFloat()))
        positionCenterControls()
    }

    private fun setPixelSize(view: View, width: Int, height: Int) {
        val lp = view.layoutParams ?: return
        lp.width = width
        lp.height = height
        view.layoutParams = lp
    }

    private fun setPixelHeight(view: View, height: Int) {
        val lp = view.layoutParams ?: return
        lp.height = height
        view.layoutParams = lp
    }

    private fun setDpSize(view: View, widthDp: Int, heightDp: Int) {
        setPixelSize(view, context.dp(widthDp.toFloat()), context.dp(heightDp.toFloat()))
    }

    private fun setDpSize(view: View, sizeDp: Int) {
        setPixelSize(view, context.dp(sizeDp.toFloat()), context.dp(sizeDp.toFloat()))
    }

    private fun setBottomMargin(view: View, margin: Int) {
        val lp = view.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.bottomMargin = margin
        view.layoutParams = lp
    }

    /**
     * Nút playlist dùng thumbnail video đầu danh sách làm biểu tượng; chỉ quay
     * về icon cố định khi danh sách chưa có ảnh hoặc tải ảnh thất bại.
     */
    private fun updateMixButtonIcon() {
        val url = mixThumbnailUrl?.takeIf { it.isNotBlank() }
        if (url == null) {
            mixThumbnailLoadedUrl = null
            mixThumbnailFailed = false
            showMixFallbackIcon()
            return
        }
        if (url != mixThumbnailLoadedUrl) {
            mixThumbnailLoadedUrl = url
            mixThumbnailFailed = false
            mixIcon.scaleType = ImageView.ScaleType.CENTER_CROP
            ImageViewCompat.setImageTintList(mixIcon, null)
            mixIcon.setImageDrawable(null)
            mixIcon.load(url) {
                crossfade(true)
                listener(onError = { _, _ ->
                    if (mixThumbnailLoadedUrl == url) {
                        mixThumbnailFailed = true
                        showMixFallbackIcon()
                    }
                })
            }
        }
        if (mixThumbnailFailed) {
            showMixFallbackIcon()
        } else {
            mixIcon.setPadding(0, 0, 0, 0)
        }
    }

    private fun showMixFallbackIcon() {
        mixIcon.scaleType = ImageView.ScaleType.CENTER_INSIDE
        // Icon chữ nhật cùng bộ Hugeicons với các nút khác trên HUD.
        mixIcon.setImageResource(R.drawable.ic_video_library)
        ImageViewCompat.setImageTintList(
            mixIcon,
            ColorStateList.valueOf(ContextCompat.getColor(context, R.color.pure_player_on_scrim))
        )
        val pad = context.dp(2f)
        mixIcon.setPadding(pad, pad, pad, pad)
    }

    /**
     * Cụm giữa kiểu YouTube: luôn nằm đúng tâm video, kể cả ở chế độ gọn nhúng
     * (thanh dưới mỏng, chữ thời gian nằm hai mép nên cụm phát không đè chữ).
     */
    private fun positionCenterControls() {
        centerControls.translationY = 0f
        // Spinner buffer nằm ngoài cụm giữa, luôn khớp tâm với nút play.
        bufferingView.translationY = 0f
    }

    /**
     * Áp inset của hệ thống cho các lớp điều khiển của cả hai biến thể. Video
     * vẫn tràn viền; chỉ thanh trên/dưới và các nút nổi được đẩy vào vùng an toàn.
     */
    fun applyWindowInsets(left: Int, top: Int, right: Int, bottom: Int) {
        windowInsetsPx = intArrayOf(left, top, right, bottom)
        // Dùng padding ngang nhưng dịch dọc thay vì padding dọc: topBar có chiều
        // cao cố định nên padding dọc sẽ ép/clip các nút bên trong.
        topBar.setPadding(
            topBarBasePadding[0] + left,
            topBarBasePadding[1],
            topBarBasePadding[2] + right,
            topBarBasePadding[3]
        )
        topBar.translationY = top.toFloat()
        bottomControls.setPadding(
            bottomControlsBasePadding[0] + left,
            bottomControlsBasePadding[1],
            bottomControlsBasePadding[2] + right,
            bottomControlsBasePadding[3]
        )
        bottomControls.translationY = -bottom.toFloat()

        (mobileTop.layoutParams as? FrameLayout.LayoutParams)?.let {
            it.rightMargin = context.dp(PureDesign.Player.mobileTopInset.toFloat()) + right
            mobileTop.layoutParams = it
        }
        mobileTop.translationY = top.toFloat()
        (mobileBottom.layoutParams as? FrameLayout.LayoutParams)?.let {
            it.leftMargin = mobileBottomBaseStart + left
            it.rightMargin = mobileBottomBaseEnd + right
            it.bottomMargin = mobileBottomBaseBottom + bottom
            mobileBottom.layoutParams = it
        }
        (mobileProgress.layoutParams as? FrameLayout.LayoutParams)?.let {
            it.leftMargin = mobileProgressBaseStart + left
            it.rightMargin = mobileProgressBaseEnd + right
            it.bottomMargin = mobileProgressBaseBottom + bottom
            mobileProgress.layoutParams = it
        }
        mobileSeekOverlay.translationY = (top - bottom) / 2f

        sponsorSkipButton.translationX = -right.toFloat()
        sponsorSkipButton.translationY = -bottom.toFloat()
        lockButton.translationX = left.toFloat()
        lockButton.translationY = -bottom.toFloat()
        unlockButton.translationX = left.toFloat()
        unlockButton.translationY = -bottom.toFloat()
    }

    // ------------------------------------------------------------------
    // Thanh tua / thời gian
    // ------------------------------------------------------------------

    private fun updatePosition(position: PlaybackPosition) {
        if (isLive) return
        val fraction = position.progressFraction
        val progress = (fraction * seekBar.max).roundToInt()
        seekBar.progress = progress
        mobileSeekBar.progress = progress
        val sponsorSegments = if (state?.isSponsorBlockEnabled == true) {
            state?.sponsorSegments.orEmpty()
        } else {
            emptyList()
        }
        seekBar.setSponsorSegments(sponsorSegments, position.durationSeconds)
        mobileSeekBar.setSponsorSegments(sponsorSegments, position.durationSeconds)
        updateBufferedProgress(position)
        updateSeekTimeLabels(position.currentSeconds)
    }

    private fun updateBufferedProgress(position: PlaybackPosition) {
        if (isLive) return
        val progress = (position.bufferedFraction.coerceIn(0f, 1f) * seekBar.max).roundToInt()
        seekBar.secondaryProgress = progress
        mobileSeekBar.secondaryProgress = progress
    }

    private fun updateSeekTimeLabels(currentSeconds: Float) {
        val current = formatPlayerTime(currentSeconds.toLong())
        val duration = formatPlayerTime(position.durationSeconds.toLong())
        currentTimeView.text = current
        timeDelimiter.text = " / "
        totalTimeView.text = duration
        val remaining = (position.durationSeconds - currentSeconds).coerceAtLeast(0f)
        remainingTimeView.text = "-${formatPlayerTime(remaining.toLong())}"

        mobileTimeCurrent.text = current
        mobileTimeTotal.text = duration
    }

    private fun updateSeekBarMode() {
        if (isLive) {
            listOf(currentTimeView, timeDelimiter, totalTimeView, remainingTimeView,
                mobileTimeCurrent, mobileTimeDelimiter, mobileTimeTotal)
                .forEach { it.visibility = View.GONE }
            liveBadge.visibility = View.VISIBLE
            mobileLiveBadge.visibility = View.VISIBLE
            listOf(seekContainer, seekBar, mobileSeekBar).forEach { it.visibility = View.GONE }
        } else {
            currentTimeView.visibility = View.VISIBLE
            currentTimeView.setTextColor(ContextCompat.getColor(context, R.color.pure_player_on_scrim))
            timeDelimiter.visibility = View.VISIBLE
            totalTimeView.visibility = View.VISIBLE
            remainingTimeView.visibility = if (compact) View.GONE else View.VISIBLE
            liveBadge.visibility = View.GONE
            mobileLiveBadge.visibility = View.GONE
            mobileTimeCurrent.visibility = View.VISIBLE
            mobileTimeDelimiter.visibility = View.VISIBLE
            mobileTimeTotal.visibility = View.VISIBLE
            seekContainer.visibility = View.VISIBLE
            seekBar.visibility = View.VISIBLE
            // hud_mobile_progress là container do applyControlsVisibility() điều
            // khiển; chỉ đổi visibility seekbar con, không tự bật container này
            // (nếu không, mỗi lần render sẽ làm thanh tua chớp lên rồi tắt).
            mobileSeekBar.visibility = View.VISIBLE
            // Khi người dùng đang kéo thì không ghi đè vị trí đang xem trước.
            if (!isSeeking) updatePosition(position) else updateBufferedProgress(position)
        }
    }

    private fun showSeekPreview(mobile: Boolean, fraction: Float, seconds: Float) {
        if (isLive) return
        val preview = if (mobile) mobileSeekPreview else seekPreview
        val container = if (mobile) mobileProgress else seekContainer
        val bar = if (mobile) mobileSeekBar else seekBar
        preview.text = formatPlayerTime(seconds.toLong())
        preview.visibility = View.VISIBLE
        if (preview.width > 0 && container.width > 0) {
            positionSeekPreview(fraction, preview, container, bar)
        } else {
            preview.post { positionSeekPreview(fraction, preview, container, bar) }
        }
    }

    private fun hideSeekPreview(mobile: Boolean) {
        (if (mobile) mobileSeekPreview else seekPreview).visibility = View.GONE
    }

    private fun positionSeekPreview(
        fraction: Float,
        preview: TextView,
        container: View,
        bar: PlayerSeekBar
    ) {
        val trackLeft = bar.left + bar.paddingLeft
        val trackWidth = (bar.width - bar.paddingLeft - bar.paddingRight).coerceAtLeast(1)
        val centerX = trackLeft + trackWidth * fraction.coerceIn(0f, 1f)
        val maxX = (container.width - preview.width).coerceAtLeast(0)
        preview.translationX = (centerX - preview.width / 2f).coerceIn(0f, maxX.toFloat())
    }

    /** Cử chỉ vuốt ngang trên HUD mobile: hiện mũi tên + độ lệch thời gian. */
    private fun updateSeekDrag(distanceX: Float) {
        val widthPx = width.coerceAtLeast(1)
        val delta = -distanceX / widthPx * position.durationSeconds * SEEK_DRAG_SENSITIVITY
        // Giới hạn mỗi cú vuốt trong ±2 phút để tránh nhảy quá đà.
        seekDragSeconds = (seekDragSeconds + delta).coerceIn(-120f, 120f)
        val forward = seekDragSeconds >= 0f
        val label = formatPlayerTime(abs(seekDragSeconds).toLong())
        mobileSeekBackGroup.visibility = if (forward) View.GONE else View.VISIBLE
        mobileSeekForwardGroup.visibility = if (forward) View.VISIBLE else View.GONE
        if (forward) mobileSeekDurationForward.text = label else mobileSeekDurationBack.text = label
        mobileSeekOverlay.visibility = View.VISIBLE
    }

    private fun hideSeekDragOverlay() {
        resetSeekArrow(mobileSeekArrowBack)
        resetSeekArrow(mobileSeekArrowForward)
        mobileSeekOverlay.visibility = View.GONE
        seekDragSeconds = 0f
    }

    /**
     * Double-tap tua kiểu YouTube: cộng dồn số giây nếu tap liên tiếp cùng phía,
     * tua thật từ mốc vị trí lúc bắt đầu chuỗi tap, và KHÔNG bật HUD điều khiển.
     */
    private fun showSeekFeedback(forward: Boolean, deltaSeconds: Int) {
        if (position.durationSeconds <= 0f) return
        val now = android.os.SystemClock.uptimeMillis()
        val sameSide = (forward == lastDoubleTapForward) &&
            (now - lastDoubleTapTimeMs <= DOUBLE_TAP_ACCUMULATE_MS)
        if (!sameSide) {
            // Mốc vị trí cố định cho cả chuỗi tap để tính giây chính xác.
            doubleTapBaseSeconds = position.currentSeconds
            doubleTapAccumulatedSeconds = 0
        }
        doubleTapAccumulatedSeconds += deltaSeconds
        lastDoubleTapForward = forward
        lastDoubleTapTimeMs = now

        val signed = if (forward) {
            doubleTapAccumulatedSeconds
        } else {
            -doubleTapAccumulatedSeconds
        }
        val target = (doubleTapBaseSeconds + signed)
            .coerceIn(0f, position.durationSeconds)
        onSeekTo(target)

        val label = formatPlayerTime(doubleTapAccumulatedSeconds.toLong())
        if (desktopVariantActive) {
            // Desktop không có lớp overlay mũi tên mobile; hiện icon + số giây
            // gọn, không bật thanh điều khiển/thanh tiến trình.
            showSeekFlash(forward = forward, label = label)
        } else {
            mobileSeekBackGroup.visibility = if (forward) View.GONE else View.VISIBLE
            mobileSeekForwardGroup.visibility = if (forward) View.VISIBLE else View.GONE
            if (forward) {
                mobileSeekDurationForward.text = label
                resetSeekArrow(mobileSeekArrowBack)
                animateSeekArrow(mobileSeekArrowForward, forward = true)
            } else {
                mobileSeekDurationBack.text = label
                resetSeekArrow(mobileSeekArrowForward)
                animateSeekArrow(mobileSeekArrowBack, forward = false)
            }
            mobileSeekOverlay.visibility = View.VISIBLE
            removeCallbacks(hideSeekOverlayRunnable)
            postDelayed(hideSeekOverlayRunnable, DOUBLE_TAP_OVERLAY_TIMEOUT_MS)
        }
    }

    private fun resetFlashIcon() {
        flashIcon.animate().cancel()
        flashIcon.translationX = 0f
        flashIcon.alpha = 1f
    }

    private fun animateFlashSeekIcon(forward: Boolean) {
        val distance = context.dp(14f).toFloat() * if (forward) 1f else -1f
        val duration = motionDuration(420L)
        flashIcon.animate().cancel()
        flashIcon.translationX = 0f
        flashIcon.alpha = 1f
        if (duration == 0L) return
        flashIcon.animate()
            .translationX(distance)
            .alpha(0f)
            .setDuration(duration)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .withEndAction { flashIcon.translationX = 0f }
            .start()
    }

    private fun showSeekFlash(forward: Boolean, label: String) {
        flashPill.animate().cancel()
        removeCallbacks(flashRunnable)
        resetFlashIcon()
        flashIcon.setImageResource(
            if (forward) R.drawable.ic_player_seek_forward else R.drawable.ic_player_seek_back
        )
        flashPill.setBackgroundResource(0)
        flashText.visibility = View.VISIBLE
        flashText.text = if (forward) "+$label" else "-$label"
        flashPill.translationX = width * (if (forward) 0.24f else -0.24f)
        flashPill.translationY = 0f
        flashPill.alpha = 1f
        flashPill.scaleX = 1f
        flashPill.scaleY = 1f
        flashOverlay.visibility = View.VISIBLE
        animateFlashSeekIcon(forward)
        postDelayed(flashRunnable, DOUBLE_TAP_OVERLAY_TIMEOUT_MS)
    }

    // ------------------------------------------------------------------
    // Nút và điều khiển
    // ------------------------------------------------------------------

    private fun updatePlayPauseButtons(isPlaying: Boolean) {
        val icon = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        val label = getString(if (isPlaying) R.string.player_pause else R.string.player_play)
        listOf(playPauseButton, mobilePlayPauseButton, centerPlayButton).forEach { button ->
            button.setImageResource(icon)
            button.contentDescription = label
        }
    }

    private fun updateFullscreenButton(fullscreen: Boolean) {
        val icon = if (fullscreen) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen
        val label = getString(
            if (fullscreen) R.string.player_exit_fullscreen else R.string.player_fullscreen
        )
        listOf(fullscreenButton, mobileFullscreenButton).forEach { button ->
            button.setImageResource(icon)
            button.contentDescription = label
        }
    }

    private fun updateSponsorButton(state: PurePlayerState) {
        val action = when {
            isLocked || playbackFailed -> null
            !state.isSponsorBlockEnabled -> null
            !state.sponsorShowSkipButton -> null
            state.sponsorCanUnskip -> getString(R.string.player_undo) to onUnskipSponsor
            state.sponsorManualSegment != null -> {
                val label = state.sponsorManualSegment.categoryInfo?.label
                (if (label.isNullOrBlank()) {
                    getString(R.string.player_skip_segment)
                } else {
                    getString(R.string.player_skip_segment_label, label)
                }) to onSkipSponsor
            }

            else -> null
        }
        if (action == null) {
            sponsorSkipButton.visibility = View.GONE
        } else {
            sponsorSkipButton.visibility = View.VISIBLE
            sponsorSkipButton.text = action.first
        }
    }

    /** Tuân thủ cài đặt "giảm chuyển động" của hệ thống (§2.5). */
    private fun motionDuration(baseMs: Long): Long {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        return if (scale <= 0f) 0L else (baseMs * scale).roundToInt().toLong()
    }

    private fun animateHudVisibility(
        views: List<View>,
        visible: Boolean,
        animate: Boolean,
        fadeInMs: Long = HUD_FADE_IN_MS
    ) {
        val duration = if (animate) {
            motionDuration(if (visible) fadeInMs else HUD_FADE_OUT_MS)
        } else 0L
        val targetAlpha = if (visible) 1f else 0f
        views.forEach { view ->
            val targetVisibility = if (visible) View.VISIBLE else View.GONE
            if (view.visibility == targetVisibility && view.alpha == targetAlpha) {
                return@forEach
            }
            view.animate().cancel()
            if (visible) {
                view.alpha = if (duration == 0L) 1f else 0f
                view.visibility = View.VISIBLE
                view.animate().alpha(1f).setDuration(duration).start()
            } else if (duration == 0L) {
                // Giữ alpha = 1 khi đã GONE để lần áp visibility sau không thấy
                // "khác trạng thái" mà chạy lại animation ẩn không cần thiết.
                view.visibility = View.GONE
                view.alpha = 1f
            } else {
                view.animate().alpha(0f).setDuration(duration).withEndAction {
                    // Chỉ ẩn nếu không có lượt hiện mới chạy sau lượt ẩn này.
                    if (view.alpha == 0f) {
                        view.visibility = View.GONE
                        view.alpha = 1f
                    }
                }.start()
            }
        }
    }

    /**
     * Dải giữa mobile (prev / play-pause / next): hiện và nhận chạm cùng toàn
     * bộ HUD khi tap đơn, kể cả lúc video đang phát. [active] chỉ tắt khi mở
     * settings/PiP hoặc playlist overlay; lúc buffering nút play/pause đã tự ẩn
     * để nhường chỗ cho spinner, prev/next vẫn hiện và nhận chạm bình thường.
     */
    private fun applyMobileMiddleVisibility(visible: Boolean, active: Boolean, animate: Boolean) {
        val targetAlpha = if (active) 1f else 0f
        val duration = if (animate) {
            motionDuration(if (active) MOBILE_CONTROLS_FADE_IN_MS else HUD_FADE_OUT_MS)
        } else 0L
        mobileMiddle.animate().cancel()
        if (!visible) {
            if (duration > 0L && mobileMiddle.visibility != View.GONE) {
                mobileMiddle.animate().alpha(0f).setDuration(duration).withEndAction {
                    mobileMiddle.visibility = View.GONE
                    mobileMiddle.alpha = 1f
                }.start()
            } else {
                mobileMiddle.visibility = View.GONE
                mobileMiddle.alpha = 1f
            }
        } else {
            if (mobileMiddle.visibility == View.GONE) mobileMiddle.alpha = 0f
            mobileMiddle.visibility = View.VISIBLE
            mobileMiddle.animate().alpha(targetAlpha).setDuration(duration).start()
        }
        val clickable = visible && active
        listOf(mobilePreviousButton, mobilePlayPauseButton, mobileNextButton).forEach { button ->
            button.isClickable = clickable
            button.isFocusable = clickable
        }
    }

    private fun applyControlsVisibility(animate: Boolean = true) {
        val overlayOpen = playlistOverlayActive
        val visible = controlsVisible && !isLocked && !playbackFailed && !overlayOpen
        if (desktopVariantActive) {
            val hudViews = mutableListOf<View>(bottomControls)
            if (overlayOpen) {
                // Grid playlist thay hàng nút/thanh tua, nhưng thanh trên vẫn giữ
                // tên danh sách nên luôn hiện.
                topBar.visibility = View.VISIBLE
                topBar.alpha = 1f
            } else {
                hudViews.add(topBar)
            }
            animateHudVisibility(hudViews, visible, animate)
            // Nút play lớn giữa khung như YouTube: chỉ khi tạm dừng, không đè lên
            // khung hình đang phát dù thanh điều khiển đang hiện.
            val centerVisible = visible && !settingsOpen && !inPip &&
                state?.isPlaying == false && state?.isBuffering != true
            animateHudVisibility(listOf(centerControls), centerVisible, animate)
            applyMobileMiddleVisibility(visible = false, active = false, animate = false)
        } else {
            // `#player-control-overlay.animation-enabled` 0.7s, còn
            // `.player-controls-background` mờ dần 0.2s khi `.fadein`.
            animateHudVisibility(
                listOf(mobileScrim), visible, animate, fadeInMs = MOBILE_SCRIM_FADE_IN_MS
            )
            val hudViews = mutableListOf<View>(mobileBottom, mobileProgress)
            if (!overlayOpen) hudViews.add(mobileTop)
            animateHudVisibility(
                hudViews, visible, animate, fadeInMs = MOBILE_CONTROLS_FADE_IN_MS
            )
            val middleActive = visible && !settingsOpen && !inPip
            applyMobileMiddleVisibility(visible && !overlayOpen, middleActive, animate)
        }
        lockButton.visibility =
            if (!overlayOpen && state?.isFullscreen == true && visible) View.VISIBLE else View.GONE
        unlockButton.visibility = if (!overlayOpen && isLocked) View.VISIBLE else View.GONE
        // Không return sớm: bố cục phụ đề bên dưới vẫn phải cập nhật kể cả khi
        // HUD chưa có trạng thái (lần render đầu tiên).
        if (!overlayOpen) state?.let { updateSponsorButton(it) }
        if (overlayOpen || isLocked) sponsorSkipButton.visibility = View.GONE
        // Phụ đề phải nhường chỗ cho thanh điều khiển khi chúng đang hiện.
        if (subtitleWidth > 0 && subtitleHeight > 0) {
            updateSubtitleLayout(subtitleWidth, subtitleHeight)
        }
    }

    /** Ẩn HUD để hiệu ứng thu nhỏ chỉ còn khung hình (nút chevron/vuốt xuống). */
    fun hideControlsForMinimize() {
        controlsVisible = false
        applyControlsVisibility(animate = false)
    }

    /** Hiện lại HUD khi cử chỉ thu nhỏ (kéo xuống hoặc vuốt Back) bị huỷ. */
    fun showControlsAfterMinimizeCancel() {
        showControls()
    }

    /**
     * Chế độ thông minh khi double-tap tua: ẩn ngay HUD nếu đang hiện và khoá
     * không cho bật lại trong suốt chuỗi tap cộng dồn ([DOUBLE_TAP_ACCUMULATE_MS]),
     * để tua liên tiếp nhiều lần không làm ló thanh tiến trình / nút điều khiển.
     */
    private fun suppressControlsForDoubleTapSeek() {
        if (!smartDoubleTapSeek) return
        doubleTapSeekSuppressUntilMs =
            android.os.SystemClock.uptimeMillis() + DOUBLE_TAP_ACCUMULATE_MS
        removeCallbacks(hideRunnable)
        if (controlsVisible) {
            controlsVisible = false
            applyControlsVisibility(animate = false)
        }
    }

    private fun controlsSuppressedForDoubleTapSeek(): Boolean =
        smartDoubleTapSeek &&
            android.os.SystemClock.uptimeMillis() < doubleTapSeekSuppressUntilMs

    private fun showControls() {
        if (controlsSuppressedForDoubleTapSeek()) return
        controlsVisible = true
        removeCallbacks(hideRunnable)
        applyControlsVisibility()
        scheduleAutoHide()
    }

    private fun scheduleAutoHide() {
        removeCallbacks(hideRunnable)
        if (state?.isPlaying == true && controlsVisible && !isLocked &&
            !settingsOpen && !isSeeking
        ) {
            postDelayed(hideRunnable, CONTROLS_TIMEOUT_MS)
        }
    }

    private fun showFlash(iconRes: Int, horizontalOffsetFraction: Float) {
        flashPill.animate().cancel()
        removeCallbacks(flashRunnable)
        resetFlashIcon()
        flashIcon.setImageResource(iconRes)
        // Double-tap chỉ hiện icon hướng tua/play-pause, không nền tròn và
        // không kèm nhãn "10 giây" để không che hình.
        flashPill.setBackgroundResource(0)
        flashText.visibility = View.GONE
        flashPill.translationX = width * horizontalOffsetFraction
        flashPill.translationY = 0f
        flashPill.alpha = 0f
        flashPill.scaleX = 0.82f
        flashPill.scaleY = 0.82f
        flashOverlay.visibility = View.VISIBLE
        flashPill.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(motionDuration(120L))
            .start()
        postDelayed(flashRunnable, FLASH_TIMEOUT_MS)
    }

    /**
     * Chỉ báo mức zoom hoặc trạng thái khoá điều khiển. Khác [showFlash] ở chỗ
     * không chạy lại animation mỗi lần cập nhật liên tục.
     */
    private fun showLevelIndicator(iconRes: Int, text: String) {
        flashPill.animate().cancel()
        removeCallbacks(flashRunnable)
        resetFlashIcon()
        flashIcon.setImageResource(iconRes)
        flashPill.setBackgroundResource(R.drawable.bg_player_flash)
        flashText.visibility = View.VISIBLE
        flashText.text = text
        flashPill.translationX = 0f
        flashPill.translationY = 0f
        flashPill.alpha = 1f
        flashPill.scaleX = 1f
        flashPill.scaleY = 1f
        flashOverlay.visibility = View.VISIBLE
        postDelayed(flashRunnable, LEVEL_TIMEOUT_MS)
    }

    private fun applyZoom(scale: Float) {
        playerView.videoSurfaceView?.let { surface ->
            surface.scaleX = scale
            surface.scaleY = scale
        }
    }

    private fun resetZoom() {
        zoomBase = 1f
        applyZoom(1f)
    }

    // ------------------------------------------------------------------
    // Track phụ đề / khung hình
    // ------------------------------------------------------------------

    private fun updateTracks(tracks: Tracks) {
        captionTracks = tracks.toCaptionTracks(getString(R.string.player_captions))
        selectedCaptionLanguage = tracks.selectedCaptionLanguage().orEmpty()
        activeVideoHeight = tracks.selectedVideoTrackHeight()
        captionsButton.visibility = if (captionTracks.isNotEmpty()) View.VISIBLE else View.GONE
        mobileCaptionsButton.visibility = captionsButton.visibility
        onTracksChanged?.invoke()
    }

    private val playerListener = object : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) {
            updateTracks(tracks)
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            activeAspectRatio = if (videoSize.width > 0 && videoSize.height > 0) {
                videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            } else {
                null
            }
            onVideoAspectRatioChanged?.invoke()
        }

        override fun onCues(cueGroup: CueGroup) {
            @Suppress("DEPRECATION")
            val subtitleView = playerView.subtitleView ?: return
            subtitleView.post {
                subtitleView.setCues(cueGroup.cues.centerCues())
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateVariant(w)
        updateSubtitleLayout(w, h)
        positionCenterControls()
    }

    private fun updateSubtitleLayout(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        subtitleWidth = width
        subtitleHeight = height
        val density = resources.displayMetrics.density
        val heightDp = height / density
        val textSize = (heightDp * 0.08f).coerceIn(16f, 22f)
        // Khi thanh điều khiển đang hiện, chừa đủ chỗ cho thanh tua + hàng nút;
        // lúc ẩn chỉ cần một khoảng đệm nhỏ để phụ đề không sát mép.
        val controlsOnScreen = controlsVisible && !isLocked && !playbackFailed
        val p = PureDesign.Player
        val reservedDp = if (controlsOnScreen) {
            if (desktopVariantActive) {
                p.progressTouchHeight + (if (compact) p.chromeBottomCompact else p.chromeBottomFull) +
                    PureDesign.Space.md.toFloat()
            } else {
                p.mobileBottomInset + p.mobileBottomHeight + PureDesign.Space.sm.toFloat()
            }
        } else {
            22f
        }
        val bottomFraction = (reservedDp / heightDp).coerceIn(0.04f, 0.45f)
        @Suppress("DEPRECATION")
        playerView.subtitleView?.apply {
            setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, textSize)
            if (bottomFraction != appliedSubtitleFraction) {
                setBottomPaddingFraction(bottomFraction)
                appliedSubtitleFraction = bottomFraction
            }
        }
    }

    private fun captionStyle() = CaptionStyleCompat(
        ContextCompat.getColor(context, R.color.pure_player_on_scrim),
        android.graphics.Color.TRANSPARENT,
        ContextCompat.getColor(context, R.color.pure_player_scrim_medium),
        CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
        ContextCompat.getColor(context, R.color.pure_player_scrim_solid),
        Typeface.create("sans-serif-medium", Typeface.NORMAL)
    )

    private fun finishDrag(cancelled: Boolean = false) {
        if (dragMode == DragMode.SEEK) {
            val delta = seekDragSeconds
            hideSeekDragOverlay()
            if (!cancelled && !isLive && position.durationSeconds > 0f && abs(delta) >= 1f) {
                val target = (position.currentSeconds + delta).coerceIn(0f, position.durationSeconds)
                onSeekTo(target)
            }
        } else if (dragMode == DragMode.SWIPE_DOWN) {
            // Khung hình đi 1:1 với ngón tay nên chỉ cần kéo quá 40%
            // đường tới mini player là chốt thu nhỏ; vuốt nhanh thì dùng
            // vận tốc để chốt sớm hơn.
            val distance = minimizeDistanceForDrag()
            val commit = !cancelled &&
                (minimizeFling || minimizeDragPx >= distance * MINIMIZE_COMMIT_FRACTION)
            val settle = onMinimizeEnd
            if (settle != null) {
                // Đổi px/s sang tiến trình/s để spring dùng đúng đơn vị.
                val velocity = (minimizeVelocityY / distance.coerceAtLeast(1f))
                    .coerceIn(-20f, 20f)
                settle(commit, velocity)
            } else if (commit && state?.isFullscreen != true) {
                // Dự phòng khi HUD dùng độc lập (không có hiệu ứng).
                onClose()
            }
            if (!commit) showControls()
        }
        dragMode = DragMode.NONE
        dragTotalX = 0f
        dragTotalY = 0f
        seekDragSeconds = 0f
        minimizeFling = false
        minimizeVelocityY = 0f
        minimizeDragPx = 0f
        updatePosition(position)
        scheduleAutoHide()
    }

    private companion object {
        const val CONTROLS_TIMEOUT_MS = 3500L
        const val HUD_FADE_IN_MS = 120L
        const val HUD_FADE_OUT_MS = 160L
        /** `.player-controls-background.fadein` opacity 0→1 trong 0.2s. */
        const val MOBILE_SCRIM_FADE_IN_MS = 200L
        /** `#player-control-overlay.animation-enabled` transition 0.7s. */
        const val MOBILE_CONTROLS_FADE_IN_MS = 700L
        const val FLASH_TIMEOUT_MS = 620L
        const val LEVEL_TIMEOUT_MS = 700L
        /** Mỗi lần double-tap tua đúng 10 giây (giống YouTube). */
        const val SEEK_DOUBLE_TAP_SECONDS = 10
        /** Tap liên tiếp cùng phía trong cửa sổ này sẽ cộng dồn giây tua. */
        const val DOUBLE_TAP_ACCUMULATE_MS = 700L
        /** Thời gian giữ overlay mũi tên + số giây sau double-tap. */
        const val DOUBLE_TAP_OVERLAY_TIMEOUT_MS = 700L

        /** Kéo quá tỉ lệ này đường tới mini player là chốt thu nhỏ khi thả tay. */
        const val MINIMIZE_COMMIT_FRACTION = 0.4f

        /** Độ nhạy vuốt ngang tua: một chiều rộng khung ≈ 1.2× thời lượng. */
        const val SEEK_DRAG_SENSITIVITY = 1.2f

        /** Giới hạn phóng to bằng pinch, giống Just Player. */
        const val MAX_ZOOM = 3f
    }
}

/** Định dạng thời gian YouTube: `0:32`, `3:31`, `1:02:03` (bỏ số 0 đầu phút). */
internal fun formatPlayerTime(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val remaining = safe % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, remaining)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, remaining)
    }
}

/** Một ngôn ngữ phụ đề lấy từ track text thật của Media3. */
data class PlayerCaptionTrack(
    val languageTag: String,
    val label: String
)

internal fun Tracks.toCaptionTracks(fallbackLabel: String): List<PlayerCaptionTrack> {
    val options = mutableListOf<PlayerCaptionTrack>()
    groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }.forEach { group ->
        val index = (0 until group.length).firstOrNull { group.isTrackSupported(it) }
            ?: return@forEach
        val format = group.getTrackFormat(index)
        val tag = format.captionKey()
        if (tag.isBlank() || options.any { it.languageTag == tag }) return@forEach
        val label = format.label?.takeIf { it.isNotBlank() }
            ?: format.language?.takeIf { it.isNotBlank() }?.uppercase()
            ?: fallbackLabel
        options += PlayerCaptionTrack(tag, label)
    }
    return options
}

internal fun Tracks.selectedCaptionLanguage(): String? {
    val group = groups.firstOrNull { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
        ?: return null
    val index = (0 until group.length).firstOrNull { group.isTrackSelected(it) }
        ?: return null
    return group.getTrackFormat(index).captionKey().takeIf { it.isNotBlank() }
}

internal fun Tracks.selectedVideoTrackHeight(): Int? {
    val group = groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
        ?: return null
    val index = (0 until group.length).firstOrNull { group.isTrackSelected(it) }
        ?: return null
    return group.getTrackFormat(index).height.takeIf { it > 0 }
}

internal fun List<Cue>.centerCues(): List<Cue> = map { cue ->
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

private fun Format.captionKey(): String =
    language?.takeIf { it.isNotBlank() }
        ?: id?.takeIf { it.isNotBlank() }
        ?: label.orEmpty()
