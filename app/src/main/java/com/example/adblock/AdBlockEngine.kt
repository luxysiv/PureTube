package com.example.adblock

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

object AdBlockEngine {

    private val BLOCKED_HOST_KEYWORDS = setOf(
        "googleads",
        "doubleclick",
        "pagead",
        "adservice",
        "innovid",
        "flashtalking",
        "scorecardresearch",
        "quantserve",
        "moatads",
        "amazon-adsystem",
        "adsystem",
        "analytics",
        "telemetry"
    )

    private val BLOCKED_PATH_KEYWORDS = listOf(
        "/pagead/",
        "/ptracking",
        "/api/stats/ads",
        "/api/stats/qoe?adformat",
        "/pcs/activeview",
        "/generate_204"
    )

    fun isAdOrTracker(url: String): Boolean {
        val lowerUrl = url.lowercase()
        val uri = try {
            Uri.parse(lowerUrl)
        } catch (_: Exception) {
            return false
        }

        val host = uri.host ?: ""
        for (keyword in BLOCKED_HOST_KEYWORDS) {
            if (host.contains(keyword)) {
                return true
            }
        }

        val path = uri.path ?: ""
        for (blockedPath in BLOCKED_PATH_KEYWORDS) {
            if (path.contains(blockedPath)) {
                return true
            }
        }

        return false
    }

    fun createEmptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            ByteArrayInputStream("".toByteArray())
        )
    }

    val AD_BLOCK_CSS = """
        .ytp-ad-module, .ytp-ad-overlay-container, .ytp-ad-image-overlay,
        .ytp-ad-text-overlay, .video-ads, ytd-promoted-sparkles-web-renderer,
        ytd-promoted-video-renderer, ytd-display-ad-renderer,
        ytd-compact-promoted-video-renderer, ytd-banner-promo-renderer,
        #masthead-ad, ytd-ad-slot-renderer, .ytd-in-feed-ad-layout-renderer,
        .ytp-ad-preview-container, .ytp-ad-skip-button-container,
        .ytp-ad-player-overlay, ytd-engagement-panel-section-list-renderer[target-id='engagement-panel-ads'],
        .ad-showing, .ad-interrupting {
            display: none !important;
            visibility: hidden !important;
            opacity: 0 !important;
            height: 0 !important;
            pointer-events: none !important;
        }
    """.trimIndent().replace("\n", " ")

    val AD_SKIP_JS = """
        (function() {
            function cleanAds() {
                var skipBtn = document.querySelector('.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button');
                if (skipBtn) {
                    skipBtn.click();
                }
                var adSelectors = [
                    '.ytp-ad-module', '.ytp-ad-overlay-container',
                    '.video-ads', 'ytd-ad-slot-renderer', '#masthead-ad',
                    '.ytp-ad-player-overlay', '.ytp-ad-image-overlay'
                ];
                adSelectors.forEach(function(sel) {
                    var els = document.querySelectorAll(sel);
                    els.forEach(function(el) {
                        el.style.display = 'none';
                    });
                });
            }
            setInterval(cleanAds, 1000);
        })();
    """.trimIndent()

    fun buildEmbedHtml(videoId: String, autoPlay: Boolean = true): String {
        val autoPlayParam = if (autoPlay) "1" else "0"
        return """
        <!DOCTYPE html>
        <html>
        <head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
            <style>
                * { margin: 0; padding: 0; box-sizing: border-box; }
                body, html { width: 100%; height: 100%; background-color: #000000; overflow: hidden; }
                #purePlayer { width: 100%; height: 100%; position: absolute; top: 0; left: 0; border: none; }
                $AD_BLOCK_CSS
            </style>
        </head>
        <body>
            <iframe id="purePlayer"
                src="https://www.youtube-nocookie.com/embed/$videoId?autoplay=$autoPlayParam&enablejsapi=1&rel=0&iv_load_policy=3&modestbranding=1&playsinline=1&controls=1"
                allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
                allowfullscreen>
            </iframe>

            <script>
                function postCommand(command, args) {
                    var iframe = document.getElementById('purePlayer');
                    if (iframe && iframe.contentWindow) {
                        var msg = JSON.stringify({
                            event: 'command',
                            func: command,
                            args: args || []
                        });
                        iframe.contentWindow.postMessage(msg, '*');
                    }
                }

                function play() {
                    postCommand('playVideo');
                }

                function pause() {
                    postCommand('pauseVideo');
                }

                function seekTo(seconds) {
                    postCommand('seekTo', [seconds, true]);
                }

                function setPlaybackRate(rate) {
                    postCommand('setPlaybackRate', [rate]);
                }

                $AD_SKIP_JS
            </script>
        </body>
        </html>
        """.trimIndent()
    }
}
