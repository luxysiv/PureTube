@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.luxysiv.puretube.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.luxysiv.puretube.data.model.PlaybackPlan
import com.luxysiv.puretube.data.model.PlaybackSource
import com.luxysiv.puretube.data.model.PlaybackSubtitle
import com.luxysiv.puretube.data.model.VideoItem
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
 * Engine cũng tự thử ứng viên stream kế tiếp (progressive → HLS → DASH với video
 * thường, live thì ngược lại) khi lỗi, và báo [failed] khi hết ứng viên để UI
 * chuyển sang trình phát dự phòng hoặc hiện nút "Thử lại".
 */
class PlaybackEngine(context: Context) {

    /**
     * Nguồn HTTP cho stream YouTube.
     *
     * - Gửi User-Agent giống trình duyệt: một số CDN của YouTube trả 403 với UA
     *   mặc định của ExoPlayer trên một số thiết bị/nhà mạng.
     * - Cho phép chuyển hướng chéo giao thức (https -> http) vì googlevideo có
     *   lúc chuyển hướng như vậy.
     */
    private val httpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setUserAgent(USER_AGENT)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(20_000)

    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext)
        .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSourceFactory))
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
    private var subtitles: List<PlaybackSubtitle> = emptyList()

    // Lựa chọn phụ đề được nhớ qua các video và các phiên (đồng bộ với SettingsStore).
    private var captionsEnabled = false
    private var captionLanguageTag = ""

    // Tốc độ/cao độ dùng chung cho mọi video; Media3 cần cả hai trong PlaybackParameters.
    private var playbackSpeed = 1.0f
    private var playbackPitch = 1.0f
    private var skipSilence = false

    /** Trả seek parameters về mặc định sau khi SponsorBlock tua chính xác. */
    private val exactSeekHandler = Handler(Looper.getMainLooper())

    /** Video đang nạp trong engine (dùng để khôi phục UI sau khi Activity bị tạo lại). */
    val nowPlaying: VideoItem? get() = currentVideo

    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    /**
     * Mô tả ngắn gọn lỗi phát gần nhất (mã lỗi + nguyên nhân + loại stream).
     * Hiện trên màn hình lỗi để người dùng báo lại chính xác nguyên nhân.
     */
    private val _failureDetail = MutableStateFlow<String?>(null)
    val failureDetail: StateFlow<String?> = _failureDetail.asStateFlow()

    /** Gọi khi video kết thúc (để ViewModel quyết định tự phát tiếp). */
    var onEnded: (() -> Unit)? = null

    /** Gọi khi trạng thái play/pause đổi (kể cả do audio focus / tai nghe). */
    var onIsPlayingChanged: ((Boolean) -> Unit)? = null

    /** Gọi khi player bắt đầu / kết thúc đệm dữ liệu (hiện vòng xoay). */
    var onBufferingChanged: ((Boolean) -> Unit)? = null

    /**
     * Gọi khi phím media (Bluetooth/tai nghe) hoặc nút next trên notification /
     * System UI yêu cầu bài kế tiếp.
     */
    var onNextRequested: (() -> Unit)? = null

    /**
     * Gọi khi phím media (Bluetooth/tai nghe) hoặc nút previous trên notification /
     * System UI yêu cầu quay lại bài trước.
     */
    var onPreviousRequested: (() -> Unit)? = null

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

        override fun onTracksChanged(tracks: Tracks) {
            // Track phụ đề chỉ có sau khi media item nạp xong. Nếu người dùng đã
            // bật CC từ trước, chọn lại đúng track cho video mới.
            syncTextTrackSelection()
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e(TAG, "Không phát được ${candidates.getOrNull(candidateIndex)?.mimeType}", error)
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
                _failureDetail.value = describe(error)
                _failed.value = true
            }
        }
    }

    /** "ERROR_CODE_IO_BAD_HTTP_STATUS • HTTP 403 • application/x-mpegURL" */
    private fun describe(error: PlaybackException): String {
        val mime = candidates.getOrNull(candidateIndex)?.mimeType
        val cause = generateSequence(error.cause) { it.cause }
            .mapNotNull { it.message?.takeIf { message -> message.isNotBlank() } }
            .firstOrNull()
        return buildString {
            append(error.errorCodeName)
            cause?.let { append(" • ").append(it.take(120)) }
            mime?.let { append(" • ").append(it) }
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
        subtitles = plan.subtitles
        _failed.value = false
        _failureDetail.value = null

        if (candidates.isEmpty()) {
            _failureDetail.value = "Danh sách link phát rỗng"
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

        val subtitleConfigurations = subtitles.map { subtitle ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.uri))
                .setMimeType(subtitle.mimeType)
                .setSelectionFlags(
                    if (subtitle.isDefault) C.SELECTION_FLAG_DEFAULT else 0
                )
                .setRoleFlags(C.ROLE_FLAG_SUBTITLE)
                .apply {
                    if (subtitle.languageTag.isNotBlank()) {
                        setLanguage(subtitle.languageTag)
                        setId(subtitle.languageTag)
                    }
                    if (subtitle.label.isNotBlank()) setLabel(subtitle.label)
                }
                .build()
        }

        val item = MediaItem.Builder()
            .setMediaId(video?.id.orEmpty())
            .setUri(source.uri)
            .setMimeType(source.mimeType)
            .apply {
                metadata?.let { setMediaMetadata(it) }
                if (subtitleConfigurations.isNotEmpty()) {
                    setSubtitleConfigurations(subtitleConfigurations)
                }
            }
            .build()

        player.setMediaItem(item)
        if (startPositionMs > 0L) player.seekTo(startPositionMs)
        applyPlaybackParameters()
        player.playWhenReady = autoPlay
        player.prepare()
        // Gọi play() sau prepare để chắc chắn video kế tiếp tự phát, kể cả khi
        // MediaSession/service vừa được dựng lại lúc ứng dụng ở nền.
        if (autoPlay) player.play()
    }

    /**
     * Tạm dừng video hiện tại để chuyển sang video khác mà **không** xoá media item.
     *
     * Giữ item trong player để MediaSession/foreground service và notification
     * không bị huỷ trong lúc trích URL cho video kế tiếp (1-3 giây). Nếu gọi
     * [stop] ở đây, service phát nền có thể dừng theo; khi đó video mới nạp
     * xong nhưng không được phát (đặc biệt khi đang chạy ở chế độ nền).
     */
    fun pauseForSwitch() {
        if (player.mediaItemCount > 0) player.pause()
        _failed.value = false
        _failureDetail.value = null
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

    /**
     * Tua chính xác cho SponsorBlock.
     *
     * Media3 mặc định có thể nhảy về keyframe gần nhất, khiến vị trí rơi lại
     * vào đầu đoạn và bị tua lặp. Tạm đặt [SeekParameters.EXACT] cho lần tua
     * này rồi trả lại chế độ mặc định sau 800 ms để không ảnh hưởng thao tác
     * tua thường (và không làm chậm seek trên video dài).
     */
    fun seekToExact(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        // Media3 1.11 khai báo setter với tham số @Nullable nên Kotlin không
        // tổng hợp thành property `var`; phải gọi hàm setter trực tiếp.
        player.setSeekParameters(SeekParameters.EXACT)
        player.seekTo(target)
        exactSeekHandler.removeCallbacksAndMessages(null)
        exactSeekHandler.postDelayed(
            { player.setSeekParameters(SeekParameters.DEFAULT) },
            EXACT_SEEK_RESTORE_MS
        )
    }

    fun setSpeed(speed: Float) {
        playbackSpeed = speed
        applyPlaybackParameters()
    }

    /** Cao độ 1.0 = giữ nguyên; 0.5–2.0 giống dải tốc độ của Media3. */
    fun setPitch(pitch: Float) {
        playbackPitch = pitch
        applyPlaybackParameters()
    }

    /**
     * Bật/tắt bỏ qua khoảng lặng. Media3 tự tăng tốc qua đoạn im lặng, giữ
     * nguyên hình ảnh nên không làm lệch phụ đề.
     */
    fun setSkipSilenceEnabled(enabled: Boolean) {
        skipSilence = enabled
        player.skipSilenceEnabled = enabled
    }

    private fun applyPlaybackParameters() {
        player.playbackParameters = PlaybackParameters(playbackSpeed, playbackPitch)
        player.skipSilenceEnabled = skipSilence
    }

    /**
     * Giới hạn chất lượng video theo chiều cao (720, 1080...).
     * `null` hoặc <= 0 = tự động.
     */
    fun setQualityHeight(height: Int?) {
        // Giữ nguyên các lựa chọn track khác (phụ đề, ngôn ngữ...) khi đổi chất lượng.
        val builder = player.trackSelectionParameters.buildUpon()
        if (height == null || height <= 0) {
            builder.clearVideoSizeConstraints()
        } else {
            builder.setMaxVideoSize(Int.MAX_VALUE, height)
        }
        player.setTrackSelectionParameters(builder.build())
    }

    /**
     * Nhớ và áp dụng lựa chọn phụ đề (bật/tắt + ngôn ngữ) cho mọi video.
     *
     * [languageTag] rỗng nghĩa là dùng track mặc định của video/ngôn ngữ thiết bị.
     */
    fun setCaptions(enabled: Boolean, languageTag: String) {
        captionsEnabled = enabled
        captionLanguageTag = languageTag
        applyTextTrackSelection()
    }

    private fun syncTextTrackSelection() {
        if (!captionsEnabled) return
        val selected = selectedTextLanguage()
        if (selected == null) {
            applyTextTrackSelection()
            return
        }
        // Chỉ đổi khi ngôn ngữ đã chọn thực sự có trong video. Nếu video không
        // có ngôn ngữ đó, giữ track mặc định thay vì override lặp vô hạn.
        if (
            captionLanguageTag.isNotBlank() &&
            !selected.equals(captionLanguageTag, ignoreCase = true) &&
            hasTextLanguage(captionLanguageTag)
        ) {
            applyTextTrackSelection()
        }
    }

    private fun applyTextTrackSelection() {
        val builder = player.trackSelectionParameters.buildUpon()
            .setSelectTextByDefault(captionsEnabled)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !captionsEnabled)
            .setPreferredTextLanguageAndRoleFlagsToCaptioningManagerSettings()

        if (!captionsEnabled) {
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
        } else {
            preferredTextGroup()?.let { group ->
                val trackIndex = (0 until group.length)
                    .firstOrNull { group.isTrackSupported(it) }
                if (trackIndex != null) {
                    builder.setOverrideForType(
                        TrackSelectionOverride(group.mediaTrackGroup, trackIndex)
                    )
                }
            }
        }
        player.trackSelectionParameters = builder.build()
    }

    private fun selectedTextLanguage(): String? {
        val group = player.currentTracks.groups.firstOrNull {
            it.type == C.TRACK_TYPE_TEXT && it.isSelected
        } ?: return null
        val trackIndex = (0 until group.length).firstOrNull { group.isTrackSelected(it) }
            ?: return null
        return group.getTrackFormat(trackIndex).language
    }

    private fun hasTextLanguage(languageTag: String): Boolean =
        player.currentTracks.groups.any { group ->
            group.type == C.TRACK_TYPE_TEXT && group.isSupported &&
                (0 until group.length).any { index ->
                    textKey(group.getTrackFormat(index))
                        .equals(languageTag, ignoreCase = true)
                }
        }

    private fun preferredTextGroup(): Tracks.Group? {
        val groups = player.currentTracks.groups.filter {
            it.type == C.TRACK_TYPE_TEXT && it.isSupported
        }
        if (groups.isEmpty()) return null

        if (captionLanguageTag.isNotBlank()) {
            groups.firstOrNull { group ->
                (0 until group.length).any { index ->
                    textKey(group.getTrackFormat(index))
                        .equals(captionLanguageTag, ignoreCase = true)
                }
            }?.let { return it }
        }

        // Ưu tiên track được đánh dấu mặc định (bản không tự động, cùng ngôn ngữ
        // thiết bị); nếu không có mới lấy track phụ đề đầu tiên.
        return groups.firstOrNull { group ->
            (0 until group.length).any { index ->
                (group.getTrackFormat(index).selectionFlags and
                    C.SELECTION_FLAG_DEFAULT) != 0
            }
        } ?: groups.first()
    }

    private fun textKey(format: androidx.media3.common.Format): String =
        format.language?.takeIf { it.isNotBlank() }
            ?: format.id?.takeIf { it.isNotBlank() }
            ?: format.label?.toString().orEmpty()

    fun stop() {
        player.stop()
        player.clearMediaItems()
        candidates = emptyList()
        candidateIndex = 0
        startPositionMs = 0L
        subtitles = emptyList()
        currentVideo = null
        _failed.value = false
        _failureDetail.value = null
    }

    fun release() {
        player.removeListener(listener)
        player.release()
    }

    fun currentPositionMs(): Long = player.currentPosition.coerceAtLeast(0L)

    fun durationMs(): Long = player.duration.takeIf { it > 0L } ?: 0L

    fun bufferedPositionMs(): Long = player.bufferedPosition.coerceAtLeast(0L)

    private companion object {
        const val TAG = "PlaybackEngine"

        const val EXACT_SEEK_RESTORE_MS = 800L

        /** UA trình duyệt: tránh việc CDN YouTube trả 403 với UA mặc định của ExoPlayer. */
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/124.0.0.0 Mobile Safari/537.36"
    }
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
