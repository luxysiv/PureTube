package com.example.ui.player

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.embed.EmbedPlayerHtml

private const val WATCH_PAGE_URL = "https://m.youtube.com/watch?v="

/**
 * Trình phát dự phòng bằng WebView.
 *
 * Vì sao vẫn cần: URL stream do NewPipe trích xuất có thể bị YouTube/CDN từ chối
 * trên một số thiết bị hoặc nhà mạng (403, chặn quảng cáo, codec...). Khi
 * ExoPlayer thất bại, app tự chuyển sang WebView để **video vẫn xem được** thay
 * vì chỉ hiện màn hình lỗi.
 *
 * Luồng: nhúng YouTube IFrame API trước (ít quảng cáo hơn), nếu iframe bị lỗi /
 * hết thời gian chờ thì mở trang xem thật `m.youtube.com` và ẩn bớt chrome.
 *
 * Nhược điểm đã biết: có thể có quảng cáo và không điều khiển được bằng
 * MediaSession (thông báo / tai nghe) như ExoPlayer.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FallbackEmbedPlayer(
    videoId: String,
    autoPlay: Boolean,
    onPlayingChanged: (Boolean) -> Unit,
    onProgress: (Float, Float) -> Unit,
    onFailed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    var usingWatchPage by remember(videoId) { mutableStateOf(false) }
    var watchPageLoaded by remember(videoId) { mutableStateOf(false) }
    var failed by remember(videoId) { mutableStateOf(false) }

    val currentOnPlaying by rememberUpdatedState(onPlayingChanged)
    val currentOnProgress by rememberUpdatedState(onProgress)
    val currentOnFailed by rememberUpdatedState(onFailed)

    // Sự kiện từ JS được đẩy về main thread rồi xử lý ở đây.
    val bridge = remember {
        PureTubeJsBridge { type, value ->
            when (type) {
                "time" -> {
                    val parts = value.split("|")
                    val current = parts.getOrNull(0)?.toFloatOrNull() ?: 0f
                    val duration = parts.getOrNull(1)?.toFloatOrNull() ?: 0f
                    currentOnProgress(current, duration)
                }

                "state" -> when (value.toIntOrNull()) {
                    1 -> currentOnPlaying(true)
                    0, 2 -> currentOnPlaying(false)
                    else -> Unit
                }

                "ready" -> Unit

                "fallback" -> watchPageLoaded = true

                "timeout", "error" -> {
                    if (!usingWatchPage) {
                        // iframe bị chặn -> mở trang xem thật (như bản cũ)
                        usingWatchPage = true
                        watchPageLoaded = false
                        val wv = webViewRef
                        if (wv == null) {
                            failed = true
                            currentOnFailed()
                        } else {
                            wv.loadUrl(WATCH_PAGE_URL + videoId)
                        }
                    } else if (!watchPageLoaded) {
                        if (!failed) {
                            failed = true
                            currentOnFailed()
                        }
                    }
                }
            }
        }
    }

    fun loadEmbed(target: WebView, id: String) {
        usingWatchPage = false
        watchPageLoaded = false
        failed = false
        target.tag = id
        target.loadDataWithBaseURL(
            "https://www.youtube.com",
            EmbedPlayerHtml.buildEmbedHtml(id, autoPlay = autoPlay),
            "text/html",
            "UTF-8",
            null
        )
    }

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
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                }

                // Bỏ "wv" và "Version/x" để YouTube phục vụ trang như Chrome thật
                try {
                    settings.userAgentString = settings.userAgentString
                        .replace(Regex("\\s+wv"), "")
                        .replace(Regex("Version/[\\d.]+\\s+"), "")
                } catch (_: Exception) {
                }

                addJavascriptInterface(bridge, "PureTube")

                try {
                    val cookieManager = CookieManager.getInstance()
                    cookieManager.setAcceptThirdPartyCookies(this, true)
                    cookieManager.setCookie("https://www.youtube.com", "SOCS=CAI")
                } catch (_: Exception) {
                }

                webChromeClient = object : WebChromeClient() {
                    override fun getDefaultVideoPoster(): Bitmap =
                        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                }

                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (usingWatchPage && url != null && url.contains("watch")) {
                            view?.evaluateJavascript(EmbedPlayerHtml.WATCH_PAGE_JS, null)
                            mainHandler.post { watchPageLoaded = true }
                        }
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        super.onReceivedError(view, request, error)
                        if (request?.isForMainFrame == true && usingWatchPage && !watchPageLoaded) {
                            mainHandler.post {
                                if (!failed) {
                                    failed = true
                                    currentOnFailed()
                                }
                            }
                        }
                    }

                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: RenderProcessGoneDetail?
                    ): Boolean {
                        try {
                            view?.destroy()
                        } catch (_: Exception) {
                        }
                        mainHandler.post {
                            if (!failed) {
                                failed = true
                                currentOnFailed()
                            }
                        }
                        return true
                    }
                }

                if (videoId.isNotEmpty()) {
                    loadEmbed(this, videoId)
                }

                webViewRef = this
            }
        },
        update = { wv ->
            if (videoId.isNotEmpty() && wv.tag != videoId) {
                loadEmbed(wv, videoId)
            }
        },
        modifier = modifier.fillMaxSize()
    )

    DisposableEffect(Unit) {
        onDispose {
            try {
                webViewRef?.loadUrl("about:blank")
                webViewRef?.destroy()
            } catch (_: Exception) {
            }
            webViewRef = null
        }
    }
}

/**
 * Lớp phủ tối giản trên WebView: nhãn "trình phát dự phòng" + nút đóng.
 * Điều khiển phát/tua dùng thanh điều khiển sẵn có của YouTube.
 */
@Composable
fun FallbackPlayerOverlay(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0x66000000))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0x66000000))
        ) {
            Text(
                text = "Dự phòng",
                color = Color(0xFFFFD54F),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
            )
        }

        IconButton(
            onClick = onClose,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0x66000000))
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Đóng trình phát",
                tint = Color.White
            )
        }
    }
}
