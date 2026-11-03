package com.luxysiv.puretube.data.local

import android.content.Context

/** Toàn bộ tuỳ chọn người dùng, lưu bền trên thiết bị. */
data class AppSettings(
    val backgroundPlay: Boolean = false,
    val autoNext: Boolean = true,
    val autoPiP: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val qualityHeight: Int = 0,
    val resumePlayback: Boolean = true,
    val skipSponsors: Boolean = true,
    /** Nhớ trạng thái phụ đề giữa các video/phiên, giống nút CC của YouTube. */
    val captionsEnabled: Boolean = false,
    /** Ngôn ngữ phụ đề đã chọn; rỗng = theo ngôn ngữ thiết bị/track mặc định. */
    val captionLanguageTag: String = ""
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
        qualityHeight = prefs.getInt(KEY_QUALITY, 0),
        resumePlayback = prefs.getBoolean(KEY_RESUME, true),
        skipSponsors = prefs.getBoolean(KEY_SKIP_SPONSORS, true),
        captionsEnabled = prefs.getBoolean(KEY_CAPTIONS, false),
        captionLanguageTag = prefs.getString(KEY_CAPTION_LANGUAGE, "").orEmpty()
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_BACKGROUND_PLAY, settings.backgroundPlay)
            .putBoolean(KEY_AUTO_NEXT, settings.autoNext)
            .putBoolean(KEY_AUTO_PIP, settings.autoPiP)
            .putFloat(KEY_SPEED, settings.playbackSpeed)
            .putInt(KEY_QUALITY, settings.qualityHeight)
            .putBoolean(KEY_RESUME, settings.resumePlayback)
            .putBoolean(KEY_SKIP_SPONSORS, settings.skipSponsors)
            .putBoolean(KEY_CAPTIONS, settings.captionsEnabled)
            .putString(KEY_CAPTION_LANGUAGE, settings.captionLanguageTag)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "puretube_settings"
        const val KEY_BACKGROUND_PLAY = "background_play"
        const val KEY_AUTO_NEXT = "auto_next"
        const val KEY_AUTO_PIP = "auto_pip"
        const val KEY_SPEED = "playback_speed"
        const val KEY_QUALITY = "quality_height"
        const val KEY_RESUME = "resume_playback"
        const val KEY_SKIP_SPONSORS = "skip_sponsors"
        const val KEY_CAPTIONS = "captions_enabled"
        const val KEY_CAPTION_LANGUAGE = "caption_language"
    }
}
