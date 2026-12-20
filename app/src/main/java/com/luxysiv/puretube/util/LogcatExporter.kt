package com.luxysiv.puretube.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.Process
import android.provider.MediaStore
import com.luxysiv.puretube.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Xuất logcat của ứng dụng ra file để người dùng gửi khi báo lỗi.
 *
 * Chỉ đọc log của process hiện tại (`--pid`) để tránh lẫn log ứng dụng khác.
 * Trên Android 10+ lưu thẳng vào thư mục Download/PureTube bằng MediaStore
 * (không cần quyền lưu trữ). Trên bản cũ hơn lưu vào thư mục Download riêng
 * của ứng dụng.
 */
object LogcatExporter {

    fun export(context: Context): String {
        val appContext = context.applicationContext
        val fileName = "puretube-logcat-${timestamp()}.txt"
        val content = buildHeader() + "\n\n" + readLogcat()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveToDownloadsMediaStore(appContext, fileName, content)
        } else {
            saveToDownloadsLegacy(appContext, fileName, content)
        }
    }

    private fun buildHeader(): String = buildString {
        appendLine("PureTube logcat export")
        appendLine("version=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("package=${BuildConfig.APPLICATION_ID}")
        appendLine("sdk=${Build.VERSION.SDK_INT}")
        appendLine("device=${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("time=${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())}")
    }

    private fun readLogcat(): String {
        val pidArgs = listOf("logcat", "-d", "--pid=${Process.myPid()}", "-v", "threadtime")
        val byPid = runCatching { runLogcat(pidArgs) }.getOrNull()
        val raw = byPid?.takeIf { it.isNotBlank() }
            ?: runCatching { runLogcat(listOf("logcat", "-d", "-v", "threadtime")) }.getOrNull()
            ?: ""
        // Giới hạn kích thước để tránh OOM / file quá lớn khi gửi.
        val maxChars = 500_000
        return if (raw.length > maxChars) raw.takeLast(maxChars) else raw
    }

    private fun runLogcat(command: List<String>): String {
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        runCatching { process.waitFor() }
        return output
    }

    private fun saveToDownloadsMediaStore(
        context: Context,
        fileName: String,
        content: String
    ): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PureTube")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Không tạo được file trong Download")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            } ?: error("Không mở được file trong Download")
            val done = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        return "Download/PureTube/$fileName"
    }

    private fun saveToDownloadsLegacy(
        context: Context,
        fileName: String,
        content: String
    ): String {
        @Suppress("DEPRECATION")
        val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val candidates = buildList {
            // Ưu tiên thư mục app-specific (không cần quyền lưu trữ trên Android cũ).
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { add(File(it, "PureTube")) }
            if (publicDownloads != null) add(File(publicDownloads, "PureTube"))
            add(File(context.filesDir, "logs"))
        }
        var lastError: Throwable? = null
        for (dir in candidates) {
            val result = runCatching {
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                file.writeText(content, Charsets.UTF_8)
                file.absolutePath
            }
            if (result.isSuccess) return result.getOrThrow()
            lastError = result.exceptionOrNull()
        }
        throw (lastError ?: IllegalStateException("Không lưu được logcat"))
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
}
