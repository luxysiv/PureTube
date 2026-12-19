package com.luxysiv.puretube.core

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Browser-only phần của data layer: lấy visitorData và mint PO token bằng chính
 * WebPoClient mà YouTube nhúng trên trang chủ.
 *
 * WebView được warm sẵn lúc app khởi động. Mọi thao tác WebView chạy trên main
 * thread; caller gọi từ IO/Default và tự giới hạn thời gian. Provider trả `null`
 * khi chưa sẵn sàng, không bao giờ block đường phát.
 */
internal object JavaScriptBridge {

    private const val TAG = "JavaScriptBridge"
    private const val HOME_URL = "https://www.youtube.com?themeRefresh=1"
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val PATH_POLL_COUNT = 4
    private const val PATH_POLL_DELAY_MS = 250L
    private const val MINT_ATTEMPTS = 2
    private const val MINT_RETRY_DELAY_MS = 150L
    private const val CACHE_TTL_MS = 6 * 60 * 60_000L
    private const val CACHE_MAX_ENTRIES = 64

    private val mainHandler = Handler(Looper.getMainLooper())
    private val cache = ConcurrentHashMap<String, CachedToken>()
    private val pending = ConcurrentHashMap<String, PendingMint>()
    private val nonce = AtomicInteger(0)

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var webView: WebView? = null
    @Volatile
    private var clientPath: String? = null
    @Volatile
    private var notReadyUntilMs = 0L
    @Volatile
    private var everMinted = false

    private data class CachedToken(val token: String, val expiresAtMs: Long)
    private data class PendingMint(
        val path: String,
        val binding: String,
        val attempt: Int,
        val continuation: CancellableContinuation<String?>
    )

    /** Gọi từ Application.onCreate(); không block luồng gọi. */
    fun initialize(context: Context) {
        appContext = context.applicationContext
        mainHandler.post {
            if (webView != null) return@post
            runCatching { createWebView(appContext ?: return@post) }
                .onFailure { Log.w(TAG, "warm-up failed: ${it.message}") }
        }
    }

    suspend fun visitorData(): String? = evaluateString(VISITOR_DATA_SCRIPT)

    suspend fun isReady(): Boolean = awaitClientPath() != null

    fun hasMintedToken(): Boolean = everMinted

    /**
     * `binding` là visitorData (GVS) hoặc videoId (player/subs). Cùng một binding
     * được cache lại vì token có hạn dùng khá lâu và WebPo mint không rẻ.
     */
    suspend fun mint(binding: String): String? {
        if (binding.isBlank()) return null
        cache[binding]?.let { entry ->
            if (entry.expiresAtMs > System.currentTimeMillis()) return entry.token
            cache.remove(binding)
        }
        if (appContext == null) {
            Log.d(TAG, "skip mint: not initialized")
            return null
        }
        val now = System.currentTimeMillis()
        if (clientPath == null && now < notReadyUntilMs) return null

        val path = clientPath ?: evaluateString(FIND_CLIENT_SCRIPT)?.also { found ->
            clientPath = found
            Log.d(TAG, "WebPoClient path: $found")
        }
        if (path == null) {
            notReadyUntilMs = System.currentTimeMillis() + 15_000L
            return null
        }

        val token = mintOnMain(path, binding)
        if (token.isNullOrBlank()) {
            Log.d(TAG, "mint failed for ${binding.take(8)} path=$path")
            return null
        }
        if (cache.size >= CACHE_MAX_ENTRIES) {
            cache.entries.minByOrNull { it.value.expiresAtMs }?.let { cache.remove(it.key) }
        }
        cache[binding] = CachedToken(token, System.currentTimeMillis() + CACHE_TTL_MS)
        everMinted = true
        Log.d(TAG, "mint ok for ${binding.take(8)} (${token.length} chars)")
        return token
    }

    private suspend fun awaitClientPath(): String? {
        clientPath?.let { return it }
        repeat(PATH_POLL_COUNT) {
            val found = evaluateString(FIND_CLIENT_SCRIPT)
            if (found != null) {
                clientPath = found
                Log.d(TAG, "WebPoClient path: $found")
                return found
            }
            delay(PATH_POLL_DELAY_MS)
        }
        Log.d(TAG, "WebPoClient not ready after ${PATH_POLL_COUNT * PATH_POLL_DELAY_MS}ms")
        return null
    }

    private suspend fun evaluateString(script: String): String? =
        suspendCancellableCoroutine { cont ->
            mainHandler.post {
                val view = webView
                if (view == null) {
                    if (cont.isActive) cont.resume(null)
                    return@post
                }
                runCatching {
                    view.evaluateJavascript(script) { raw ->
                        if (cont.isActive) cont.resume(parseJsString(raw))
                    }
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }

    private suspend fun mintOnMain(path: String, binding: String): String? =
        suspendCancellableCoroutine { cont ->
            val id = "pt${nonce.incrementAndGet()}"
            cont.invokeOnCancellation { pending.remove(id) }
            startAttempt(id, PendingMint(path, binding, 0, cont))
        }

    private fun startAttempt(id: String, request: PendingMint) {
        if (!request.continuation.isActive) return
        pending[id] = request
        mainHandler.post {
            val view = webView
            when {
                view == null -> retryOrFail(id, request)
                else -> runCatching {
                    view.evaluateJavascript(buildMintScript(request.path, request.binding, id), null)
                }.onFailure { retryOrFail(id, request) }
            }
        }
    }

    private fun retryOrFail(id: String, request: PendingMint) {
        if (pending.remove(id) !== request) return
        if (request.attempt + 1 < MINT_ATTEMPTS) {
            mainHandler.postDelayed({
                startAttempt(id, request.copy(attempt = request.attempt + 1))
            }, MINT_RETRY_DELAY_MS)
        } else if (request.continuation.isActive) {
            request.continuation.resume(null)
        }
    }

    /** Bridge async: `client.mws()` trả Promise nên không đọc qua callback của evaluateJavascript. */
    @JavascriptInterface
    fun onPoToken(id: String, token: String) {
        val request = pending.remove(id) ?: return
        val value = token.trim()
        when {
            value.equals("backoff", ignoreCase = true) -> retryOrFailBackoff(id, request)
            value.isEmpty() -> {
                if (request.continuation.isActive) request.continuation.resume(null)
            }
            else -> if (request.continuation.isActive) request.continuation.resume(value)
        }
    }

    private fun retryOrFailBackoff(id: String, request: PendingMint) {
        if (request.attempt + 1 < MINT_ATTEMPTS) {
            mainHandler.postDelayed({
                startAttempt(id, request.copy(attempt = request.attempt + 1))
            }, MINT_RETRY_DELAY_MS)
        } else if (request.continuation.isActive) {
            request.continuation.resume(null)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(context: Context) {
        val view = WebView(context)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            userAgentString = DESKTOP_UA
            useWideViewPort = true
            loadWithOverviewMode = true
            mediaPlaybackRequiresUserGesture = false
        }
        view.addJavascriptInterface(this, "PureTubePoBridge")
        view.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                // Warm path sớm nhưng không block luồng phát.
                mainHandler.postDelayed({ scanPathAsync() }, 500L)
                mainHandler.postDelayed({ scanPathAsync() }, 2_000L)
                mainHandler.postDelayed({ scanPathAsync() }, 5_000L)
            }
        }
        webView = view
        view.loadUrl(HOME_URL)
    }

    private fun scanPathAsync() {
        if (clientPath != null) return
        val view = webView ?: return
        runCatching {
            view.evaluateJavascript(FIND_CLIENT_SCRIPT) { raw ->
                val found = parseJsString(raw) ?: return@evaluateJavascript
                if (clientPath == null) {
                    clientPath = found
                    notReadyUntilMs = 0L
                    Log.d(TAG, "WebPoClient path ready: $found")
                }
            }
        }
    }

    private fun parseJsString(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isBlank() || value == "null" || value == "\"\"") return null
        return runCatching {
            if (value.startsWith('"')) JSONObject("{\"v\":$value}").getString("v") else value
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun buildMintScript(path: String, binding: String, id: String): String {
        val qPath = JSONObject.quote(path)
        val qBinding = JSONObject.quote(binding)
        val qId = JSONObject.quote(id)
        return """
            (function(){
              var bridge = window.PureTubePoBridge;
              function done(t) {
                try { bridge.onPoToken($qId, t ? String(t) : ''); } catch (e) {}
              }
              function pickToken(v) {
                if (v == null) return '';
                if (typeof v === 'string') return v;
                if (typeof v.p === 'string') return v.p;
                if (typeof v.pfpt === 'string') return v.pfpt;
                if (typeof v.poToken === 'string') return v.poToken;
                return '';
              }
              try {
                var root = window.top || window;
                var holder = root[$qPath];
                var wpc = holder && holder.bevasrs && holder.bevasrs.wpc;
                if (typeof wpc !== 'function') { done(''); return; }
                wpc().then(function(c){
                  return c.mws({ c: $qBinding, mc: false, me: false });
                }).then(function(r){ done(pickToken(r)); }).catch(function(e){
                  var msg = String((e && e.message) || e || '');
                  done(msg.indexOf('SDF:notready') >= 0 ? 'backoff' : '');
                });
              } catch (e) { done(''); }
            })()
        """.trimIndent()
    }

    private val FIND_CLIENT_SCRIPT = """
        (function(){
          var t = window.top;
          if (!t) return '';
          var known = ['havuokmhhs-0'];
          for (var j = 0; j < known.length; j++) {
            var v;
            try { v = t[known[j]]; } catch (e) { continue; }
            if (v && v.bevasrs && typeof v.bevasrs.wpc === 'function') return known[j];
          }
          var keys;
          try { keys = Object.keys(t); } catch (e) { return ''; }
          for (var i = 0; i < keys.length; i++) {
            var obj;
            try { obj = t[keys[i]]; } catch (e) { continue; }
            if (obj && obj.bevasrs && typeof obj.bevasrs.wpc === 'function') return keys[i];
          }
          return '';
        })()
    """.trimIndent()

    private val VISITOR_DATA_SCRIPT = """
        (function(){
          try {
            var cfg = window.top.ytcfg;
            return (cfg && cfg.get('VISITOR_DATA')) || '';
          } catch (e) { return ''; }
        })()
    """.trimIndent()
}
