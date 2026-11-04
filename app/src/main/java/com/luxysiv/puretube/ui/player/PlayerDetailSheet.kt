package com.luxysiv.puretube.ui.player

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.ThumbDownOffAlt
import androidx.compose.material.icons.outlined.ThumbUpOffAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.luxysiv.puretube.data.model.CommentItem
import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.data.model.PlaybackPlan
import com.luxysiv.puretube.data.model.VideoDetails
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.model.formatCompactCount
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.player.RepeatMode
import com.luxysiv.puretube.ui.components.ChannelAvatar
import com.luxysiv.puretube.ui.components.MixCover
import com.luxysiv.puretube.ui.components.VideoCard
import com.luxysiv.puretube.ui.components.mixDisplayTitle
import com.luxysiv.puretube.ui.theme.YouTubeRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Trang xem video theo đúng thứ tự của ứng dụng YouTube trên điện thoại:
 *  - trình phát 16:9;
 *  - tiêu đề, lượt xem/thời gian, hàng kênh và hàng nút hành động;
 *  - hai thẻ chồng lớp cho giới thiệu và bình luận: vuốt ngang để trượt thẻ
 *    trên đi và lộ thẻ dưới; chạm vào thẻ sẽ mở bottom sheet phủ lên toàn bộ
 *    giao diện (giống YouTube), không mở rộng tại chỗ;
 *  - "Video tiếp theo" với thẻ thumbnail rộng + nút tự động phát;
 *  - "Danh sách kết hợp" nổi lên từ đáy màn hình khi chạm vào thẻ; phía dưới
 *    vẫn là các video gợi ý kế tiếp;
 *  - bình luận thật lấy từ NewPipe Extractor, có phản hồi mở rộng được.
 *
 * Tablet dùng hai cột giống YouTube: nội dung chính bên trái, video tiếp theo
 * bên phải. Toàn bộ trạng thái phát nằm trong ViewModel; Composable này chỉ
 * nhận player dùng chung và [positionFlow] đã tách riêng.
 */
@Composable
fun PlayerDetailSheet(
    player: Player,
    playerState: PurePlayerState,
    positionFlow: StateFlow<PlaybackPosition>,
    relatedVideos: List<VideoItem>,
    mixPlaylist: MixPlaylist? = null,
    queue: List<VideoItem> = emptyList(),
    repeatMode: RepeatMode = RepeatMode.OFF,
    playbackPlan: PlaybackPlan?,
    videoDetails: VideoDetails?,
    comments: List<CommentItem>,
    commentsLoading: Boolean,
    commentsHasMore: Boolean,
    commentsTotal: Int,
    commentsDisabled: Boolean,
    commentsError: Boolean,
    commentReplies: Map<String, List<CommentItem>>,
    replyLoading: Set<String>,
    replyHasMore: Set<String>,
    replyError: Set<String>,
    playbackFailed: Boolean,
    failureDetail: String?,
    favoriteIds: Set<String>,
    watchLaterIds: Set<String>,
    watchProgress: Map<String, Float> = emptyMap(),
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Float) -> Unit,
    onForward10: () -> Unit,
    onRewind10: () -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onSetPlaybackPitch: (Float) -> Unit,
    onToggleSkipSilence: () -> Unit,
    onResetPlaybackParameters: () -> Unit,
    onSetQuality: (Int?) -> Unit,
    onToggleCaptions: () -> Unit,
    onSelectCaptionLanguage: (String) -> Unit,
    onToggleFullscreen: () -> Unit,
    onMinimize: () -> Unit,
    onEnterPiP: () -> Unit,
    onNext: () -> Unit,
    onSkipSponsor: () -> Unit,
    onUnskipSponsor: () -> Unit,
    onToggleSponsorWhitelist: () -> Unit,
    onRetry: () -> Unit,
    onPlayQueueItem: (Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onShuffleQueue: () -> Unit,
    onClearQueue: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    onToggleBackgroundPlay: () -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onLoadMoreComments: () -> Unit,
    onRetryComments: () -> Unit,
    onLoadReplies: (String) -> Unit,
    onRetryReplies: (String) -> Unit,
    onToggleAutoNext: () -> Unit,
    onSelectRelatedVideo: (VideoItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val video = playerState.currentVideo ?: return
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme

    // Thẻ Giới thiệu/Bình luận mở thành bottom sheet phủ lên toàn bộ giao
    // diện giống YouTube, không mở rộng tại chỗ trong danh sách.
    var expandedCard by remember(video.id) { mutableStateOf<MetaCard?>(null) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    // "Danh sách kết hợp" nổi lên từ đáy màn hình như playlist panel của
    // YouTube; đóng/mở độc lập với video đang phát.
    var showMixSheet by remember(mixPlaylist != null) { mutableStateOf(false) }
    // Hàng đợi người dùng (nút QueueMusic trên HUD).
    var showQueueSheet by remember { mutableStateOf(false) }

    // Vuốt xuống trên video để thu nhỏ: màn hình đi theo ngón tay, thu nhỏ dần
    // và trượt xuống mini player. Thả tay chưa đủ xa thì bật lại như YouTube.
    val density = LocalDensity.current
    val swipeScreenHeightPx = with(density) {
        LocalConfiguration.current.screenHeightDp.dp.toPx()
    }
    val swipeThresholdPx = with(density) { 110.dp.toPx() }
    val swipeScope = rememberCoroutineScope()
    var swipeOffsetPx by remember { mutableFloatStateOf(0f) }

    // Nút back: các bottom sheet tự xử lý back để đóng trước; khi không còn
    // sheet thì thoát toàn màn hình hoặc thu nhỏ trình phát.
    BackHandler {
        when {
            playerState.isFullscreen -> onToggleFullscreen()
            else -> onMinimize()
        }
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            currentMinutes = playerState.sleepTimerMinutes,
            onSelectMinutes = { minutes ->
                onSetSleepTimer(minutes)
                showSleepTimerDialog = false
            },
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    // "Danh sách kết hợp" của YouTube là một playlist đầy đủ: video đã phát
    // vẫn nằm trong danh sách (giữ nguyên số thứ tự), video hiện tại được đánh
    // dấu bằng icon phát màu đỏ và nhãn "Đang phát" trên thumbnail. Không cắt
    // bỏ lịch sử khi hiển thị hay khi chuyển bài.
    val mixVideos = mixPlaylist?.videos.orEmpty()
    val mixQueue = mixVideos

    // Video liên quan đứng sau mix và không lặp lại video nào đã có trong mix.
    val mixIds = mixVideos.mapTo(mutableSetOf()) { it.id }
    val related = relatedVideos.filter { it.id != video.id && it.id !in mixIds }

    // Mở đúng video/bình luận trên YouTube khi người dùng muốn đăng nhập để
    // bình luận hoặc trả lời. Không giả lập thao tác ghi bình luận trong app.
    val openOnYouTube: (String?) -> Unit = { commentId ->
        val url = if (commentId.isNullOrBlank()) {
            video.shareUrl
        } else {
            "${video.shareUrl}&lc=$commentId"
        }
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    // Các lớp phủ giống YouTube: nội dung chi tiết/bình luận/mix nổi lên từ
    // đáy màn hình và đè lên toàn bộ giao diện phía sau.
    if (expandedCard == MetaCard.Description) {
        VideoDescriptionSheet(
            video = video,
            details = videoDetails,
            onDismiss = { expandedCard = null }
        )
    }

    if (expandedCard == MetaCard.Comments) {
        CommentsSheet(
            video = video,
            comments = comments,
            commentsLoading = commentsLoading,
            commentsHasMore = commentsHasMore,
            commentsTotal = commentsTotal,
            commentsDisabled = commentsDisabled,
            commentsError = commentsError,
            commentReplies = commentReplies,
            replyLoading = replyLoading,
            replyHasMore = replyHasMore,
            replyError = replyError,
            onLoadMore = onLoadMoreComments,
            onRetry = onRetryComments,
            onLoadReplies = onLoadReplies,
            onRetryReplies = onRetryReplies,
            onOpenOnYouTube = openOnYouTube,
            onDismiss = { expandedCard = null }
        )
    }

    if (showMixSheet && mixPlaylist != null && mixQueue.isNotEmpty()) {
        MixQueueSheet(
            video = video,
            mix = mixPlaylist,
            queue = mixQueue,
            onSelectVideo = { selected ->
                showMixSheet = false
                onSelectRelatedVideo(selected)
            },
            onDismiss = { showMixSheet = false }
        )
    }

    if (showQueueSheet) {
        PlaybackQueueSheet(
            currentVideo = video,
            queue = queue,
            repeatMode = repeatMode,
            onPlay = { index ->
                showQueueSheet = false
                onPlayQueueItem(index)
            },
            onRemove = onRemoveQueueItem,
            onMove = onMoveQueueItem,
            onShuffle = onShuffleQueue,
            onClear = onClearQueue,
            onCycleRepeat = onCycleRepeatMode,
            onDismiss = { showQueueSheet = false }
        )
    }

    val playerContent: @Composable () -> Unit = {
        PureVideoPlayerView(
            player = player,
            playerState = playerState,
            positionFlow = positionFlow,
            isLive = playbackPlan?.isLive == true,
            playbackFailed = playbackFailed,
            failureDetail = failureDetail,
            onTogglePlayPause = onTogglePlayPause,
            onSeekTo = onSeekTo,
            onForward10 = onForward10,
            onRewind10 = onRewind10,
            onSetPlaybackSpeed = onSetPlaybackSpeed,
            onSetPlaybackPitch = onSetPlaybackPitch,
            onToggleSkipSilence = onToggleSkipSilence,
            onResetPlaybackParameters = onResetPlaybackParameters,
            onSetQuality = onSetQuality,
            onToggleCaptions = onToggleCaptions,
            onSelectCaptionLanguage = onSelectCaptionLanguage,
            onSetSleepTimer = onSetSleepTimer,
            onToggleFullscreen = onToggleFullscreen,
            onOpenQueue = { showQueueSheet = true },
            onSkipSponsor = onSkipSponsor,
            onUnskipSponsor = onUnskipSponsor,
            onToggleSponsorWhitelist = onToggleSponsorWhitelist,
            onClose = {
                // Nút X trên HUD: thoát toàn màn hình hoặc thu nhỏ (giữ phát),
                // đóng hẳn trình phát bằng nút X ở mini player.
                if (playerState.isFullscreen) onToggleFullscreen() else onMinimize()
            },
            onEnterPiP = onEnterPiP,
            onNext = onNext,
            onRetry = onRetry,
            modifier = Modifier.fillMaxSize(),
            onSwipeDown = { delta ->
                if (!playerState.isFullscreen) {
                    swipeOffsetPx = (swipeOffsetPx + delta)
                        .coerceIn(0f, swipeScreenHeightPx)
                }
            },
            onSwipeDownEnd = {
                if (swipeOffsetPx > 0f) {
                    val minimize = swipeOffsetPx >= swipeThresholdPx
                    swipeScope.launch {
                        animate(
                            initialValue = swipeOffsetPx,
                            targetValue = if (minimize) swipeScreenHeightPx else 0f,
                            animationSpec = if (minimize) {
                                tween(durationMillis = 220)
                            } else {
                                spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            }
                        ) { value, _ -> swipeOffsetPx = value }
                        if (minimize) {
                            // Nội dung đã trượt hẳn xuống dưới; để
                            // AnimatedVisibility chạy nốt hiệu ứng thoát rồi
                            // mới trả offset về 0 (scope tự huỷ nếu màn hình
                            // bị remove, tránh nháy lại ở đỉnh).
                            onMinimize()
                            delay(260)
                            swipeOffsetPx = 0f
                        }
                    }
                }
            }
        )
    }

    val infoSection: @Composable () -> Unit = {
        VideoInfoSection(
            video = video,
            details = videoDetails,
            playerState = playerState,
            onToggleFavorite = { onToggleFavorite(video) },
            onToggleWatchLater = { onToggleWatchLater(video) },
            onToggleBackgroundPlay = onToggleBackgroundPlay,
            onShowSleepTimer = { showSleepTimerDialog = true }
        )
    }

    val descriptionSection: @Composable () -> Unit = {
        DescriptionCard(
            video = video,
            details = videoDetails,
            onShowMore = { expandedCard = MetaCard.Description }
        )
    }

    val commentSection: @Composable () -> Unit = {
        CommentsSection(
            video = video,
            comments = comments,
            totalCount = commentsTotal,
            loading = commentsLoading,
            hasMore = commentsHasMore,
            disabled = commentsDisabled,
            error = commentsError,
            commentReplies = commentReplies,
            replyLoading = replyLoading,
            replyHasMore = replyHasMore,
            replyError = replyError,
            onLoadMore = onLoadMoreComments,
            onRetry = onRetryComments,
            onLoadReplies = onLoadReplies,
            onRetryReplies = onRetryReplies,
            onOpenOnYouTube = openOnYouTube
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                // Chỉ áp dụng khi đang xem thường; toàn màn hình giữ nguyên.
                val offset = if (playerState.isFullscreen) 0f else swipeOffsetPx
                translationY = offset
                val ratio = (offset / (swipeScreenHeightPx * 0.55f))
                    .coerceIn(0f, 1f)
                val shrink = 1f - 0.22f * ratio
                scaleX = shrink
                scaleY = shrink
                transformOrigin = TransformOrigin(0.5f, 0f)
                alpha = 1f - 0.18f * ratio
            }
            .background(colorScheme.background)
    ) {
        if (playerState.isFullscreen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                playerContent()
            }
            return@BoxWithConstraints
        }

        // Tablet/desktop: hai cột. Điện thoại nằm ngang cũng tách cột để
        // trình phát 16:9 không chiếm hết chiều cao màn hình.
        val splitLayout = maxWidth >= 840.dp ||
            (maxWidth >= 600.dp && maxWidth > maxHeight)

        if (splitLayout) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.65f)
                        .fillMaxHeight()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(Color.Black)
                    ) {
                        playerContent()
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(
                            start = 24.dp,
                            end = 24.dp,
                            top = 16.dp,
                            bottom = 24.dp
                        )
                    ) {
                        item(key = "info") { infoSection() }
                        if (!playerState.hideDescription) {
                            item(key = "description") {
                                Spacer(modifier = Modifier.height(12.dp))
                                descriptionSection()
                            }
                        }
                        if (!playerState.hideComments) {
                            item(key = "comments") {
                                Spacer(modifier = Modifier.height(8.dp))
                                HorizontalDivider(
                                    color = colorScheme.outlineVariant.copy(alpha = 0.6f)
                                )
                                commentSection()
                            }
                        }
                    }
                }

                if (!playerState.hideRelated) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(colorScheme.outlineVariant.copy(alpha = 0.5f))
                    )

                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(
                            start = 0.dp,
                            end = 0.dp,
                            top = 8.dp,
                            bottom = 24.dp
                        )
                    ) {
                        upNextSection(
                            video = video,
                            mixPlaylist = mixPlaylist,
                            mixQueue = mixQueue,
                            related = related,
                            onOpenMixSheet = { showMixSheet = true },
                            isAutoNextEnabled = playerState.isAutoNextEnabled,
                            favoriteIds = favoriteIds,
                            watchLaterIds = watchLaterIds,
                            watchProgress = watchProgress,
                            onToggleAutoNext = onToggleAutoNext,
                            onSelectVideo = onSelectRelatedVideo,
                            onToggleFavorite = onToggleFavorite,
                            onToggleWatchLater = onToggleWatchLater,
                            showTopDivider = false
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                ) {
                    playerContent()
                }

                val phoneListState = rememberLazyListState()
                LaunchedEffect(video.id) {
                    phoneListState.scrollToItem(0)
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .navigationBarsPadding(),
                    state = phoneListState,
                    contentPadding = PaddingValues(
                        start = 0.dp,
                        end = 0.dp,
                        top = 0.dp,
                        bottom = 24.dp
                    )
                ) {
                    item(key = "info") {
                        Column(
                            modifier = Modifier.padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = 12.dp,
                                bottom = 8.dp
                            )
                        ) {
                            infoSection()
                        }
                    }

                    // Hai thẻ chồng lớp: vuốt ngang để trượt thẻ trên đi và lộ
                    // thẻ dưới; chạm vào thẻ nào thì mở bottom sheet của thẻ đó
                    // (giống YouTube, lớp phủ đè lên toàn bộ giao diện).
                    if (!playerState.hideDescription || !playerState.hideComments) {
                        item(key = "meta_cards") {
                            Column {
                                Spacer(modifier = Modifier.height(4.dp))
                                DescriptionCommentsStack(
                                    videoId = video.id,
                                    video = video,
                                    details = videoDetails,
                                    comments = comments,
                                    totalCount = commentsTotal,
                                    commentsLoading = commentsLoading,
                                    commentsDisabled = commentsDisabled,
                                    commentsError = commentsError,
                                    showDescription = !playerState.hideDescription,
                                    showComments = !playerState.hideComments,
                                    onExpand = { expandedCard = it }
                                )
                            }
                        }
                    }

                    if (!playerState.hideRelated && (mixQueue.isNotEmpty() || related.isNotEmpty())) {
                        upNextSection(
                            video = video,
                            mixPlaylist = mixPlaylist,
                            mixQueue = mixQueue,
                            related = related,
                            onOpenMixSheet = { showMixSheet = true },
                            isAutoNextEnabled = playerState.isAutoNextEnabled,
                            favoriteIds = favoriteIds,
                            watchLaterIds = watchLaterIds,
                            watchProgress = watchProgress,
                            onToggleAutoNext = onToggleAutoNext,
                            onSelectVideo = onSelectRelatedVideo,
                            onToggleFavorite = onToggleFavorite,
                            onToggleWatchLater = onToggleWatchLater,
                            showTopDivider = true
                        )
                    }

                    item(key = "bottom_spacer") {
                        Spacer(modifier = Modifier.height(20.dp))
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Tiêu đề • kênh • hành động                                                 */
/* ------------------------------------------------------------------------- */

@Composable
private fun VideoInfoSection(
    video: VideoItem,
    details: VideoDetails?,
    playerState: PurePlayerState,
    onToggleFavorite: () -> Unit,
    onToggleWatchLater: () -> Unit,
    onToggleBackgroundPlay: () -> Unit,
    onShowSleepTimer: () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme

    val likeText = formatCompactCount(details?.likeCount ?: 0)
    // YouTube giữ nguyên con số lượt thích; trạng thái đã thích thể hiện qua
    // icon được tô đầy và nền pill đảo màu.
    val likeLabel = likeText.ifBlank { "Thích" }
    val views = details?.viewCount
        ?.takeIf { it > 0 }
        ?.let { "${formatCompactCount(it)} lượt xem" }
        ?: video.viewCount
    val published = details?.publishedTime?.takeIf { it.isNotBlank() }
        ?: video.publishedTime
    val meta = listOf(views, published)
        .filter { it.isNotBlank() }
        .joinToString(" • ")

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = video.title,
            color = colorScheme.onSurface,
            fontSize = 18.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )

        // YouTube đặt lượt xem • thời gian ngay dưới tiêu đề, trên hàng kênh.
        if (meta.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = meta,
                color = colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Hàng kênh: avatar + tên + số người đăng ký + nút mở kênh.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChannelAvatar(
                name = video.channelTitle,
                size = 36.dp,
                avatarUrl = details?.channelAvatarUrl.orEmpty()
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.channelTitle,
                    color = colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subscriberCount = details?.subscriberCount ?: 0
                if (subscriberCount > 0) {
                    Text(
                        text = "${formatCompactCount(subscriberCount)} người đăng ký",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Không giả lập "Đăng ký": nút này mở trang kênh thật trên YouTube.
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        val channelUrl = if (video.channelId.isNotBlank()) {
                            "https://www.youtube.com/channel/${video.channelId}"
                        } else {
                            "https://www.youtube.com/results?search_query=${
                                Uri.encode(video.channelTitle)
                            }"
                        }
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(channelUrl))
                            )
                        }
                    },
                color = colorScheme.onSurface,
                contentColor = colorScheme.surface,
                shape = CircleShape
            ) {
                Text(
                    text = "Đăng ký",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WatchLikeDislikePill(
                label = likeLabel,
                active = playerState.isFavorite,
                onLike = onToggleFavorite,
                onDislike = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(video.shareUrl))
                        )
                    }
                }
            )

            WatchActionPill(
                icon = Icons.Filled.Share,
                label = "Chia sẻ",
                onClick = {
                    val sendIntent = Intent().apply {
                        action = Intent.ACTION_SEND
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "${video.title}\n${video.shareUrl}"
                        )
                        type = "text/plain"
                    }
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(sendIntent, "Chia sẻ video")
                        )
                    }
                }
            )

            WatchActionPill(
                icon = if (playerState.isWatchLater) {
                    Icons.Filled.Bookmark
                } else {
                    Icons.Filled.BookmarkBorder
                },
                label = if (playerState.isWatchLater) "Đã lưu" else "Lưu",
                active = playerState.isWatchLater,
                onClick = onToggleWatchLater
            )

            WatchActionPill(
                icon = Icons.Filled.Headphones,
                label = "Phát nền",
                active = playerState.isBackgroundPlayEnabled,
                onClick = onToggleBackgroundPlay
            )

            WatchActionPill(
                icon = Icons.Filled.Timer,
                label = if (playerState.sleepTimerMinutes > 0) {
                    "${playerState.sleepTimerMinutes} phút"
                } else {
                    "Hẹn giờ"
                },
                active = playerState.sleepTimerMinutes > 0,
                onClick = onShowSleepTimer
            )
        }
    }
}

@Composable
private fun WatchLikeDislikePill(
    label: String,
    active: Boolean,
    onLike: () -> Unit,
    onDislike: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (active) {
            colorScheme.onSurface
        } else if (isSystemInDarkTheme()) {
            colorScheme.surfaceContainerHighest
        } else {
            colorScheme.surfaceContainer
        },
        animationSpec = tween(durationMillis = 180),
        label = "like_container"
    )
    val content by animateColorAsState(
        targetValue = if (active) colorScheme.surface else colorScheme.onSurface,
        animationSpec = tween(durationMillis = 180),
        label = "like_content"
    )
    val likeScale by animateFloatAsState(
        targetValue = if (active) 1.14f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "like_scale"
    )

    Surface(
        modifier = Modifier.clip(CircleShape),
        color = container,
        contentColor = content,
        shape = CircleShape
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp))
                    .clickable(onClick = onLike)
                    .padding(start = 12.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (active) {
                        Icons.Filled.ThumbUp
                    } else {
                        Icons.Outlined.ThumbUpOffAlt
                    },
                    contentDescription = if (active) "Bỏ thích" else "Thích",
                    modifier = Modifier
                        .size(18.dp)
                        .scale(likeScale)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(20.dp)
                    .background(colorScheme.outlineVariant.copy(alpha = 0.8f))
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))
                    .clickable(onClick = onDislike)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ThumbDownOffAlt,
                    contentDescription = "Không thích trên YouTube",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun WatchActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (active) {
            colorScheme.onSurface
        } else if (isSystemInDarkTheme()) {
            colorScheme.surfaceContainerHighest
        } else {
            colorScheme.surfaceContainer
        },
        animationSpec = tween(durationMillis = 180),
        label = "action_container"
    )
    val content by animateColorAsState(
        targetValue = if (active) colorScheme.surface else colorScheme.onSurface,
        animationSpec = tween(durationMillis = 180),
        label = "action_content"
    )
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        color = container,
        contentColor = content,
        shape = CircleShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Mô tả thật                                                                 */
/* ------------------------------------------------------------------------- */

@Composable
private fun DescriptionCard(
    video: VideoItem,
    details: VideoDetails?,
    onShowMore: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val description = details?.description
        ?.takeIf { it.isNotBlank() }
        ?: video.description.takeIf { it.isNotBlank() }
        ?: "Không có mô tả cho video này."

    val canExpand = description.length > 140 || description.count { it == '\n' } > 2
    val cardColor = if (isSystemInDarkTheme()) {
        colorScheme.surfaceContainerHighest
    } else {
        colorScheme.surfaceContainer
    }

    Surface(
        onClick = onShowMore,
        modifier = Modifier.fillMaxWidth(),
        color = cardColor,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .animateContentSize()
                .padding(12.dp)
        ) {
            Text(
                text = description,
                color = colorScheme.onSurface,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            if (canExpand) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Xem thêm",
                    color = colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onShowMore)
                        .padding(vertical = 2.dp)
                )
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Hai thẻ: Giới thiệu | Bình luận                                            */
/* ------------------------------------------------------------------------- */

private enum class MetaCard { Description, Comments }

private fun MetaCard.other(): MetaCard =
    if (this == MetaCard.Description) MetaCard.Comments else MetaCard.Description

/**
 * Hai thẻ chồng lớp kiểu YouTube mới: thẻ trên đè lên thẻ dưới, mép dưới của
 * thẻ dưới lộ ra. Vuốt ngang để trượt thẻ trên đi và đưa thẻ dưới lên; chạm
 * vào thẻ trên để mở rộng đúng nội dung của thẻ đó.
 *
 * Số liệu lấy từ HTML/CSS mobile của YouTube: card bo góc 12dp, padding 12dp,
 * tiêu đề 14sp/20, teaser bình luận 14sp/20 tối đa 2 dòng, avatar 24dp.
 */
@Composable
private fun DescriptionCommentsStack(
    videoId: String,
    video: VideoItem,
    details: VideoDetails?,
    comments: List<CommentItem>,
    totalCount: Int,
    commentsLoading: Boolean,
    commentsDisabled: Boolean,
    commentsError: Boolean,
    showDescription: Boolean = true,
    showComments: Boolean = true,
    onExpand: (MetaCard) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val cardColor = if (isSystemInDarkTheme()) {
        colorScheme.surfaceContainerHighest
    } else {
        colorScheme.surfaceContainer
    }

    val visibleCards = buildList {
        if (showDescription) add(MetaCard.Description)
        if (showComments) add(MetaCard.Comments)
    }
    if (visibleCards.isEmpty()) return

    var frontCard by remember(videoId) { mutableStateOf(visibleCards.first()) }
    // Cài đặt nội dung có thể đổi trong lúc xem: đảm bảo thẻ đang mở vẫn hợp lệ.
    val activeCard = if (frontCard in visibleCards) frontCard else visibleCards.first()

    // Chỉ còn một thẻ: không cần lớp vuốt ngang.
    if (visibleCards.size == 1) {
        MetaPreviewCard(
            card = activeCard,
            video = video,
            details = details,
            comments = comments,
            totalCount = totalCount,
            commentsLoading = commentsLoading,
            commentsDisabled = commentsDisabled,
            commentsError = commentsError,
            cardColor = cardColor,
            enabled = true,
            onClick = { onExpand(activeCard) },
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
        )
        return
    }

    var dragOffset by remember(videoId) { mutableFloatStateOf(0f) }
    var settling by remember(videoId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(160.dp)
    ) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        // Thẻ dưới lớn dần và nhích lên khi thẻ trên bị kéo ra.
        val progress = if (widthPx > 0f) {
            (abs(dragOffset) / widthPx).coerceIn(0f, 1f)
        } else {
            0f
        }
        val backScale = 0.94f + 0.06f * progress
        val backOffsetY = with(density) { (12.dp * (1f - progress)).toPx() }

        fun animateBack() {
            if (settling) return
            scope.launch {
                settling = true
                animate(
                    initialValue = dragOffset,
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) { value, _ -> dragOffset = value }
                settling = false
            }
        }

        fun settle() {
            if (settling) return
            val direction = if (dragOffset < 0f) -1f else 1f
            if (abs(dragOffset) > widthPx * 0.22f) {
                scope.launch {
                    settling = true
                    animate(
                        initialValue = dragOffset,
                        targetValue = direction * widthPx * 1.15f,
                        animationSpec = tween(durationMillis = 220)
                    ) { value, _ -> dragOffset = value }
                    frontCard = activeCard.other()
                    dragOffset = 0f
                    settling = false
                }
            } else {
                animateBack()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(activeCard, widthPx) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            if (!settling) {
                                change.consume()
                                dragOffset = (dragOffset + dragAmount)
                                    .coerceIn(-widthPx, widthPx)
                            }
                        },
                        onDragEnd = { settle() },
                        onDragCancel = { animateBack() }
                    )
                }
        ) {
            // Thẻ phía sau: thu nhỏ và thụt xuống để lộ mép dưới.
            MetaPreviewCard(
                card = activeCard.other(),
                video = video,
                details = details,
                comments = comments,
                totalCount = totalCount,
                commentsLoading = commentsLoading,
                commentsDisabled = commentsDisabled,
                commentsError = commentsError,
                cardColor = cardColor,
                enabled = false,
                onClick = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .graphicsLayer {
                        scaleX = backScale
                        scaleY = backScale
                        translationY = backOffsetY
                    }
            )

            // Thẻ phía trên: di chuyển theo thao tác vuốt.
            MetaPreviewCard(
                card = activeCard,
                video = video,
                details = details,
                comments = comments,
                totalCount = totalCount,
                commentsLoading = commentsLoading,
                commentsDisabled = commentsDisabled,
                commentsError = commentsError,
                cardColor = cardColor,
                enabled = true,
                onClick = { onExpand(activeCard) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .graphicsLayer {
                        translationX = dragOffset
                    }
            )
        }
    }
}

@Composable
private fun MetaPreviewCard(
    card: MetaCard,
    video: VideoItem,
    details: VideoDetails?,
    comments: List<CommentItem>,
    totalCount: Int,
    commentsLoading: Boolean,
    commentsDisabled: Boolean,
    commentsError: Boolean,
    cardColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (card) {
        MetaCard.Description -> DescriptionPreviewCard(
            video = video,
            details = details,
            cardColor = cardColor,
            enabled = enabled,
            onClick = onClick,
            modifier = modifier
        )

        MetaCard.Comments -> CommentsPreviewCard(
            comments = comments,
            count = if (totalCount > 0) totalCount else comments.size,
            loading = commentsLoading,
            disabled = commentsDisabled,
            error = commentsError,
            cardColor = cardColor,
            enabled = enabled,
            onClick = onClick,
            modifier = modifier
        )
    }
}

@Composable
private fun DescriptionPreviewCard(
    video: VideoItem,
    details: VideoDetails?,
    cardColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val description = details?.description
        ?.takeIf { it.isNotBlank() }
        ?: video.description.takeIf { it.isNotBlank() }
        ?: "Không có mô tả cho video này."
    val canExpand = description.length > 120 || description.count { it == '\n' } > 2

    Surface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        color = cardColor,
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
        ) {
            Text(
                text = "Giới thiệu",
                color = colorScheme.onSurface,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = description,
                color = colorScheme.onSurface,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            if (canExpand) {
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "Xem thêm",
                    color = colorScheme.onSurface,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun CommentsPreviewCard(
    comments: List<CommentItem>,
    count: Int,
    loading: Boolean,
    disabled: Boolean,
    error: Boolean,
    cardColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        color = cardColor,
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bình luận",
                    color = colorScheme.onSurface,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium
                )
                if (count > 0) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = formatCompactCount(count.toLong()),
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "Xem tất cả",
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            when {
                disabled -> PreviewNote("Bình luận đã bị tắt cho video này.")
                loading && comments.isEmpty() -> PreviewNote("Đang tải bình luận…")
                error && comments.isEmpty() -> PreviewNote("Không tải được bình luận.")
                comments.isEmpty() -> PreviewNote("Chưa có bình luận nào.")
                else -> comments.take(2).forEach { comment ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ChannelAvatar(
                            name = comment.author,
                            size = 24.dp,
                            avatarUrl = comment.avatarUrl
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Text(
                            text = comment.text,
                            color = colorScheme.onSurface,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewNote(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )
}

/* ------------------------------------------------------------------------- */
/* Bottom sheet: Giới thiệu • Bình luận • Danh sách kết hợp                    */
/* ------------------------------------------------------------------------- */

/**
 * Sheet "Giới thiệu" giống YouTube: bo góc, kéo lên chiếm gần toàn màn hình và
 * phủ lên mọi thứ phía sau. Nội dung gồm kênh, lượt xem/ngày đăng/lượt thích
 * và toàn bộ mô tả, không cắt dòng.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoDescriptionSheet(
    video: VideoItem,
    details: VideoDetails?,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val description = details?.description
        ?.takeIf { it.isNotBlank() }
        ?: video.description.takeIf { it.isNotBlank() }
        ?: "Không có mô tả cho video này."
    val views = details?.viewCount
        ?.takeIf { it > 0 }
        ?.let { "${formatCompactCount(it)} lượt xem" }
        ?: video.viewCount
    val metaLine = listOfNotNull(
        views.takeIf { it.isNotBlank() },
        details?.publishedTime?.takeIf { it.isNotBlank() },
        details?.likeCount
            ?.takeIf { it > 0 }
            ?.let { "${formatCompactCount(it)} lượt thích" }
    ).joinToString(" • ")
    val sheetColor = if (isSystemInDarkTheme()) {
        colorScheme.surfaceContainerHigh
    } else {
        colorScheme.surface
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChannelAvatar(
                    name = video.channelTitle,
                    size = 40.dp,
                    avatarUrl = details?.channelAvatarUrl.orEmpty()
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.channelTitle,
                        color = colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (metaLine.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = metaLine,
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Đóng",
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(
                color = colorScheme.outlineVariant.copy(alpha = 0.6f)
            )
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Giới thiệu",
                color = colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                color = colorScheme.onSurface,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
    }
}

/**
 * Sheet "Bình luận" giống YouTube: phủ lên toàn bộ màn hình, có ô soạn bình
 * luận, toàn bộ bình luận đã tải và nút tải thêm ở cuối.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommentsSheet(
    video: VideoItem,
    comments: List<CommentItem>,
    commentsLoading: Boolean,
    commentsHasMore: Boolean,
    commentsTotal: Int,
    commentsDisabled: Boolean,
    commentsError: Boolean,
    commentReplies: Map<String, List<CommentItem>>,
    replyLoading: Set<String>,
    replyHasMore: Set<String>,
    replyError: Set<String>,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onLoadReplies: (String) -> Unit,
    onRetryReplies: (String) -> Unit,
    onOpenOnYouTube: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val count = if (commentsTotal > 0) commentsTotal else comments.size
    val sheetColor = if (isSystemInDarkTheme()) {
        colorScheme.surfaceContainerHigh
    } else {
        colorScheme.surface
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bình luận",
                    color = colorScheme.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (count > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatCompactCount(count.toLong()),
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 14.sp
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Đóng",
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            CommentsSection(
                video = video,
                comments = comments,
                totalCount = commentsTotal,
                loading = commentsLoading,
                hasMore = commentsHasMore,
                disabled = commentsDisabled,
                error = commentsError,
                commentReplies = commentReplies,
                replyLoading = replyLoading,
                replyHasMore = replyHasMore,
                replyError = replyError,
                onLoadMore = onLoadMore,
                onRetry = onRetry,
                onLoadReplies = onLoadReplies,
                onRetryReplies = onRetryReplies,
                onOpenOnYouTube = onOpenOnYouTube,
                showHeader = false
            )
        }
    }
}

/**
 * Sheet "Danh sách kết hợp" giống YouTube: nổi lên từ đáy màn hình, có bìa
 * ghép, tên mix và toàn bộ danh sách theo đúng thứ tự (kể cả video đã phát).
 * Video đang phát được đánh dấu đỏ như trong ứng dụng thật.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MixQueueSheet(
    video: VideoItem,
    mix: MixPlaylist,
    queue: List<VideoItem>,
    onSelectVideo: (VideoItem) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val sheetColor = if (isSystemInDarkTheme()) {
        colorScheme.surfaceContainerHigh
    } else {
        colorScheme.surface
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetColor
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MixCover(
                    videos = queue.take(4),
                    modifier = Modifier
                        .width(96.dp)
                        .aspectRatio(16f / 9f)
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = mixDisplayTitle(mix.title, video.title),
                        color = colorScheme.onSurface,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Danh sách kết hợp • ${queue.size} video",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Đóng",
                        tint = colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(
                color = colorScheme.outlineVariant.copy(alpha = 0.6f)
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(
                    count = queue.size,
                    key = { index -> "sheet_mix_${queue[index].id}" }
                ) { index ->
                    val mixVideo = queue[index]
                    MixQueueRow(
                        video = mixVideo,
                        position = index + 1,
                        isCurrent = mixVideo.id == video.id,
                        onClick = { onSelectVideo(mixVideo) }
                    )
                }
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Video tiếp theo • Danh sách kết hợp                                        */
/* ------------------------------------------------------------------------- */

/**
 * Toàn bộ phần "Video tiếp theo" dùng chung cho cả bố cục điện thoại và
 * tablet.
 *
 * Giống YouTube: "Danh sách kết hợp" chỉ hiện một thẻ; chạm vào thẻ sẽ mở
 * bottom sheet danh sách phát nổi lên từ đáy màn hình. Phía dưới luôn là các
 * video gợi ý kế tiếp như bản cũ.
 */
private fun LazyListScope.upNextSection(
    video: VideoItem,
    mixPlaylist: MixPlaylist?,
    mixQueue: List<VideoItem>,
    related: List<VideoItem>,
    onOpenMixSheet: () -> Unit,
    isAutoNextEnabled: Boolean,
    favoriteIds: Set<String>,
    watchLaterIds: Set<String>,
    watchProgress: Map<String, Float>,
    onToggleAutoNext: () -> Unit,
    onSelectVideo: (VideoItem) -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    showTopDivider: Boolean
) {
    item(key = "up_next_header") {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            if (showTopDivider) {
                Spacer(modifier = Modifier.height(4.dp))
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
            }
            UpNextHeader(
                isAutoNextEnabled = isAutoNextEnabled,
                onToggleAutoNext = onToggleAutoNext
            )
        }
    }

    if (mixPlaylist != null && mixQueue.isNotEmpty()) {
        item(key = "mix_header") {
            MixHeaderCard(
                video = video,
                mix = mixPlaylist,
                queue = mixQueue,
                onClick = onOpenMixSheet,
                modifier = Modifier.padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = 8.dp
                )
            )
        }
    }

    if (related.isNotEmpty()) {
        item(key = "related_header") {
            RelatedVideosHeader(
                showDivider = mixQueue.isNotEmpty(),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        items(
            count = related.size,
            key = { index -> "related_${related[index].id}" }
        ) { index ->
            val relVideo = related[index]
            VideoCard(
                video = relVideo,
                onClick = { onSelectVideo(relVideo) },
                onToggleFavorite = { onToggleFavorite(relVideo) },
                onToggleWatchLater = { onToggleWatchLater(relVideo) },
                isFavorite = favoriteIds.contains(relVideo.id),
                isWatchLater = watchLaterIds.contains(relVideo.id),
                compact = true,
                progressFraction = watchProgress[relVideo.id] ?: 0f,
                modifier = Modifier
                    .animateItem()
                    .padding(horizontal = 16.dp)
            )
        }
    }
}

@Composable
private fun UpNextHeader(
    isAutoNextEnabled: Boolean,
    onToggleAutoNext: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Video tiếp theo",
            color = colorScheme.onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium
        )

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = "Tự động phát",
            color = colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.width(2.dp))
        Switch(
            checked = isAutoNextEnabled,
            onCheckedChange = { onToggleAutoNext() },
            modifier = Modifier.scale(0.75f),
            colors = SwitchDefaults.colors(
                checkedThumbColor = colorScheme.onPrimary,
                checkedTrackColor = colorScheme.primary,
                uncheckedThumbColor = colorScheme.outline,
                uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                uncheckedBorderColor = colorScheme.outline
            )
        )
    }
}

/**
 * Tiêu đề mix kiểu YouTube: bìa ghép từ thumbnail, tên "Danh sách kết hợp – …"
 * và dòng phụ đề do YouTube tạo. Tên thô từ NewPipe có thể là "Mix - …" nên
 * được chuẩn hoá sang tiếng Việt giống ứng dụng YouTube.
 *
 * Cả thẻ là một nút: chạm để mở bottom sheet danh sách phát nổi lên từ đáy
 * màn hình, đúng kiểu playlist panel của YouTube.
 */
@Composable
private fun MixHeaderCard(
    video: VideoItem,
    mix: MixPlaylist,
    queue: List<VideoItem>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val cardColor = if (isSystemInDarkTheme()) {
        colorScheme.surfaceContainerHigh
    } else {
        colorScheme.surfaceContainer
    }
    val currentIndex = queue.indexOfFirst { it.id == video.id }
    val subtitle = if (currentIndex >= 0) {
        "Đang phát ${currentIndex + 1}/${queue.size}"
    } else {
        "${queue.size} video • YouTube tạo cho riêng bạn"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = cardColor,
        shape = RoundedCornerShape(12.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MixCover(
                videos = queue.ifEmpty { listOf(video) }.take(4),
                modifier = Modifier
                    .width(112.dp)
                    .aspectRatio(16f / 9f)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = mixDisplayTitle(mix.title, video.title),
                    color = colorScheme.onSurface,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = "Mở danh sách kết hợp",
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/**
 * Một dòng trong "Danh sách kết hợp" đúng kiểu YouTube: số thứ tự ở lề trái,
 * thumbnail 16:9 kèm thời lượng ở góc phải, tiêu đề và tên kênh ở bên cạnh.
 *
 * Video đang phát giữ nguyên số thứ tự trong danh sách nhưng số được thay bằng
 * tam giác phát màu đỏ; thumbnail có thêm nhãn "Đang phát" và cả hàng dùng nền
 * xám nhạt giống playlist panel của YouTube. Video đã phát trước đó vẫn hiện
 * bình thường, chỉ khác là không được đánh dấu.
 */
@Composable
private fun MixQueueRow(
    video: VideoItem,
    position: Int,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val rowColor = if (isCurrent) {
        if (isSystemInDarkTheme()) Color(0xFF383838) else Color(0xFFF2F2F2)
    } else {
        Color.Transparent
    }
    val hasDuration = video.duration.isNotBlank() && video.duration != "--:--"

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(rowColor)
            .clickable(enabled = !isCurrent, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.width(24.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isCurrent) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Đang phát",
                    tint = YouTubeRed,
                    modifier = Modifier.size(14.dp)
                )
            } else {
                Text(
                    text = position.toString(),
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .width(100.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(colorScheme.surfaceContainerHighest)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(video.thumbnailUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = video.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            if (hasDuration) {
                Text(
                    text = video.duration,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .background(Color(0xCC000000), RoundedCornerShape(3.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }

            if (isCurrent) {
                Text(
                    text = "Đang phát",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                        .background(Color(0xCC000000), RoundedCornerShape(3.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                color = colorScheme.onSurface,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = video.channelTitle,
                color = colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RelatedVideosHeader(
    showDivider: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth()) {
        if (showDivider) {
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(
                color = colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
        }
        Text(
            text = "Video liên quan",
            color = colorScheme.onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
        )
    }
}

/* ------------------------------------------------------------------------- */
/* Bình luận thật                                                             */
/* ------------------------------------------------------------------------- */

@Composable
private fun CommentsSection(
    video: VideoItem,
    comments: List<CommentItem>,
    totalCount: Int,
    loading: Boolean,
    hasMore: Boolean,
    disabled: Boolean,
    error: Boolean,
    commentReplies: Map<String, List<CommentItem>>,
    replyLoading: Set<String>,
    replyHasMore: Set<String>,
    replyError: Set<String>,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onLoadReplies: (String) -> Unit,
    onRetryReplies: (String) -> Unit,
    onOpenOnYouTube: (String?) -> Unit,
    showHeader: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val count = if (totalCount > 0) totalCount else comments.size

    Column(modifier = Modifier.fillMaxWidth()) {
        if (showHeader) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bình luận",
                    color = colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                )
                if (count > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatCompactCount(count.toLong()),
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 14.sp
                    )
                }
            }
        }

        if (!disabled) {
            CommentComposer(onClick = { onOpenOnYouTube(null) })
            Spacer(modifier = Modifier.height(8.dp))
        }

        when {
            disabled -> CommentsNote("Bình luận đã bị tắt cho video này.")
            loading && comments.isEmpty() -> CommentSkeleton()
            error && comments.isEmpty() -> CommentsError(onRetry)
            comments.isEmpty() -> CommentsNote("Chưa có bình luận nào.")
            else -> {
                comments.forEach { comment ->
                    CommentRow(
                        comment = comment,
                        replies = commentReplies[comment.id],
                        repliesLoading = comment.id in replyLoading,
                        repliesHasMore = comment.id in replyHasMore,
                        repliesError = comment.id in replyError,
                        onLoadReplies = { onLoadReplies(comment.id) },
                        onRetryReplies = { onRetryReplies(comment.id) },
                        onOpenOnYouTube = onOpenOnYouTube
                    )
                }

                when {
                    loading -> CommentsLoading("Đang tải thêm bình luận…")
                    error -> CommentsError(onRetry, compact = true)
                    hasMore -> Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TextButton(onClick = onLoadMore) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Xem thêm bình luận",
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentComposer(onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.AccountCircle,
            contentDescription = null,
            tint = colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp)
        )

        Spacer(modifier = Modifier.width(16.dp))

        Surface(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onClick),
            color = Color.Transparent,
            border = BorderStroke(
                width = 1.dp,
                color = colorScheme.outlineVariant
            ),
            shape = RoundedCornerShape(18.dp)
        ) {
            Text(
                text = "Thêm bình luận trên YouTube",
                color = colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun CommentRow(
    comment: CommentItem,
    replies: List<CommentItem>?,
    repliesLoading: Boolean,
    repliesHasMore: Boolean,
    repliesError: Boolean,
    onLoadReplies: () -> Unit,
    onRetryReplies: () -> Unit,
    onOpenOnYouTube: (String?) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val likeLabel = comment.likeText.ifBlank {
        formatCompactCount(comment.likeCount.toLong())
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        ChannelAvatar(
            name = comment.author,
            size = 40.dp,
            avatarUrl = comment.avatarUrl
        )

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            if (comment.isPinned) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PushPin,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Đã ghim",
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = comment.author,
                    color = colorScheme.onSurface,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                if (comment.isVerified) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Filled.Verified,
                        contentDescription = "Đã xác minh",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }

                if (comment.isChannelOwner) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        color = colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = "Tác giả",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }

                if (comment.publishedTime.isNotBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = comment.publishedTime,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(5.dp))

            Text(
                text = comment.text,
                color = colorScheme.onSurface,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.ThumbUpOffAlt,
                    contentDescription = "Thích bình luận",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                if (likeLabel.isNotBlank()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = likeLabel,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }

                Spacer(modifier = Modifier.width(20.dp))

                Icon(
                    imageVector = Icons.Outlined.ThumbDownOffAlt,
                    contentDescription = "Không thích bình luận",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )

                Spacer(modifier = Modifier.width(20.dp))

                Text(
                    text = "Phản hồi",
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onOpenOnYouTube(comment.id) }
                )

                if (comment.isHeartedByUploader) {
                    Spacer(modifier = Modifier.width(12.dp))
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = "Tác giả đã thích",
                        tint = YouTubeRed,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            if (comment.replyCount > 0 || comment.hasReplies || replies != null) {
                RepliesSection(
                    replyCount = comment.replyCount,
                    replies = replies,
                    loading = repliesLoading,
                    hasMore = repliesHasMore,
                    error = repliesError,
                    onLoadReplies = onLoadReplies,
                    onRetryReplies = onRetryReplies,
                    onOpenOnYouTube = onOpenOnYouTube
                )
            }
        }
    }
}

@Composable
private fun RepliesSection(
    replyCount: Int,
    replies: List<CommentItem>?,
    loading: Boolean,
    hasMore: Boolean,
    error: Boolean,
    onLoadReplies: () -> Unit,
    onRetryReplies: () -> Unit,
    onOpenOnYouTube: (String?) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    Column(
        modifier = Modifier.padding(
            start = 16.dp,
            top = 4.dp
        )
    ) {
        when {
            replies == null && loading -> CommentsLoading("Đang tải phản hồi…")
            replies == null && error -> TextButton(
                onClick = onRetryReplies,
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "Không tải được phản hồi. Thử lại",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            replies == null -> Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onLoadReplies)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (replyCount > 0) {
                        "Xem $replyCount câu trả lời"
                    } else {
                        "Xem câu trả lời"
                    },
                    color = colorScheme.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            else -> {
                replies.forEach { reply ->
                    ReplyRow(
                        reply = reply,
                        onOpenOnYouTube = onOpenOnYouTube
                    )
                }

                when {
                    loading -> CommentsLoading("Đang tải thêm phản hồi…")
                    error -> TextButton(
                        onClick = onRetryReplies,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Không tải được phản hồi. Thử lại",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    hasMore -> TextButton(
                        onClick = onLoadReplies,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Xem thêm phản hồi",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplyRow(
    reply: CommentItem,
    onOpenOnYouTube: (String?) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val likeLabel = reply.likeText.ifBlank {
        formatCompactCount(reply.likeCount.toLong())
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        ChannelAvatar(
            name = reply.author,
            size = 24.dp,
            avatarUrl = reply.avatarUrl
        )

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = reply.author,
                    color = colorScheme.onSurface,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (reply.isVerified) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Filled.Verified,
                        contentDescription = "Đã xác minh",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp)
                    )
                }
                if (reply.isChannelOwner) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        color = colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = "Tác giả",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 9.sp,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                if (reply.publishedTime.isNotBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = reply.publishedTime,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = reply.text,
                color = colorScheme.onSurface,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.ThumbUpOffAlt,
                    contentDescription = "Thích phản hồi",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                if (likeLabel.isNotBlank()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = likeLabel,
                        color = colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }

                Spacer(modifier = Modifier.width(18.dp))

                Icon(
                    imageVector = Icons.Outlined.ThumbDownOffAlt,
                    contentDescription = "Không thích phản hồi",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )

                Spacer(modifier = Modifier.width(18.dp))

                Text(
                    text = "Phản hồi",
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onOpenOnYouTube(reply.id) }
                )
            }
        }
    }
}

@Composable
private fun CommentSkeleton() {
    val colorScheme = MaterialTheme.colorScheme
    val placeholder = colorScheme.surfaceContainerHigh

    Column(modifier = Modifier.fillMaxWidth()) {
        repeat(3) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(placeholder)
                )

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .width(120.dp)
                            .height(11.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(placeholder)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(placeholder)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(placeholder)
                    )
                }
            }
        }
    }
}

@Composable
private fun CommentsLoading(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun CommentsNote(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
        modifier = Modifier.padding(vertical = 10.dp)
    )
}

@Composable
private fun CommentsError(onRetry: () -> Unit, compact: Boolean = false) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (compact) 4.dp else 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Không tải được bình luận.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp
        )
        TextButton(onClick = onRetry) {
            Text("Thử lại")
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Hẹn giờ tắt                                                                */
/* ------------------------------------------------------------------------- */

@Composable
fun SleepTimerDialog(
    currentMinutes: Int,
    onSelectMinutes: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = colorScheme.surfaceContainerHigh,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.AccessTime,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Hẹn giờ tắt ứng dụng",
                    color = colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Tự động dừng phát nhạc/video khi hết thời gian, giúp bạn ngủ ngon không tốn pin.",
                    color = colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(6.dp))
                listOf(
                    0 to "Tắt hẹn giờ",
                    15 to "15 phút",
                    30 to "30 phút",
                    45 to "45 phút",
                    60 to "60 phút"
                ).forEach { (min, title) ->
                    val isSelected = currentMinutes == min
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectMinutes(min) },
                        color = if (isSelected) {
                            colorScheme.secondaryContainer
                        } else {
                            Color.Transparent
                        },
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = title,
                            color = if (isSelected) {
                                colorScheme.onSecondaryContainer
                            } else {
                                colorScheme.onSurface
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) {
                                FontWeight.SemiBold
                            } else {
                                FontWeight.Normal
                            },
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Đóng", color = colorScheme.primary)
            }
        }
    )
}
