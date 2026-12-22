package com.luxysiv.puretube.data.repository

import android.util.Log
import org.json.JSONObject

/**
 * Cầu nối JNI tới core Go `libytextract.so` (repo `luxysiv/ytextract-go`).
 *
 * Core Go thay thế hoàn toàn phần gọi InnerTube `player` của Kotlin: xử lý
 * `params=2AMB`, `cpn`, `visitorData`, `VISIONOS`/GAPIS, cipher và chọn client
 * đầu tiên trả luồng dùng được. `libytextract_jni.so` chỉ chuyển chuỗi JSON
 * qua lại, không có logic mạng.
 *
 * `libytextract.so` cho từng ABI được đóng gói sẵn tại
 * `app/src/main/jniLibs/<abi>/` (build từ repo nguồn riêng `luxysiv/ytextract-go`),
 * nên bản public này tự build được mà không cần truy cập repo đó.
 */
internal object YtExtractBridge {

    private const val TAG = "YtExtractBridge"

    @Volatile
    private var loaded = false

    /** Trả JSON `VideoInfo` của core Go, hoặc null nếu lỗi tải/lib lỗi. */
    fun extractBlocking(videoId: String): String? {
        if (videoId.isBlank()) return null
        if (!ensureLoaded()) return null
        val raw = runCatching { nativeExtract(videoId) }.getOrElse { err ->
            Log.w(TAG, "YtExtract failed: ${err.message}")
            return null
        } ?: return null

        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val error = root.optString("error")
        if (error.isNotBlank()) {
            Log.w(TAG, "YtExtract error for $videoId: $error")
            return null
        }
        return raw
    }

    private fun ensureLoaded(): Boolean = synchronized(this) {
        if (loaded) return true
        loaded = runCatching {
            System.loadLibrary("ytextract")
            System.loadLibrary("ytextract_jni")
            true
        }.getOrElse { err ->
            Log.e(TAG, "Không nạp được libytextract/libytextract_jni: ${err.message}")
            false
        }
        loaded
    }

    private external fun nativeExtract(videoId: String): String?
}
