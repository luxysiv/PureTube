@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.luxysiv.puretube.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.core.content.IntentCompat
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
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

    /** Session command riêng cho hai nút chuyển bài trên notification. */
    private val previousCommand = SessionCommand(ACTION_PREVIOUS, Bundle.EMPTY)
    private val nextCommand = SessionCommand(ACTION_NEXT, Bundle.EMPTY)

    /**
     * Hai nút previous/next của notification.
     *
     * ExoPlayer chỉ chứa một [androidx.media3.common.MediaItem] tại một thời điểm nên
     * không quảng bá `COMMAND_SEEK_TO_NEXT/PREVIOUS`; vì vậy
     * `DefaultMediaNotificationProvider` không tự thêm hai nút này.
     *
     * Media3 cho phép khai báo "media button preferences" bằng session command riêng:
     * notification vẫn hiện nút như bình thường, khi bấm sẽ gọi
     * [MediaSession.Callback.onCustomCommand]. Cách này **không** bọc hay thay đổi
     * player của MediaSession, nên metadata mà Bluetooth/AVRCP đọc từ legacy session
     * (tên video, kênh, ảnh bìa) giữ nguyên như bản 1.5.0.
     */
    private val notificationButtons: List<CommandButton> = listOf(
        CommandButton.Builder(CommandButton.ICON_PREVIOUS)
            .setSessionCommand(previousCommand)
            .setDisplayName("Bài trước")
            .setSlots(CommandButton.SLOT_BACK)
            .build(),
        CommandButton.Builder(CommandButton.ICON_NEXT)
            .setSessionCommand(nextCommand)
            .setDisplayName("Bài kế tiếp")
            .setSlots(CommandButton.SLOT_FORWARD)
            .build()
    )

    private val callback = object : MediaSession.Callback {

        /**
         * Cấp thêm hai session command của notification cho controller.
         *
         * Bộ lệnh player/session còn lại giữ đúng mặc định của Media3
         * ([MediaSession.ConnectionResult.AcceptedResultBuilder]), nhờ vậy legacy
         * session (Bluetooth/AVRCP) không bị thay đổi hành vi.
         */
        override fun onConnectAsync(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.ConnectionResult> {
            val defaults =
                MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).build()
            val sessionCommands = defaults.availableSessionCommands.buildUpon()
                .add(previousCommand)
                .add(nextCommand)
                .build()
            val result = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(sessionCommands)
                .setMediaButtonPreferences(notificationButtons)
                .build()
            return Futures.immediateFuture(result)
        }

        /** Nhận lệnh từ hai nút previous/next trên notification. */
        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            val engine = PlaybackEngineProvider.get(this@PlaybackService)
            when (customCommand.customAction) {
                ACTION_PREVIOUS -> engine.onPreviousRequested?.invoke()
                ACTION_NEXT -> engine.onNextRequested?.invoke()
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        /**
         * Phím media trên Bluetooth/tai nghe (AVRCP).
         *
         * Một số thiết bị gửi thẳng phím media vào đây thay vì dùng
         * `COMMAND_SEEK_TO_NEXT/PREVIOUS`. Ta bắt sự kiện và chuyển cho ViewModel
         * (qua PlaybackEngine) để chuyển bài / quay lại đầu bài, tránh phụ thuộc
         * hành vi mặc định của ExoPlayer khi chỉ có một MediaItem.
         */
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
        val session = MediaSession.Builder(this, engine.player)
            .setSessionActivity(sessionActivity)
            .setCallback(callback)
            .build()
        mediaSession = session

        // UI dùng trực tiếp engine.player nên không có MediaController nào kết nối
        // vào service. Nếu không tự thêm session, Media3 sẽ không tạo "media
        // notification controller" và notification hệ thống không bao giờ hiện.
        // addSession() mới là thứ kích hoạt MediaNotificationManager.
        addSession(session)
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
        private const val ACTION_PREVIOUS = "com.luxysiv.puretube.action.PREVIOUS"
        private const val ACTION_NEXT = "com.luxysiv.puretube.action.NEXT"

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
