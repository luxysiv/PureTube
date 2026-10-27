package com.example.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity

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
