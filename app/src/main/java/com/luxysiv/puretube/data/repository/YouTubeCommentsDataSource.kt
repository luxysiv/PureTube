package com.luxysiv.puretube.data.repository

import com.luxysiv.puretube.data.model.CommentItem
import com.luxysiv.puretube.data.model.CommentPage
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bình luận YouTube lấy trực tiếp bằng InnerTube `next` continuation.
 *
 * Session được tách theo `videoId` để tránh việc tải/browse bình luận của video
 * khác làm mất continuation/reply token của video đang xem.
 */
object YouTubeCommentsDataSource {

    private const val NEXT_URL = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false"
    private const val HEARTED = "TOOLBAR_HEART_STATE_HEARTED"
    private const val MAX_SESSIONS = 4

    private class CommentsSession(
        val videoId: String,
        var nextToken: String?,
        val totalCount: Int,
        /** Token mở trang phản hồi đầu tiên của từng bình luận. */
        val replyTokens: MutableMap<String, String> = mutableMapOf(),
        /** Token cho trang phản hồi kế tiếp sau khi đã mở rộng. */
        val replyNextTokens: MutableMap<String, String> = mutableMapOf(),
        var lastAccessMs: Long = System.currentTimeMillis()
    )

    private val lock = Any()
    private val sessions = LinkedHashMap<String, CommentsSession>()

    private fun touch(session: CommentsSession): CommentsSession {
        session.lastAccessMs = System.currentTimeMillis()
        sessions.remove(session.videoId)
        sessions[session.videoId] = session
        while (sessions.size > MAX_SESSIONS) {
            val eldestKey = sessions.entries.firstOrNull()?.key ?: break
            sessions.remove(eldestKey)
        }
        return session
    }

    private fun getOrCreateSession(videoId: String, forceRefresh: Boolean): CommentsSession? {
        val existing = sessions[videoId]
        if (!forceRefresh && existing != null) return touch(existing)

        val metadata = YouTubeMetadataDataSource.cachedBlocking(videoId)
            ?: YouTubeMetadataDataSource.fetchBlocking(videoId)
            ?: return null
        val token = metadata.commentsToken
        val created = CommentsSession(
            videoId = videoId,
            nextToken = token,
            totalCount = metadata.commentsTotalCount
        )
        return touch(created)
    }

    /**
     * Tải một trang bình luận.
     *
     * [loadMore] = false: trang đầu (tạo/refresh phiên của video).
     * [loadMore] = true: trang kế tiếp của phiên video đó.
     * Trả về null khi mạng lỗi/không lấy được metadata để UI hiện nút thử lại.
     */
    fun commentsBlocking(videoId: String, loadMore: Boolean): CommentPage? {
        if (videoId.isBlank()) return null
        return synchronized(lock) {
            val active = getOrCreateSession(videoId, forceRefresh = !loadMore) ?: return@synchronized null

            if (active.nextToken == null && !loadMore) {
                val metadata = YouTubeMetadataDataSource.cachedBlocking(videoId)
                    ?: YouTubeMetadataDataSource.fetchBlocking(videoId)
                return@synchronized CommentPage(
                    totalCount = metadata?.commentsTotalCount ?: active.totalCount,
                    isDisabled = metadata?.commentsDisabled == true
                )
            }

            val token = active.nextToken
                ?: return@synchronized CommentPage(totalCount = active.totalCount)
            val root = fetchContinuation(token) ?: return@synchronized null
            val page = parsePage(root)

            active.nextToken = page.nextToken
            active.replyTokens.putAll(page.replyTokens)
            touch(active)
            CommentPage(
                comments = page.comments,
                hasMore = page.nextToken != null,
                totalCount = active.totalCount
            )
        }
    }

    /**
     * Tải phản hồi của một bình luận.
     *
     * [loadMore] = false mở trang đầu; [loadMore] = true lấy trang kế tiếp của
     * chính bình luận đó. Chỉ refresh session của [videoId], không ảnh hưởng video khác.
     */
    fun commentRepliesBlocking(
        videoId: String,
        commentId: String,
        loadMore: Boolean
    ): CommentPage? {
        if (videoId.isBlank() || commentId.isBlank()) return null
        return synchronized(lock) {
            var active = getOrCreateSession(videoId, forceRefresh = false) ?: return@synchronized null

            var token = if (loadMore) {
                active.replyNextTokens[commentId]
            } else {
                active.replyTokens[commentId]
            }
            if (token == null && !loadMore) {
                // Token trả lời có thể chưa có trong session hiện tại của video này.
                active = getOrCreateSession(videoId, forceRefresh = true) ?: return@synchronized null
                token = active.replyTokens[commentId]
            }
            token ?: return@synchronized CommentPage()

            val root = fetchContinuation(token) ?: return@synchronized null
            val page = parsePage(root)
            if (page.nextToken == null) {
                active.replyNextTokens.remove(commentId)
            } else {
                active.replyNextTokens[commentId] = page.nextToken
            }
            touch(active)
            CommentPage(
                comments = page.comments,
                hasMore = page.nextToken != null
            )
        }
    }

    private fun fetchContinuation(token: String): JSONObject? {
        val payload = JSONObject()
            .put(
                "context",
                JSONObject()
                    .put(
                        "client",
                        JSONObject()
                            .put("clientName", "WEB")
                            .put("clientVersion", "2.20260120.01.00")
                            .put("hl", "vi")
                            .put("gl", "VN")
                            .put("utcOffsetMinutes", 0)
                    )
                    .put(
                        "request",
                        JSONObject()
                            .put("internalExperimentFlags", JSONArray())
                            .put("useSsl", true)
                    )
                    .put("user", JSONObject().put("lockedSafetyMode", false))
            )
            .put("continuation", token)

        val raw = InnerTubeHttp.post(
            url = NEXT_URL,
            body = payload.toString(),
            userAgent = InnerTubeHttp.DESKTOP_USER_AGENT,
            referer = "https://www.youtube.com/"
        ) ?: return null
        return InnerTubeJson.parseObject(raw)
    }

    private data class ParsedPage(
        val comments: List<CommentItem>,
        val nextToken: String?,
        val replyTokens: Map<String, String>
    )

    private fun parsePage(root: JSONObject): ParsedPage {
        val mutations = root.optJSONObject("frameworkUpdates")
            ?.optJSONObject("entityBatchUpdate")
            ?.optJSONArray("mutations")

        val heartStates = HashMap<String, String>()
        val commentPayloads = ArrayList<JSONObject>()
        if (mutations != null) {
            for (i in 0 until mutations.length()) {
                val payload = mutations.optJSONObject(i)?.optJSONObject("payload")
                    ?: continue
                payload.optJSONObject("commentEntityPayload")?.let(commentPayloads::add)
                val toolbarState = payload.optJSONObject("engagementToolbarStateEntityPayload")
                if (toolbarState != null) {
                    val key = toolbarState.optString("key")
                    if (key.isNotBlank()) {
                        heartStates[key] = toolbarState.optString("heartState")
                    }
                }
            }
        }

        val items = collectContinuationItems(root)
        val threadInfo = HashMap<String, ThreadInfo>()
        val replyTokens = HashMap<String, String>()
        var nextToken: String? = null

        for (item in items) {
            val thread = item.optJSONObject("commentThreadRenderer")
            if (thread != null) {
                val commentId = threadCommentId(thread)
                if (commentId != null) {
                    val token = threadReplyToken(thread)
                    if (token != null) replyTokens[commentId] = token
                    threadInfo[commentId] = ThreadInfo(
                        replyToken = token,
                        isPinned = thread.optBoolean("isPinned") ||
                            thread.optString("pinnedText").isNotBlank()
                    )
                }
            }
            val continuation = item.optJSONObject("continuationItemRenderer")
            if (continuation != null) {
                continuationToken(continuation)?.let { nextToken = it }
            }
        }

        val comments = commentPayloads.mapNotNull { payload ->
            toCommentItem(payload, heartStates, threadInfo)
        }.distinctBy { it.id }

        return ParsedPage(
            comments = comments,
            nextToken = nextToken,
            replyTokens = replyTokens
        )
    }

    private data class ThreadInfo(
        val replyToken: String?,
        val isPinned: Boolean
    )

    private fun collectContinuationItems(root: JSONObject): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        fun scan(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONArray("continuationItems")?.let { array ->
                        for (i in 0 until array.length()) {
                            array.optJSONObject(i)?.let(out::add)
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) scan(node.opt(keys.next()))
                }
                is JSONArray -> for (i in 0 until node.length()) scan(node.opt(i))
            }
        }
        scan(root)
        return out
    }

    private fun continuationToken(renderer: JSONObject): String? {
        renderer.optJSONObject("continuationCommand")
            ?.optString("token")
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        val endpoint = renderer.optJSONObject("continuationEndpoint")
            ?: renderer.optJSONObject("button")
                ?.optJSONObject("buttonRenderer")
                ?.optJSONObject("command")
            ?: renderer.optJSONObject("command")
        return endpoint?.optJSONObject("continuationCommand")
            ?.optString("token")
            ?.takeIf { it.isNotBlank() }
    }

    private fun threadCommentId(thread: JSONObject): String? {
        val viewModel = thread.optJSONObject("commentViewModel") ?: return null
        val inner = viewModel.optJSONObject("commentViewModel") ?: viewModel
        return inner.optString("commentId").takeIf { it.isNotBlank() }
    }

    private fun threadReplyToken(thread: JSONObject): String? {
        val replies = thread.optJSONObject("replies")
            ?.optJSONObject("commentRepliesRenderer")
            ?: return null
        val contents = replies.optJSONArray("contents")
        if (contents != null) {
            for (i in 0 until contents.length()) {
                val continuation = contents.optJSONObject(i)
                    ?.optJSONObject("continuationItemRenderer")
                    ?: continue
                continuationToken(continuation)?.let { return it }
            }
        }
        val viewReplies = replies.optJSONObject("viewReplies")
            ?.optJSONObject("buttonRenderer")
        return viewReplies?.optJSONObject("command")
            ?.let(::continuationToken)
            ?: viewReplies?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("continuationCommand")
                ?.optString("token")
                ?.takeIf { it.isNotBlank() }
    }

    private fun toCommentItem(
        payload: JSONObject,
        heartStates: Map<String, String>,
        threads: Map<String, ThreadInfo>
    ): CommentItem? {
        val properties = payload.optJSONObject("properties") ?: return null
        val text = properties.optJSONObject("content")
            ?.optString("content")
            .orEmpty()
        if (text.isBlank()) return null

        val author = payload.optJSONObject("author")
        val toolbar = payload.optJSONObject("toolbar")
        val commentId = properties.optString("commentId")
            .takeIf { it.isNotBlank() }
            ?: "${author?.optString("displayName").orEmpty()}#$text".hashCode().toString()

        val notLiked = toolbar?.optString("likeCountNotliked").orEmpty()
        val liked = toolbar?.optString("likeCountLiked").orEmpty()
        val likeRaw = if (notLiked.any { it.isDigit() }) notLiked else liked
        val likeCount = InnerTubeJson.parseCount(likeRaw).toInt()
        val replyCount = InnerTubeJson.parseCount(
            toolbar?.optString("replyCount")
        ).toInt()

        val thread = threads[commentId]
        val hearted = heartStates[properties.optString("toolbarStateKey")] == HEARTED

        return CommentItem(
            id = commentId,
            author = author?.optString("displayName")
                ?.takeIf { it.isNotBlank() }
                ?: "Người xem",
            avatarUrl = author?.optString("avatarThumbnailUrl")
                ?.takeIf { it.isNotBlank() }
                .orEmpty(),
            text = text,
            publishedTime = properties.optString("publishedTime"),
            likeCount = likeCount,
            likeText = "",
            replyCount = replyCount,
            hasReplies = thread?.replyToken != null || replyCount > 0,
            isPinned = thread?.isPinned == true ||
                properties.optString("pinnedText").isNotBlank(),
            isHeartedByUploader = hearted,
            isVerified = author?.optBoolean("isVerified") == true,
            isChannelOwner = author?.optBoolean("isCreator") == true
        )
    }
}
