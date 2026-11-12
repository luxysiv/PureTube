package com.luxysiv.puretube.ui.player

import android.app.ActivityManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.PlaybackPlan
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PlayerPipActionReceiver
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.player.QueueUiState
import com.luxysiv.puretube.ui.base.PageActivity
import com.luxysiv.puretube.ui.components.watchProgressMap
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Trang xem video - Activity riêng với [PlayerViewModel].
 *
 * Giao diện là XML View native ([PlayerNativeView] + [PlayerHudView]); Activity
 * chỉ quan sát StateFlow của ViewModel, chuyển thao tác người dùng thành lời gọi
 * ViewModel và xử lý các hành vi đặc thù: toàn màn hình, giữ màn hình sáng, PiP.
 */
class PlayerActivity : AppCompatActivity() {

    private val viewModel: PlayerViewModel by viewModels()

    private lateinit var playerView: PlayerNativeView

    private var currentState = PurePlayerState()
    private var currentPosition = PlaybackPosition()
    private var currentPlan: PlaybackPlan? = null
    private var currentQueue = QueueUiState()

    private var playbackFailed = false
    private var failureDetail: String? = null

    private var favoriteIds: Set<String> = emptySet()
    private var watchLaterIds: Set<String> = emptySet()
    private var watchProgress: Map<String, Float> = emptyMap()

    private var lastFullscreen = false
    private var lastOrientation = Configuration.ORIENTATION_UNDEFINED

    /**
     * PiP được yêu cầu từ nút bấm (khác với tự vào PiP khi người dùng vuốt về
     * Home). Chỉ trường hợp này mới cần chủ động đưa app ra nền.
     */
    private var pipRequestedByUser = false

    /** Activity đã ở trong PiP và cần nhận biết lần resume tiếp theo. */
    private var waitingForPipExpand = false

    /**
     * Người dùng đã mở rộng cửa sổ PiP. Lúc này PlayerActivity nằm ở task PiP
     * riêng, còn trang nền vẫn ở task cũ phía sau; khi PlayerActivity kết thúc
     * phải đưa task trang nền lên lại thay vì để người dùng rơi ra Home.
     */
    private var pipExpanded = false

    /** Ảnh chụp các nguồn cần cho một lần [renderPlayer]. */
    private data class RenderInputs(
        val state: PurePlayerState,
        val plan: PlaybackPlan?,
        val failed: Boolean,
        val failureDetail: String?
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lastOrientation = resources.configuration.orientation

        // Cửa sổ đục: nền do layout trang xem vẽ, không đặt nền trong suốt để
        // PiP không bị đen (Android không hỗ trợ cửa sổ trong suốt cho PiP).
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        // Cho video tràn vào vùng tai thỏ ở landscape; inset trái/phải sẽ được
        // chuyển cho HUD và nội dung cuộn để không che nút.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        // Thanh trạng thái trong suốt giờ nằm trên nền pure_background (không
        // còn đè lên video), nên icon phải đổi màu theo theme sáng/tối.
        setSystemBarIconsLight(!isNightMode())

        playerView = PlayerNativeView(this)
        setContentView(playerView)
        applyWindowInsets()

        bindCallbacks()
        // Chụp trang phía sau ngay khi mở trình phát (trang còn nguyên bố cục)
        // để hiệu ứng thu nhỏ có nền thật thay vì nền trắng của cửa sổ. Đẩy
        // sang frame kế tiếp để việc chụp không làm chậm frame đầu của player.
        // Đọc rồi xoá cờ: Intent được giữ lại qua các lần tạo lại Activity, nếu
        // để nguyên thì xoay máy/đổi cấu hình sẽ phát lại hiệu ứng mở rộng.
        val expandFromMiniPlayer = intent.getBooleanExtra(
            EXTRA_EXPAND_FROM_MINI_PLAYER,
            false
        )
        intent.removeExtra(EXTRA_EXPAND_FROM_MINI_PLAYER)
        playerView.post {
            playerView.prepareMinimizeBackdrop()
            // Mở từ mini player: chạy đúng phép biến đổi của lúc thu nhỏ theo
            // chiều ngược lại, thay vì hiện trang đầy đủ ngay lập tức.
            if (expandFromMiniPlayer) playerView.expandFromMiniPlayer()
        }
        registerBackNavigation()
        observeState()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Activity đang mở (singleTop) và người dùng lại bấm mini player: chạy
        // đúng hiệu ứng mở rộng thay vì bỏ qua Intent mới.
        val expandFromMiniPlayer = intent.getBooleanExtra(
            EXTRA_EXPAND_FROM_MINI_PLAYER,
            false
        )
        intent.removeExtra(EXTRA_EXPAND_FROM_MINI_PLAYER)
        if (expandFromMiniPlayer) {
            playerView.post {
                playerView.prepareMinimizeBackdrop()
                playerView.expandFromMiniPlayer()
            }
        }
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(playerView) { _, insets ->
            playerView.applyWindowInsets(insets)
            insets
        }
        ViewCompat.requestApplyInsets(playerView)
    }

    private fun bindCallbacks() {
        playerView.onTogglePlayPause = viewModel::togglePlayPause
        playerView.onSeekTo = viewModel::seekTo
        playerView.onForward10 = viewModel::forward10Seconds
        playerView.onRewind10 = viewModel::rewind10Seconds
        playerView.onToggleFullscreen = viewModel::toggleFullscreen
        playerView.onSkipSponsor = viewModel::skipCurrentSponsorSegment
        playerView.onUnskipSponsor = viewModel::unskipCurrentSponsorSegment
        playerView.onClose = { finishPlayer() }
        playerView.minimizeTargetProvider = {
            PageActivity.latestVisiblePage()?.miniPlayerVideoBoundsOnScreen()
        }
        playerView.minimizeBackdropProvider = {
            PageActivity.latestVisiblePage()?.minimizeBackdrop()
        }
        playerView.onEnterPiP = { enterPiPMode() }
        playerView.onPrevious = viewModel::playPreviousVideo
        playerView.onNext = { viewModel.playNextVideo(force = true) }
        playerView.onRetry = viewModel::retryPlayback
        playerView.onSetAutoPlayMode = viewModel::setAutoPlayMode

        playerView.onToggleFavorite = viewModel::toggleFavorite
        playerView.onToggleWatchLater = viewModel::toggleWatchLater
        playerView.onPlayNext = viewModel::playNextInQueue
        playerView.onAddToQueue = viewModel::addToQueue
        playerView.onToggleBackgroundPlay = viewModel::toggleBackgroundPlay
        // Tỉ lệ video chỉ biết sau khi Media3 giải mã khung hình đầu; cập nhật
        // lại tham số PiP để cửa sổ không bị kẹt ở 16:9 với video dọc.
        playerView.onPipParamsInvalidated = { updatePipParams() }
        playerView.onShowSleepTimer = { showSleepTimerDialog() }
        playerView.onSetSleepTimer = viewModel::setSleepTimer
        playerView.onSelectVideo = { video -> viewModel.playVideo(video) }

        playerView.onLoadMoreComments = viewModel::loadMoreComments
        playerView.onRetryComments = viewModel::retryComments
        playerView.onLoadReplies = viewModel::loadReplies
        playerView.onRetryReplies = viewModel::retryReplies
        playerView.onOpenCommentsOnYouTube = { commentId ->
            openOnYouTube(commentId)
        }

        playerView.onSetPlaybackSpeed = viewModel::setPlaybackSpeed
        playerView.onSetPlaybackPitch = viewModel::setPlaybackPitch
        playerView.onToggleSkipSilence = viewModel::toggleSkipSilence
        playerView.onResetPlaybackParameters = viewModel::resetPlaybackParameters
        playerView.onSetQuality = viewModel::setQuality
        playerView.onToggleCaptions = viewModel::toggleCaptions
        playerView.onSelectCaptionLanguage = viewModel::setCaptionLanguage
    }

    // ------------------------------------------------------------------
    // Quan sát trạng thái
    // ------------------------------------------------------------------

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    // Gộp 4 nguồn ảnh hưởng trực tiếp tới khung hình thành một
                    // collector để mỗi thay đổi chỉ render đúng một lần.
                    combine(
                        viewModel.playerState,
                        viewModel.playbackPlan,
                        viewModel.playbackFailed,
                        viewModel.playbackFailureDetail
                    ) { state, plan, failed, detail ->
                        RenderInputs(state, plan, failed, detail)
                    }.collect { input ->
                        currentState = input.state
                        currentPlan = input.plan
                        playbackFailed = input.failed
                        failureDetail = input.failureDetail
                        // Player có thể được tạo lại khi engine khởi động.
                        playerView.bindPlayer(viewModel.player)
                        if (input.state.currentVideo == null) {
                            finish()
                            return@collect
                        }
                        renderPlayer()
                        applyKeepScreenOn()
                        if (applyFullscreenUi(input.state.isFullscreen)) {
                            // Thanh hệ thống vừa ẩn/hiện: áp lại inset sau khi cờ
                            // toàn màn hình đổi để nội dung không dùng inset cũ.
                            playerView.onWindowConfigurationChanged()
                        }
                    }
                }
                launch {
                    viewModel.position.collect { position ->
                        currentPosition = position
                        playerView.updatePosition(position)
                    }
                }
                launch {
                    viewModel.queueState.collect { queue ->
                        currentQueue = queue
                        playerView.updateQueue(
                            queue = queue,
                            favoriteIds = favoriteIds,
                            watchLaterIds = watchLaterIds,
                            watchProgress = watchProgress
                        )
                    }
                }
                launch {
                    viewModel.videoDetails.collect { details ->
                        playerView.updateDetails(details)
                    }
                }
                launch {
                    viewModel.favoriteIds.collect { ids ->
                        favoriteIds = ids
                        syncLibraryState()
                    }
                }
                launch {
                    viewModel.watchLaterIds.collect { ids ->
                        watchLaterIds = ids
                        syncLibraryState()
                    }
                }
                launch {
                    viewModel.history.collect { history ->
                        watchProgress = watchProgressMap(history)
                        syncLibraryState()
                    }
                }
                launch {
                    viewModel.commentsState.collect { state ->
                        playerView.updateComments(state)
                    }
                }
                launch {
                    viewModel.message.collect { text ->
                        if (text != null) {
                            Snackbar.make(playerView, text, Snackbar.LENGTH_SHORT).show()
                            viewModel.consumeMessage()
                        }
                    }
                }
            }
        }
    }

    private fun renderPlayer() {
        playerView.updatePlayerState(
            state = currentState,
            position = currentPosition,
            plan = currentPlan,
            playbackFailed = playbackFailed,
            failureDetail = failureDetail
        )
        updatePipParams()
    }

    private fun syncLibraryState() {
        playerView.updateQueue(
            queue = currentQueue,
            favoriteIds = favoriteIds,
            watchLaterIds = watchLaterIds,
            watchProgress = watchProgress
        )
    }

    // ------------------------------------------------------------------
    // Hộp thoại
    // ------------------------------------------------------------------

    private fun showSleepTimerDialog() {
        val options = listOf(
            0 to getString(R.string.settings_off),
            15 to getString(R.string.player_minutes, 15),
            30 to getString(R.string.player_minutes, 30),
            45 to getString(R.string.player_minutes, 45),
            60 to getString(R.string.player_minutes, 60)
        )
        val selected = options.indexOfFirst { it.first == currentState.sleepTimerMinutes }
            .coerceAtLeast(0)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_sleep_title)
            .setSingleChoiceItems(
                options.map { it.second }.toTypedArray(),
                selected
            ) { dialog, which ->
                viewModel.setSleepTimer(options[which].first)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.settings_close, null)
            .show()
    }

    private fun openOnYouTube(commentId: String?) {
        val video = currentState.currentVideo ?: return
        val url = if (commentId.isNullOrBlank()) {
            video.shareUrl
        } else {
            "${video.shareUrl}&lc=$commentId"
        }
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    // ------------------------------------------------------------------
    // Toàn màn hình / PiP / giữ màn hình sáng
    // ------------------------------------------------------------------

    /** @return true nếu trạng thái toàn màn hình vừa thay đổi. */
    private fun applyFullscreenUi(fullscreen: Boolean): Boolean {
        if (fullscreen == lastFullscreen) return false
        lastFullscreen = fullscreen
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            // Thanh hệ thống hiện tạm khi vuốt nằm trên video tối, nên icon phải
            // sáng bất kể theme sáng/tối của ứng dụng.
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            val lightIcons = !isNightMode()
            controller.isAppearanceLightStatusBars = lightIcons
            controller.isAppearanceLightNavigationBars = lightIcons
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        return true
    }

    private fun isNightMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun setSystemBarIconsLight(light: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }

    private fun applyKeepScreenOn() {
        if (currentState.isPlaying) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun enterPiPMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || isInPictureInPictureMode) return
        playerView.dismissSheets()
        // Đánh dấu trước khi gọi: callback vào PiP có thể chạy ngay sau đó.
        pipRequestedByUser = true
        val entered = runCatching {
            enterPictureInPictureMode(buildPipParams(autoEnter = false))
        }.getOrDefault(false)
        if (!entered) pipRequestedByUser = false
    }

    /**
     * Đưa task chứa trang nằm dưới PlayerActivity xuống nền.
     *
     * PiP chỉ ghim Activity trên cùng; các Activity còn lại trong task cũ vẫn
     * ở nguyên và sẽ lộ ra phía sau cửa sổ PiP. Đưa task đó xuống nền giúp PiP
     * nổi trên Home (hoặc ứng dụng trước đó), đúng nghĩa "thoát khỏi app".
     * Nếu không tìm được trang nền (ví dụ mở Player từ deep link), mở màn hình
     * Home làm phương án dự phòng.
     */
    private fun movePageTaskToBack() {
        if (isFinishing || isDestroyed) return
        val page = PageActivity.latestVisiblePage()
        if (page != null && page.moveTaskToBack(true)) return
        runCatching {
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /**
     * Đưa task chứa trang nền trở lại trước khi PlayerActivity kết thúc.
     *
     * PiP tách PlayerActivity sang một task riêng. Khi người dùng mở rộng PiP
     * rồi thoát, task PiP bị xoá; nếu không đưa task trang nền lên, họ sẽ bị
     * đẩy ra Home thay vì quay lại trang đang xem.
     */
    private fun restorePageTask() {
        val page = PageActivity.latestVisiblePage() ?: return
        val activityManager = getSystemService(ActivityManager::class.java) ?: return
        val task = activityManager.appTasks.firstOrNull {
            it.taskInfo.taskId == page.taskId
        } ?: return
        runCatching { task.moveToFront() }
    }

    /** Cập nhật tham số PiP (tỉ lệ thật, nút điều khiển, tự động vào PiP). */
    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            setPictureInPictureParams(
                buildPipParams(
                    // Trong PiP vẫn phải cập nhật để icon play/pause khớp trạng
                    // thái sau khi bấm nút; chỉ tắt auto-enter khi đã ở trong PiP.
                    autoEnter = !isInPictureInPictureMode &&
                        currentState.isPlaying &&
                        viewModel.shouldAutoEnterPiP()
                )
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(autoEnter: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(pipAspectRatio())
            .setActions(pipActions())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
        }
        return builder.build()
    }

    private fun pipAspectRatio(): Rational {
        val ratio = playerView.videoAspectRatio
            ?.takeIf { it.isFinite() && it > 0f }
            ?: (16f / 9f)
        // PiP chỉ chấp nhận tỉ lệ trong khoảng 0.42–2.39.
        val milli = (ratio * 1000f).roundToInt().coerceIn(420, 2390)
        return Rational(milli, 1000)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun pipActions(): List<RemoteAction> {
        val toggleIcon = if (currentState.isPlaying) {
            R.drawable.ic_pause
        } else {
            R.drawable.ic_play_arrow
        }
        val toggleLabel = if (currentState.isPlaying) {
            R.string.player_pause
        } else {
            R.string.player_play
        }
        return listOf(
            pipAction(toggleIcon, toggleLabel, PlayerPipActionReceiver.ACTION_TOGGLE_PLAY, 1),
            pipAction(
                R.drawable.ic_skip_previous,
                R.string.player_previous,
                PlayerPipActionReceiver.ACTION_PREVIOUS,
                2
            ),
            pipAction(
                R.drawable.ic_skip_next,
                R.string.player_next,
                PlayerPipActionReceiver.ACTION_NEXT,
                3
            )
        )
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun pipAction(iconRes: Int, labelRes: Int, action: String, requestCode: Int): RemoteAction {
        val label = getString(labelRes)
        val intent = Intent(this, PlayerPipActionReceiver::class.java).setAction(action)
        val pending = PendingIntent.getBroadcast(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // PiP hiển thị icon trên nền tối: tô trắng để không bị chìm.
        val icon = Icon.createWithResource(this, iconRes).apply { setTint(Color.WHITE) }
        return RemoteAction(icon, label, label, pending)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
        playerView.setPipMode(isInPictureInPictureMode)
        if (isInPictureInPictureMode) {
            waitingForPipExpand = true
            pipExpanded = false
            if (pipRequestedByUser) {
                pipRequestedByUser = false
                // Chờ PiP tách Activity khỏi task xong rồi mới đưa trang nền
                // xuống dưới; gọi quá sớm có thể rơi vào lúc task chưa chuyển.
                playerView.post { movePageTaskToBack() }
            }
        } else {
            pipRequestedByUser = false
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()

        // API 31+ tự vào PiP qua setAutoEnterEnabled; chỉ cần đường thủ công
        // cho các bản Android cũ hơn.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return

        val playing = viewModel.playerState.value.isPlaying &&
            viewModel.playerState.value.currentVideo != null

        if (playing && viewModel.shouldAutoEnterPiP() && !isInPictureInPictureMode) {
            enterPiPMode()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val previousOrientation = lastOrientation
        lastOrientation = newConfig.orientation
        // Chỉ thoát toàn màn hình khi thực sự xoay từ ngang sang dọc. Các thay
        // đổi cấu hình khác (đổi cỡ chữ, cửa sổ nhiều mảnh, gập/mở máy…) vẫn
        // giữ nguyên chế độ toàn màn hình. Nếu giữ cờ fullscreen sau khi xoay
        // dọc, video sẽ phủ kín màn hình dọc bằng dải đen còn trang thông tin
        // biến mất — không hợp lý. Collector trạng thái tự tính lại bố cục khi
        // cờ đổi nên không cần xử lý thêm ở đây.
        if (previousOrientation == Configuration.ORIENTATION_LANDSCAPE &&
            newConfig.orientation == Configuration.ORIENTATION_PORTRAIT &&
            currentState.isFullscreen
        ) {
            viewModel.setFullscreen(false)
            return
        }
        playerView.onWindowConfigurationChanged()
    }

    override fun onStart() {
        super.onStart()
        applyKeepScreenOn()
        playerView.onResume()
    }

    override fun onResume() {
        super.onResume()
        // PiP pause Activity lại; resume nghĩa là người dùng đã mở rộng cửa sổ
        // (đóng PiP thì Activity bị finish chứ không resume).
        if (waitingForPipExpand && !isInPictureInPictureMode) {
            waitingForPipExpand = false
            pipExpanded = true
        }
    }

    override fun onStop() {
        super.onStop()
        // App không còn hiển thị: nhả cờ giữ sáng (sẽ bật lại ở onStart).
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onDestroy() {
        if (pipExpanded && isFinishing) restorePageTask()
        // Đóng PiP bằng nút X có thể không đi qua onPictureInPictureModeChanged;
        // xoá cờ để lần chuyển nền sau không bị coi là vẫn đang trong PiP.
        isInPipMode = false
        playerView.release()
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Điều hướng
    // ------------------------------------------------------------------

    /**
     * Đóng trang xem không kèm hiệu ứng chuyển Activity: hiệu ứng thu nhỏ đã
     * chạy xong bên trong [playerView] nên trang nền (có mini player) hiện ra
     * ngay tại đúng vị trí khung hình vừa thu nhỏ.
     */
    @Suppress("DEPRECATION")
    private fun finishPlayer() {
        if (isFinishing || isDestroyed) return
        finish()
        overridePendingTransition(0, 0)
    }

    /**
     * Back (nút, phím hay vuốt) dùng chung đúng một cơ chế với nút chevron và
     * thao tác kéo xuống: thu nhỏ cả trang về khung mini player rồi mới đóng
     * Activity. Không có nhánh animation riêng cho Back.
     *
     * Khi đang toàn màn hình, Back thoát toàn màn hình trước: khung mini player
     * nằm ở bố cục dọc nên không thể ánh xạ đúng vào cửa sổ ngang.
     */
    private fun registerBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (currentState.isFullscreen) {
                        viewModel.setFullscreen(false)
                    } else {
                        playerView.minimize()
                    }
                }
            }
        )
    }

    companion object {
        /**
         * Trang xem được mở từ mini player: chạy hiệu ứng mở rộng ngược với
         * hiệu ứng thu nhỏ thay vì hiện thẳng trang đầy đủ.
         */
        const val EXTRA_EXPAND_FROM_MINI_PLAYER =
            "com.luxysiv.puretube.extra.EXPAND_FROM_MINI_PLAYER"

        /**
         * Cờ để [com.luxysiv.puretube.PureTubeApplication] không coi việc vào
         * PiP là app chuyển xuống nền (tránh dừng phát khi "Phát trong nền" tắt).
         */
        @Volatile
        var isInPipMode: Boolean = false
            private set
    }
}
