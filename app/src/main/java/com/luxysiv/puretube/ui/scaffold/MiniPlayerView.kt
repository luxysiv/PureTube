@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.luxysiv.puretube.ui.scaffold

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import com.luxysiv.puretube.R
import com.luxysiv.puretube.player.PurePlayerState
import kotlin.math.roundToInt

/**
 * Mini player native thay cho bản Compose.
 *
 * Giữ nguyên quy tắc quan trọng của bản cũ: ExoPlayer chỉ có một video surface,
 * nên chỉ gắn player khi Activity đang foreground và nhả ra ngay khi
 * pause/stop. Nhờ vậy mini player ở Activity phía sau không giành mất surface
 * của trình phát chính khi đổi fullscreen/xoay màn hình.
 */
class MiniPlayerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val playerView: PlayerView
    private val titleView: TextView
    private val channelView: TextView
    private val playPauseButton: ImageButton
    private val bufferingView: ProgressBar
    private val progressView: View

    private var mediaPlayer: Player? = null
    private var lifecycleOwner: LifecycleOwner? = null
    private var lifecycleObserver: LifecycleEventObserver? = null
    private var resumed = false
    private var hasVideo = false
    private var progressFraction = 0f

    /** Player đang thực sự gắn với [playerView]; tránh gắn lại mỗi lần render. */
    private var attachedPlayer: Player? = null

    var onExpand: (() -> Unit)? = null
    var onTogglePlayPause: (() -> Unit)? = null
    var onNext: (() -> Unit)? = null
    var onClose: (() -> Unit)? = null

    init {
        LayoutInflater.from(context).inflate(R.layout.view_mini_player_bar, this, true)
        playerView = findViewById(R.id.mini_player_video)
        titleView = findViewById(R.id.mini_player_title)
        channelView = findViewById(R.id.mini_player_channel)
        playPauseButton = findViewById(R.id.mini_player_play_pause)
        bufferingView = findViewById(R.id.mini_player_buffering)
        progressView = findViewById(R.id.mini_player_progress)

        // Khung 84x47dp không đủ chỗ cho phụ đề.
        playerView.subtitleView?.visibility = View.GONE

        findViewById<View>(R.id.mini_player_row).setOnClickListener {
            onExpand?.invoke()
        }
        playPauseButton.setOnClickListener { onTogglePlayPause?.invoke() }
        findViewById<View>(R.id.mini_player_next).setOnClickListener {
            onNext?.invoke()
        }
        findViewById<View>(R.id.mini_player_close).setOnClickListener {
            onClose?.invoke()
        }
    }

    /** Gắn lifecycle của Activity để chỉ giữ video surface khi đang foreground. */
    fun attachToLifecycle(owner: LifecycleOwner) {
        lifecycleOwner = owner
        resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (isAttachedToWindow) ensureObserver()
        if (resumed && hasVideo && isShown) attachPlayer()
    }

    /** Player dùng chung cấp process. */
    fun bindPlayer(player: Player) {
        if (mediaPlayer === player) return
        detachPlayer()
        mediaPlayer = player
        if (resumed && hasVideo && isShown) attachPlayer()
    }

    /** Cập nhật tiêu đề, trạng thái phát và buffer. */
    fun render(state: PurePlayerState) {
        val video = state.currentVideo
        hasVideo = video != null
        if (video == null) {
            detachPlayer()
            return
        }

        titleView.text = video.title
        channelView.text = video.channelTitle
        playPauseButton.setImageResource(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        )
        playPauseButton.contentDescription = context.getString(
            if (state.isPlaying) R.string.mini_player_pause else R.string.mini_player_play
        )
        bufferingView.visibility = if (state.isBuffering) View.VISIBLE else View.GONE

        if (resumed && isShown) attachPlayer()
    }

    /** Cập nhật vạch tiến độ đỏ ở đáy thẻ. */
    fun setProgress(fraction: Float) {
        progressFraction = fraction.coerceIn(0f, 1f)
        progressView.post { updateProgressWidth() }
    }

    private fun updateProgressWidth() {
        val trackWidth = (progressView.parent as? View)?.width ?: 0
        val width = (trackWidth * progressFraction).roundToInt().coerceAtLeast(0)
        val params = progressView.layoutParams
        if (params.width != width) {
            params.width = width
            progressView.layoutParams = params
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        progressView.post { updateProgressWidth() }
    }

    private fun attachPlayer() {
        val player = mediaPlayer ?: return
        if (!isShown) return
        if (attachedPlayer === player) return
        val view = playerView
        if (view.player !== player) view.player = player
        attachedPlayer = player
        view.post {
            // Gắn lại TextureView sau khi layout ổn định, tránh trường hợp
            // texture cũ đã bị huỷ nhưng ExoPlayer vẫn nhớ nó.
            val textureView = view.videoSurfaceView as? TextureView ?: return@post
            if (mediaPlayer === player && attachedPlayer === player) {
                player.setVideoTextureView(textureView)
            }
        }
    }

    private fun detachPlayer() {
        val view = playerView
        if (view.player != null) view.player = null
        attachedPlayer = null
    }

    private fun ensureObserver() {
        if (lifecycleObserver != null) return
        val owner = lifecycleOwner ?: return
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    resumed = true
                    if (hasVideo && isShown) attachPlayer()
                }

                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    resumed = false
                    detachPlayer()
                }

                else -> Unit
            }
        }
        lifecycleObserver = observer
        owner.lifecycle.addObserver(observer)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        resumed = lifecycleOwner?.lifecycle?.currentState
            ?.isAtLeast(Lifecycle.State.RESUMED) == true
        ensureObserver()
        if (resumed && hasVideo && isShown) attachPlayer()
    }

    override fun onDetachedFromWindow() {
        detachPlayer()
        lifecycleObserver?.let { lifecycleOwner?.lifecycle?.removeObserver(it) }
        lifecycleObserver = null
        super.onDetachedFromWindow()
    }
}
