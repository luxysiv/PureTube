package com.luxysiv.puretube.data.repository

import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.model.videoThumbnailUrl
import org.json.JSONObject

/**
 * Mapping dùng chung cho mọi renderer video của InnerTube/YouTube.
 *
 * Cùng một video có thể xuất hiện dưới nhiều schema (`videoRenderer`,
 * `gridVideoRenderer`, `playlistPanelVideoRenderer`, `lockupViewModel`...).
 * Trước đây mỗi parser tự đọc byline/thumbnail/thời lượng với thứ tự fallback
 * hơi khác nhau; gom về đây để search, feed, mix và trang xem luôn cho ra cùng
 * một [VideoItem].
 */
internal object InnerTubeVideoMapping {

    /** browseId của kênh nằm trong run đầu tiên có `navigationEndpoint`. */
    fun channelId(byline: JSONObject?): String {
        val runs = byline?.optJSONArray("runs") ?: return ""
        for (i in 0 until runs.length()) {
            val run = runs.optJSONObject(i) ?: continue
            val browseId = run.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
                ?.optString("browseId")
            if (!browseId.isNullOrBlank()) return browseId
        }
        return ""
    }

    fun channelTitle(byline: JSONObject?): String =
        InnerTubeJson.text(byline)?.takeIf { it.isNotBlank() } ?: "YouTube"

    fun thumbnail(renderer: JSONObject): String =
        renderer.optJSONObject("thumbnail")
            ?.let { InnerTubeJson.bestThumbnailUrl(it) }
            .orEmpty()

    fun channelAvatar(renderer: JSONObject): String {
        val fromSupported = renderer
            .optJSONObject("channelThumbnailSupportedRenderers")
            ?.optJSONObject("channelThumbnailWithLinkRenderer")
            ?.optJSONObject("thumbnail")
            ?.let { InnerTubeJson.bestThumbnailUrl(it) }
        if (!fromSupported.isNullOrBlank()) return fromSupported
        return renderer.optJSONObject("channelThumbnail")
            ?.let { InnerTubeJson.bestThumbnailUrl(it) }
            .orEmpty()
    }

    /** `lengthText`, hoặc overlay thời lượng của grid/shorts. */
    fun duration(renderer: JSONObject): String {
        InnerTubeJson.text(renderer.optJSONObject("lengthText"))
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }

        val overlays = renderer.optJSONArray("thumbnailOverlays")
        if (overlays != null) {
            for (i in 0 until overlays.length()) {
                val text = overlays.optJSONObject(i)
                    ?.optJSONObject("thumbnailOverlayTimeStatusRenderer")
                    ?.optJSONObject("text")
                InnerTubeJson.text(text)?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        return "--:--"
    }

    private fun viewCount(renderer: JSONObject): String =
        renderer.optJSONObject("viewCountText")?.optString("simpleText")
            ?.takeIf { it.isNotBlank() }
            ?: renderer.optJSONObject("shortViewCountText")?.optString("simpleText")
                .orEmpty()

    private fun publishedTime(renderer: JSONObject): String =
        renderer.optJSONObject("publishedTimeText")?.optString("simpleText").orEmpty()

    /** `videoRenderer`/`gridVideoRenderer`/`playlistVideoRenderer`. */
    fun rendererVideoItem(renderer: JSONObject, category: String = "YouTube"): VideoItem? {
        val id = renderer.optString("videoId")
        if (id.isBlank()) return null
        val byline = renderer.optJSONObject("ownerText")
            ?: renderer.optJSONObject("longBylineText")
            ?: renderer.optJSONObject("shortBylineText")
        val thumbnailUrl = thumbnail(renderer).ifBlank { videoThumbnailUrl(id) }

        return VideoItem(
            id = id,
            title = InnerTubeJson.text(renderer.optJSONObject("title"))
                ?: renderer.optString("title", "Video YouTube"),
            channelTitle = channelTitle(byline),
            channelId = channelId(byline),
            description = InnerTubeJson.text(renderer.optJSONObject("descriptionSnippet"))
                .orEmpty(),
            duration = duration(renderer),
            viewCount = viewCount(renderer),
            publishedTime = publishedTime(renderer),
            thumbnailUrl = thumbnailUrl,
            category = category,
            channelAvatarUrl = channelAvatar(renderer)
        )
    }

    /** `playlistPanelVideoRenderer` của Danh sách kết hợp. */
    fun playlistPanelVideoItem(renderer: JSONObject): VideoItem? {
        val id = renderer.optString("videoId")
        if (id.length != 11) return null
        val title = InnerTubeJson.text(renderer.optJSONObject("title"))
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val byline = renderer.optJSONObject("longBylineText")
            ?: renderer.optJSONObject("shortBylineText")
        val thumbnailUrl = thumbnail(renderer).ifBlank { videoThumbnailUrl(id) }

        return VideoItem(
            id = id,
            title = title,
            channelTitle = channelTitle(byline),
            channelId = channelId(byline),
            duration = duration(renderer),
            viewCount = viewCount(renderer),
            thumbnailUrl = thumbnailUrl,
            category = "YouTube"
        )
    }

    /** `lockupViewModel` dùng ở trang xem/gợi ý mới của YouTube. */
    fun lockupVideoItem(lockup: JSONObject, category: String = "YouTube"): VideoItem? {
        val id = lockup.optString("contentId")
        if (id.length != 11) return null
        val type = lockup.optString("contentType")
        if (type.isNotBlank() && !type.contains("VIDEO")) return null

        val metadata = lockup.optJSONObject("metadata")
            ?.optJSONObject("lockupMetadataViewModel")
            ?: return null
        val title = InnerTubeJson.text(metadata.optJSONObject("title")) ?: return null

        val rows = metadata.optJSONObject("metadata")
            ?.optJSONObject("contentMetadataViewModel")
            ?.optJSONArray("metadataRows")
        val rowTexts = ArrayList<List<String>>()
        if (rows != null) {
            for (i in 0 until rows.length()) {
                val parts = rows.optJSONObject(i)?.optJSONArray("metadataParts")
                    ?: continue
                val values = ArrayList<String>()
                for (j in 0 until parts.length()) {
                    val value = parts.optJSONObject(j)
                        ?.optJSONObject("text")
                        ?.optString("content")
                        .orEmpty()
                    if (value.isNotBlank()) values.add(value)
                }
                if (values.isNotEmpty()) rowTexts.add(values)
            }
        }

        val channelTitle = rowTexts.firstOrNull()?.firstOrNull() ?: "YouTube"
        val secondRow = rowTexts.getOrNull(1).orEmpty()
        val viewCount = secondRow.firstOrNull { InnerTubeJson.parseCount(it) > 0 }.orEmpty()
        val publishedTime = secondRow.firstOrNull { it != viewCount }.orEmpty()

        val avatarModel = metadata.optJSONObject("image")
            ?.optJSONObject("decoratedAvatarViewModel")
        val browseId = avatarModel
            ?.optJSONObject("rendererContext")
            ?.optJSONObject("commandContext")
            ?.optJSONObject("onTap")
            ?.optJSONObject("innertubeCommand")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            .orEmpty()
        val channelAvatarUrl = InnerTubeJson.bestThumbnailUrl(
            avatarModel?.optJSONObject("avatar")
                ?.optJSONObject("avatarViewModel")
                ?.optJSONObject("image")
        )

        val thumbnailViewModel = lockup.optJSONObject("contentImage")
            ?.optJSONObject("thumbnailViewModel")
        val thumbnailUrl = InnerTubeJson.bestThumbnailUrl(
            thumbnailViewModel?.optJSONObject("image")
        ).ifBlank { videoThumbnailUrl(id) }

        var duration = "--:--"
        val overlays = thumbnailViewModel?.optJSONArray("overlays")
        if (overlays != null) {
            for (i in 0 until overlays.length()) {
                if (duration != "--:--") break
                val badges = overlays.optJSONObject(i)
                    ?.optJSONObject("thumbnailBottomOverlayViewModel")
                    ?.optJSONArray("badges")
                    ?: continue
                for (j in 0 until badges.length()) {
                    val text = badges.optJSONObject(j)
                        ?.optJSONObject("thumbnailBadgeViewModel")
                        ?.optString("text")
                        .orEmpty()
                    if (Regex("^\\d+(:\\d{2}){1,2}$").matches(text)) {
                        duration = text
                        break
                    }
                }
            }
        }

        return VideoItem(
            id = id,
            title = title,
            channelTitle = channelTitle,
            channelId = browseId,
            description = "",
            duration = duration,
            viewCount = viewCount,
            publishedTime = publishedTime,
            thumbnailUrl = thumbnailUrl,
            category = category,
            channelAvatarUrl = channelAvatarUrl
        )
    }
}
