package com.luxysiv.puretube.data.local

import android.content.Context

/** Toàn bộ tuỳ chọn người dùng, lưu bền trên thiết bị. */
data class AppSettings(
    val backgroundPlay: Boolean = false,
    val autoNext: Boolean = true,
    val autoPiP: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    /** Tự bỏ qua khoảng lặng trong video (Media3 skip silence). */
    val skipSilence: Boolean = false,
    /** Giới hạn chất lượng khi dùng Wi-Fi; 0 = tự động. */
    val qualityHeight: Int = 0,
    /** Giới hạn chất lượng khi dùng dữ liệu di động; 0 = tự động. */
    val qualityMobileHeight: Int = 0,
    /** Trên mạng di động, hạ chất lượng "Tự động" xuống 480p để tiết kiệm dữ liệu. */
    val dataSaver: Boolean = false,
    val resumePlayback: Boolean = true,
    /** Nhớ trạng thái phụ đề giữa các video/phiên, giống nút CC của YouTube. */
    val captionsEnabled: Boolean = false,
    /** Ngôn ngữ phụ đề đã chọn; rỗng = theo ngôn ngữ thiết bị/track mặc định. */
    val captionLanguageTag: String = "",
    /** Ẩn phần bình luận trên trang xem (giống chế độ gọn nhẹ). */
    val hideComments: Boolean = false,
    /** Ẩn danh sách video liên quan/mix trên trang xem. */
    val hideRelated: Boolean = false,
    /** Ẩn mô tả video trên trang xem. */
    val hideDescription: Boolean = false
)

/**
 * Lưu tuỳ chọn bằng SharedPreferences (đồng bộ với [SearchHistoryStore]).
 *
 * Trước đây các toggle chỉ nằm trong `PurePlayerState` nên bị reset mỗi lần
 * kill app; lớp này giữ chúng qua các phiên.
 */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        backgroundPlay = prefs.getBoolean(KEY_BACKGROUND_PLAY, false),
        autoNext = prefs.getBoolean(KEY_AUTO_NEXT, true),
        autoPiP = prefs.getBoolean(KEY_AUTO_PIP, true),
        playbackSpeed = prefs.getFloat(KEY_SPEED, 1.0f),
        skipSilence = prefs.getBoolean(KEY_SKIP_SILENCE, false),
        qualityHeight = prefs.getInt(KEY_QUALITY, 0),
        qualityMobileHeight = prefs.getInt(KEY_QUALITY_MOBILE, 0),
        dataSaver = prefs.getBoolean(KEY_DATA_SAVER, false),
        resumePlayback = prefs.getBoolean(KEY_RESUME, true),
        captionsEnabled = prefs.getBoolean(KEY_CAPTIONS, false),
        captionLanguageTag = prefs.getString(KEY_CAPTION_LANGUAGE, "").orEmpty(),
        hideComments = prefs.getBoolean(KEY_HIDE_COMMENTS, false),
        hideRelated = prefs.getBoolean(KEY_HIDE_RELATED, false),
        hideDescription = prefs.getBoolean(KEY_HIDE_DESCRIPTION, false)
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_BACKGROUND_PLAY, settings.backgroundPlay)
            .putBoolean(KEY_AUTO_NEXT, settings.autoNext)
            .putBoolean(KEY_AUTO_PIP, settings.autoPiP)
            .putFloat(KEY_SPEED, settings.playbackSpeed)
            .putBoolean(KEY_SKIP_SILENCE, settings.skipSilence)
            .putInt(KEY_QUALITY, settings.qualityHeight)
            .putInt(KEY_QUALITY_MOBILE, settings.qualityMobileHeight)
            .putBoolean(KEY_DATA_SAVER, settings.dataSaver)
            .putBoolean(KEY_RESUME, settings.resumePlayback)
            .putBoolean(KEY_CAPTIONS, settings.captionsEnabled)
            .putString(KEY_CAPTION_LANGUAGE, settings.captionLanguageTag)
            .putBoolean(KEY_HIDE_COMMENTS, settings.hideComments)
            .putBoolean(KEY_HIDE_RELATED, settings.hideRelated)
            .putBoolean(KEY_HIDE_DESCRIPTION, settings.hideDescription)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "puretube_settings"
        const val KEY_BACKGROUND_PLAY = "background_play"
        const val KEY_AUTO_NEXT = "auto_next"
        const val KEY_AUTO_PIP = "auto_pip"
        const val KEY_SPEED = "playback_speed"
        const val KEY_SKIP_SILENCE = "skip_silence"
        const val KEY_QUALITY = "quality_height"
        const val KEY_QUALITY_MOBILE = "quality_mobile_height"
        const val KEY_DATA_SAVER = "data_saver"
        const val KEY_RESUME = "resume_playback"
        const val KEY_CAPTIONS = "captions_enabled"
        const val KEY_CAPTION_LANGUAGE = "caption_language"
        const val KEY_HIDE_COMMENTS = "hide_comments"
        const val KEY_HIDE_RELATED = "hide_related"
        const val KEY_HIDE_DESCRIPTION = "hide_description"
    }
}
