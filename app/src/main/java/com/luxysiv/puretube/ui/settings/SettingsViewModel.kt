package com.luxysiv.puretube.ui.settings

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.luxysiv.puretube.data.local.BackupManager
import com.luxysiv.puretube.ui.base.PureTubeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel riêng cho trang cài đặt.
 *
 * Các cờ cài đặt vẫn đến từ [playerState] (nguồn sự thật là coordinator), còn
 * phần sao lưu/khôi phục và xoá dữ liệu được xử lý tại đây.
 */
class SettingsViewModel(application: Application) : PureTubeViewModel(application) {

    /** Xuất cài đặt + video đã lưu + lịch sử tìm kiếm ra tệp JSON người dùng chọn. */
    fun exportBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            val videos = runCatching { videoDao.getAllVideosOnce() }
                .getOrDefault(emptyList())
            val json = BackupManager.export(
                settings = settings,
                videos = videos,
                recentSearches = searchHistoryStore.load()
            )
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Không mở được tệp đích")
                }.isSuccess
            }
            postMessage(
                if (success) "Đã xuất bản sao lưu" else "Không thể xuất bản sao lưu"
            )
        }
    }

    /** Khôi phục cài đặt + video đã lưu + lịch sử tìm kiếm từ tệp JSON. */
    fun importBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                }.getOrNull()
            }
            val payload = raw?.let { BackupManager.parse(it) }
            if (payload == null) {
                postMessage("Tệp sao lưu không hợp lệ")
                return@launch
            }

            val restored = runCatching {
                if (payload.videos.isNotEmpty()) {
                    videoDao.insertAll(payload.videos)
                }
                searchHistoryStore.replaceAll(payload.recentSearches)
            }.isSuccess
            if (!restored) {
                postMessage("Không thể khôi phục dữ liệu video")
                return@launch
            }

            // Coordinator tự áp cài đặt vào player, SponsorBlock và network quality.
            playbackController.replaceSettings(payload.settings)
            postMessage("Đã khôi phục bản sao lưu")
        }
    }
}
