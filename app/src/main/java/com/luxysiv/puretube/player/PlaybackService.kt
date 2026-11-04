@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.luxysiv.puretube.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.core.content.IntentCompat
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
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
     * Lớp bọc player để MediaSession (và notification) thấy được khả năng chuyển bài.
     *
     * ExoPlayer chỉ chứa một [androidx.media3.common.MediaItem] tại một thời điểm nên
     * `COMMAND_SEEK_TO_NEXT/PREVIOUS` không khả dụng, khiến Media3 bỏ nút previous/next
     * khỏi notification. Ta quảng bá các lệnh đó và chuyển yêu cầu về ViewModel qua
     * [PlaybackEngine] — giống cách app YouTube điều khiển danh sách phát.
     */
    private class QueueNavigationPlayer(
        player: Player,
        private val engine: PlaybackEngine
    ) : ForwardingPlayer(player) {

        /**
         * Bản đồ listener gốc -> listener đã bọc.
         *
         * MediaSession lắng nghe ExoPlayer qua listener; khi ExoPlayer đổi bộ lệnh khả dụng
         * (ví dụ lúc chuyển STATE_IDLE/BUFFERING) nó phát đúng bộ lệnh của ExoPlayer, tức là
         * **không** có next/previous. Nếu chuyển tiếp nguyên văn, MediaSession sẽ ghi đè bộ
         * lệnh của controller (và PlaybackState của System UI) và nút next/previous biến mất.
         * Vì vậy ta bọc listener để luôn báo bộ lệnh đã bổ sung.
         */
        private val wrappedListeners: MutableMap<Player.Listener, Player.Listener> =
            java.util.IdentityHashMap<Player.Listener, Player.Listener>()

        private val extraCommands = intArrayOf(
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
        )

        override fun getAvailableCommands(): Player.Commands {
            val builder = super.getAvailableCommands().buildUpon()
            extraCommands.forEach { builder.add(it) }
            return builder.build()
        }

        override fun isCommandAvailable(command: Int): Boolean =
            command in extraCommands || super.isCommandAvailable(command)

        override fun addListener(listener: Player.Listener) {
            val wrapped = wrappedListeners.getOrPut(listener) {
                object : Player.Listener by listener {
                    override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                        listener.onAvailableCommandsChanged(
                            this@QueueNavigationPlayer.getAvailableCommands()
                        )
                    }
                }
            }
            super.addListener(wrapped)
        }

        override fun removeListener(listener: Player.Listener) {
            super.removeListener(wrappedListeners.remove(listener) ?: listener)
        }

        override fun seekToNext() {
            engine.onNextRequested?.invoke()
        }

        override fun seekToNextMediaItem() {
            engine.onNextRequested?.invoke()
        }

        override fun seekToPrevious() {
            engine.onPreviousRequested?.invoke()
        }

        override fun seekToPreviousMediaItem() {
            engine.onPreviousRequested?.invoke()
        }
    }

    /**
     * Phím media trên Bluetooth/tai nghe (AVRCP).
     *
     * [QueueNavigationPlayer] đã quảng bá lệnh next/previous cho Media3, nhưng một số
     * thiết bị vẫn gửi thẳng phím media vào đây. Ta bắt sự kiện và chuyển cho ViewModel
     * (qua PlaybackEngine) để chuyển bài / quay lại đầu bài, tránh phụ thuộc hành vi
     * mặc định của ExoPlayer khi chỉ có một MediaItem.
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

        val engine = PlaybackEngineProvider.get(this)
        mediaSession = MediaSession.Builder(
            this,
            QueueNavigationPlayer(engine.player, engine)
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
