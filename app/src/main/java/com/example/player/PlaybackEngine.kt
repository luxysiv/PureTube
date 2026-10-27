package com.example.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.model.PlaybackPlan
import com.example.data.model.PlaybackSource
import com.example.data.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lớp sở hữu ExoPlayer DUY NHẤT của app.
 *
 * Trước đây ExoPlayer được tạo bên trong `PureVideoPlayerView` nên khi thu nhỏ
 * trình phát, overlay bị remove -> `release()` -> mất âm thanh. Engine này nằm
 * ngoài UI (singleton), nên:
 *  - thu nhỏ vẫn nghe tiếp, mini player điều khiển được;
 *  - chuyển tab / xoay màn hình không làm gián đoạn phát;
 *  - `PlaybackService` có thể bọc cùng player để hiện notification và phát nền.
 *
 * Engine cũng tự thử ứng viên stream kế tiếp (DASH → HLS → progressive) khi lỗi,
 * và báo [failed] khi hết ứng viên để UI hiện nút "Thử lại".
 */
class PlaybackEngine(context: Context) {

    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            /* handleAudioFocus = */ true
        )
        .setHandleAudioBecomingNoisy(true)
        .setSeekBackIncrementMs(10_000)
        .setSeekForwardIncrementMs(10_000)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    private var currentVideo: VideoItem? = null
    private var candidates: List<PlaybackSource> = emptyList()
    private var candidateIndex = 0
    private var startPositionMs = 0L

    /** Video đang nạp trong engine (dùng để khôi phục UI sau khi Activity bị tạo lại). */
    val nowPlaying: VideoItem? get() = currentVideo

    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    /** Gọi khi video kết thúc (để ViewModel quyết định tự phát tiếp). */
    var onEnded: (() -> Unit)? = null

    /** Gọi khi trạng thái play/pause đổi (kể cả do audio focus / tai nghe). */
    var onIsPlayingChanged: ((Boolean) -> Unit)? = null

    /** Gọi khi player bắt đầu / kết thúc đệm dữ liệu (hiện vòng xoay). */
    var onBufferingChanged: ((Boolean) -> Unit)? = null

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> onBufferingChanged?.invoke(true)
                Player.STATE_READY -> onBufferingChanged?.invoke(false)
                Player.STATE_ENDED -> {
                    onBufferingChanged?.invoke(false)
                    onEnded?.invoke()
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            onIsPlayingChanged?.invoke(isPlaying)
        }

        override fun onPlayerError(error: PlaybackException) {
            // Ứng viên hiện tại lỗi -> thử ứng viên kế tiếp, giữ vị trí đang xem.
            if (candidateIndex + 1 < candidates.size) {
                candidateIndex += 1
                val resumeMs = maxOf(
                    startPositionMs,
                    player.currentPosition.coerceAtLeast(0L)
                )
                this@PlaybackEngine.startPositionMs = resumeMs
                loadCandidate(autoPlay = true, startPositionMs = resumeMs)
            } else {
                player.pause()
                _failed.value = true
            }
        }
    }

    init {
        player.addListener(listener)
    }

    /**
     * Nạp một kế hoạch phát mới. [startPositionMs] dùng để resume vị trí đã xem.
     */
    fun load(
        video: VideoItem,
        plan: PlaybackPlan,
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true
    ) {
        currentVideo = video
        candidates = plan.candidates
        candidateIndex = 0
        this.startPositionMs = startPositionMs
        _failed.value = false

        if (candidates.isEmpty()) {
            _failed.value = true
            return
        }
        loadCandidate(autoPlay, startPositionMs)
    }

    private fun loadCandidate(autoPlay: Boolean, startPositionMs: Long) {
        val source = candidates.getOrNull(candidateIndex)
        if (source == null) {
            player.pause()
            _failed.value = true
            return
        }

        val video = currentVideo
        val metadata = video?.let {
            MediaMetadata.Builder()
                .setTitle(it.title)
                .setArtist(it.channelTitle)
                .apply {
                    if (it.thumbnailUrl.isNotBlank()) {
                        runCatching { setArtworkUri(Uri.parse(it.thumbnailUrl)) }
                    }
                }
                .build()
        }

        val item = MediaItem.Builder()
            .setMediaId(video?.id.orEmpty())
            .setUri(source.uri)
            .setMimeType(source.mimeType)
            .apply { metadata?.let { setMediaMetadata(it) } }
            .build()

        player.setMediaItem(item)
        if (startPositionMs > 0L) player.seekTo(startPositionMs)
        player.playWhenReady = autoPlay
        player.prepare()
    }

    fun play() {
        // Ở trạng thái ENDED, play() không tự phát lại: cần tua về đầu trước.
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0L)
        }
        player.play()
    }

    fun pause() {
        player.pause()
    }

    fun seekTo(positionMs: Long) {
        player.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun setSpeed(speed: Float) {
        player.setPlaybackParameters(PlaybackParameters(speed))
    }

    /**
     * Giới hạn chất lượng video theo chiều cao (720, 1080...).
     * `null` hoặc <= 0 = tự động.
     */
    fun setQualityHeight(height: Int?) {
        val parameters = if (height == null || height <= 0) {
            TrackSelectionParameters.Builder().build()
        } else {
            TrackSelectionParameters.Builder()
                .setMaxVideoSize(Int.MAX_VALUE, height)
                .build()
        }
        player.setTrackSelectionParameters(parameters)
    }

    fun stop() {
        player.stop()
        player.clearMediaItems()
        candidates = emptyList()
        candidateIndex = 0
        startPositionMs = 0L
        currentVideo = null
        _failed.value = false
    }

    fun release() {
        player.removeListener(listener)
        player.release()
    }

    fun currentPositionMs(): Long = player.currentPosition.coerceAtLeast(0L)

    fun durationMs(): Long = player.duration.takeIf { it > 0L } ?: 0L

    fun bufferedPositionMs(): Long = player.bufferedPosition.coerceAtLeast(0L)
}

/**
 * Singleton để cả ViewModel và foreground service dùng chung một ExoPlayer.
 * Không release ở đây: vòng đời player gắn với process, service có thể đang phát.
 */
object PlaybackEngineProvider {
    @Volatile
    private var instance: PlaybackEngine? = null

    fun get(context: Context): PlaybackEngine =
        instance ?: synchronized(this) {
            instance ?: PlaybackEngine(context.applicationContext).also { instance = it }
        }
}
