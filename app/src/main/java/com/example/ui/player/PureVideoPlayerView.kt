package com.example.ui.player

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.adblock.AdBlockEngine
import com.example.player.PurePlayerState
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.EmeraldShield
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

private const val WATCH_PAGE_URL = "https://m.youtube.com/watch?v="

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PureVideoPlayerView(
    playerState: PurePlayerState,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Float) -> Unit,
    onForward10: () -> Unit,
    onRewind10: () -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onToggleFullscreen: () -> Unit,
    onClose: () -> Unit,
    onEnterPiP: () -> Unit,
    onTimeUpdate: (Float, Float) -> Unit,
    onPlayerStateChange: (Int) -> Unit,
    onAdBlocked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val videoId = playerState.currentVideo?.id ?: ""
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isControlsVisible by remember { mutableStateOf(true) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    // 0 = nhúng iframe (không quảng cáo), 1 = trang xem thật của YouTube (dự phòng)
    val adBlockTimestamps = remember { longArrayOf(0L) }

    // Trạng thái cho từng video: tự reset khi đổi video
    var usingFallbackPage by remember(videoId) { mutableStateOf(false) }
    var watchPageLoaded by remember(videoId) { mutableStateOf(false) }
    var playbackFailed by remember(videoId) { mutableStateOf(false) }

    // Xử lý sự kiện từ JS: nếu nhúng thất bại (timeout/lỗi) -> chuyển sang trang xem thật
    val handlePlaybackProblem = {
        if (videoId.isNotEmpty() && !usingFallbackPage) {
            usingFallbackPage = true
            watchPageLoaded = false
            webViewRef?.loadUrl(WATCH_PAGE_URL + videoId)
        } else if (usingFallbackPage && watchPageLoaded && !playbackFailed) {
            playbackFailed = true
            onPlayerStateChange(2)
        }
    }

    // Callback mới nhất, tránh để closure cũ khi recompose
    val jsEventHandler by rememberUpdatedState<(String, String) -> Unit>({ type, value ->
        when (type) {
            "time" -> {
                val parts = value.split("|")
                val current = parts.getOrNull(0)?.toFloatOrNull() ?: 0f
                val duration = parts.getOrNull(1)?.toFloatOrNull() ?: 0f
                onTimeUpdate(current, duration)
            }

            "state" -> onPlayerStateChange(value.toIntOrNull() ?: -1)

            "ready" -> {
                if (usingFallbackPage) watchPageLoaded = true
            }

            "fallback" -> watchPageLoaded = true

            "timeout", "error" -> handlePlaybackProblem()
        }
    })

    val bridge = remember {
        PureTubeJsBridge { type, value -> jsEventHandler(type, value) }
    }

    // Giá trị.isPlaying mới nhất để các callback của WebView không đọc nhầm snapshot cũ
    val currentIsPlaying by rememberUpdatedState(playerState.isPlaying)

    fun loadEmbedPage(targetId: String, autoPlay: Boolean) {
        playbackFailed = false
        watchPageLoaded = false
        usingFallbackPage = false
        webViewRef?.let { wv ->
            wv.tag = targetId
            val html = AdBlockEngine.buildEmbedHtml(targetId, autoPlay)
            wv.loadDataWithBaseURL(
                "https://www.youtube.com",
                html,
                "text/html",
                "UTF-8",
                null
            )
        }
    }

    // Auto-hide controls timer
    LaunchedEffect(isControlsVisible, playerState.isPlaying) {
        if (isControlsVisible && playerState.isPlaying) {
            delay(4000)
            isControlsVisible = false
        }
    }

    // Sync play/pause with the page (cùng tên hàm ở cả 2 chế độ nhúng lẫn trang xem thật)
    LaunchedEffect(playerState.isPlaying, videoId) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (videoId.isEmpty()) return@LaunchedEffect
        delay(150)
        if (playerState.isPlaying) {
            wv.evaluateJavascript("if (window.play) { play(); }", null)
        } else {
            wv.evaluateJavascript("if (window.pause) { pause(); }", null)
        }
    }

    // Sync speed
    LaunchedEffect(playerState.playbackSpeed, videoId) {
        webViewRef?.evaluateJavascript(
            "if (window.setPlaybackRate) { setPlaybackRate(${playerState.playbackSpeed}); }",
            null
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                isControlsVisible = !isControlsVisible
            }
    ) {
        // Trình phát WebView: nhúng YouTube IFrame API trước, tự chuyển trang xem thật nếu lỗi
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    settings.apply {
                        javaScriptEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        domStorageEnabled = true
                        databaseEnabled = true
                        loadWithOverviewMode = true
                        useWideViewPort = true
                        cacheMode = WebSettings.LOAD_DEFAULT
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        }
                    }

                    // Bỏ "wv" và "Version/x" khỏi UA để YouTube phục vụ trang web như Chrome thật
                    try {
                        settings.userAgentString = settings.userAgentString
                            .replace(Regex("\\s+wv"), "")
                            .replace(Regex("Version/[\\d.]+\\s+"), "")
                    } catch (_: Exception) {
                    }

                    addJavascriptInterface(bridge, "PureTube")

                    // Cookie "đã đồng ý" cơ bản: nếu thiếu, iframe YouTube ở khu vực EU
                    // có thể hiện màn hình consent và trình phát không bao giờ sẵn sàng
                    try {
                        val cookieManager = android.webkit.CookieManager.getInstance()
                        cookieManager.setAcceptThirdPartyCookies(this, true)
                        cookieManager.setCookie("https://www.youtube.com", "SOCS=CAI")
                    } catch (_: Exception) {
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun getDefaultVideoPoster(): Bitmap? {
                            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val url = request?.url?.toString() ?: ""
                            if (AdBlockEngine.isAdOrTracker(url)) {
                                val now = System.currentTimeMillis()
                                if (now - adBlockTimestamps[0] > 3000) {
                                    adBlockTimestamps[0] = now
                                    mainHandler.post { onAdBlocked() }
                                }
                                return AdBlockEngine.createEmptyResponse()
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            // Chặn quảng cáo trong trang
                            view?.evaluateJavascript(AdBlockEngine.AD_SKIP_JS, null)
                            // Đang ở chế độ trang xem thật -> nạp điều khiển cho <video>
                            if (usingFallbackPage && url != null && url.contains("watch")) {
                                view?.evaluateJavascript(AdBlockEngine.WATCH_PAGE_JS, null)
                                mainHandler.post {
                                    watchPageLoaded = true
                                    if (currentIsPlaying) {
                                        view?.evaluateJavascript(
                                            "if (window.play) { play(); }",
                                            null
                                        )
                                    }
                                }
                            }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            super.onReceivedError(view, request, error)
                            val forMain = request?.isForMainFrame == true
                            if (forMain && usingFallbackPage && !watchPageLoaded) {
                                mainHandler.post { playbackFailed = true }
                            }
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?
                        ): Boolean {
                            // CRITICAL FIX: Return true to prevent host application termination!
                            try {
                                view?.destroy()
                            } catch (_: Exception) {}
                            return true
                        }
                    }

                    if (videoId.isNotEmpty()) {
                        tag = videoId
                        val html = AdBlockEngine.buildEmbedHtml(videoId, autoPlay = true)
                        loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "UTF-8", null)
                    }

                    webViewRef = this
                }
            },
            update = { wv ->
                // Nạp lại khi đổi video
                val currentVideoId = playerState.currentVideo?.id ?: ""
                val currentTag = wv.tag as? String
                if (currentVideoId.isNotEmpty() && currentTag != currentVideoId) {
                    wv.tag = currentVideoId
                    val html = AdBlockEngine.buildEmbedHtml(currentVideoId, autoPlay = true)
                    wv.loadDataWithBaseURL(
                        "https://www.youtube.com",
                        html,
                        "text/html",
                        "UTF-8",
                        null
                    )
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        DisposableEffect(Unit) {
            onDispose {
                try {
                    webViewRef?.loadUrl("about:blank")
                    webViewRef?.destroy()
                } catch (_: Exception) {}
                webViewRef = null
            }
        }

        // Không phát được video -> hiện màn hình thử lại (thay vì màn hình đen im lặng)
        if (playbackFailed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Text(
                        text = "Không phát được video này",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Kiểm tra kết nối mạng rồi bấm thử lại",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { if (videoId.isNotEmpty()) loadEmbedPage(videoId, true) },
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary)
                        ) {
                            Text("Thử lại", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Overlay Controls HUD
        AnimatedVisibility(
            visible = isControlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("player_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Đóng trình phát",
                            tint = Color.White
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = playerState.currentVideo?.title ?: "Đang phát",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = EmeraldShield,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = if (usingFallbackPage) {
                                    "Nguồn YouTube • Không Quảng Cáo"
                                } else {
                                    "Bảo vệ: 100% Không Quảng Cáo"
                                },
                                color = EmeraldShield,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Speed selector
                    Box {
                        IconButton(
                            onClick = { speedMenuExpanded = true },
                            modifier = Modifier.testTag("player_speed_btn")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Speed,
                                    contentDescription = "Tốc độ",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${playerState.playbackSpeed}x",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 2.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = speedMenuExpanded,
                            onDismissRequest = { speedMenuExpanded = false }
                        ) {
                            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                DropdownMenuItem(
                                    text = { Text("${speed}x", color = if (speed == playerState.playbackSpeed) CrimsonPrimary else TextPrimary) },
                                    onClick = {
                                        speedMenuExpanded = false
                                        onSetPlaybackSpeed(speed)
                                        webViewRef?.evaluateJavascript(
                                            "if (window.setPlaybackRate) { setPlaybackRate($speed); }",
                                            null
                                        )
                                    }
                                )
                            }
                        }
                    }

                    // PiP Button
                    IconButton(
                        onClick = onEnterPiP,
                        modifier = Modifier.testTag("player_pip_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureInPictureAlt,
                            contentDescription = "Hình trong hình",
                            tint = Color.White
                        )
                    }
                }

                // Center Controls (Rewind 10s, Play/Pause, Forward 10s)
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    IconButton(
                        onClick = {
                            onRewind10()
                            val target = (playerState.currentTimeSeconds - 10f).coerceAtLeast(0f)
                            webViewRef?.evaluateJavascript(
                                "if (window.seekTo) { seekTo($target); }",
                                null
                            )
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_rewind_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay10,
                            contentDescription = "Tua lại 10 giây",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    // Play/Pause Circle
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(CrimsonPrimary)
                            .clickable {
                                onTogglePlayPause()
                            }
                            .testTag("player_play_pause_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (playerState.isBuffering && !playbackFailed) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (playerState.isPlaying) "Tạm dừng" else "Phát",
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            onForward10()
                            val target = (playerState.currentTimeSeconds + 10f)
                            webViewRef?.evaluateJavascript(
                                "if (window.seekTo) { seekTo($target); }",
                                null
                            )
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_forward_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Forward10,
                            contentDescription = "Tua tới 10 giây",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                // Bottom Controls & Fullscreen toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("player_fullscreen_btn")
                    ) {
                        Icon(
                            imageVector = if (playerState.isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            contentDescription = "Toàn màn hình",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}
