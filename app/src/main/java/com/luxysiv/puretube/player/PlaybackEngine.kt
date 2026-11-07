@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.luxysiv.puretube.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory

/**
 * Lớp sở hữu ExoPlayer DUY NHẤT của app.
 *
 * Engine chỉ cấu hình player (audio attributes, HTTP data source, seek, tốc độ,
 * phụ đề, chất lượng). Mọi quyết định phát/queue/nổi dung nằm ở
 * [PlaybackCoordinator]; nhờ vậy engine không biết gì về mix/UI.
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

    /**
     * Bọc HTTP factory bằng [DefaultDataSource]: manifest DASH tự dựng được
     * truyền qua URI `data:application/dash+xml;base64,...`, còn segment vẫn
     * tải bằng HTTPS. Chỉ dùng mỗi [DefaultHttpDataSource] sẽ không đọc được
     * URI `data:` và mất toàn bộ nguồn adaptive.
     */
    private val dataSourceFactory = DefaultDataSource.Factory(
        context.applicationContext,
        httpDataSourceFactory
    )

    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext)
        .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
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

    // Lựa chọn phụ đề được nhớ qua các video và các phiên (đồng bộ với SettingsStore).
    private var captionsEnabled = false
    private var captionLanguageTag = ""

    // Tốc độ/cao độ dùng chung cho mọi video; Media3 cần cả hai trong PlaybackParameters.
    private var playbackSpeed = 1.0f
    private var playbackPitch = 1.0f
    private var skipSilence = false

    // Mức chất lượng người dùng đã chọn (null = tự động). Giữ lại để áp đúng
    // cho video kế tiếp trong hàng đợi.
    private var requestedVideoHeight: Int? = null

    // Representation video đã được khoá sau khi adaptive đạt đúng mức. Khoá
    // giúp dừng việc AdaptiveTrackSelection dao động lên/xuống liên tục — mỗi
    // lần đổi representation đều phải nạp init/index mới và dễ gây khựng.
    private var lockedVideoSelection: Pair<TrackGroup, Int>? = null

    /** Trả seek parameters về mặc định sau khi SponsorBlock tua chính xác. */
    private val exactSeekHandler = Handler(Looper.getMainLooper())

    private val tracksListener = object : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) {
            // Track phụ đề chỉ có sau khi media item nạp xong. Nếu người dùng đã
            // bật CC từ trước, chọn lại đúng track cho video mới.
            syncTextTrackSelection()
            // Track video cũng chỉ có sau khi nạp xong, nên mức chất lượng đã
            // chọn được áp lại ở đây cho từng bài.
            syncVideoQualityLock(tracks)
        }
    }

    init {
        player.addListener(tracksListener)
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
     * Chọn chất lượng video theo chiều cao (720, 1080...).
     * `null` hoặc <= 0 = tự động.
     *
     * Chiến lược hai bước:
     * 1. Chỉ đặt `maxVideoSize` để [androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection]
     *    đổi representation ngay tại ranh giới chunk, được phép bỏ buffer cũ
     *    (mặc định của Media3) nên chuyển mức nhanh.
     * 2. Khi track đã thực sự đạt đúng mức, khoá đúng representation đó bằng
     *    [TrackSelectionOverride]. Từ đây adaptive không còn chạy cho video nên
     *    không dao động lên/xuống, tránh việc nạp lại init/index liên tục.
     *
     * Không override ngay từ đầu vì override một track khiến
     * `DefaultDashChunkSource.getPreferredQueueSize` trả về toàn bộ queue →
     * không bỏ được buffer chất lượng cũ, mức mới lâu hiện ra.
     */
    fun setQualityHeight(height: Int?) {
        val normalized = height?.takeIf { it > 0 }
        // Cùng mức và đang khoá đúng representation: không đặt lại parameters
        // (mỗi lần đặt lại sẽ khiến track selector chạy lại từ đầu).
        if (normalized == requestedVideoHeight && lockedVideoSelection != null) return
        requestedVideoHeight = normalized
        lockedVideoSelection = null
        applyAdaptiveVideoParameters()
        // Nếu track hiện tại đã đúng mức (ví dụ chọn lại cùng mức), khoá ngay
        // thay vì chờ thêm một vòng onTracksChanged.
        requestedVideoHeight?.let { lockVideoIfAtTarget(player.currentTracks, it) }
    }

    /** Bỏ override video và giới hạn chiều cao theo mức đang chọn. */
    private fun applyAdaptiveVideoParameters() {
        // Giữ nguyên các lựa chọn track khác (phụ đề, ngôn ngữ...) khi đổi chất lượng.
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        val height = requestedVideoHeight
        if (height == null) {
            builder.clearVideoSizeConstraints()
        } else {
            builder.setMaxVideoSize(Int.MAX_VALUE, height)
        }
        player.trackSelectionParameters = builder.build()
    }

    /**
     * Đồng bộ khoá chất lượng với danh sách track hiện tại.
     *
     * - Khoá còn hiệu lực → không làm gì (tuyệt đối không đặt lại parameters
     *   trong onTracksChanged, nếu không sẽ lặp vô hạn).
     * - Khoá thuộc bài cũ/thang chất lượng khác → bỏ override, quay về chế độ
     *   adaptive có giới hạn rồi khoá lại khi đạt mức.
     */
    private fun syncVideoQualityLock(tracks: Tracks) {
        val height = requestedVideoHeight ?: return

        val locked = lockedVideoSelection
        if (locked != null) {
            val group = tracks.groups.firstOrNull {
                it.type == C.TRACK_TYPE_VIDEO && it.mediaTrackGroup == locked.first
            }
            val active = group != null &&
                locked.second in 0 until group.length &&
                group.isTrackSupported(locked.second) &&
                group.isTrackSelected(locked.second)
            if (active) return

            lockedVideoSelection = null
            applyAdaptiveVideoParameters()
            lockVideoIfAtTarget(tracks, height)
            return
        }

        lockVideoIfAtTarget(tracks, height)
    }

    /**
     * Nếu track video đang chọn đã đạt đúng chiều cao đích thì khoá nó lại.
     *
     * Chiều cao đích là mức cao nhất không vượt quá yêu cầu; nếu video không
     * có mức nào thấp hơn (ví dụ chọn 144p nhưng video chỉ có 240p) thì lấy
     * mức thấp nhất hiện có.
     */
    private fun lockVideoIfAtTarget(tracks: Tracks, requestedHeight: Int) {
        val group = tracks.groups.firstOrNull {
            it.type == C.TRACK_TYPE_VIDEO && it.isSupported && it.isSelected
        } ?: return
        val selectedIndex = (0 until group.length).firstOrNull {
            group.isTrackSelected(it) && group.isTrackSupported(it)
        } ?: return
        val targetHeight = targetVideoHeight(group, requestedHeight) ?: return
        if (group.getTrackFormat(selectedIndex).height != targetHeight) return

        val selection = group.mediaTrackGroup to selectedIndex
        if (lockedVideoSelection == selection) return
        lockedVideoSelection = selection
        val builder = player.trackSelectionParameters.buildUpon()
            .clearVideoSizeConstraints()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .setOverrideForType(
                TrackSelectionOverride(selection.first, selection.second)
            )
        player.trackSelectionParameters = builder.build()
    }

    private fun targetVideoHeight(group: Tracks.Group, requestedHeight: Int): Int? {
        val heights = (0 until group.length)
            .filter { group.isTrackSupported(it) }
            .map { group.getTrackFormat(it).height }
            .filter { it > 0 }
        if (heights.isEmpty()) return null
        return heights.filter { it <= requestedHeight }.maxOrNull()
            ?: heights.minOrNull()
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
    }

    fun release() {
        player.removeListener(tracksListener)
        player.release()
    }

    fun currentPositionMs(): Long = player.currentPosition.coerceAtLeast(0L)

    fun durationMs(): Long = player.duration.takeIf { it > 0L } ?: 0L

    fun bufferedPositionMs(): Long = player.bufferedPosition.coerceAtLeast(0L)

    private companion object {
        const val EXACT_SEEK_RESTORE_MS = 800L

        /** UA trình duyệt: tránh việc CDN YouTube trả 403 với UA mặc định của ExoPlayer. */
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/124.0.0.0 Mobile Safari/537.36"
    }
}

/**
 * Singleton để coordinator và foreground service dùng chung một ExoPlayer.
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
