package com.example.embed

/**
 * HTML/JS dùng cho trình phát WebView dự phòng.
 *
 * Chỉ chứa phần dựng trang nhúng (YouTube IFrame Player API) và JS tiêm vào
 * trang xem thật để điều khiển video + báo trạng thái về app
 * qua window.PureTube.onEvent(type, value).
 */
object EmbedPlayerHtml {

    /**
     * HTML nhúng cho trình phát: dùng YouTube IFrame Player API thật,
     * báo trạng thái/lỗi/thời gian về app qua window.PureTube.onEvent(type, value).
     *
     * Nếu không sẵn sàng sau [READY_TIMEOUT_MS] hoặc gặp lỗi -> app tự chuyển
     * sang trang xem thật (xem WATCH_PAGE_JS).
     */
    fun buildEmbedHtml(videoId: String, autoPlay: Boolean = true): String {
        val autoPlayValue = if (autoPlay) "true" else "false"
        return """
        <!DOCTYPE html>
        <html>
        <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
            <style>
                * { margin: 0; padding: 0; box-sizing: border-box; }
                body, html { width: 100%; height: 100%; background-color: #000000; overflow: hidden; }
                #purePlayer { width: 100%; height: 100%; position: absolute; top: 0; left: 0; border: none; }
            </style>
        </head>
        <body>
            <div id="purePlayer"></div>

            <script>
                (function() {
                    var videoId = "$videoId";
                    var wantPlay = $autoPlayValue;
                    var player = null;
                    var isReady = false;

                    function notify(type, value) {
                        try {
                            if (window.PureTube && window.PureTube.onEvent) {
                                window.PureTube.onEvent(type, String(value));
                            }
                        } catch (e) {}
                    }

                    window.onYouTubeIframeAPIReady = function() {
                        try {
                            player = new YT.Player('purePlayer', {
                                videoId: videoId,
                                playerVars: {
                                    autoplay: wantPlay ? 1 : 0,
                                    enablejsapi: 1,
                                    origin: 'https://www.youtube.com',
                                    rel: 0,
                                    iv_load_policy: 3,
                                    modestbranding: 1,
                                    playsinline: 1,
                                    controls: 1
                                },
                                events: {
                                    onReady: function(e) {
                                        isReady = true;
                                        try { notify('ready', e.target.getDuration()); } catch (err) { notify('ready', 0); }
                                        try { e.target.setPlaybackRate(window.__ptCurrentRate || 1); } catch (err) {}
                                        if (wantPlay) { try { e.target.playVideo(); } catch (err) {} }
                                    },
                                    onStateChange: function(e) { notify('state', e.data); },
                                    onError: function(e) { notify('error', e.data); }
                                }
                            });
                        } catch (err) {
                            notify('error', -1);
                        }
                    };

                    window.play = function() {
                        wantPlay = true;
                        if (player) { try { player.playVideo(); } catch (e) {} }
                    };
                    window.pause = function() {
                        wantPlay = false;
                        if (player) { try { player.pauseVideo(); } catch (e) {} }
                    };
                    window.seekTo = function(seconds) {
                        if (player) { try { player.seekTo(seconds, true); } catch (e) {} }
                    };
                    window.setPlaybackRate = function(rate) {
                        window.__ptCurrentRate = rate;
                        if (player) { try { player.setPlaybackRate(rate); } catch (e) {} }
                    };

                    setInterval(function() {
                        if (isReady) {
                            try {
                                // YouTube hiển thị lỗi trong player (video bị chặn nhúng, hết hạn...)
                                var errorBox = document.querySelector('.ytp-error');
                                if (errorBox && !window.__ptErrorReported) {
                                    window.__ptErrorReported = true;
                                    notify('error', -3);
                                }
                            } catch (e) {}
                        }
                        if (!player || !isReady) return;
                        try {
                            var current = player.getCurrentTime() || 0;
                            var duration = player.getDuration() || 0;
                            notify('time', current + '|' + duration);
                        } catch (e) {}
                    }, 500);

                    setTimeout(function() {
                        if (!isReady) notify('timeout', 0);
                    }, $READY_TIMEOUT_MS);

                    var script = document.createElement('script');
                    script.src = 'https://www.youtube.com/iframe_api';
                    script.onerror = function() { notify('timeout', 0); };
                    document.head.appendChild(script);
                })();
            </script>
        </body>
        </html>
        """.trimIndent()
    }

    /**
     * JS tiêm vào trang xem thật (https://m.youtube.com/watch?v=...) khi chế độ nhúng thất bại.
     * Cung cấp đúng các hàm play/pause/seekTo/setPlaybackRate và báo trạng thái về app.
     */
    val WATCH_PAGE_JS = """
        (function() {
            function notify(type, value) {
                try {
                    if (window.PureTube && window.PureTube.onEvent) {
                        window.PureTube.onEvent(type, String(value));
                    }
                } catch (e) {}
            }
            function getVideo() { return document.querySelector('video'); }

            window.play = function() {
                var v = getVideo();
                if (v) { var p = v.play(); if (p && p.catch) { p.catch(function() {}); } }
            };
            window.pause = function() { var v = getVideo(); if (v) { v.pause(); } };
            window.seekTo = function(seconds) {
                var v = getVideo();
                if (v) { try { v.currentTime = seconds; } catch (e) {} }
            };
            window.setPlaybackRate = function(rate) {
                window.__ptCurrentRate = rate;
                var v = getVideo();
                if (v) { v.defaultPlaybackRate = rate; v.playbackRate = rate; }
            };

            var lastReport = 0;
            setInterval(function() {
                var v = getVideo();
                if (!v) return;
                var now = Date.now();
                if (now - lastReport > 400) {
                    lastReport = now;
                    var duration = v.duration;
                    if (!duration || isNaN(duration)) { duration = 0; }
                    notify('time', (v.currentTime || 0) + '|' + duration);
                }
            }, 300);

            var video = getVideo();
            if (video && !window.__ptBound) {
                window.__ptBound = true;
                video.addEventListener('play', function() { notify('state', 1); });
                video.addEventListener('playing', function() { notify('state', 1); });
                video.addEventListener('pause', function() { notify('state', 2); });
                video.addEventListener('waiting', function() { notify('state', 3); });
                video.addEventListener('stalled', function() { notify('state', 3); });
                video.addEventListener('ended', function() { notify('state', 0); });
                video.addEventListener('error', function() { notify('error', -2); });
                var savedRate = window.__ptCurrentRate;
                if (savedRate) { video.defaultPlaybackRate = savedRate; video.playbackRate = savedRate; }
            }

            // Ẩn chrome của trang web để vùng phát video được gọn gàng
            if (!window.__ptStyleDone) {
                window.__ptStyleDone = true;
                var style = document.createElement('style');
                style.textContent =
                    'ytmasthead, ytm-pivot-bar-renderer, ytm-bottom-bar, ' +
                    '#comments, ytm-comments-section, ytm-comments-entrypoint-header-renderer, ' +
                    'ytm-consent-barr, .ytm-offline-notice { display: none !important; }';
                document.head.appendChild(style);
            }

            notify('ready', 0);
            notify('fallback', 1);
        })();
    """.trimIndent()

    /** Thời gian chờ tối đa (ms) trước khi chuyển sang trang xem thật. */
    const val READY_TIMEOUT_MS = 9000
}
