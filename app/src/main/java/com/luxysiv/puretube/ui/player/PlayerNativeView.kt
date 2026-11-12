@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.luxysiv.puretube.ui.player

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.ImageViewCompat
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.media3.common.Player
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.CommentItem
import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.data.model.PlaybackPlan
import com.luxysiv.puretube.data.model.VideoDetails
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.model.formatCompactCount
import com.luxysiv.puretube.error.AppError
import com.luxysiv.puretube.player.AutoPlayMode
import com.luxysiv.puretube.player.PlaybackFailure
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
import com.luxysiv.puretube.util.Formatters
import com.luxysiv.puretube.util.userMessage
import kotlin.math.abs
import kotlin.math.sqrt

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
) : CoordinatorLayout(context, attrs, defStyleAttr) {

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
    var onSelectVideo: (VideoItem) -> Unit = {}
    var onToggleBackgroundPlay: () -> Unit = {}
    var onShowSleepTimer: () -> Unit = {}
    var onSetSleepTimer: (Int) -> Unit = {}
    var onLoadMoreComments: () -> Unit = {}
    var onRetryComments: () -> Unit = {}
    var onLoadReplies: (String) -> Unit = {}
    var onRetryReplies: (String) -> Unit = {}
    var onOpenCommentsOnYouTube: (String?) -> Unit = {}
    /** Tỉ lệ video đổi: Activity cần cập nhật lại tham số PiP. */
    var onPipParamsInvalidated: () -> Unit = {}

    /**
     * Vị trí khung video mini player trên màn hình. Trả về null để dùng vị trí
     * ước lượng (mở trình phát từ deep link, trang nền chưa có mini player...).
     */
    var minimizeTargetProvider: (() -> Rect?)? = null

    /**
     * Ảnh chụp trang phía sau, dùng làm nền khi thu nhỏ. Trả về null nếu trình
     * phát được mở trực tiếp (deep link) và không có trang nền.
     */
    var minimizeBackdropProvider: (() -> Bitmap?)? = null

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
    private var playbackFailure: PlaybackFailure? = null

    private var comments: List<CommentItem> = emptyList()
    private var commentsLoading = false
    private var commentsHasMore = false
    private var commentsTotal = 0
    private var commentsDisabled = false
    private var commentsError: AppError? = null
    private var commentReplies: Map<String, List<CommentItem>> = emptyMap()
    private var replyLoading: Set<String> = emptySet()
    private var replyHasMore: Set<String> = emptySet()
    private var replyError: Map<String, AppError> = emptyMap()

    private var favoriteIds: Set<String> = emptySet()
    private var watchLaterIds: Set<String> = emptySet()
    private var watchProgress: Map<String, Float> = emptyMap()

    private var fullscreen = false
    private var inPip = false
    private var twoColumn = false

    /** Tiến độ hiệu ứng thu nhỏ 0..1 và bản ghi vị trí gốc của khung video. */
    private var minimizeProgress = 0f
    private var minimizeSpring: SpringAnimation? = null

    /**
     * Trạng thái duy nhất của hiệu ứng thu nhỏ/mở rộng. Mọi lối vào (chevron,
     * Back, kéo xuống, mở từ mini player) đều đi qua cùng một máy trạng thái
     * này, nên không thể có hai animation chồng nhau hoặc hai nhánh xử lý khác
     * nhau.
     */
    private var minimizeState = MinimizeState.IDLE

    private enum class MinimizeState {
        /** Trang đang hiển thị đầy đủ, không có hiệu ứng nào chạy. */
        IDLE,
        /** Ngón tay đang kéo trang xuống. */
        DRAGGING,
        /** Spring đang chạy về mini player. */
        MINIMIZING,
        /** Spring đang chạy từ mini player về trang đầy đủ. */
        EXPANDING
    }

    /**
     * Thuộc tính tiến trình cho [SpringAnimation]: giúp animation nối tiếp
     * vận tốc ngón tay và giảm tốc tự nhiên thay vì đường cong cố định.
     */
    private val minimizeProgressProperty =
        object : FloatPropertyCompat<PlayerNativeView>("minimizeProgress") {
            override fun getValue(view: PlayerNativeView): Float = view.minimizeProgress

            override fun setValue(view: PlayerNativeView, value: Float) {
                view.setMinimizeProgress(value)
            }
        }
    private var minimizeBaseCaptured = false
    private var minimizeBaseLeft = 0
    private var minimizeBaseTop = 0
    private var minimizeBaseWidth = 0
    private var minimizeBaseHeight = 0
    private var minimizeScreenWidth = 0
    private var minimizeScreenHeight = 0
    private var minimizeTargetCache: RectF? = null
    private var minimizeCornerRadiusLocal = 0f
    private val minimizeOutlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            if (minimizeCornerRadiusLocal <= 0f) {
                outline.setRect(0, 0, view.width, view.height)
            } else {
                outline.setRoundRect(
                    0,
                    0,
                    view.width,
                    view.height,
                    minimizeCornerRadiusLocal
                )
            }
        }
    }
    private val minimizeCornerRadiusPx = context.dp(MINIMIZE_CORNER_DP).toFloat()
    /** Ngưỡng lệch bán kính (px) mới dựng lại outline, tránh làm mỗi frame. */
    private val minimizeCornerStepPx = context.dp(1.5f).toFloat()
    /** Giá trị đích đã chốt, tránh tính lại mỗi frame. */
    private var minimizeTargetScale = 1f
    private var minimizeTargetX = 0f
    private var minimizeTargetY = 0f
    private var minimizeTargetReady = false
    private var minimizeBackdrop: Bitmap? = null

    /**
     * Trang xem (video + thông tin) được scale/translate như một khối, còn
     * [clipHost] cắt khung nhìn thu dần về đúng khung mini player.
     */
    private lateinit var pageRoot: FrameLayout
    private lateinit var clipHost: MinimizeClipLayout
    private lateinit var activityRoot: ViewGroup
    private var activityRootBackground: Drawable? = null

    /** Nền ảnh chụp trang phía sau; chỉ hiện trong lúc thu nhỏ. */
    private val minimizeBackdropView = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        visibility = View.GONE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Chữ ký nội dung dưới trình phát, tránh dựng lại khi dữ liệu không đổi. */
    private var detailsSignature: DetailsSignature? = null
    private var settingsSignature: String? = null
    private var boundAvatarKey: String? = null
    private var windowInsets: WindowInsetsCompat? = null
    /** Inset trên của thanh trạng thái; dùng để đẩy vùng video xuống dưới nó. */
    private var topInset = 0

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
    private var commentsAdapter: CommentSheetAdapter? = null
    private var settingsDialog: BottomSheetDialog? = null
    private var settingsSheetContainer: LinearLayout? = null
    private var mixDialog: BottomSheetDialog? = null
    private var mixSheetContainer: LinearLayout? = null
    private var mixSheetVideoId: String? = null
    private var descriptionDialog: BottomSheetDialog? = null

    init {
        LayoutInflater.from(context).inflate(R.layout.activity_player, this, true)
        pageRoot = findViewById(R.id.player_page_root)
        clipHost = findViewById(R.id.player_clip_host)
        activityRoot = findViewById(R.id.player_activity_root)
        activityRootBackground = activityRoot.background
        videoContainer = findViewById(R.id.player_video_container)
        detailsScroll = findViewById(R.id.player_details_scroll)
        detailsContainer = findViewById(R.id.player_details_container)
        // Ảnh chụp trang phía sau nằm dưới cả khung cắt của trang xem: khi
        // trang thu nhỏ, phần lộ ra ngoài chính là trang phía sau.
        activityRoot.addView(
            minimizeBackdropView,
            0,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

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
        playerHud.onMinimize = { minimize() }
        playerHud.onMinimizeBegin = { beginMinimizeDrag() }
        playerHud.onMinimizeProgress = { updateMinimizeDrag(it) }
        playerHud.onMinimizeEnd = { commit, velocity ->
            endMinimizeDrag(commit, velocity)
        }
        playerHud.onEnterPiP = { onEnterPiP() }
        playerHud.onPrevious = { onPrevious() }
        playerHud.onNext = { onNext() }
        playerHud.onRetry = { onRetry() }
        playerHud.onSetAutoPlayMode = { onSetAutoPlayMode(it) }
        playerHud.onToggleCaptions = { onToggleCaptions() }

        playerHud.onTracksChanged = { refreshSettingsSheet() }
        playerHud.onVideoAspectRatioChanged = { onPipParamsInvalidated() }
        playerHud.onOpenSettings = { showPlayerSettings() }
        playerHud.onOpenMix = { showMixSheet() }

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
        failure: PlaybackFailure?
    ) {
        this.state = state
        this.position = position
        this.plan = plan
        this.playbackFailure = failure
        renderPlayer()
        renderDetails()
        // Video tự chuyển khi sheet mix đang mở: cập nhật dòng "Đang phát".
        refreshMixSheet()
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
    }

    fun updateDetails(details: VideoDetails?) {
        this.details = details
        renderDetails()
    }

    fun updateComments(state: CommentsUiState) {
        this.comments = state.comments
        this.commentsLoading = state.loading
        this.commentsHasMore = state.hasMore
        this.commentsTotal = state.total
        this.commentsDisabled = state.disabled
        this.commentsError = state.error
        this.commentReplies = state.replies
        this.replyLoading = state.replyLoading
        this.replyHasMore = state.replyHasMore
        this.replyError = state.replyError
        renderCommentsPreview()
        commentsAdapter?.submit(buildCommentSheetItems())
    }

    /** Tỉ lệ khung hình thật của video, dùng cho PiP; null khi chưa biết. */
    val videoAspectRatio: Float?
        get() = playerHud.videoAspectRatio

    /** Đóng mọi sheet trước khi vào PiP để không còn dialog treo trên màn hình. */
    fun dismissSheets() {
        commentsDialog?.dismiss()
        settingsDialog?.dismiss()
        mixDialog?.dismiss()
        descriptionDialog?.dismiss()
    }

    fun onResume() = playerHud.onResume()

    fun release() {
        minimizeSpring?.cancel()
        minimizeSpring = null
        minimizeState = MinimizeState.IDLE
        clipHost.clearClipRect()
        minimizeBackdropView.setImageDrawable(null)
        // Ảnh nền do provider tạo riêng cho trang này nên an toàn để giải phóng.
        minimizeBackdrop?.recycle()
        minimizeBackdrop = null
        playerHud.release()
        dismissSheets()
    }

    fun setPipMode(inPip: Boolean) {
        this.inPip = inPip
        playerHud.setPipMode(inPip)
        updateLayoutMetrics()
        windowInsets?.let { applyWindowInsets(it) }
    }

    // ------------------------------------------------------------------
    // Thu nhỏ / mở rộng trang xem (một cơ chế duy nhất)
    // ------------------------------------------------------------------

    /**
     * Thu nhỏ trang xem về đúng khung mini player.
     *
     * Đây là lối vào duy nhất cho nút chevron và phím/vuốt Back. Thao tác kéo
     * xuống dùng [beginMinimizeDrag]/[updateMinimizeDrag]/[endMinimizeDrag]
     * nhưng chạy trên đúng cùng phép biến đổi, nên cả ba lối vào chỉ khác nhau
     * ở chỗ tiến trình do ngón tay hay do spring cung cấp.
     */
    fun minimize() {
        when (minimizeState) {
            // Đang chạy về mini player: bỏ qua để không chồng animation.
            MinimizeState.MINIMIZING -> return
            // Đang mở rộng dở: huỷ rồi thu nhỏ tiếp từ đúng vị trí hiện tại.
            MinimizeState.EXPANDING, MinimizeState.DRAGGING -> cancelMinimizeAnimation()
            MinimizeState.IDLE -> Unit
        }
        beginMinimize()
        if (!minimizeBaseCaptured) {
            // Chưa đo được khung hình (Activity quá nhỏ/đang bị huỷ): đóng
            // luôn thay vì để trang kẹt ở trạng thái nửa vời.
            onClose()
            return
        }
        minimizeState = MinimizeState.MINIMIZING
        animateMinimizeTo(1f, 0f) { onClose() }
    }

    /** Người dùng bắt đầu kéo trang xuống. */
    fun beginMinimizeDrag() {
        if (minimizeState == MinimizeState.MINIMIZING) return
        cancelMinimizeAnimation()
        beginMinimize()
        if (!minimizeBaseCaptured) return
        minimizeState = MinimizeState.DRAGGING
        // Giữ nguyên tiến trình hiện tại nếu vừa huỷ một animation mở rộng;
        // frame kế tiếp của ngón tay sẽ cập nhật lại ngay.
    }

    /** Cập nhật khung hình theo ngón tay (0..1). */
    fun updateMinimizeDrag(progress: Float) {
        if (minimizeState != MinimizeState.DRAGGING) return
        setMinimizeProgress(progress)
    }

    /** Thả tay: chốt thu nhỏ hoặc trả trang về trạng thái đầy đủ. */
    fun endMinimizeDrag(commit: Boolean, velocity: Float) {
        if (minimizeState != MinimizeState.DRAGGING) return
        if (commit) {
            minimizeState = MinimizeState.MINIMIZING
            animateMinimizeTo(1f, velocity) { onClose() }
        } else {
            minimizeState = MinimizeState.EXPANDING
            animateMinimizeTo(0f, velocity, ::resetMinimizeTransform)
        }
    }

    /**
     * Mở trang từ mini player: chạy đúng phép biến đổi của [minimize] theo
     * chiều ngược lại, bằng cùng spring và cùng đích. Không có animation riêng
     * cho thao tác mở.
     *
     * Chỉ gọi khi trang được mở từ mini player (xem
     * [com.luxysiv.puretube.ui.player.PlayerActivity.EXTRA_EXPAND_FROM_MINI_PLAYER]).
     */
    fun expandFromMiniPlayer() {
        if (minimizeState != MinimizeState.IDLE || minimizeProgress > 0f) return
        if (width > 0 && height > 0 && videoContainer.width > 0) {
            startExpand()
        } else {
            // Activity vừa tạo: chờ layout xong mới biết kích thước thật của
            // trang và khung video.
            viewTreeObserver.addOnPreDrawListener(
                object : ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        viewTreeObserver.removeOnPreDrawListener(this)
                        if (minimizeState == MinimizeState.IDLE &&
                            width > 0 && height > 0 && videoContainer.width > 0
                        ) {
                            startExpand()
                        }
                        return true
                    }
                }
            )
        }
    }

    private fun startExpand() {
        beginMinimize()
        if (!minimizeBaseCaptured) return
        // Vẽ đúng một frame ở khung mini player rồi mới chạy spring về trang
        // đầy đủ, tránh nháy trang đầy đủ trước khi thu về đích.
        minimizeState = MinimizeState.EXPANDING
        setMinimizeProgress(1f)
        postOnAnimation {
            if (minimizeState == MinimizeState.EXPANDING) {
                animateMinimizeTo(0f, 0f, ::resetMinimizeTransform)
            }
        }
    }

    /**
     * Chụp sẵn trang phía sau để làm nền cho hiệu ứng thu nhỏ. Trang xem là
     * một Activity đục, nên nếu chỉ fade nội dung thì nền trắng của cửa sổ sẽ
     * lộ ra. Ảnh chụp được lấy lúc mở trình phát (trang phía sau còn nguyên bố
     * cục) thay vì lúc bắt đầu vuốt, để không thêm một cú giật vào cử chỉ.
     */
    fun prepareMinimizeBackdrop(refresh: Boolean = false) {
        // Không thay ảnh nền khi hiệu ứng đang chạy: ImageView có thể đang vẽ
        // đúng bitmap cũ.
        if (minimizeState != MinimizeState.IDLE) return
        if (!refresh && minimizeBackdrop != null) return
        val old = minimizeBackdrop
        val next = minimizeBackdropProvider?.invoke()
        if (next === old) return
        minimizeBackdrop = next
        minimizeBackdropView.setImageDrawable(null)
        // Giải phóng ảnh cũ sau khi ImageView đã buông nó ra.
        old?.recycle()
    }

    private fun beginMinimize() {
        cancelMinimizeAnimation()
        // Áp dụng cho mọi lối vào: hiệu ứng chỉ còn khung hình.
        playerHud.hideControlsForMinimize()
        if (!minimizeBaseCaptured) captureMinimizeBase()
        if (!minimizeBaseCaptured) return
        minimizeTargetCache = resolveMinimizeTarget()
        cacheMinimizeTarget()
        // Cho HUD biết quãng đường thật của khung hình tới mini player để cử
        // chỉ kéo đi đúng 1:1 với ngón tay, không lao nhanh gấp nhiều lần.
        val target = minimizeTargetCache
        if (target != null) {
            playerHud.minimizeDragDistancePx =
                (target.top - minimizeBaseTop).coerceAtLeast(context.dp(160f).toFloat())
        }
        // Bo góc giống mini player trong suốt hiệu ứng.
        setMinimizeCorners(true)
        // Nền tối để vùng quanh trang không lộ màu trắng của cửa sổ khi
        // không có ảnh chụp trang phía sau (mở bằng deep link).
        activityRoot.setBackgroundColor(Color.BLACK)
        // Ảnh chụp trang phía sau hiện ngay từ đầu: ở tiến trình 0 nó bị cả
        // trang xem che kín, nên không cần tăng alpha từng frame.
        val backdrop = minimizeBackdrop
        if (backdrop != null) {
            minimizeBackdropView.setImageBitmap(backdrop)
            minimizeBackdropView.alpha = 1f
            minimizeBackdropView.visibility = View.VISIBLE
        } else {
            minimizeBackdropView.visibility = View.GONE
        }
        detailsScroll.alpha = 1f
    }

    private fun cancelMinimizeAnimation() {
        minimizeSpring?.cancel()
        minimizeSpring = null
        minimizeState = MinimizeState.IDLE
    }

    /** Chốt sẵn các giá trị đích để mỗi frame chỉ còn phép nội suy. */
    private fun cacheMinimizeTarget() {
        minimizeTargetReady = false
        val target = minimizeTargetCache ?: return
        if (!minimizeBaseCaptured) return
        minimizeTargetScale = (target.width() / minimizeBaseWidth).coerceIn(0.02f, 1f)
        // Dịch cả trang sao cho khung video rơi đúng vào khung mini player.
        minimizeTargetX = target.left - minimizeBaseLeft * minimizeTargetScale
        minimizeTargetY = target.top - minimizeBaseTop * minimizeTargetScale
        minimizeTargetReady = true
    }

    private fun captureMinimizeBase() {
        pageRoot.translationX = 0f
        pageRoot.translationY = 0f
        pageRoot.scaleX = 1f
        pageRoot.scaleY = 1f
        pageRoot.pivotX = 0f
        pageRoot.pivotY = 0f
        clipHost.clearClipRect()
        // Khung video nằm trực tiếp trong pageRoot nên left/top đã là toạ độ
        // tương đối của cả trang.
        minimizeBaseLeft = videoContainer.left
        minimizeBaseTop = videoContainer.top
        minimizeBaseWidth = videoContainer.width
        minimizeBaseHeight = videoContainer.height
        minimizeScreenWidth = pageRoot.width
        minimizeScreenHeight = pageRoot.height
        minimizeBaseCaptured = minimizeBaseWidth > 0 && minimizeBaseHeight > 0 &&
            minimizeScreenWidth > 0 && minimizeScreenHeight > 0
    }

    private fun setMinimizeProgress(progress: Float) {
        if (!minimizeBaseCaptured) captureMinimizeBase()
        if (!minimizeBaseCaptured) return
        val fraction = progress.coerceIn(0f, 1f)
        minimizeProgress = fraction
        if (!minimizeTargetReady) {
            if (minimizeTargetCache == null) minimizeTargetCache = resolveMinimizeTarget()
            cacheMinimizeTarget()
        }
        // Cả trang xem di chuyển + thu nhỏ như một khối duy nhất.
        val translationX = minimizeTargetX * fraction
        val translationY = minimizeTargetY * fraction
        val scale = 1f + (minimizeTargetScale - 1f) * fraction
        pageRoot.translationX = translationX
        pageRoot.translationY = translationY
        pageRoot.scaleX = scale
        pageRoot.scaleY = scale
        // Bo góc to dần theo tiến trình: bán kính nhìn thấy là
        // minimizeCornerRadiusPx * fraction, nên frame cuối trùng đúng bán
        // kính 8dp của mini player và không bị "bật" góc khi bàn giao.
        // Chỉ gọi invalidateOutline khi bán kính lệch đủ nhiều — dựng lại clip
        // mỗi frame chính là thứ làm hiệu ứng bị giật trước đây.
        val cornerLocal = minimizeCornerRadiusPx * fraction / scale
        if (abs(cornerLocal - minimizeCornerRadiusLocal) > minimizeCornerStepPx) {
            minimizeCornerRadiusLocal = cornerLocal
            videoContainer.invalidateOutline()
        }
        // Khung nhìn thu dần về đúng khung mini player: phần thông tin bên
        // dưới video bị cắt mất dần, lộ ra trang phía sau. Cắt bằng rect nên
        // không phải fade cả ScrollView hay blend một bitmap toàn màn hình.
        val target = minimizeTargetCache
        if (fraction <= 0f || target == null) {
            clipHost.clearClipRect()
        } else {
            // Khung nhìn là giao của "cửa sổ đang thu về mini player" với biên
            // thật của trang đã scale. Kẹp cả bốn mép để cửa sổ không bao giờ
            // vượt ra ngoài trang (sẽ lộ ảnh nền thành một khe sáng), trong
            // khi vẫn cắt dần phần thông tin bên dưới video.
            val pageLeft = translationX
            val pageTop = translationY
            val pageRight = minimizeScreenWidth * scale + translationX
            val pageBottom = minimizeScreenHeight * scale + translationY
            val windowLeft = target.left * fraction
            val windowTop = target.top * fraction
            val windowRight =
                minimizeScreenWidth + (target.right - minimizeScreenWidth) * fraction
            val windowBottom =
                minimizeScreenHeight + (target.bottom - minimizeScreenHeight) * fraction
            clipHost.setClipRect(
                windowLeft.coerceAtLeast(pageLeft),
                windowTop.coerceAtLeast(pageTop),
                windowRight.coerceAtMost(pageRight),
                windowBottom.coerceAtMost(pageBottom)
            )
        }
        // Không tắt nền/bo góc khi fraction == 0 ở đây. SpringAnimation luôn
        // phát lại đúng giá trị bắt đầu ở frame đầu tiên (xem
        // DynamicAnimation.doAnimationFrame), nên lần thu nhỏ bằng Back/chevron
        // sẽ gọi setMinimizeProgress(0f) một lần trước khi tiến trình tăng.
        // Nếu tắt ở đây, nền ảnh chụp biến mất và cửa sổ đen lộ ra suốt hiệu
        // ứng, còn khung hình mất bo góc. Việc dọn dẹp chỉ thuộc về
        // resetMinimizeTransform() (khi huỷ/trả về trang đầy đủ).
    }

    /**
     * Chạy nốt phần còn lại bằng spring animation của AndroidX DynamicAnimation.
     *
     * [startVelocity] là vận tốc tiến trình (1/s) lúc thả tay. Nhờ nối tiếp
     * đúng vận tốc này, khung hình không bị khựng lại rồi mới chạy tiếp như
     * kiểu ValueAnimator với đường cong cố định trước đây.
     */
    private fun animateMinimizeTo(
        target: Float,
        startVelocity: Float,
        onEnd: () -> Unit
    ) {
        minimizeSpring?.cancel()
        val distance = target - minimizeProgress
        // Đã nằm đúng đích (hoặc đã bị kẹp ở biên) mà vận tốc còn đẩy ra
        // ngoài dải 0..1 thì kết thúc luôn. Nếu vẫn chạy spring, giá trị sẽ
        // vượt biên, bị kẹp hình nên khung hình đứng yên một lúc rồi mới đóng
        // — đúng kiểu "khựng" ở cuối thao tác.
        val atTarget = abs(distance) < 0.001f
        val pushedOut = (target <= 0f && startVelocity <= 0f) ||
            (target >= 1f && startVelocity >= 0f)
        if (atTarget && (pushedOut || abs(startVelocity) < 0.001f)) {
            setMinimizeProgress(target)
            onEnd()
            return
        }
        // Giới hạn vận tốc mở màn theo quãng đường còn lại để spring không
        // lao quá đích (bị kẹp hình) rồi phải chờ nó quay lại.
        val omega = sqrt(MINIMIZE_SPRING_STIFFNESS)
        val velocity = startVelocity.coerceIn(
            -omega * abs(distance),
            omega * abs(distance)
        )
        val animation = SpringAnimation(this, minimizeProgressProperty, target)
        // Dùng lời gọi hàm tường minh: các setter của SpringForce trả về
        // chính nó (fluent) nên không phải lúc nào cũng dùng được cú pháp
        // thuộc tính của Kotlin.
        animation.setSpring(
            SpringForce(target)
                .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY)
                .setStiffness(MINIMIZE_SPRING_STIFFNESS)
        )
        // Tiến trình chỉ có 0..1 nên ngưỡng "đủ nhỏ để dừng" phải rất bé;
        // mặc định của DynamicAnimation là 1px sẽ khiến spring dừng ngay.
        animation.setMinimumVisibleChange(0.001f)
        animation.setStartValue(minimizeProgress)
        animation.setStartVelocity(velocity)
        animation.addEndListener { ended, canceled, _, _ ->
            if (ended === minimizeSpring) minimizeSpring = null
            // Huỷ (do thao tác mới) không kích hoạt onEnd, tránh đóng
            // trang xem ngoài ý muốn.
            if (!canceled) {
                // Chốt đúng đích để khung hình không lệch vài phần nghìn.
                setMinimizeProgress(target)
                // Vẽ xong frame cuối (khung hình đã nằm đúng chỗ mini
                // player) rồi mới đóng trang, tránh cửa sổ biến mất trước
                // khi kịp vẽ.
                postOnAnimation {
                    if (minimizeSpring == null) onEnd()
                }
            }
        }
        minimizeSpring = animation
        animation.start()
    }

    private fun resetMinimizeTransform() {
        minimizeProgress = 0f
        minimizeTargetCache = null
        minimizeTargetReady = false
        minimizeState = MinimizeState.IDLE
        // Huỷ giữa đường (thả tay chưa đủ xa hoặc huỷ cử chỉ Back) thì trả
        // điều khiển về như trước khi bắt đầu thu nhỏ.
        playerHud.showControlsAfterMinimizeCancel()
        pageRoot.translationX = 0f
        pageRoot.translationY = 0f
        pageRoot.scaleX = 1f
        pageRoot.scaleY = 1f
        clipHost.clearClipRect()
        detailsScroll.alpha = 1f
        minimizeBackdropView.visibility = View.GONE
        minimizeBackdropView.alpha = 1f
        setMinimizeCorners(false)
        activityRoot.background = activityRootBackground
        minimizeBaseCaptured = false
    }

    /** Bo góc khung hình trong lúc thu nhỏ để khớp thẻ mini player. */
    private fun setMinimizeCorners(enabled: Boolean) {
        if (enabled) {
            // Bắt đầu từ góc vuông; bán kính tăng dần theo tiến trình kéo.
            minimizeCornerRadiusLocal = 0f
            videoContainer.outlineProvider = minimizeOutlineProvider
            videoContainer.clipToOutline = true
            videoContainer.invalidateOutline()
        } else {
            minimizeCornerRadiusLocal = 0f
            videoContainer.clipToOutline = false
            videoContainer.outlineProvider = ViewOutlineProvider.BACKGROUND
            videoContainer.invalidateOutline()
        }
    }

    /** Đích thu nhỏ: khung video mini player, hoặc vị trí ước lượng nếu chưa có. */
    private fun resolveMinimizeTarget(): RectF {
        minimizeTargetProvider?.invoke()?.let { rect ->
            if (rect.width() > 0 && rect.height() > 0) return RectF(rect)
        }
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        fun dp(value: Float) = value * density
        val metrics = resources.displayMetrics
        val widthDp = metrics.widthPixels / density
        val compact = widthDp < 600f
        val bars = windowInsets?.getInsets(
            WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout()
        )
        val bottomInset = bars?.bottom ?: 0
        // Mini player nằm trên thanh điều hướng ở bố cục compact, còn bố cục
        // rộng đặt nó sát đáy sau rail/drawer bên trái.
        val bottomMargin = if (compact) {
            dp(56f) + dp(1f) + dp(6f) + dp(2f) + dp(5.5f)
        } else {
            dp(6f) + dp(2f) + dp(5.5f)
        }
        val sideNavWidth = when {
            compact -> 0f
            widthDp < 840f -> dp(80f)
            else -> dp(240f)
        }
        val width = dp(84f)
        val height = dp(47f)
        val left = (bars?.left ?: 0) + sideNavWidth + dp(16f)
        val bottom = metrics.heightPixels - bottomInset - bottomMargin
        return RectF(left, bottom - height, left + width, bottom)
    }

    /**
     * Áp inset hệ thống (thanh trạng thái/điều hướng + tai thỏ) cho HUD và nội
     * dung cuộn. Ở chế độ thường, vùng video được đẩy xuống dưới thanh trạng thái
     * để không bị che; fullscreen/PiP mới tràn viền.
     */
    fun applyWindowInsets(insets: WindowInsetsCompat) {
        windowInsets = insets
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        // Cập nhật lại kích thước trước: vùng video được đẩy xuống dưới thanh
        // trạng thái (xem updateLayoutMetrics) nên cần biết inset mới.
        topInset = bars.top
        updateLayoutMetrics()
        // Dùng kích thước cửa sổ từ resources thay vì width/height của view:
        // trong lúc xoay, view vẫn còn kích thước cũ nên tính inset bằng số đo
        // cũ sẽ làm nội dung và video chồng lên nhau một nhịp.
        val metrics = resources.displayMetrics
        val screenWidth = metrics.widthPixels
        val screenHeight = metrics.heightPixels
        val twoColumn = isTwoColumnLayout(screenWidth)
        // Ở bố cục 2 cột, video đã nằm bên trái nên nội dung bên phải không cần
        // chừa inset trái; nhưng cột phải bắt đầu từ đỉnh màn hình nên phải
        // chừa thanh trạng thái, nếu không tiêu đề/thông tin sẽ nằm dưới nó.
        detailsScroll.setPadding(
            if (twoColumn) 0 else bars.left,
            if (twoColumn) bars.top else 0,
            bars.right,
            bars.bottom
        )
        // Đáy HUD chỉ trùng đáy màn hình khi fullscreen/PiP hoặc khi vùng video
        // cao hơn màn hình (landscape không fullscreen). Lúc đó mới cần chừa
        // thanh điều hướng; ở portrait HUD kết thúc ngay dưới video.
        val videoWidth = if (twoColumn) {
            (screenWidth * 0.6f).toInt()
        } else {
            screenWidth
        }
        val hudAtScreenBottom = state.isFullscreen || inPip ||
            (videoWidth * 9 / 16) >= screenHeight
        val hudBottom = if (hudAtScreenBottom) bars.bottom else 0
        // Video đã được đẩy xuống dưới thanh trạng thái ở chế độ thường nên HUD
        // không cần dịch thêm lần nữa; chỉ fullscreen/PiP mới dùng inset trực tiếp.
        val hudTop = if (state.isFullscreen || inPip) bars.top else 0
        playerHud.applyWindowInsets(bars.left, hudTop, bars.right, hudBottom)
    }

    private fun isTwoColumnLayout(widthPx: Int): Boolean {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        return !state.isFullscreen && !inPip && widthPx / density >= 600f
    }

    /**
     * Gọi khi cửa sổ đổi cấu hình (xoay màn hình, đổi kích thước cửa sổ).
     * Xoay màn hình không tạo lại Activity nên phải tính lại bố cục và áp lại
     * inset; nếu không, các phần tử giữ kích thước của hướng cũ và đè lên nhau.
     */
    fun onWindowConfigurationChanged() {
        val insets = ViewCompat.getRootWindowInsets(this) ?: windowInsets
        if (insets != null) {
            // applyWindowInsets() đã tự tính lại bố cục theo inset hiện tại.
            applyWindowInsets(insets)
        } else {
            updateLayoutMetrics()
        }
        ViewCompat.requestApplyInsets(this)
        // Ảnh chụp trang phía sau không còn đúng sau khi xoay/đổi kích thước;
        // chụp lại ở frame kế tiếp để bố cục trang đã ổn định.
        post { prepareMinimizeBackdrop(refresh = true) }
    }

    fun updateLayoutMetrics() {
        fullscreen = state.isFullscreen
        // Kích thước lấy từ resources (cửa sổ hiện tại) thay vì width/height của
        // view: khi xoay, onConfigurationChanged chạy trước khi view được đo lại.
        val metrics = resources.displayMetrics
        val screenWidth = metrics.widthPixels
        val screenHeight = metrics.heightPixels
        twoColumn = isTwoColumnLayout(screenWidth)
        // Trình phát nhúng có khung thấp: báo HUD dùng bố cục gọn để các cụm
        // điều khiển không chồng lên nhau.
        playerHud.setCompactMode(!fullscreen && !inPip)

        if (fullscreen || inPip) {
            videoContainer.layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            detailsScroll.visibility = View.GONE
            val lp = detailsScroll.layoutParams as FrameLayout.LayoutParams
            lp.leftMargin = 0
            lp.topMargin = 0
            lp.width = FrameLayout.LayoutParams.MATCH_PARENT
            lp.height = FrameLayout.LayoutParams.MATCH_PARENT
            detailsScroll.layoutParams = lp
        } else if (twoColumn) {
            // Tablet/landscape: video bên trái, thông tin + bình luận + liên quan
            // cuộn độc lập bên phải thay vì đẩy tất cả xuống dưới video.
            val contentTop = topInset
            val videoWidth = (screenWidth * 0.6f).toInt().coerceAtLeast(1)
            val videoHeight = (videoWidth * 9 / 16)
                .coerceAtMost((screenHeight - contentTop).coerceAtLeast(1))
            videoContainer.layoutParams = FrameLayout.LayoutParams(videoWidth, videoHeight)
                .apply { topMargin = contentTop }
            detailsScroll.visibility = View.VISIBLE
            val lp = detailsScroll.layoutParams as FrameLayout.LayoutParams
            lp.leftMargin = videoWidth
            lp.topMargin = 0
            lp.width = (screenWidth - videoWidth).coerceAtLeast(1)
            lp.height = FrameLayout.LayoutParams.MATCH_PARENT
            detailsScroll.layoutParams = lp
        } else {
            // Video bắt đầu ngay dưới thanh trạng thái thay vì bị nó che.
            val contentTop = topInset
            val videoHeight = (screenWidth * 9 / 16)
                .coerceAtMost((screenHeight - contentTop).coerceAtLeast(1))
            videoContainer.layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                videoHeight
            ).apply { topMargin = contentTop }
            detailsScroll.visibility = View.VISIBLE
            val lp = detailsScroll.layoutParams as FrameLayout.LayoutParams
            lp.leftMargin = 0
            lp.topMargin = contentTop + videoHeight
            lp.width = FrameLayout.LayoutParams.MATCH_PARENT
            lp.height = FrameLayout.LayoutParams.MATCH_PARENT
            detailsScroll.layoutParams = lp
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Chiều cao cũng phải tính lại: thanh trạng thái/điều hướng hoặc bàn
        // phím có thể chỉ đổi chiều cao mà không đổi chiều rộng.
        if (w != oldw || h != oldh) updateLayoutMetrics()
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
            failure = playbackFailure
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
            ?.let { getString(R.string.player_views_count, formatCompactCount(it)) }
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
            infoSubscribers.text = getString(
                R.string.player_subscribers_count,
                formatCompactCount(subscriberCount)
            )
        } else {
            infoSubscribers.visibility = View.GONE
        }

        val likeLabel = formatCompactCount(details?.likeCount ?: 0)
            .ifBlank { getString(R.string.player_like) }
        infoLikeText.text = likeLabel
        infoLikeIcon.setImageResource(R.drawable.ic_thumb_up)
        updatePill(infoLikePill, state.isFavorite)

        infoSaveIcon.setImageResource(
            if (state.isWatchLater) R.drawable.ic_bookmark else R.drawable.ic_bookmark_border
        )
        infoSaveText.text = getString(
            if (state.isWatchLater) R.string.player_saved else R.string.player_save
        )
        updatePill(infoSavePill, state.isWatchLater)

        updatePill(infoBackgroundPill, state.isBackgroundPlayEnabled)

        when {
            state.sleepTimerRemainingSeconds > 0 -> {
                infoTimerText.text = getString(
                    R.string.player_sleep_remaining,
                    PlaybackPosition.formatTime(state.sleepTimerRemainingSeconds.toLong())
                )
            }

            state.sleepTimerMinutes > 0 -> {
                infoTimerText.text = getString(
                    R.string.player_sleep_minutes,
                    state.sleepTimerMinutes
                )
            }

            else -> infoTimerText.setText(R.string.settings_sleep_title)
        }
        updatePill(
            infoTimerPill,
            state.sleepTimerMinutes > 0 || state.sleepTimerRemainingSeconds > 0
        )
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
                ?: getString(R.string.player_no_description)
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
            getString(R.string.player_comments_count, formatCompactCount(count.toLong()))
        } else {
            getString(R.string.player_comments)
        }

        commentsContainer.removeAllViews()
        when {
            commentsDisabled -> {
                commentsStatus.visibility = View.VISIBLE
                commentsStatus.setText(R.string.player_comments_disabled)
            }

            commentsError != null && comments.isEmpty() -> {
                commentsStatus.visibility = View.VISIBLE
                commentsStatus.text = commentsError?.userMessage(context)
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
        bindCommentRow(row, comment) { showCommentsSheet() }
        return row
    }

    // ------------------------------------------------------------------
    // Sheet bình luận
    // ------------------------------------------------------------------

    private fun showCommentsSheet() {
        if (commentsDialog?.isShowing == true) return
        val sheet = BottomSheetDialog(context)
        val recycler = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            setPadding(0, 0, 0, context.dp(24f))
            clipToPadding = false
            itemAnimator = null
        }
        val adapter = CommentSheetAdapter(
            onAction = ::handleCommentAction,
            onClose = { sheet.dismiss() }
        )
        recycler.adapter = adapter
        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                val layoutManager = rv.layoutManager as? LinearLayoutManager ?: return
                val last = layoutManager.findLastVisibleItemPosition()
                if (last >= rv.adapter?.itemCount?.minus(3) ?: 0) {
                    if (commentsHasMore && !commentsLoading) onLoadMoreComments()
                }
            }
        })
        sheet.setContentView(recycler)
        commentsDialog = sheet
        commentsAdapter = adapter
        sheet.setOnDismissListener {
            commentsDialog = null
            commentsAdapter = null
        }
        adapter.submit(buildCommentSheetItems())
        sheet.show()
    }

    private fun handleCommentAction(action: CommentAction, commentId: String) {
        when (action) {
            CommentAction.NONE -> Unit
            CommentAction.LOAD_MORE -> onLoadMoreComments()
            CommentAction.RETRY_COMMENTS -> onRetryComments()
            CommentAction.OPEN_YOUTUBE -> onOpenCommentsOnYouTube(null)
            CommentAction.LOAD_REPLIES -> onLoadReplies(commentId)
            CommentAction.RETRY_REPLIES -> onRetryReplies(commentId)
            CommentAction.LOAD_MORE_REPLIES -> onLoadReplies(commentId)
        }
    }

    /**
     * Chuyển state bình luận thành danh sách dòng phẳng cho [CommentSheetAdapter].
     *
     * Header nằm trong danh sách để cuộn cùng nội dung, tránh một lớp View lồng
     * nhau và giữ DiffUtil so sánh được toàn bộ danh sách.
     */
    private fun buildCommentSheetItems(): List<CommentSheetItem> {
        val items = mutableListOf<CommentSheetItem>()
        items += CommentSheetItem(
            key = "header",
            kind = CommentSheetItem.Kind.HEADER,
            count = if (commentsTotal > 0) commentsTotal else comments.size
        )

        if (commentsLoading && comments.isEmpty()) {
            items += statusItem("loading", getString(R.string.player_comments_loading))
        }
        if (commentsDisabled) {
            items += statusItem("disabled", getString(R.string.player_comments_disabled))
        }
        commentsError?.let { error ->
            items += statusItem("error", error.userMessage(context))
            items += actionItem(
                key = "retry-comments",
                label = getString(R.string.player_retry_comments),
                action = CommentAction.RETRY_COMMENTS
            )
        }
        if (!commentsLoading && !commentsDisabled && commentsError == null && comments.isEmpty()) {
            items += statusItem("empty", getString(R.string.player_comments_empty))
        }

        items += actionItem(
            key = "open-youtube",
            label = getString(R.string.player_comment_on_youtube),
            action = CommentAction.OPEN_YOUTUBE
        )

        comments.forEach { comment ->
            items += CommentSheetItem(
                key = "comment-${comment.id}",
                kind = CommentSheetItem.Kind.COMMENT,
                comment = comment
            )
            commentReplies[comment.id].orEmpty().forEach { reply ->
                items += CommentSheetItem(
                    key = "reply-${comment.id}-${reply.id}",
                    kind = CommentSheetItem.Kind.COMMENT,
                    comment = reply,
                    indent = true
                )
            }
            val hasReplies = comment.hasReplies || comment.replyCount > 0
            when {
                comment.id in replyLoading -> items += statusItem(
                    "replies-loading-${comment.id}",
                    getString(R.string.player_replies_loading)
                )

                comment.id in replyError -> {
                    items += statusItem(
                        "replies-error-${comment.id}",
                        replyError.getValue(comment.id).userMessage(context)
                    )
                    items += actionItem(
                        key = "replies-retry-${comment.id}",
                        label = getString(R.string.player_retry_comments),
                        action = CommentAction.RETRY_REPLIES,
                        commentId = comment.id
                    )
                }

                comment.id in replyHasMore -> items += actionItem(
                    key = "replies-more-${comment.id}",
                    label = getString(R.string.player_replies_more),
                    action = CommentAction.LOAD_MORE_REPLIES,
                    commentId = comment.id
                )

                hasReplies && commentReplies[comment.id].isNullOrEmpty() -> items += actionItem(
                    key = "replies-show-${comment.id}",
                    label = if (comment.replyCount > 0) {
                        getString(R.string.player_reply_count, comment.replyCount)
                    } else {
                        getString(R.string.player_reply_show)
                    },
                    action = CommentAction.LOAD_REPLIES,
                    commentId = comment.id
                )
            }
        }

        if (commentsHasMore && !commentsLoading) {
            items += actionItem(
                key = "load-more",
                label = getString(R.string.player_load_more),
                action = CommentAction.LOAD_MORE
            )
        }
        if (commentsLoading && comments.isNotEmpty()) {
            items += statusItem("loading-more", getString(R.string.player_comments_loading))
        }
        return items
    }

    private fun statusItem(key: String, label: String) = CommentSheetItem(
        key = key,
        kind = CommentSheetItem.Kind.STATUS,
        label = label
    )

    private fun actionItem(
        key: String,
        label: String,
        action: CommentAction,
        commentId: String = ""
    ) = CommentSheetItem(
        key = key,
        kind = CommentSheetItem.Kind.ACTION,
        label = label,
        action = action,
        actionCommentId = commentId
    )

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
            ?.let { getString(R.string.player_views_count, formatCompactCount(it)) }
            ?: video.viewCount
        val meta = listOfNotNull(
            views.takeIf { it.isNotBlank() },
            (details?.publishedTime ?: video.publishedTime).takeIf { it.isNotBlank() },
            details?.likeCount
                ?.takeIf { it > 0 }
                ?.let { getString(R.string.player_likes_count, formatCompactCount(it)) }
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
            ?: getString(R.string.player_no_description)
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
        val sheet = BottomSheetDialog(context)
        val scroll = ScrollView(context)
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(16f), context.dp(8f), context.dp(16f), context.dp(24f))
        }
        scroll.addView(container)
        sheet.setContentView(scroll)
        sheet.setOnDismissListener {
            mixDialog = null
            mixSheetContainer = null
            mixSheetVideoId = null
        }
        mixDialog = sheet
        mixSheetContainer = container
        mixSheetVideoId = state.currentVideo?.id
        buildMixSheetContent(container, mix, sheet)
        sheet.show()
    }

    /** Dựng lại toàn bộ nội dung sheet mix (dùng cả khi video đang phát đổi). */
    private fun buildMixSheetContent(
        container: LinearLayout,
        mix: MixPlaylist,
        sheet: BottomSheetDialog
    ) {
        container.removeAllViews()
        val video = state.currentVideo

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
            text = getString(R.string.player_mix_count, mix.videos.size)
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
                isCurrent = mixVideo.id == video?.id,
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
    }

    /** Video đang phát đổi khi sheet mix mở: dựng lại để đúng nhãn "Đang phát". */
    private fun refreshMixSheet() {
        val container = mixSheetContainer ?: return
        if (mixDialog?.isShowing != true) return
        val videoId = state.currentVideo?.id
        if (videoId == mixSheetVideoId) return
        mixSheetVideoId = videoId
        val mix = queue.mix ?: return
        if (mix.videos.isEmpty()) return
        buildMixSheetContent(container, mix, mixDialog ?: return)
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

        val autoLabel = getString(R.string.player_auto)
        val qualityLabel = if (state.qualityPreferenceHeight <= 0) {
            if (state.selectedQuality != autoLabel) {
                state.selectedQuality
            } else {
                val height = playerHud.currentVideoHeight
                if (height != null) "$autoLabel · ${height}p" else autoLabel
            }
        } else {
            state.selectedQuality
        }
        container.addView(settingRow(getString(R.string.player_quality), qualityLabel) {
            showQualityDialog()
        })
        container.addView(settingRow(getString(R.string.player_speed), "${Formatters.speed(state.playbackSpeed)}x") {
            showSpeedDialog()
        })
        container.addView(settingRow(getString(R.string.player_pitch), "${Formatters.speed(state.playbackPitch)}x") {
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
        val autoLabel = getString(R.string.player_auto)
        val selectedAuto = state.qualityPreferenceHeight <= 0
        val autoDisplay = if (selectedAuto && state.selectedQuality != autoLabel) {
            state.selectedQuality
        } else {
            autoLabel
        }
        val options = buildList {
            add(autoDisplay to (null as Int?))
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
            builder.setMessage(R.string.player_quality_data_saver_note)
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
        val labels = values.map { "${Formatters.speed(it)}x" }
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

    private fun getString(id: Int, vararg args: Any): String = context.getString(id, *args)

    private fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    private companion object {
        const val WRAP_CONTENT = ViewGroup.LayoutParams.WRAP_CONTENT

        /** Bo góc khung hình khi thu nhỏ, khớp khung thumbnail mini player. */
        const val MINIMIZE_CORNER_DP = 8f

        /**
         * Độ cứng lò xo của hiệu ứng thu nhỏ/mở rộng.
         *
         * STIFFNESS_MEDIUM (1500) làm chuyển cảnh xong trong khoảng 150 ms —
         * nhanh tới mức người dùng chỉ thấy một cú giật. Hạ xuống 350 cho
         * thời gian rơi vào khoảng 300 ms, cùng nhịp với hiệu ứng thu nhỏ của
         * YouTube, mà vẫn giữ được cảm giác nối tiếp vận tốc khi vuốt.
         */
        const val MINIMIZE_SPRING_STIFFNESS = 350f
    }
}
