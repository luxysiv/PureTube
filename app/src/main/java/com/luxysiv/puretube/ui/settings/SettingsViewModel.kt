package com.luxysiv.puretube.ui.settings

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.local.AppSettings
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
            // Kiểm tra toàn bộ tệp trước khi chạm vào dữ liệu người dùng.
            val payload = raw?.let { BackupManager.parse(it) }
            if (payload == null) {
                postMessage("Tệp sao lưu không hợp lệ")
                return@launch
            }

            // Chụp trạng thái hiện tại để hoàn tác nếu ghi dở dang.
            val previousSettings = settings
            val previousSearches = searchHistoryStore.load()
            val previousVideos = runCatching { videoDao.getAllVideosOnce() }
                .getOrDefault(emptyList())

            val restored = runCatching {
                if (payload.videos.isNotEmpty()) {
                    videoDao.insertAll(payload.videos)
                }
                searchHistoryStore.replaceAll(payload.recentSearches)
                // Coordinator tự áp cài đặt vào player, SponsorBlock và network quality.
                playbackController.replaceSettings(payload.settings)
            }.isSuccess

            if (!restored) {
                rollbackImport(previousSettings, previousSearches, previousVideos)
                postMessage("Không thể khôi phục dữ liệu, đã hoàn tác thay đổi")
                return@launch
            }
            postMessage("Đã khôi phục bản sao lưu")
        }
    }

    /**
     * Trả video/cài đặt/lịch sử tìm kiếm về ảnh chụp trước khi import.
     *
     * Chỉ là best-effort: nếu chính bước hoàn tác lỗi thì vẫn báo lỗi import cho
     * người dùng thay vì crash, và dữ liệu còn lại vẫn nhất quán theo từng bảng.
     */
    private suspend fun rollbackImport(
        previousSettings: AppSettings,
        previousSearches: List<String>,
        previousVideos: List<VideoEntity>
    ) {
        runCatching {
            val previousIds = previousVideos.mapTo(HashSet()) { it.videoId }
            // Bản ghi mới thêm bởi bản sao lưu không có trong ảnh chụp -> xoá.
            videoDao.getAllVideosOnce()
                .filterNot { it.videoId in previousIds }
                .forEach { videoDao.delete(it.videoId) }
            // Bản ghi bị REPLACE -> ghi đè lại đúng ảnh chụp cũ.
            previousVideos.forEach { videoDao.insertOrUpdate(it) }
            searchHistoryStore.replaceAll(previousSearches)
            playbackController.replaceSettings(previousSettings)
        }
    }
}
