package com.luxysiv.puretube.data.local

import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.SponsorCategory
import com.luxysiv.puretube.data.model.SponsorMode
import com.luxysiv.puretube.data.model.defaultSponsorCategoryModes
import com.luxysiv.puretube.data.repository.SponsorBlockDataSource
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Xuất/nhập bản sao lưu dạng JSON.
 *
 * Bản sao lưu chỉ chứa dữ liệu do người dùng tạo trên thiết bị: cài đặt, video
 * đã lưu/lịch sử xem, lịch sử tìm kiếm và danh sách kênh miễn trừ SponsorBlock.
 * Không có tài khoản, cookie hay mã nhận diện cá nhân.
 */
object BackupManager {

    private const val APP_NAME = "PureTube"
    private const val FORMAT_VERSION = 1

    data class BackupPayload(
        val settings: AppSettings,
        val videos: List<VideoEntity>,
        val recentSearches: List<String>
    )

    fun export(
        settings: AppSettings,
        videos: List<VideoEntity>,
        recentSearches: List<String>
    ): String {
        val root = JSONObject().apply {
            put("app", APP_NAME)
            put("version", FORMAT_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("settings", settings.toJson())
            put("videos", JSONArray().apply { videos.forEach { put(it.toJson()) } })
            put(
                "recentSearches",
                JSONArray().apply { recentSearches.forEach { put(it) } }
            )
        }
        return root.toString(2)
    }

    /** Trả về null nếu tệp không phải bản sao lưu của PureTube. */
    fun parse(raw: String): BackupPayload? {
        val root = runCatching { JSONTokener(raw).nextValue() as? JSONObject }
            .getOrNull() ?: return null
        if (root.optString("app") != APP_NAME) return null

        val settingsJson = root.optJSONObject("settings") ?: JSONObject()
        val settings = settingsJson.toSettings()

        val videosJson = root.optJSONArray("videos") ?: JSONArray()
        val videos = buildList {
            for (index in 0 until videosJson.length()) {
                videosJson.optJSONObject(index)?.toVideoEntity()?.let(::add)
            }
        }

        val searchesJson = root.optJSONArray("recentSearches") ?: JSONArray()
        val searches = buildList {
            for (index in 0 until searchesJson.length()) {
                searchesJson.optString(index).trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let(::add)
            }
        }

        return BackupPayload(settings = settings, videos = videos, recentSearches = searches)
    }

    private fun AppSettings.toJson(): JSONObject = JSONObject().apply {
        put("backgroundPlay", backgroundPlay)
        put("autoNext", autoNext)
        put("autoPiP", autoPiP)
        put("playbackSpeed", playbackSpeed.toDouble())
        put("playbackPitch", playbackPitch.toDouble())
        put("skipSilence", skipSilence)
        put("qualityHeight", qualityHeight)
        put("qualityMobileHeight", qualityMobileHeight)
        put("dataSaver", dataSaver)
        put("resumePlayback", resumePlayback)
        put("skipSponsors", skipSponsors)
        put("sponsorNotify", sponsorNotify)
        put("sponsorShowSkipButton", sponsorShowSkipButton)
        put("sponsorGracefulRewind", sponsorGracefulRewind)
        put(
            "sponsorApiUrl",
            sponsorApiUrl.ifBlank { SponsorBlockDataSource.DEFAULT_API_URL }
        )
        put(
            "sponsorCategoryModes",
            JSONObject().apply {
                sponsorCategoryModes.forEach { (category, mode) ->
                    put(category, mode.name)
                }
            }
        )
        put(
            "sponsorWhitelist",
            JSONArray().apply { sponsorWhitelist.forEach { put(it) } }
        )
        put("captionsEnabled", captionsEnabled)
        put("captionLanguageTag", captionLanguageTag)
        put("hideComments", hideComments)
        put("hideRelated", hideRelated)
        put("hideDescription", hideDescription)
    }

    private fun JSONObject.toSettings(): AppSettings {
        val defaults = AppSettings()
        val modes = defaultSponsorCategoryModes().toMutableMap()
        optJSONObject("sponsorCategoryModes")?.let { json ->
            SponsorCategory.entries.forEach { category ->
                val rawMode = json.optString(category.apiName)
                if (rawMode.isBlank()) return@forEach
                val mode = runCatching { SponsorMode.valueOf(rawMode) }.getOrNull()
                    ?: return@forEach
                modes[category.apiName] = mode
            }
        }

        val whitelist = buildSet {
            val array = optJSONArray("sponsorWhitelist") ?: return@buildSet
            for (index in 0 until array.length()) {
                array.optString(index).trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let(::add)
            }
        }

        return defaults.copy(
            backgroundPlay = optBoolean("backgroundPlay", defaults.backgroundPlay),
            autoNext = optBoolean("autoNext", defaults.autoNext),
            autoPiP = optBoolean("autoPiP", defaults.autoPiP),
            playbackSpeed = optDouble("playbackSpeed", defaults.playbackSpeed.toDouble())
                .toFloat(),
            playbackPitch = optDouble("playbackPitch", defaults.playbackPitch.toDouble())
                .toFloat(),
            skipSilence = optBoolean("skipSilence", defaults.skipSilence),
            qualityHeight = optInt("qualityHeight", defaults.qualityHeight),
            qualityMobileHeight = optInt("qualityMobileHeight", defaults.qualityMobileHeight),
            dataSaver = optBoolean("dataSaver", defaults.dataSaver),
            resumePlayback = optBoolean("resumePlayback", defaults.resumePlayback),
            skipSponsors = optBoolean("skipSponsors", defaults.skipSponsors),
            sponsorNotify = optBoolean("sponsorNotify", defaults.sponsorNotify),
            sponsorShowSkipButton = optBoolean(
                "sponsorShowSkipButton",
                defaults.sponsorShowSkipButton
            ),
            sponsorGracefulRewind = optBoolean(
                "sponsorGracefulRewind",
                defaults.sponsorGracefulRewind
            ),
            sponsorApiUrl = optString("sponsorApiUrl")
                .ifBlank { SponsorBlockDataSource.DEFAULT_API_URL },
            sponsorCategoryModes = modes,
            sponsorWhitelist = whitelist,
            captionsEnabled = optBoolean("captionsEnabled", defaults.captionsEnabled),
            captionLanguageTag = optString("captionLanguageTag", defaults.captionLanguageTag),
            hideComments = optBoolean("hideComments", defaults.hideComments),
            hideRelated = optBoolean("hideRelated", defaults.hideRelated),
            hideDescription = optBoolean("hideDescription", defaults.hideDescription)
        )
    }

    private fun VideoEntity.toJson(): JSONObject = JSONObject().apply {
        put("videoId", videoId)
        put("title", title)
        put("channelTitle", channelTitle)
        put("channelId", channelId)
        put("description", description)
        put("duration", duration)
        put("viewCount", viewCount)
        put("publishedTime", publishedTime)
        put("thumbnailUrl", thumbnailUrl)
        put("category", category)
        put("channelAvatarUrl", channelAvatarUrl)
        put("isFavorite", isFavorite)
        put("isWatchLater", isWatchLater)
        put("lastWatchedTimestamp", lastWatchedTimestamp)
        put("watchProgressSeconds", watchProgressSeconds)
        put("favoriteAddedAt", favoriteAddedAt)
        put("watchLaterAddedAt", watchLaterAddedAt)
    }

    private fun JSONObject.toVideoEntity(): VideoEntity? {
        val videoId = optString("videoId").trim()
        val title = optString("title").trim()
        if (videoId.isEmpty() || title.isEmpty()) return null
        return VideoEntity(
            videoId = videoId,
            title = title,
            channelTitle = optString("channelTitle", "YouTube"),
            channelId = optString("channelId"),
            description = optString("description"),
            duration = optString("duration", "00:00"),
            viewCount = optString("viewCount", "0"),
            publishedTime = optString("publishedTime"),
            thumbnailUrl = optString("thumbnailUrl"),
            category = optString("category", "General"),
            channelAvatarUrl = optString("channelAvatarUrl"),
            isFavorite = optBoolean("isFavorite"),
            isWatchLater = optBoolean("isWatchLater"),
            lastWatchedTimestamp = optLong("lastWatchedTimestamp"),
            watchProgressSeconds = optLong("watchProgressSeconds"),
            favoriteAddedAt = optLong("favoriteAddedAt"),
            watchLaterAddedAt = optLong("watchLaterAddedAt")
        )
    }
}
