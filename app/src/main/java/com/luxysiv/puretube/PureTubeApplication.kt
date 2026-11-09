package com.luxysiv.puretube

import android.app.Activity
import android.app.Application
import android.content.ContentValues
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.luxysiv.puretube.player.PlaybackControllerProvider
import com.luxysiv.puretube.ui.home.HomeActivity
import com.luxysiv.puretube.ui.player.PlayerActivity
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ứng dụng theo dõi vòng đời Activity để quyết định khi nào **toàn bộ app**
 * thực sự xuống nền.
 *
 * Vì mỗi trang là một Activity riêng, không thể dựa vào `onStop` của một
 * Activity đơn lẻ: chuyển trang nội bộ cũng làm Activity cũ dừng. Bộ đếm ở đây
 * chỉ báo nền khi không còn Activity nào hoạt động (có trễ ngắn để bỏ qua
 * trường hợp xoay màn hình/đổi cấu hình).
 */
class PureTubeApplication : Application(), Application.ActivityLifecycleCallbacks {

    private var startedActivities = 0
    private val handler = Handler(Looper.getMainLooper())

    private val handleBackground = Runnable {
        if (startedActivities > 0) return@Runnable
        // PiP vẫn đang hiển thị video: không coi là xuống nền.
        if (PlayerActivity.isInPipMode) return@Runnable
        PlaybackControllerProvider.get(this).onAppBackgrounded()
    }

    override fun onCreate() {
        super.onCreate()
        installCrashLogger()
        registerActivityLifecycleCallbacks(this)
    }

    /**
     * Ghi stack trace của lần crash gần nhất ra Downloads để có thể đọc lại
     * khi không có adb/logcat. Chỉ chạy khi app thực sự crash nên không ảnh
     * hưởng lúc dùng bình thường.
     */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { writeCrashLog(throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun writeCrashLog(throwable: Throwable) {
        val stack = StringWriter().also { writer ->
            PrintWriter(writer).use { throwable.printStackTrace(it) }
        }
        val text = buildString {
            appendLine("PureTube crash log")
            appendLine(
                "Time: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            )
            appendLine(
                "Device: ${Build.MANUFACTURER} ${Build.MODEL}, " +
                    "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
            )
            appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine()
            append(stack)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = contentResolver
            resolver.delete(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                "${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                arrayOf(CRASH_FILE_NAME)
            )
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, CRASH_FILE_NAME)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return
            resolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null
            )
        } else {
            val dir = getExternalFilesDir(null) ?: filesDir
            File(dir, CRASH_FILE_NAME).writeText(text)
        }
    }

    override fun onActivityStarted(activity: Activity) {
        startedActivities++
        handler.removeCallbacks(handleBackground)
        // App vừa quay lại foreground: bảo đảm ticker vị trí còn sống để
        // thanh tiến trình tiếp tục chạy sau khi mở khoá màn hình.
        if (startedActivities == 1) {
            PlaybackControllerProvider.peek()?.onAppForegrounded()
        }
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        if (startedActivities == 0) {
            handler.removeCallbacks(handleBackground)
            handler.postDelayed(handleBackground, APP_BACKGROUND_DEBOUNCE_MS)
        }
    }

    override fun onActivityDestroyed(activity: Activity) {
        // Thoát hẳn app từ trang gốc: dừng phát và xoá now-playing.
        if (activity is HomeActivity &&
            activity.isFinishing &&
            !activity.isChangingConfigurations &&
            startedActivities == 0
        ) {
            PlaybackControllerProvider.peek()?.close()
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    private companion object {
        const val APP_BACKGROUND_DEBOUNCE_MS = 700L
        const val CRASH_FILE_NAME = "PureTube-crash.txt"
    }
}
