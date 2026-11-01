@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.luxysiv.puretube.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.core.content.IntentCompat
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.luxysiv.puretube.MainActivity

/**
 * Foreground service bọc MediaSession quanh ExoPlayer dùng chung.
 *
 * Nhờ service này, khi người dùng chuyển app / tắt màn hình:
 *  - Media3 tự hiện notification điều khiển (play/pause/next...);
 *  - hệ thống giữ process sống để audio không bị kill;
 *  - tai nghe Bluetooth / lock screen điều khiển được.
 *
 * UI vẫn dùng trực tiếp `PlaybackEngine.player` (cùng process), nên không cần
 * thêm tầng MediaController phức tạp.
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    /**
     * Phím media trên Bluetooth/tai nghe (AVRCP).
     *
     * ExoPlayer chỉ có một MediaItem nên không có "bài kế tiếp" sẵn trong hàng đợi;
     * Media3 sẽ bỏ qua phím next/previous. Ta bắt sự kiện này và chuyển cho
     * ViewModel (qua PlaybackEngine) để chuyển bài / quay lại đầu bài.
     */
    private val mediaButtonCallback = object : MediaSession.Callback {
        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean {
            val event = IntentCompat.getParcelableExtra(
                intent,
                Intent.EXTRA_KEY_EVENT,
                KeyEvent::class.java
            )
            val engine = PlaybackEngineProvider.get(this@PlaybackService)
            val action = when (event?.keyCode) {
                KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD ->
                    engine.onNextRequested

                KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD ->
                    engine.onPreviousRequested

                else -> null
            }

            if (event == null || action == null) {
                return super.onMediaButtonEvent(session, controllerInfo, intent)
            }

            // Chỉ chạy một lần cho mỗi lần bấm (bỏ ACTION_UP và auto-repeat khi giữ).
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                action.invoke()
            }
            // Nuốt cả DOWN/UP để Media3 không xử lý trùng.
            return true
        }
    }

    override fun onCreate() {
        super.onCreate()

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(
            this,
            PlaybackEngineProvider.get(this).player
        )
            .setSessionActivity(sessionActivity)
            .setCallback(mediaButtonCallback)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Vuốt app khỏi đa nhiệm = thoát hẳn: dừng phát và bỏ notification,
        // không để audio tiếp tục chạy ngầm.
        mediaSession?.player?.let { player ->
            player.pause()
            player.stop()
            player.clearMediaItems()
        }
        stopSelf()
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        /**
         * Dùng startService (không phải startForegroundService) vì service được
         * khởi động từ foreground; Media3 sẽ tự gọi startForeground khi phát.
         */
        fun start(context: Context) {
            runCatching {
                context.startService(Intent(context, PlaybackService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, PlaybackService::class.java))
            }
        }
    }
}
