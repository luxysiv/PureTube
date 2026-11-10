@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.luxysiv.puretube.ui.player

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.ImageViewCompat
import androidx.media3.common.Player
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.CommentItem
import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.data.model.PlaybackPlan
import com.luxysiv.puretube.data.model.VideoDetails
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.model.formatCompactCount
import com.luxysiv.puretube.player.AutoPlayMode
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.player.QueueUiState
import com.luxysiv.puretube.player.RepeatMode
import com.luxysiv.puretube.ui.components.mixDisplayTitle
import com.luxysiv.puretube.ui.views.ChannelAvatarView
import com.luxysiv.puretube.ui.views.CompactVideoCardView
import com.luxysiv.puretube.ui.views.MixCoverView
import com.luxysiv.puretube.ui.views.VideoCardActions
import com.luxysiv.puretube.ui.views.dp
import com.luxysiv.puretube.ui.views.shareVideo

/**
 * Toàn bộ trang xem native: vùng video + HUD + thông tin/bình luận/video liên quan.
 *
 * Dữ liệu vẫn do [PlayerViewModel] cung cấp. View giữ lại bản sao trạng thái gần
 * nhất để có thể dựng lại nội dung khi bất kỳ luồng StateFlow nào thay đổi.
 */
class PlayerNativeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    val playerHud: PlayerHudView

    private val videoContainer: FrameLayout
    private val detailsScroll: ScrollView
    private val detailsContainer: LinearLayout

    private val infoView: View
    private val infoTitle: TextView
    private val infoMeta: TextView
    private val infoAvatar: ChannelAvatarView
    private val infoChannel: TextView
    private val infoSubscribers: TextView
    private val infoSubscribe: View
    private val infoLikePill: View
    private val infoLikeIcon: ImageView
    private val infoLikeText: TextView
    private val infoDislike: View
    private val infoShare: View
    private val infoSavePill: View
    private val infoSaveIcon: ImageView
    private val infoSaveText: TextView
    private val infoBackgroundPill: View
    private val infoBackgroundIcon: ImageView
    private val infoTimerPill: View
    private val infoTimerIcon: ImageView
    private val infoTimerText: TextView

    private val descriptionCard: View
    private val descriptionText: TextView

    private val commentsCard: View
    private val commentsTitle: TextView
    private val commentsViewAll: TextView
    private val commentsStatus: TextView
    private val commentsContainer: LinearLayout

    private val relatedHeader: View
    private val relatedContainer: LinearLayout

    var onTogglePlayPause: () -> Unit = {}
    var onSeekTo: (Float) -> Unit = {}
    var onForward10: () -> Unit = {}
    var onRewind10: () -> Unit = {}
    var onToggleFullscreen: () -> Unit = {}
    var onSkipSponsor: () -> Unit = {}
    var onUnskipSponsor: () -> Unit = {}
    var onClose: () -> Unit = {}
    var onEnterPiP: () -> Unit = {}
    var onPrevious: () -> Unit = {}
    var onNext: () -> Unit = {}
    var onRetry: () -> Unit = {}
    var onSetAutoPlayMode: (AutoPlayMode) -> Unit = {}

    var onToggleFavorite: (VideoItem) -> Unit = {}
    var onToggleWatchLater: (VideoItem) -> Unit = {}
    var onPlayNext: (VideoItem) -> Unit = {}
    var onAddToQueue: (VideoItem) -> Unit = {}
    var onPlayQueueItem: (Int) -> Unit = {}
    var onRemoveQueueItem: (Int) -> Unit = {}
    var onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> }
    var onShuffleQueue: () -> Unit = {}
    var onClearQueue: () -> Unit = {}
    var onSelectVideo: (VideoItem) -> Unit = {}
    var onToggleBackgroundPlay: () -> Unit = {}
    var onShowSleepTimer: () -> Unit = {}
    var onSetSleepTimer: (Int) -> Unit = {}
    var onLoadMoreComments: () -> Unit = {}
    var onRetryComments: () -> Unit = {}
    var onLoadReplies: (String) -> Unit = {}
    var onRetryReplies: (String) -> Unit = {}
    var onOpenCommentsOnYouTube: (String?) -> Unit = {}

    var onSetPlaybackSpeed: (Float) -> Unit = {}
    var onSetPlaybackPitch: (Float) -> Unit = {}
    var onToggleSkipSilence: () -> Unit = {}
    var onResetPlaybackParameters: () -> Unit = {}
    var onSetQuality: (Int?) -> Unit = {}
    var onToggleCaptions: () -> Unit = {}
    var onSelectCaptionLanguage: (String) -> Unit = {}

    private var state = PurePlayerState()
    private var position = PlaybackPosition()
    private var queue = QueueUiState()
    private var plan: PlaybackPlan? = null
    private var details: VideoDetails? = null
    private var playbackFailed = false
    private var failureDetail: String? = null

    private var comments: List<CommentItem> = emptyList()
    private var commentsLoading = false
    private var commentsHasMore = false
    private var commentsTotal = 0
    private var commentsDisabled = false
    private var commentsError = false
    private var commentReplies: Map<String, List<CommentItem>> = emptyMap()
    private var replyLoading: Set<String> = emptySet()
    private var replyHasMore: Set<String> = emptySet()
    private var replyError: Set<String> = emptySet()

    private var favoriteIds: Set<String> = emptySet()
    private var watchLaterIds: Set<String> = emptySet()
    private var watchProgress: Map<String, Float> = emptyMap()

    private var fullscreen = false
    private var inPip = false

    /** Chữ ký nội dung dưới trình phát, tránh dựng lại khi dữ liệu không đổi. */
    private var detailsSignature: DetailsSignature? = null
    private var settingsSignature: String? = null
    private var boundAvatarKey: String? = null
    private var windowInsets: WindowInsetsCompat? = null

    private data class DetailsSignature(
        val videoId: String,
        val description: String,
        val hideDescription: Boolean,
        val hideComments: Boolean,
        val hideRelated: Boolean,
        val relatedIds: List<String>,
        val favoriteIds: Set<String>,
        val watchLaterIds: Set<String>,
        val relatedProgress: List<Float>
    )

    private var commentsDialog: BottomSheetDialog? = null
    private var commentsSheetContainer: LinearLayout? = null
    private var settingsDialog: BottomSheetDialog? = null
    private var settingsSheetContainer: LinearLayout? = null
    private var mixDialog: BottomSheetDialog? = null
    private var queueDialog: BottomSheetDialog? = null
    private var queueSheetContainer: LinearLayout? = null
    private var descriptionDialog: BottomSheetDialog? = null

    init {
        LayoutInflater.from(context).inflate(R.layout.activity_player, this, true)
        videoContainer = findViewById(R.id.player_video_container)
        detailsScroll = findViewById(R.id.player_details_scroll)
        detailsContainer = findViewById(R.id.player_details_container)

        playerHud = PlayerHudView(context)
        videoContainer.addView(
            playerHud,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val info = LayoutInflater.from(context)
            .inflate(R.layout.view_player_info, detailsContainer, false)
        infoView = info
        infoTitle = info.findViewById(R.id.player_info_title)
        infoMeta = info.findViewById(R.id.player_info_meta)
        infoAvatar = info.findViewById(R.id.player_info_avatar)
        infoChannel = info.findViewById(R.id.player_info_channel)
        infoSubscribers = info.findViewById(R.id.player_info_subscribers)
        infoSubscribe = info.findViewById(R.id.player_info_subscribe)
        infoLikePill = info.findViewById(R.id.player_info_like)
        infoLikeIcon = info.findViewById(R.id.player_info_like_icon)
        infoLikeText = info.findViewById(R.id.player_info_like_text)
        infoDislike = info.findViewById(R.id.player_info_dislike)
        infoShare = info.findViewById(R.id.player_info_share)
        infoSavePill = info.findViewById(R.id.player_info_save)
        infoSaveIcon = info.findViewById(R.id.player_info_save_icon)
        infoSaveText = info.findViewById(R.id.player_info_save_text)
        infoBackgroundPill = info.findViewById(R.id.player_info_background)
        infoBackgroundIcon = info.findViewById(R.id.player_info_background_icon)
        infoTimerPill = info.findViewById(R.id.player_info_timer)
        infoTimerIcon = info.findViewById(R.id.player_info_timer_icon)
        infoTimerText = info.findViewById(R.id.player_info_timer_text)

        descriptionCard = LayoutInflater.from(context)
            .inflate(R.layout.view_player_description, detailsContainer, false)
        descriptionText = descriptionCard.findViewById(R.id.player_description_text)

        commentsCard = LayoutInflater.from(context)
            .inflate(R.layout.view_player_comments_preview, detailsContainer, false)
        commentsTitle = commentsCard.findViewById(R.id.player_comments_title)
        commentsViewAll = commentsCard.findViewById(R.id.player_comments_view_all)
        commentsStatus = commentsCard.findViewById(R.id.player_comments_status)
        commentsContainer = commentsCard.findViewById(R.id.player_comments_container)

        relatedHeader = LayoutInflater.from(context)
            .inflate(R.layout.view_player_related_header, detailsContainer, false)
        relatedContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        infoSubscribe.setOnClickListener {
            val video = state.currentVideo ?: return@setOnClickListener
            val url = if (video.channelId.isNotBlank()) {
                "https://www.youtube.com/channel/${video.channelId}"
            } else {
                "https://www.youtube.com/results?search_query=${Uri.encode(video.channelTitle)}"
            }
            openUrl(url)
        }
        infoDislike.setOnClickListener {
            val video = state.currentVideo ?: return@setOnClickListener
            openUrl(video.shareUrl)
        }
        infoShare.setOnClickListener {
            val video = state.currentVideo ?: return@setOnClickListener
            runCatching { shareVideo(context, video) }
        }
        infoLikePill.setOnClickListener {
            state.currentVideo?.let { onToggleFavorite(it) }
        }
        infoSavePill.setOnClickListener {
            state.currentVideo?.let { onToggleWatchLater(it) }
        }
        infoBackgroundPill.setOnClickListener { onToggleBackgroundPlay() }
        infoTimerPill.setOnClickListener { onShowSleepTimer() }
        infoAvatar.setOnClickListener {
            state.currentVideo?.let { video ->
                val url = if (video.channelId.isNotBlank()) {
                    "https://www.youtube.com/channel/${video.channelId}"
                } else {
                    "https://www.youtube.com/results?search_query=${Uri.encode(video.channelTitle)}"
                }
                openUrl(url)
            }
        }

        descriptionCard.setOnClickListener { showDescriptionSheet() }
        descriptionCard.findViewById<View>(R.id.player_description_more)
            .setOnClickListener { showDescriptionSheet() }
        commentsViewAll.setOnClickListener { showCommentsSheet() }
        commentsTitle.setOnClickListener { showCommentsSheet() }
        commentsCard.setOnClickListener { showCommentsSheet() }

        playerHud.onTogglePlayPause = { onTogglePlayPause() }
        playerHud.onSeekTo = { onSeekTo(it) }
        playerHud.onForward10 = { onForward10() }
        playerHud.onRewind10 = { onRewind10() }
        playerHud.onToggleFullscreen = { onToggleFullscreen() }
        playerHud.onSkipSponsor = { onSkipSponsor() }
        playerHud.onUnskipSponsor = { onUnskipSponsor() }
        playerHud.onClose = { onClose() }
        playerHud.onEnterPiP = { onEnterPiP() }
        playerHud.onPrevious = { onPrevious() }
        playerHud.onNext = { onNext() }
        playerHud.onRetry = { onRetry() }
        playerHud.onSetAutoPlayMode = { onSetAutoPlayMode(it) }
        playerHud.onToggleCaptions = { onToggleCaptions() }

        playerHud.onTracksChanged = { refreshSettingsSheet() }
        playerHud.onOpenSettings = { showPlayerSettings() }
        playerHud.onOpenMix = { showMixSheet() }
        playerHud.onOpenQueue = { showQueueSheet() }

        updateLayoutMetrics()
    }

    // ------------------------------------------------------------------
    // Dữ liệu từ ViewModel
    // ------------------------------------------------------------------

    fun bindPlayer(player: Player) = playerHud.bindPlayer(player)

    fun updatePlayerState(
        state: PurePlayerState,
        position: PlaybackPosition,
        plan: PlaybackPlan?,
        playbackFailed: Boolean,
        failureDetail: String?
    ) {
        this.state = state
        this.position = position
        this.plan = plan
        this.playbackFailed = playbackFailed
        this.failureDetail = failureDetail
        renderPlayer()
        renderDetails()
    }

    fun updatePosition(position: PlaybackPosition) {
        this.position = position
        playerHud.renderPosition(position)
    }

    fun updateQueue(
        queue: QueueUiState,
        favoriteIds: Set<String>,
        watchLaterIds: Set<String>,
        watchProgress: Map<String, Float>
    ) {
        this.queue = queue
        this.favoriteIds = favoriteIds
        this.watchLaterIds = watchLaterIds
        this.watchProgress = watchProgress
        renderPlayer()
        renderDetails()
        refreshQueueSheet()
    }

    fun updateDetails(details: VideoDetails?) {
        this.details = details
        renderDetails()
    }

    fun updateComments(
        comments: List<CommentItem>,
        loading: Boolean,
        hasMore: Boolean,
        total: Int,
        disabled: Boolean,
        error: Boolean,
        replies: Map<String, List<CommentItem>>,
        replyLoading: Set<String>,
        replyHasMore: Set<String>,
        replyError: Set<String>
    ) {
        this.comments = comments
        this.commentsLoading = loading
        this.commentsHasMore = hasMore
        this.commentsTotal = total
        this.commentsDisabled = disabled
        this.commentsError = error
        this.commentReplies = replies
        this.replyLoading = replyLoading
        this.replyHasMore = replyHasMore
        this.replyError = replyError
        renderCommentsPreview()
        rebuildCommentsSheet()
    }

    fun onResume() = playerHud.onResume()

    fun release() {
        playerHud.release()
        commentsDialog?.dismiss()
        settingsDialog?.dismiss()
        mixDialog?.dismiss()
        queueDialog?.dismiss()
        descriptionDialog?.dismiss()
    }

    fun setPipMode(inPip: Boolean) {
        this.inPip = inPip
        playerHud.setPipMode(inPip)
        updateLayoutMetrics()
        windowInsets?.let { applyWindowInsets(it) }
    }

    /**
     * Áp inset hệ thống (thanh trạng thái/điều hướng + tai thỏ) cho HUD và nội
     * dung cuộn. Video vẫn tràn viền; chỉ nội dung tương tác được đẩy vào vùng an toàn.
     */
    fun applyWindowInsets(insets: WindowInsetsCompat) {
        windowInsets = insets
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        detailsScroll.setPadding(bars.left, 0, bars.right, bars.bottom)
        // Đáy HUD chỉ trùng đáy màn hình khi fullscreen/PiP hoặc khi vùng video
        // cao hơn màn hình (landscape không fullscreen). Lúc đó mới cần chừa
        // thanh điều hướng; ở portrait HUD kết thúc ngay dưới video.
        val screenHeight = if (height > 0) height else resources.displayMetrics.heightPixels
        val screenWidth = if (width > 0) width else resources.displayMetrics.widthPixels
        val hudAtScreenBottom = state.isFullscreen || inPip ||
            (screenWidth * 9 / 16) >= screenHeight
        val hudBottom = if (hudAtScreenBottom) bars.bottom else 0
        playerHud.applyWindowInsets(bars.left, bars.top, bars.right, hudBottom)
    }

    fun updateLayoutMetrics() {
        fullscreen = state.isFullscreen
        val width = if (width > 0) width else resources.displayMetrics.widthPixels
        if (fullscreen || inPip) {
            videoContainer.layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            detailsScroll.visibility = View.GONE
        } else {
            val videoHeight = (width * 9 / 16)
            videoContainer.layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                videoHeight
            )
            detailsScroll.visibility = View.VISIBLE
            val lp = detailsScroll.layoutParams as FrameLayout.LayoutParams
            lp.topMargin = videoHeight
            lp.height = FrameLayout.LayoutParams.MATCH_PARENT
            detailsScroll.layoutParams = lp
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) updateLayoutMetrics()
    }

    private fun renderPlayer() {
        val autoPlayMode = when (queue.repeatMode) {
            RepeatMode.ONE -> AutoPlayMode.ONE
            RepeatMode.ALL -> AutoPlayMode.ALL
            RepeatMode.OFF ->
                if (state.isAutoNextEnabled) AutoPlayMode.NEXT else AutoPlayMode.OFF
        }
        val hasMix = queue.mix?.videos?.isNotEmpty() == true
        playerHud.render(
            state = state,
            autoPlayMode = autoPlayMode,
            hasMix = hasMix,
            isLive = plan?.isLive == true,
            playbackFailed = playbackFailed,
            failureDetail = failureDetail
        )
        playerHud.renderPosition(position)
        if (fullscreen != state.isFullscreen) {
            updateLayoutMetrics()
            // Inset đáy của HUD phụ thuộc trạng thái toàn màn hình.
            windowInsets?.let { applyWindowInsets(it) }
        }
    }

    // ------------------------------------------------------------------
    // Nội dung dưới trình phát
    // ------------------------------------------------------------------

    private fun renderDetails() {
        val video = state.currentVideo ?: run {
            detailsContainer.removeAllViews()
            detailsSignature = null
            return
        }

        // Phần thông tin (tiêu đề, lượt xem, pill) luôn cập nhật tại chỗ.
        bindInfo(video)

        // Chỉ dựng lại cấu trúc khi nội dung thực sự thay đổi. Nhờ vậy các tick
        // lưu lịch sử mỗi 5 giây không còn xoá/khôi phục toàn bộ trang xem.
        val signature = computeDetailsSignature(video)
        if (signature != detailsSignature) {
            detailsSignature = signature
            buildDetails(video)
        }
        refreshSettingsSheet()
    }

    private fun computeDetailsSignature(video: VideoItem): DetailsSignature {
        val related = relatedVideos(video)
        return DetailsSignature(
            videoId = video.id,
            description = details?.description?.takeIf { it.isNotBlank() }
                ?: video.description.takeIf { it.isNotBlank() }.orEmpty(),
            hideDescription = state.hideDescription,
            hideComments = state.hideComments,
            hideRelated = state.hideRelated,
            relatedIds = related.map { it.id },
            favoriteIds = favoriteIds,
            watchLaterIds = watchLaterIds,
            relatedProgress = related.map { watchProgress[it.id] ?: 0f }
        )
    }

    private fun bindInfo(video: VideoItem) {
        infoTitle.text = video.title
        val views = details?.viewCount
            ?.takeIf { it > 0 }
            ?.let { "${formatCompactCount(it)} lượt xem" }
            ?: video.viewCount
        val published = details?.publishedTime?.takeIf { it.isNotBlank() }
            ?: video.publishedTime
        val meta = listOf(views, published)
            .filter { it.isNotBlank() }
            .joinToString(" • ")
        infoMeta.text = meta
        infoMeta.visibility = if (meta.isBlank()) View.GONE else View.VISIBLE

        val avatarKey = "${video.channelTitle}|${details?.channelAvatarUrl.orEmpty()}"
        if (avatarKey != boundAvatarKey) {
            boundAvatarKey = avatarKey
            infoAvatar.bind(video.channelTitle, details?.channelAvatarUrl.orEmpty())
        }
        infoChannel.text = video.channelTitle
        val subscriberCount = details?.subscriberCount ?: 0
        if (subscriberCount > 0) {
            infoSubscribers.visibility = View.VISIBLE
            infoSubscribers.text = "${formatCompactCount(subscriberCount)} người đăng ký"
        } else {
            infoSubscribers.visibility = View.GONE
        }

        val likeLabel = formatCompactCount(details?.likeCount ?: 0).ifBlank { "Thích" }
        infoLikeText.text = likeLabel
        infoLikeIcon.setImageResource(R.drawable.ic_thumb_up)
        updatePill(infoLikePill, state.isFavorite)

        infoSaveIcon.setImageResource(
            if (state.isWatchLater) R.drawable.ic_bookmark else R.drawable.ic_bookmark_border
        )
        infoSaveText.text = if (state.isWatchLater) "Đã lưu" else "Lưu"
        updatePill(infoSavePill, state.isWatchLater)

        updatePill(infoBackgroundPill, state.isBackgroundPlayEnabled)

        if (state.sleepTimerMinutes > 0) {
            infoTimerText.text = "${state.sleepTimerMinutes} phút"
        } else {
            infoTimerText.setText(R.string.settings_sleep_title)
        }
        updatePill(infoTimerPill, state.sleepTimerMinutes > 0)
    }

    private fun updatePill(pill: View, active: Boolean) {
        pill.setBackgroundResource(
            if (active) R.drawable.bg_player_pill_active else R.drawable.bg_player_pill
        )
        val color = ContextCompat.getColor(
            context,
            if (active) R.color.pure_surface else R.color.pure_on_surface
        )
        val tint = ColorStateList.valueOf(color)
        fun apply(view: View) {
            when (view) {
                is ImageView -> ImageViewCompat.setImageTintList(view, tint)
                is TextView -> {
                    view.setTextColor(color)
                    view.compoundDrawableTintList = tint
                }
            }
        }
        if (pill is ViewGroup) {
            for (index in 0 until pill.childCount) {
                val child = pill.getChildAt(index)
                apply(child)
                if (child is ViewGroup) {
                    for (inner in 0 until child.childCount) apply(child.getChildAt(inner))
                }
            }
        }
    }

    private fun buildDetails(video: VideoItem) {
        detailsContainer.removeAllViews()
        detailsContainer.addView(infoView, matchWrap(top = 0))

        if (!state.hideDescription) {
            val description = details?.description
                ?.takeIf { it.isNotBlank() }
                ?: video.description.takeIf { it.isNotBlank() }
                ?: "Không có mô tả cho video này."
            descriptionText.text = description
            detailsContainer.addView(descriptionCard, matchWrap(top = 12))
        }

        if (!state.hideComments) {
            renderCommentsPreview()
            detailsContainer.addView(commentsCard, matchWrap(top = 12))
        }

        val related = relatedVideos(video)
        if (!state.hideRelated && related.isNotEmpty()) {
            detailsContainer.addView(relatedHeader, matchWrap(top = 8))
            relatedContainer.removeAllViews()
            related.forEach { relatedVideo ->
                val card = CompactVideoCardView(context)
                card.bind(
                    video = relatedVideo,
                    isFavorite = favoriteIds.contains(relatedVideo.id),
                    isWatchLater = watchLaterIds.contains(relatedVideo.id),
                    progressFraction = watchProgress[relatedVideo.id] ?: 0f,
                    actions = VideoCardActions(
                        onClick = { onSelectVideo(it) },
                        onToggleFavorite = { onToggleFavorite(it) },
                        onToggleWatchLater = { onToggleWatchLater(it) },
                        onShare = { shareVideo(context, it) },
                        currentVideoId = video.id,
                        onPlayNext = { onPlayNext(it) },
                        onAddToQueue = { onAddToQueue(it) }
                    )
                )
                relatedContainer.addView(card, matchWrap(top = 4))
            }
            detailsContainer.addView(relatedContainer, matchWrap(top = 0))
        }
    }

    private fun relatedVideos(video: VideoItem): List<VideoItem> {
        val mixIds = queue.mix?.videos.orEmpty().mapTo(mutableSetOf()) { it.id }
        return queue.related.filter { it.id != video.id && it.id !in mixIds }
    }

    private fun renderCommentsPreview() {
        val count = if (commentsTotal > 0) commentsTotal else comments.size
        commentsTitle.text = if (count > 0) {
            "Bình luận · ${formatCompactCount(count.toLong())}"
        } else {
            getString(R.string.player_comments)
        }

        commentsContainer.removeAllViews()
        when {
            commentsDisabled -> {
                commentsStatus.visibility = View.VISIBLE
                commentsStatus.setText(R.string.player_comments_disabled)
            }

            commentsError && comments.isEmpty() -> {
                commentsStatus.visibility = View.VISIBLE
                commentsStatus.setText(R.string.player_comments_error)
            }

            commentsLoading && comments.isEmpty() -> {
                commentsStatus.visibility = View.VISIBLE
                commentsStatus.setText(R.string.player_comments_loading)
            }

            comments.isEmpty() -> {
                commentsStatus.visibility = View.VISIBLE
                commentsStatus.setText(R.string.player_comments_empty)
            }

            else -> {
                commentsStatus.visibility = View.GONE
                comments.take(3).forEach { comment ->
                    commentsContainer.addView(createCommentRow(comment))
                }
            }
        }
    }

    private fun createCommentRow(comment: CommentItem): View {
        val row = LayoutInflater.from(context)
            .inflate(R.layout.view_player_comment_row, commentsContainer, false)
        val avatar = row.findViewById<TextView>(R.id.comment_avatar)
        val author = row.findViewById<TextView>(R.id.comment_author)
        val time = row.findViewById<TextView>(R.id.comment_time)
        val text = row.findViewById<TextView>(R.id.comment_text)
        val likes = row.findViewById<TextView>(R.id.comment_likes)
        val replies = row.findViewById<TextView>(R.id.comment_replies)

        avatar.text = comment.author.trim().take(1).uppercase()
        author.text = buildString {
            append(comment.author)
            if (comment.isPinned) append("  ·  Đã ghim")
        }
        time.text = comment.publishedTime
        text.text = comment.text
        likes.text = comment.likeText.ifBlank {
            if (comment.likeCount > 0) comment.likeCount.toString() else ""
        }
        val hasReplies = comment.hasReplies || comment.replyCount > 0
        if (hasReplies) {
            replies.visibility = View.VISIBLE
            replies.text = if (comment.replyCount > 0) {
                "Xem ${comment.replyCount} câu trả lời"
            } else {
                "Xem câu trả lời"
            }
            replies.setOnClickListener { showCommentsSheet() }
        } else {
            replies.visibility = View.GONE
        }
        return row
    }

    // ------------------------------------------------------------------
    // Sheet bình luận
    // ------------------------------------------------------------------

    private fun showCommentsSheet() {
        if (commentsDialog?.isShowing == true) return
        val sheet = BottomSheetDialog(context)
        val scroll = ScrollView(context)
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(16f), context.dp(8f), context.dp(16f), context.dp(32f))
        }
        scroll.addView(container)
        sheet.setContentView(scroll)
        commentsDialog = sheet
        commentsSheetContainer = container
        sheet.setOnDismissListener {
            commentsDialog = null
            commentsSheetContainer = null
        }
        sheet.show()
        rebuildCommentsSheet()
    }

    private fun rebuildCommentsSheet() {
        val container = commentsSheetContainer ?: return
        if (commentsDialog?.isShowing != true) return
        container.removeAllViews()

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = getString(R.string.player_comments)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
        }
        header.addView(title, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val count = if (commentsTotal > 0) commentsTotal else comments.size
        if (count > 0) {
            header.addView(TextView(context).apply {
                text = formatCompactCount(count.toLong())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface_variant))
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                marginStart = context.dp(8f)
            })
        }
        header.addView(closeButton())
        container.addView(header, matchWrap(top = 0))

        if (commentsLoading && comments.isEmpty()) {
            container.addView(sheetHint(getString(R.string.player_comments_loading)), matchWrap(top = 16))
        }
        if (commentsDisabled) {
            container.addView(sheetHint(getString(R.string.player_comments_disabled)), matchWrap(top = 16))
        }
        if (commentsError) {
            container.addView(sheetHint(getString(R.string.player_comments_error)), matchWrap(top = 16))
            container.addView(textAction(getString(R.string.player_retry_comments)) {
                onRetryComments()
            }, matchWrap(top = 8))
        }
        if (!commentsLoading && !commentsDisabled && !commentsError && comments.isEmpty()) {
            container.addView(sheetHint(getString(R.string.player_comments_empty)), matchWrap(top = 16))
        }

        container.addView(textAction("Thêm bình luận trên YouTube") {
            onOpenCommentsOnYouTube(null)
        }, matchWrap(top = 8))

        comments.forEach { comment ->
            container.addView(createCommentRow(comment), matchWrap(top = 4))
            val replies = commentReplies[comment.id]
            val hasReplies = comment.hasReplies || comment.replyCount > 0
            if (hasReplies || !replies.isNullOrEmpty()) {
                val replyBlock = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(context.dp(42f), 0, 0, 0)
                }
                replies.orEmpty().forEach { reply ->
                    replyBlock.addView(createCommentRow(reply))
                }
                when {
                    comment.id in replyLoading -> {
                        replyBlock.addView(sheetHint("Đang tải phản hồi…"))
                    }

                    comment.id in replyError -> {
                        replyBlock.addView(textAction(getString(R.string.player_retry_comments)) {
                            onRetryReplies(comment.id)
                        })
                    }

                    comment.id in replyHasMore -> {
                        replyBlock.addView(textAction("Xem thêm phản hồi") {
                            onLoadReplies(comment.id)
                        })
                    }

                    replies.isNullOrEmpty() -> {
                        replyBlock.addView(textAction(
                            if (comment.replyCount > 0) {
                                "Xem ${comment.replyCount} câu trả lời"
                            } else {
                                "Xem câu trả lời"
                            }
                        ) { onLoadReplies(comment.id) })
                    }
                }
                container.addView(replyBlock)
            }
        }

        if (commentsHasMore && !commentsLoading) {
            container.addView(textAction(getString(R.string.player_load_more)) {
                onLoadMoreComments()
            }, matchWrap(top = 12))
        }
        if (commentsLoading && comments.isNotEmpty()) {
            container.addView(sheetHint(getString(R.string.player_comments_loading)), matchWrap(top = 12))
        }
    }

    // ------------------------------------------------------------------
    // Sheet mô tả
    // ------------------------------------------------------------------

    private fun showDescriptionSheet() {
        val video = state.currentVideo ?: return
        descriptionDialog?.dismiss()
        val sheet = BottomSheetDialog(context)
        val scroll = ScrollView(context)
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(16f), context.dp(12f), context.dp(16f), context.dp(32f))
        }
        scroll.addView(container)

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val avatar = ChannelAvatarView(context)
        header.addView(avatar, LinearLayout.LayoutParams(context.dp(40f), context.dp(40f)))
        avatar.bind(video.channelTitle, details?.channelAvatarUrl.orEmpty())

        val titles = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        titles.addView(TextView(context).apply {
            text = video.channelTitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
        })
        val views = details?.viewCount
            ?.takeIf { it > 0 }
            ?.let { "${formatCompactCount(it)} lượt xem" }
            ?: video.viewCount
        val meta = listOfNotNull(
            views.takeIf { it.isNotBlank() },
            (details?.publishedTime ?: video.publishedTime).takeIf { it.isNotBlank() },
            details?.likeCount
                ?.takeIf { it > 0 }
                ?.let { "${formatCompactCount(it)} lượt thích" }
        ).joinToString(" • ")
        if (meta.isNotBlank()) {
            titles.addView(TextView(context).apply {
                text = meta
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface_variant))
            })
        }
        header.addView(titles, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            marginStart = context.dp(12f)
        })
        header.addView(closeButton { sheet.dismiss() })
        container.addView(header)

        container.addView(divider(), matchWrap(top = 12))
        container.addView(sectionTitle(getString(R.string.player_description)), matchWrap(top = 16))
        val description = details?.description
            ?.takeIf { it.isNotBlank() }
            ?: video.description.takeIf { it.isNotBlank() }
            ?: "Không có mô tả cho video này."
        container.addView(TextView(context).apply {
            text = description
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setLineSpacing(context.dp(4f).toFloat(), 1f)
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
        }, matchWrap(top = 8))

        sheet.setContentView(scroll)
        sheet.setOnDismissListener { descriptionDialog = null }
        descriptionDialog = sheet
        sheet.show()
    }

    // ------------------------------------------------------------------
    // Sheet mix
    // ------------------------------------------------------------------

    private fun showMixSheet() {
        val mix = queue.mix ?: return
        if (mix.videos.isEmpty()) return
        mixDialog?.dismiss()
        val video = state.currentVideo
        val sheet = BottomSheetDialog(context)
        val scroll = ScrollView(context)
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(16f), context.dp(8f), context.dp(16f), context.dp(24f))
        }
        scroll.addView(container)

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cover = MixCoverView(context)
        header.addView(
            cover,
            LinearLayout.LayoutParams(context.dp(96f), context.dp(54f))
        )
        cover.bind(mix.videos.take(4))

        val titles = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(context).apply {
            text = mixDisplayTitle(mix.title, video?.title.orEmpty())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
        })
        titles.addView(TextView(context).apply {
            text = "Danh sách kết hợp • ${mix.videos.size} video"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface_variant))
        })
        header.addView(titles, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            marginStart = context.dp(12f)
        })
        header.addView(closeButton { sheet.dismiss() })
        container.addView(header)
        container.addView(divider(), matchWrap(top = 8))

        mix.videos.forEach { mixVideo ->
            val card = CompactVideoCardView(context)
            card.bind(
                video = mixVideo,
                isFavorite = favoriteIds.contains(mixVideo.id),
                isWatchLater = watchLaterIds.contains(mixVideo.id),
                progressFraction = watchProgress[mixVideo.id] ?: 0f,
                actions = VideoCardActions(
                    onClick = {
                        sheet.dismiss()
                        onSelectVideo(it)
                    },
                    onToggleFavorite = { onToggleFavorite(it) },
                    onToggleWatchLater = { onToggleWatchLater(it) },
                    onShare = { shareVideo(context, it) },
                    currentVideoId = video?.id,
                    onPlayNext = { onPlayNext(it) },
                    onAddToQueue = { onAddToQueue(it) }
                )
            )
            container.addView(card)
        }

        sheet.setContentView(scroll)
        sheet.setOnDismissListener { mixDialog = null }
        mixDialog = sheet
        sheet.show()
    }

    // ------------------------------------------------------------------
    // Sheet hàng đợi
    // ------------------------------------------------------------------

    private fun showQueueSheet() {
        if (queueDialog?.isShowing == true) return
        playerHud.setSettingsOpen(true)
        val sheet = BottomSheetDialog(context)
        val scroll = ScrollView(context)
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(16f), context.dp(8f), context.dp(16f), context.dp(24f))
        }
        scroll.addView(container)
        sheet.setContentView(scroll)
        sheet.setOnDismissListener {
            queueDialog = null
            queueSheetContainer = null
            playerHud.setSettingsOpen(false)
        }
        queueDialog = sheet
        queueSheetContainer = container
        sheet.show()
        rebuildQueueSheet()
    }

    private fun refreshQueueSheet() {
        if (queueDialog?.isShowing == true) rebuildQueueSheet()
    }

    private fun rebuildQueueSheet() {
        val container = queueSheetContainer ?: return
        if (queueDialog?.isShowing != true) return
        container.removeAllViews()

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(context).apply {
            text = "Hàng đợi"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (queue.queue.isNotEmpty()) {
            header.addView(TextView(context).apply {
                text = "${queue.queue.size} video"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface_variant))
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                marginEnd = context.dp(4f)
            })
        }
        header.addView(closeButton { queueDialog?.dismiss() })
        container.addView(header)

        state.currentVideo?.let { current ->
            container.addView(TextView(context).apply {
                text = "Đang phát · ${current.title}"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(ContextCompat.getColor(context, R.color.pure_tertiary))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, context.dp(8f), 0, context.dp(8f))
            }, matchWrap(top = 4))
        }

        if (queue.queue.isEmpty()) {
            container.addView(sheetHint(
                "Hàng đợi trống. Thêm video bằng “Phát tiếp theo” hoặc “Thêm vào hàng đợi”."
            ), matchWrap(top = 16))
            return
        }

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actions.addView(textAction("Xáo trộn") { onShuffleQueue() },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        actions.addView(textAction("Xoá tất cả") { onClearQueue() })
        container.addView(actions, matchWrap(top = 4))
        container.addView(divider(), matchWrap(top = 4))

        queue.queue.forEachIndexed { index, video ->
            container.addView(createQueueRow(video, index), matchWrap(top = 4))
        }
    }

    private fun createQueueRow(video: VideoItem, index: Int): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dp(56f)
            isClickable = true
            setOnClickListener { onPlayQueueItem(index) }
        }
        row.addView(TextView(context).apply {
            text = (index + 1).toString()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface_variant))
        }, LinearLayout.LayoutParams(context.dp(24f), WRAP_CONTENT))

        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(context).apply {
            text = video.title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (video.channelTitle.isNotBlank()) {
            texts.addView(TextView(context).apply {
                text = video.channelTitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface_variant))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        row.addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
            marginStart = context.dp(8f)
            marginEnd = context.dp(4f)
        })

        if (index > 0) {
            row.addView(iconAction(R.drawable.ic_arrow_upward, "Đưa lên") {
                onMoveQueueItem(index, index - 1)
            })
        }
        if (index < queue.queue.lastIndex) {
            row.addView(iconAction(R.drawable.ic_arrow_downward, "Đưa xuống") {
                onMoveQueueItem(index, index + 1)
            })
        }
        row.addView(iconAction(R.drawable.ic_close, "Xoá khỏi hàng đợi") {
            onRemoveQueueItem(index)
        })
        return row
    }

    private fun iconAction(icon: Int, description: String, onClick: () -> Unit): ImageView {
        return ImageView(context).apply {
            setImageResource(icon)
            contentDescription = description
            ImageViewCompat.setImageTintList(
                this,
                ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.pure_on_surface_variant)
                )
            )
            setPadding(context.dp(10f), context.dp(10f), context.dp(10f), context.dp(10f))
            isClickable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(context.dp(40f), context.dp(40f))
        }
    }

    // ------------------------------------------------------------------
    // Sheet cài đặt trình phát
    // ------------------------------------------------------------------

    private fun showPlayerSettings() {
        if (settingsDialog?.isShowing == true) return
        playerHud.setSettingsOpen(true)
        val sheet = BottomSheetDialog(context)
        val scroll = ScrollView(context)
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(20f), context.dp(8f), context.dp(20f), context.dp(24f))
        }
        scroll.addView(container)
        sheet.setContentView(scroll)
        sheet.setOnDismissListener {
            settingsDialog = null
            settingsSheetContainer = null
            playerHud.setSettingsOpen(false)
        }
        settingsDialog = sheet
        settingsSheetContainer = container
        rebuildSettingsSheet()
        settingsSignature = computeSettingsSignature()
        sheet.show()
    }

    private fun refreshSettingsSheet() {
        if (settingsDialog?.isShowing != true) return
        val signature = computeSettingsSignature()
        if (signature == settingsSignature) return
        settingsSignature = signature
        rebuildSettingsSheet()
    }

    private fun computeSettingsSignature(): String = listOf(
        state.selectedQuality,
        state.playbackSpeed,
        state.playbackPitch,
        state.captionsEnabled,
        state.isSkipSilenceEnabled,
        playerHud.currentVideoHeight?.toString().orEmpty(),
        playerHud.currentCaptionLanguage,
        playerHud.captionOptions.joinToString { it.languageTag }
    ).joinToString("|")

    private fun rebuildSettingsSheet() {
        val container = settingsSheetContainer ?: return
        container.removeAllViews()

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(context).apply {
            text = getString(R.string.player_settings)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        header.addView(closeButton { settingsDialog?.dismiss() })
        container.addView(header)

        val qualityLabel = if (state.qualityPreferenceHeight <= 0 &&
            state.selectedQuality == "Tự động"
        ) {
            val height = playerHud.currentVideoHeight
            if (height != null) "Tự động · ${height}p" else "Tự động"
        } else {
            state.selectedQuality
        }
        container.addView(settingRow(getString(R.string.player_quality), qualityLabel) {
            showQualityDialog()
        })
        container.addView(settingRow(getString(R.string.player_speed), "${formatSpeed(state.playbackSpeed)}x") {
            showSpeedDialog()
        })
        container.addView(settingRow(getString(R.string.player_pitch), "${formatSpeed(state.playbackPitch)}x") {
            showPitchDialog()
        })
        container.addView(settingRow(getString(R.string.player_captions), captionValue()) {
            showCaptionDialog()
        })

        val skipRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(4f), context.dp(4f), context.dp(4f), context.dp(4f))
            minimumHeight = context.dp(52f)
        }
        skipRow.addView(TextView(context).apply {
            text = getString(R.string.player_skip_silence)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val skipSwitch = SwitchCompat(context).apply {
            isChecked = state.isSkipSilenceEnabled
            setOnCheckedChangeListener { _, _ -> onToggleSkipSilence() }
        }
        skipRow.addView(skipSwitch)
        container.addView(skipRow)

        container.addView(settingRow(
            getString(R.string.player_reset_params),
            null
        ) {
            onResetPlaybackParameters()
        })
    }

    private fun captionValue(): String {
        val tracks = playerHud.captionOptions
        return when {
            tracks.isEmpty() -> getString(R.string.player_no_captions)
            !state.captionsEnabled -> getString(R.string.player_off)
            else -> tracks.firstOrNull {
                it.languageTag == playerHud.currentCaptionLanguage
            }?.label ?: getString(R.string.player_off)
        }
    }

    private fun showQualityDialog() {
        // Chỉ hiện mức có thật trong video hiện tại, cộng thêm mức người dùng đã
        // chọn (có thể cao hơn video này) để hộp thoại vẫn đánh dấu đúng lựa chọn.
        val heights = (state.availableQualities + state.qualityPreferenceHeight)
            .filter { it > 0 }
            .distinct()
            .sortedDescending()
        val autoLabel = if (state.selectedQuality.startsWith("Tự động · ")) {
            state.selectedQuality
        } else {
            getString(R.string.player_auto)
        }
        val options = buildList {
            add(autoLabel to (null as Int?))
            heights.forEach { add("${it}p" to it) }
        }
        val selected = if (state.qualityPreferenceHeight <= 0) {
            0
        } else {
            options.indexOfFirst { it.second == state.qualityPreferenceHeight }
                .let { if (it >= 0) it else 0 }
        }
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.player_quality)
            .setSingleChoiceItems(
                options.map { it.first }.toTypedArray(),
                selected
            ) { dialog, which ->
                onSetQuality(options[which].second)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.player_close, null)
        if (state.isDataSaverEnabled && state.isMeteredNetwork &&
            state.qualityPreferenceHeight <= 0
        ) {
            builder.setMessage("Data Saver đang giới hạn chất lượng khi dùng dữ liệu di động.")
        }
        builder.show()
    }

    private fun showSpeedDialog() {
        val speeds = listOf(
            0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f,
            2.0f, 2.25f, 2.5f, 2.75f, 3.0f
        )
        showFloatChoiceDialog(
            title = getString(R.string.player_speed),
            values = speeds,
            selected = state.playbackSpeed,
            onSelect = onSetPlaybackSpeed
        )
    }

    private fun showPitchDialog() {
        val pitches = listOf(0.85f, 0.9f, 0.95f, 1.0f, 1.05f, 1.1f, 1.15f)
        showFloatChoiceDialog(
            title = getString(R.string.player_pitch),
            values = pitches,
            selected = state.playbackPitch,
            onSelect = onSetPlaybackPitch
        )
    }

    private fun showFloatChoiceDialog(
        title: String,
        values: List<Float>,
        selected: Float,
        onSelect: (Float) -> Unit
    ) {
        val labels = values.map { "${formatSpeed(it)}x" }
        val selectedIndex = values.indexOfFirst { it == selected }.coerceAtLeast(0)
        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), selectedIndex) { dialog, which ->
                onSelect(values[which])
                dialog.dismiss()
            }
            .setNegativeButton(R.string.player_close, null)
            .show()
    }

    private fun showCaptionDialog() {
        val tracks = playerHud.captionOptions
        if (tracks.isEmpty()) {
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.player_captions)
                .setMessage(R.string.player_no_captions)
                .setPositiveButton(R.string.player_close, null)
                .show()
            return
        }
        val options = buildList {
            add(getString(R.string.player_off) to (null as String?))
            tracks.forEach { add(it.label to it.languageTag) }
        }
        val activeLanguage = playerHud.currentCaptionLanguage
            .ifBlank { state.captionLanguageTag }
        val selected = if (!state.captionsEnabled) {
            0
        } else {
            options.indexOfFirst { it.second == activeLanguage }.coerceAtLeast(0)
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.player_captions)
            .setSingleChoiceItems(
                options.map { it.first }.toTypedArray(),
                selected
            ) { dialog, which ->
                val tag = options[which].second
                if (tag == null) {
                    if (state.captionsEnabled) onToggleCaptions()
                } else {
                    onSelectCaptionLanguage(tag)
                }
                dialog.dismiss()
            }
            .setNegativeButton(R.string.player_close, null)
            .show()
    }

    // ------------------------------------------------------------------
    // Tiện ích dựng view
    // ------------------------------------------------------------------

    private fun settingRow(title: String, value: String?, onClick: () -> Unit): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(4f), context.dp(4f), context.dp(4f), context.dp(4f))
            minimumHeight = context.dp(52f)
            isClickable = true
            setOnClickListener { onClick() }
        }
        row.addView(TextView(context).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (!value.isNullOrBlank()) {
            row.addView(TextView(context).apply {
                text = value
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface_variant))
            })
        }
        row.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_chevron_right)
            ImageViewCompat.setImageTintList(
                this,
                ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.pure_on_surface_variant)
                )
            )
        }, LinearLayout.LayoutParams(context.dp(20f), context.dp(20f)).apply {
            marginStart = context.dp(8f)
        })
        return row
    }

    private fun closeButton(onClick: (() -> Unit)? = null): View {
        return ImageView(context).apply {
            setImageResource(R.drawable.ic_close)
            ImageViewCompat.setImageTintList(
                this,
                ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.pure_on_surface_variant)
                )
            )
            setPadding(context.dp(10f), context.dp(10f), context.dp(10f), context.dp(10f))
            isClickable = true
            setOnClickListener {
                if (onClick != null) onClick()
                else commentsDialog?.dismiss()
            }
        }
    }

    private fun textAction(text: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.pure_tertiary))
            setPadding(0, context.dp(8f), 0, context.dp(8f))
            isClickable = true
            setOnClickListener { onClick() }
        }
    }

    private fun sheetHint(text: String): TextView {
        return TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface_variant))
            setPadding(0, context.dp(8f), 0, context.dp(8f))
        }
    }

    private fun sectionTitle(text: String): TextView {
        return TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.pure_on_surface))
        }
    }

    private fun divider(): View {
        return View(context).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.pure_outline_variant))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                context.dp(1f)
            )
        }
    }

    private fun matchWrap(top: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = context.dp(top.toFloat())
        }

    private fun getString(id: Int): String = context.getString(id)

    private fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    private fun formatSpeed(speed: Float): String =
        if (speed == speed.toInt().toFloat()) {
            speed.toInt().toString()
        } else {
            speed.toString()
        }

    private companion object {
        const val WRAP_CONTENT = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
