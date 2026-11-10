@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.luxysiv.puretube.ui.player

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ProgressBar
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
import com.luxysiv.puretube.R
import com.luxysiv.puretube.player.AutoPlayMode
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.ui.views.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Trình phát native: PlayerView (TextureView) + lớp HUD điều khiển.
 *
 * Lớp này thay cho trình phát Compose cũ. Toàn bộ logic phát vẫn
 * nằm ở `PlaybackController`; view chỉ hiển thị trạng thái và chuyển thao tác
 * người dùng thành callback cho Activity.
 */
class PlayerHudView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val playerView: PlayerView
    private val topGradient: View
    private val bottomGradient: View
    private val topBar: View
    private val centerControls: View
    private val bottomControls: View
    private val buttonRow: View
    private val closeButton: ImageButton
    private val titleView: TextView
    private val channelView: TextView
    private val autoPlayButton: ImageButton
    private val pipButton: ImageButton
    private val previousButton: ImageButton
    private val playPauseButton: ImageButton
    private val nextButton: ImageButton
    private val currentTimeView: TextView
    private val totalTimeView: TextView
    private val remainingTimeView: TextView
    private val seekBar: PlayerSeekBar
    private val mixButton: ImageButton
    private val queueButton: ImageButton
    private val rewindButton: ImageButton
    private val forwardButton: ImageButton
    private val captionsButton: ImageButton
    private val settingsButton: ImageButton
    private val fullscreenButton: ImageButton
    private val bufferingView: ProgressBar
    private val sponsorSkipButton: TextView
    private val lockButton: ImageButton
    private val unlockButton: ImageButton
    private val errorView: View
    private val errorTitle: TextView
    private val errorDetail: TextView
    private val errorRetry: View
    private val flashView: View
    private val flashText: TextView

    var onTogglePlayPause: () -> Unit = {}
    var onSeekTo: (Float) -> Unit = {}
    var onForward10: () -> Unit = {}
    var onRewind10: () -> Unit = {}
    var onToggleFullscreen: () -> Unit = {}
    var onSkipSponsor: () -> Unit = {}
    var onUnskipSponsor: () -> Unit = {}
    var onClose: () -> Unit = {}
    var onEnterPiP: () -> Unit = {}
    var onPrevious: () -> Unit = {}
    var onNext: () -> Unit = {}
    var onSetAutoPlayMode: (AutoPlayMode) -> Unit = {}
    var onOpenSettings: () -> Unit = {}
    var onOpenMix: () -> Unit = {}
    var onOpenQueue: () -> Unit = {}
    var onRetry: () -> Unit = {}

    private var player: Player? = null
    private var state: PurePlayerState? = null
    private var position = PlaybackPosition()
    private var isLive = false
    private var autoPlayMode = AutoPlayMode.NEXT
    private var hasMix = false
    private var playbackFailed = false

    private var controlsVisible = true
    private var isLocked = false
    private var settingsOpen = false
    private var isSeeking = false
    private var seekFraction = 0f

    /**
     * Trình phát nằm trong trang xem (không toàn màn hình/PiP): khung video chỉ
     * cao khoảng 9/16 chiều rộng nên thanh trên + cụm giữa + thanh dưới mặc
     * định sẽ chồng lên nhau. Chế độ gọn thu nhỏ và bỏ bớt nút để vừa khung.
     */
    private var compact = false

    /** Padding gốc của các thanh điều khiển, dùng để cộng thêm window insets. */
    private val topBarBasePadding = IntArray(4)
    private val bottomControlsBasePadding = IntArray(4)

    private var captionTracks: List<PlayerCaptionTrack> = emptyList()
    private var selectedCaptionLanguage: String = ""
    private var activeVideoHeight: Int? = null
    private var activeAspectRatio: Float? = null

    /** Ngôn ngữ phụ đề thật của Media3, dùng cho sheet cài đặt. */
    val captionOptions: List<PlayerCaptionTrack> get() = captionTracks
    val currentCaptionLanguage: String get() = selectedCaptionLanguage
    val currentVideoHeight: Int? get() = activeVideoHeight

    /** Tỉ lệ rộng/cao thật của video, dùng cho cửa sổ PiP; null khi chưa có. */
    val videoAspectRatio: Float? get() = activeAspectRatio
    val hasCaptions: Boolean get() = captionTracks.isNotEmpty()

    private val hideRunnable = Runnable {
        if (controlsVisible && !isLocked && !settingsOpen && !isSeeking &&
            state?.isPlaying == true
        ) {
            controlsVisible = false
            applyControlsVisibility()
        }
    }

    private val flashRunnable = Runnable {
        flashView.visibility = View.GONE
    }

    private val gestureDetector: GestureDetector

    init {
        // HUD được thêm trước, sau đó chèn PlayerView xuống dưới cùng để lớp
        // điều khiển luôn nằm trên hình video.
        LayoutInflater.from(context).inflate(R.layout.view_player_hud, this, true)
        playerView = LayoutInflater.from(context)
            .inflate(R.layout.view_player, this, false) as PlayerView
        addView(playerView, 0)

        topGradient = findViewById(R.id.hud_top_gradient)
        bottomGradient = findViewById(R.id.hud_bottom_gradient)
        topBar = findViewById(R.id.hud_top_bar)
        centerControls = findViewById(R.id.hud_center_controls)
        bottomControls = findViewById(R.id.hud_bottom_controls)
        buttonRow = findViewById(R.id.hud_button_row)
        closeButton = findViewById(R.id.hud_close)
        titleView = findViewById(R.id.hud_title)
        channelView = findViewById(R.id.hud_channel)
        autoPlayButton = findViewById(R.id.hud_autoplay)
        pipButton = findViewById(R.id.hud_pip)
        previousButton = findViewById(R.id.hud_previous)
        playPauseButton = findViewById(R.id.hud_play_pause)
        nextButton = findViewById(R.id.hud_next)
        currentTimeView = findViewById(R.id.hud_time_current)
        totalTimeView = findViewById(R.id.hud_time_total)
        remainingTimeView = findViewById(R.id.hud_time_remaining)
        seekBar = findViewById(R.id.hud_seek)
        mixButton = findViewById(R.id.hud_mix)
        queueButton = findViewById(R.id.hud_queue)
        rewindButton = findViewById(R.id.hud_rewind)
        forwardButton = findViewById(R.id.hud_forward)
        captionsButton = findViewById(R.id.hud_captions)
        settingsButton = findViewById(R.id.hud_settings)
        fullscreenButton = findViewById(R.id.hud_fullscreen)
        bufferingView = findViewById(R.id.hud_buffering)
        sponsorSkipButton = findViewById(R.id.hud_sponsor_skip)
        lockButton = findViewById(R.id.hud_lock)
        unlockButton = findViewById(R.id.hud_unlock)
        errorView = findViewById(R.id.hud_error)
        errorTitle = findViewById(R.id.hud_error_title)
        errorDetail = findViewById(R.id.hud_error_detail)
        errorRetry = findViewById(R.id.hud_error_retry)
        flashView = findViewById(R.id.hud_flash)
        flashText = findViewById(R.id.hud_flash_text)

        topBarBasePadding[0] = topBar.paddingLeft
        topBarBasePadding[1] = topBar.paddingTop
        topBarBasePadding[2] = topBar.paddingRight
        topBarBasePadding[3] = topBar.paddingBottom
        bottomControlsBasePadding[0] = bottomControls.paddingLeft
        bottomControlsBasePadding[1] = bottomControls.paddingTop
        bottomControlsBasePadding[2] = bottomControls.paddingRight
        bottomControlsBasePadding[3] = bottomControls.paddingBottom

        playerView.apply {
            useController = false
            resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            setBackgroundColor(android.graphics.Color.BLACK)
            subtitleView?.apply {
                setApplyEmbeddedStyles(false)
                setApplyEmbeddedFontSizes(false)
                setStyle(captionStyle())
                val side = context.dp(16f)
                setPadding(side, 0, side, 0)
            }
        }

        closeButton.setOnClickListener {
            showControls()
            if (state?.isFullscreen == true) onToggleFullscreen() else onClose()
        }
        playPauseButton.setOnClickListener {
            showControls()
            onTogglePlayPause()
        }
        previousButton.setOnClickListener {
            // Luôn cho phép: PlaybackCoordinator.previous() tự tua về đầu video
            // khi đang phát quá 3 giây, chỉ chuyển bài khi thực sự có video trước.
            showControls()
            onPrevious()
        }
        nextButton.setOnClickListener {
            showControls()
            onNext()
        }
        pipButton.setOnClickListener {
            showControls()
            onEnterPiP()
        }
        autoPlayButton.setOnClickListener {
            showControls()
            onSetAutoPlayMode(autoPlayMode.next())
        }
        mixButton.setOnClickListener {
            showControls()
            onOpenMix()
        }
        queueButton.setOnClickListener {
            showControls()
            onOpenQueue()
        }
        rewindButton.setOnClickListener {
            showControls()
            onRewind10()
        }
        forwardButton.setOnClickListener {
            showControls()
            onForward10()
        }
        captionsButton.setOnClickListener {
            showControls()
            onToggleCaptionsRequested()
        }
        settingsButton.setOnClickListener {
            showControls()
            onOpenSettings()
        }
        fullscreenButton.setOnClickListener {
            showControls()
            onToggleFullscreen()
        }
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

        seekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {
                isSeeking = true
                showControls()
            }

            override fun onProgressChanged(
                seekBar: android.widget.SeekBar?,
                progress: Int,
                fromUser: Boolean
            ) {
                if (fromUser) {
                    seekFraction = progress.toFloat() / (seekBar?.max ?: 1).coerceAtLeast(1)
                    updateSeekTimeLabels(seekFraction * position.durationSeconds)
                }
            }

            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                if (!isLive && position.durationSeconds > 0f) {
                    onSeekTo(seekFraction * position.durationSeconds)
                }
                isSeeking = false
                updatePosition(position)
                scheduleAutoHide()
            }
        })

        gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                dragMode = DragMode.NONE
                dragTotalX = 0f
                dragTotalY = 0f
                dragStartSeconds = position.currentSeconds
                dragFraction = position.progressFraction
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
                val third = width / 3f
                when {
                    e.x < third && !isLive -> {
                        onRewind10()
                        showFlash(getString(R.string.player_replay_10_flash))
                        showControls()
                    }

                    e.x > third * 2 && !isLive -> {
                        onForward10()
                        showFlash(getString(R.string.player_forward_10_flash))
                        showControls()
                    }

                    else -> {
                        val wasPlaying = state?.isPlaying == true
                        onTogglePlayPause()
                        // `state` chỉ được cập nhật bất đồng bộ sau toggle, nên suy
                        // trạng thái kết quả để icon flash luôn khớp với video.
                        showFlash(if (wasPlaying) "❚❚" else "▶")
                        showControls()
                    }
                }
                return true
            }

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                if (isLocked || playbackFailed) return false
                dragTotalX += distanceX
                dragTotalY += distanceY
                if (dragMode == DragMode.NONE) {
                    // Live không có timeline để tua nên chỉ nhận cử chỉ vuốt
                    // xuống (thu nhỏ); trước đây điều kiện `!isLive` chặn luôn
                    // cả thao tác thu nhỏ này.
                    if (!isLive && abs(dragTotalX) > touchSlop &&
                        abs(dragTotalX) > abs(dragTotalY)
                    ) {
                        dragMode = DragMode.SEEK
                    } else if (abs(dragTotalY) > touchSlop) {
                        dragMode = DragMode.SWIPE_DOWN
                    }
                }
                when (dragMode) {
                    DragMode.SEEK -> {
                        val duration = position.durationSeconds
                        if (duration > 0f && !isLive) {
                            val deltaSeconds = -dragTotalX / width.coerceAtLeast(1) * duration
                            val seconds = (dragStartSeconds + deltaSeconds)
                                .coerceIn(0f, duration)
                            dragFraction = seconds / duration
                            isSeeking = true
                            seekBar.progress =
                                (dragFraction * seekBar.max).roundToInt()
                            updateSeekTimeLabels(seconds)
                            showControls()
                        }
                    }

                    DragMode.SWIPE_DOWN -> {
                        // Chỉ phản hồi vuốt xuống; việc thu nhỏ do Activity quyết định.
                        if (dragTotalY < 0f) dragTotalY = 0f
                    }

                    DragMode.NONE -> Unit
                }
                return dragMode != DragMode.NONE
            }
        })

        playerView.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_UP -> finishDrag()
                MotionEvent.ACTION_CANCEL -> finishDrag()
            }
            true
        }
    }

    private fun finishDrag() {
        if (dragMode == DragMode.SEEK && !isLive && position.durationSeconds > 0f) {
            onSeekTo(dragFraction * position.durationSeconds)
        } else if (dragMode == DragMode.SWIPE_DOWN &&
            dragTotalY > context.dp(120f) &&
            state?.isFullscreen != true
        ) {
            onClose()
        }
        dragMode = DragMode.NONE
        isSeeking = false
        updatePosition(position)
        scheduleAutoHide()
    }

    private var dragMode = DragMode.NONE
    private var dragTotalX = 0f
    private var dragTotalY = 0f
    private var dragStartSeconds = 0f
    private var dragFraction = 0f
    private val touchSlop: Int get() = android.view.ViewConfiguration.get(context).scaledTouchSlop

    private enum class DragMode { NONE, SEEK, SWIPE_DOWN }

    /** Gắn player dùng chung và lắng nghe track phụ đề. */
    fun bindPlayer(player: Player) {
        if (this.player === player) return
        this.player?.removeListener(playerListener)
        this.player = player
        playerView.player = player
        player.addListener(playerListener)
        updateTracks(player.currentTracks)
        player.videoSize.let { size ->
            if (size.width > 0 && size.height > 0) {
                activeAspectRatio =
                    size.width * size.pixelWidthHeightRatio / size.height
            }
        }
        if (player.isCommandAvailable(Player.COMMAND_GET_TEXT)) {
            playerView.subtitleView?.setCues(player.currentCues.cues.centerCues())
        }
        (playerView.videoSurfaceView as? android.view.TextureView)?.let {
            player.setVideoTextureView(it)
        }
    }

    /** Gọi ở onResume để legacy PlayerView luôn giữ lại texture đang hoạt động. */
    fun onResume() {
        val texture = playerView.videoSurfaceView as? android.view.TextureView ?: return
        player?.setVideoTextureView(texture)
    }

    /** Gọi ở onDestroy khi Activity kết thúc để nhả surface cho mini player. */
    fun release() {
        player?.removeListener(playerListener)
        playerView.player = null
        player = null
        removeCallbacks(hideRunnable)
        removeCallbacks(flashRunnable)
    }

    /** View không có `getString`; helper giữ nguyên các lời gọi resource hoá. */
    private fun getString(id: Int, vararg args: Any): String = context.getString(id, *args)

    /** Cập nhật toàn bộ trạng thái cấu trúc của HUD. */
    fun render(
        state: PurePlayerState,
        autoPlayMode: AutoPlayMode,
        hasMix: Boolean,
        isLive: Boolean,
        playbackFailed: Boolean,
        failureDetail: String?
    ) {
        val previousPlaying = this.state?.isPlaying
        val previousVideoId = this.state?.currentVideo?.id
        this.state = state
        this.autoPlayMode = autoPlayMode
        this.hasMix = hasMix
        this.isLive = isLive
        this.playbackFailed = playbackFailed

        titleView.text = state.currentVideo?.title ?: getString(R.string.player_now_playing)
        channelView.text = state.currentVideo?.channelTitle.orEmpty()
        channelView.visibility =
            if (channelView.text.isNullOrBlank() || compact) View.GONE else View.VISIBLE

        playPauseButton.setImageResource(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        )
        playPauseButton.contentDescription =
            if (state.isPlaying) getString(R.string.player_pause) else getString(R.string.player_play)

        autoPlayButton.setImageResource(
            when (autoPlayMode) {
                AutoPlayMode.ONE -> R.drawable.ic_repeat_one
                AutoPlayMode.ALL -> R.drawable.ic_repeat
                AutoPlayMode.OFF, AutoPlayMode.NEXT -> R.drawable.ic_autorenew
            }
        )
        autoPlayButton.alpha = if (autoPlayMode == AutoPlayMode.OFF) 0.55f else 1f
        ImageViewCompat.setImageTintList(
            autoPlayButton,
            android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(
                    context,
                    if (autoPlayMode == AutoPlayMode.OFF) {
                        android.R.color.white
                    } else {
                        R.color.pure_primary
                    }
                )
            )
        )
        autoPlayButton.contentDescription = when (autoPlayMode) {
            AutoPlayMode.OFF -> getString(R.string.player_autoplay_off)
            AutoPlayMode.NEXT -> getString(R.string.player_autoplay_next)
            AutoPlayMode.ALL -> getString(R.string.player_autoplay_all)
            AutoPlayMode.ONE -> getString(R.string.player_autoplay_one)
        }

        // Luôn bật nút "Video trước": coordinator sẽ tua về đầu video hiện tại
        // nếu đang phát quá 3 giây, kể cả khi không có video trước trong hàng đợi.
        // Livestream không có timeline tua/previous nên ẩn các nút liên quan.
        previousButton.alpha = 1f
        previousButton.isEnabled = true
        // Trình phát nhúng (không toàn màn hình) không đủ chỗ cho nút chuyển
        // bài; YouTube cũng ẩn chúng ở trình phát trong trang.
        previousButton.visibility =
            if (isLive || compact) View.GONE else View.VISIBLE
        nextButton.visibility = if (isLive || compact) View.GONE else View.VISIBLE
        mixButton.visibility = if (hasMix && !isLive) View.VISIBLE else View.GONE

        fullscreenButton.setImageResource(
            if (state.isFullscreen) {
                R.drawable.ic_fullscreen_exit
            } else {
                R.drawable.ic_fullscreen
            }
        )
        fullscreenButton.contentDescription =
            if (state.isFullscreen) {
                getString(R.string.player_exit_fullscreen)
            } else {
                getString(R.string.player_fullscreen)
            }

        rewindButton.visibility =
            if (state.isFullscreen && !isLive) View.VISIBLE else View.GONE
        forwardButton.visibility =
            if (state.isFullscreen && !isLive) View.VISIBLE else View.GONE
        captionsButton.visibility = if (hasCaptions) View.VISIBLE else View.GONE
        ImageViewCompat.setImageTintList(
            captionsButton,
            android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(
                    context,
                    if (state.captionsEnabled) R.color.pure_primary else android.R.color.white
                )
            )
        )

        if (!state.isFullscreen) isLocked = false
        lockButton.visibility =
            if (state.isFullscreen && controlsVisible && !isLocked && !playbackFailed) {
                View.VISIBLE
            } else {
                View.GONE
            }
        unlockButton.visibility = if (isLocked) View.VISIBLE else View.GONE

        bufferingView.visibility =
            if (state.isBuffering && !playbackFailed) View.VISIBLE else View.GONE

        errorView.visibility = if (playbackFailed) View.VISIBLE else View.GONE
        if (playbackFailed) {
            if (state.isWaitingForNetwork) {
                errorTitle.setText(R.string.player_waiting_network)
            } else {
                errorTitle.setText(R.string.player_error_title)
            }
            if (failureDetail.isNullOrBlank()) {
                errorDetail.visibility = View.GONE
            } else {
                errorDetail.visibility = View.VISIBLE
                errorDetail.text = failureDetail
            }
        }

        updateSponsorButton(state)
        applyControlsVisibility()
        updateSeekBarMode()
        // Chỉ đặt lại hẹn giờ ẩn khi trạng thái phát hoặc video đổi. Nếu đặt
        // lại ở mọi lần render, bộ đếm ngược hẹn giờ ngủ (cập nhật mỗi giây)
        // sẽ khiến thanh điều khiển không bao giờ tự ẩn.
        if (state.isPlaying != previousPlaying || state.currentVideo?.id != previousVideoId) {
            if (state.isPlaying) scheduleAutoHide() else showControls()
        }
    }

    /** Cập nhật vị trí phát (được gọi 2 lần/giây, không dựng lại nội dung). */
    fun renderPosition(position: PlaybackPosition) {
        this.position = position
        if (!isSeeking) updatePosition(position)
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
        if (inPip) {
            controlsVisible = false
            applyControlsVisibility()
        } else {
            showControls()
        }
    }

    /**
     * Bật/tắt chế độ gọn cho trình phát nằm trong trang xem.
     *
     * Khung video ở chế độ thường chỉ cao `width * 9 / 16` — trên máy 360dp
     * rộng thì chưa tới 203dp, trong khi thanh trên 56dp + cụm giữa 72dp +
     * thanh dưới ~96dp = 224dp. Vì vậy các cụm đè lên nhau. Ở chế độ gọn:
     * thanh trên thấp hơn, nút play nhỏ hơn, bỏ nút chuyển bài (YouTube cũng
     * không hiện chúng trên trình phát nhúng) và cụm giữa được đẩy lên nằm
     * giữa khoảng trống giữa hai thanh.
     */
    fun setCompactMode(compact: Boolean) {
        if (this.compact == compact) return
        this.compact = compact
        applyCompactMetrics()
        previousButton.visibility = if (isLive || compact) View.GONE else View.VISIBLE
        nextButton.visibility = if (isLive || compact) View.GONE else View.VISIBLE
        channelView.visibility = if (compact || channelView.text.isNullOrBlank()) {
            View.GONE
        } else {
            View.VISIBLE
        }
        mixButton.visibility = if (hasMix && !isLive) View.VISIBLE else View.GONE
        applyControlsVisibility()
        updateSubtitleLayout(subtitleWidth, subtitleHeight)
    }

    private fun applyCompactMetrics() {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        fun dp(value: Float) = (value * density).toInt()

        // Thanh trên thấp hơn để nhường chỗ cho hình video.
        (topBar.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.height = dp(if (compact) 40f else 56f)
            topBar.layoutParams = lp
        }
        // Gradient phủ kín nếu giữ kích thước mặc định: 168dp còn cao hơn cả
        // khung video nhúng (~200dp). Thu nhỏ để video không bị tối đen.
        (topGradient.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.height = dp(if (compact) 64f else 112f)
            topGradient.layoutParams = lp
        }
        (bottomGradient.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.height = dp(if (compact) 104f else 168f)
            bottomGradient.layoutParams = lp
        }
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 14f else 15f)

        val iconSize = dp(if (compact) 36f else 40f)
        val iconPadding = dp(if (compact) 7f else 8f)
        listOf(closeButton, autoPlayButton, pipButton).forEach { button ->
            (button.layoutParams as? android.widget.LinearLayout.LayoutParams)?.let { lp ->
                lp.width = iconSize
                lp.height = iconSize
                button.layoutParams = lp
            }
            button.setPadding(iconPadding, iconPadding, iconPadding, iconPadding)
        }

        val playSize = dp(if (compact) 48f else 72f)
        val playPadding = dp(if (compact) 12f else 16f)
        (playPauseButton.layoutParams as? android.widget.LinearLayout.LayoutParams)?.let { lp ->
            lp.width = playSize
            lp.height = playSize
            playPauseButton.layoutParams = lp
        }
        playPauseButton.setPadding(playPadding, playPadding, playPadding, playPadding)

        (seekBar.layoutParams as? android.widget.LinearLayout.LayoutParams)?.let { lp ->
            lp.height = dp(if (compact) 22f else 24f)
            seekBar.layoutParams = lp
        }
        (buttonRow.layoutParams as? android.widget.LinearLayout.LayoutParams)?.let { lp ->
            lp.height = dp(if (compact) 40f else 48f)
            buttonRow.layoutParams = lp
        }
        // Nhãn thời gian còn lại chỉ đủ chỗ ở chế độ thường.
        remainingTimeView.visibility = if (compact || isLive) View.GONE else View.VISIBLE

        positionCenterControls()
    }

    /**
     * Cụm giữa (play/pause) mặc định canh giữa toàn khung; ở chế độ gọn nó
     * dễ chạm thanh dưới. Dịch lên đúng giữa khoảng trống giữa thanh trên và
     * thanh dưới để không đè lên nhau trên khung video thấp.
     */
    private fun positionCenterControls() {
        centerControls.post {
            val shift = if (compact && bottomControls.height > 0) {
                (topBar.height - bottomControls.height) / 2f
            } else {
                0f
            }
            centerControls.translationY = shift
        }
    }

    /**
     * Áp inset của hệ thống cho các lớp điều khiển. Video vẫn tràn viền; chỉ
     * thanh trên/dưới và các nút nổi được đẩy vào vùng an toàn.
     */
    fun applyWindowInsets(left: Int, top: Int, right: Int, bottom: Int) {
        // Dùng padding ngang nhưng dịch dọc thay vì padding dọc: topBar có chiều
        // cao cố định 56dp nên padding dọc sẽ ép/clip các nút bên trong.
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
        sponsorSkipButton.translationX = -right.toFloat()
        sponsorSkipButton.translationY = -bottom.toFloat()
        lockButton.translationX = left.toFloat()
        lockButton.translationY = -bottom.toFloat()
        unlockButton.translationX = left.toFloat()
        unlockButton.translationY = -bottom.toFloat()
    }

    private fun updatePosition(position: PlaybackPosition) {
        if (!isLive) {
            val fraction = position.progressFraction
            seekBar.progress = (fraction * seekBar.max).roundToInt()
            seekBar.setSponsorSegments(
                state?.sponsorSegments.orEmpty(),
                position.durationSeconds
            )
            updateSeekTimeLabels(position.currentSeconds)
        }
    }

    private fun updateSeekTimeLabels(currentSeconds: Float) {
        currentTimeView.text = PlaybackPosition.formatTime(currentSeconds.toLong())
        totalTimeView.text = " / ${position.formattedDuration}"
        val remaining = (position.durationSeconds - currentSeconds).coerceAtLeast(0f)
        remainingTimeView.text = "-${PlaybackPosition.formatTime(remaining.toLong())}"
    }

    private fun updateSeekBarMode() {
        if (isLive) {
            currentTimeView.setText(R.string.player_live)
            currentTimeView.setTextColor(ContextCompat.getColor(context, R.color.pure_primary))
            totalTimeView.visibility = View.GONE
            remainingTimeView.visibility = View.GONE
            seekBar.visibility = View.GONE
        } else {
            currentTimeView.setTextColor(android.graphics.Color.WHITE)
            totalTimeView.visibility = View.VISIBLE
            remainingTimeView.visibility = if (compact) View.GONE else View.VISIBLE
            seekBar.visibility = View.VISIBLE
            updatePosition(position)
        }
    }

    private fun updateSponsorButton(state: PurePlayerState) {
        val action = when {
            isLocked || playbackFailed -> null
            !state.sponsorShowSkipButton -> null
            state.sponsorCanUnskip -> getString(R.string.player_undo) to onUnskipSponsor
            state.sponsorManualSegment != null -> {
                val label = state.sponsorManualSegment?.categoryInfo?.label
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

    private fun applyControlsVisibility() {
        val visible = controlsVisible && !isLocked && !playbackFailed
        val visibility = if (visible) View.VISIBLE else View.GONE
        topGradient.visibility = visibility
        bottomGradient.visibility = visibility
        topBar.visibility = visibility
        centerControls.visibility = visibility
        bottomControls.visibility = visibility
        lockButton.visibility =
            if (state?.isFullscreen == true && visible) View.VISIBLE else View.GONE
        unlockButton.visibility = if (isLocked) View.VISIBLE else View.GONE
        updateSponsorButton(state ?: return)
        if (isLocked) sponsorSkipButton.visibility = View.GONE
        // Phụ đề phải nhường chỗ cho thanh điều khiển khi chúng đang hiện.
        if (subtitleWidth > 0 && subtitleHeight > 0) {
            updateSubtitleLayout(subtitleWidth, subtitleHeight)
        }
    }

    private fun showControls() {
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
            postDelayed(hideRunnable, 3500)
        }
    }

    private fun showFlash(text: String) {
        flashText.text = text
        flashView.visibility = View.VISIBLE
        removeCallbacks(flashRunnable)
        postDelayed(flashRunnable, 700)
    }

    private fun onToggleCaptionsRequested() {
        onToggleCaptions.invoke()
    }

    var onToggleCaptions: () -> Unit = {}

    private fun updateTracks(tracks: Tracks) {
        captionTracks = tracks.toCaptionTracks(getString(R.string.player_captions))
        selectedCaptionLanguage = tracks.selectedCaptionLanguage().orEmpty()
        activeVideoHeight = tracks.selectedVideoTrackHeight()
        captionsButton.visibility = if (captionTracks.isNotEmpty()) View.VISIBLE else View.GONE
        onTracksChanged?.invoke()
    }

    /** Cho Activity/PlayerNativeView biết khi danh sách phụ đề thay đổi. */
    var onTracksChanged: (() -> Unit)? = null

    /** Tỉ lệ khung hình vừa được cập nhật (dùng để làm mới tham số PiP). */
    var onVideoAspectRatioChanged: (() -> Unit)? = null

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
            val subtitleView = playerView.subtitleView ?: return
            subtitleView.post {
                subtitleView.setCues(cueGroup.cues.centerCues())
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateSubtitleLayout(w, h)
        positionCenterControls()
    }

    private var subtitleWidth = 0
    private var subtitleHeight = 0
    private var appliedSubtitleFraction = -1f

    private fun updateSubtitleLayout(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        subtitleWidth = width
        subtitleHeight = height
        val density = resources.displayMetrics.density
        val heightDp = height / density
        val textSize = (heightDp * 0.08f).coerceIn(16f, 22f)
        // Khi thanh điều khiển đang hiện, chừa đủ chỗ cho thanh tua + hàng nút
        // (~96dp; chế độ gọn ~78dp); lúc ẩn chỉ cần một khoảng đệm nhỏ để phụ
        // đề không sát mép.
        val controlsOnScreen = controlsVisible && !isLocked && !playbackFailed
        val reservedDp = if (controlsOnScreen) {
            if (compact) 78f else 96f
        } else {
            24f
        }
        val bottomFraction = (reservedDp / heightDp).coerceIn(0.04f, 0.45f)
        playerView.subtitleView?.apply {
            setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, textSize)
            if (bottomFraction != appliedSubtitleFraction) {
                setBottomPaddingFraction(bottomFraction)
                appliedSubtitleFraction = bottomFraction
            }
        }
    }

    private fun captionStyle() = CaptionStyleCompat(
        android.graphics.Color.WHITE,
        android.graphics.Color.TRANSPARENT,
        android.graphics.Color.argb(0xB3, 0, 0, 0),
        CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
        android.graphics.Color.BLACK,
        Typeface.create("sans-serif-medium", Typeface.NORMAL)
    )

    override fun onDetachedFromWindow() {
        removeCallbacks(hideRunnable)
        removeCallbacks(flashRunnable)
        super.onDetachedFromWindow()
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
        val label = format.label?.toString()?.takeIf { it.isNotBlank() }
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
        ?: label?.toString().orEmpty()
