package com.luxysiv.puretube.data.repository

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Kiểm tra `InnertubeRacer` hoàn toàn offline bằng transport giả: dựng request,
 * visitor cache, verify tail-Range, caption fallback và race song song.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InnertubeRacerTest {

    private val visionOS = InnertubeRacer.defaultClients.first { it.isVisionOS }
    private val android = InnertubeRacer.defaultClients.first { it.name == "ANDROID" }

    private class FakeTransport(
        private val postHandler: suspend (
            url: String,
            body: String,
            headers: Map<String, String>
        ) -> RacerHttpResponse?,
        private val rangeHandler: suspend (url: String, rangeHeader: String) -> Int? = { _, _ -> 206 },
        private val headHandler: suspend (url: String) -> Long? = { null }
    ) : RacerTransport {
        override suspend fun post(
            url: String,
            body: String,
            headers: Map<String, String>
        ): RacerHttpResponse? = postHandler(url, body, headers)

        override suspend fun rangeStatus(url: String, rangeHeader: String): Int? =
            rangeHandler(url, rangeHeader)

        override suspend fun headContentLength(url: String): Long? = headHandler(url)
    }

    private fun ok(body: String) = RacerHttpResponse(200, body)

    private fun clientOf(body: String): String =
        JSONObject(body).getJSONObject("context").getJSONObject("client").getString("clientName")

    private fun cpnOf(body: String): String =
        JSONObject(body).optString("cpn")

    private fun playerJson(withCaptions: Boolean = true, status: String = "OK"): JSONObject {
        val root = JSONObject(
            """
            {
              "playabilityStatus": { "status": "$status", "reason": "Bị chặn" },
              "videoDetails": {
                "videoId": "dQw4w9WgXcQ",
                "title": "Test Video",
                "author": "Test Channel",
                "lengthSeconds": "213",
                "isLive": false,
                "thumbnail": { "thumbnails": [ { "url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq.jpg" } ] }
              },
              "streamingData": {
                "hlsManifestUrl": "https://manifest.googlevideo.com/hls/master.m3u8",
                "formats": [
                  {
                    "itag": 18,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=18",
                    "mimeType": "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"",
                    "height": 360,
                    "contentLength": "20000000"
                  }
                ],
                "adaptiveFormats": [
                  {
                    "itag": 137,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=137",
                    "mimeType": "video/mp4; codecs=\"avc1.640028\"",
                    "width": 1920,
                    "height": 1080,
                    "bitrate": 4000000,
                    "contentLength": "358608461",
                    "initRange": { "start": "0", "end": "799" },
                    "indexRange": { "start": "800", "end": "1999" }
                  },
                  {
                    "itag": 140,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=140",
                    "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                    "bitrate": 128000,
                    "contentLength": "1500000",
                    "initRange": { "start": "0", "end": "599" },
                    "indexRange": { "start": "600", "end": "1199" }
                  }
                ]
              }
            }
            """.trimIndent()
        )
        if (withCaptions) {
            root.put(
                "captions",
                JSONObject().put(
                    "playerCaptionsTracklistRenderer",
                    JSONObject().put(
                        "captionTracks",
                        JSONArray().put(
                            JSONObject()
                                .put("baseUrl", "https://www.youtube.com/api/timedtext?v=dQw4w9WgXcQ&lang=vi")
                                .put("languageCode", "vi")
                                .put("kind", "")
                                .put("name", JSONObject().put("simpleText", "Tiếng Việt"))
                        )
                    )
                )
            )
        }
        return root
    }

    @Test
    fun `builds visionos and android player requests correctly`() {
        val visionUrl = InnertubeRacer.playerUrls(visionOS, "dQw4w9WgXcQ").single()
        assertTrue(visionUrl.startsWith(InnertubeRacer.GAPIS_PLAYER_URL))
        assertTrue(visionUrl.contains("&id=dQw4w9WgXcQ"))
        assertTrue(visionUrl.contains("&t="))
        val visionHeaders = InnertubeRacer.buildHeaders(visionOS, "dQw4w9WgXcQ")
        assertEquals("2", visionHeaders["X-Goog-Api-Format-Version"])
        assertEquals(InnerTubeHttp.VISIONOS_USER_AGENT, visionHeaders["User-Agent"])
        assertFalse(visionHeaders.containsKey("Origin"))
        assertFalse(visionHeaders.containsKey("Cookie"))

        val visionBody = JSONObject(
            InnertubeRacer.buildRequestBody(visionOS, "dQw4w9WgXcQ", "VISITOR_1", "CPN_1234567890ABCDEF")
        )
        val visionClient = visionBody.getJSONObject("context").getJSONObject("client")
        assertEquals("VISIONOS", visionClient.getString("clientName"))
        assertEquals("VISITOR_1", visionClient.getString("visitorData"))
        assertEquals("CPN_1234567890ABCDEF", visionBody.getString("cpn"))

        assertEquals(
            listOf(InnertubeRacer.PLAYER_URL, InnertubeRacer.PLAYER_URL_NO_PARAMS),
            InnertubeRacer.playerUrls(android, "dQw4w9WgXcQ")
        )
        val androidHeaders = InnertubeRacer.buildHeaders(android, "dQw4w9WgXcQ")
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", androidHeaders["Referer"])
        assertTrue(androidHeaders["Cookie"]!!.contains("CONSENT"))
        val androidBody = JSONObject(
            InnertubeRacer.buildRequestBody(android, "dQw4w9WgXcQ", "", "CPN_1234567890ABCDEF")
        )
        assertEquals("ANDROID", androidBody.getJSONObject("context").getJSONObject("client").getString("clientName"))
        assertFalse(androidBody.has("cpn"))
    }

    @Test
    fun `extracts video id from plain id and youtube urls`() {
        assertEquals("dQw4w9WgXcQ", InnertubeRacer.extractVideoId("dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", InnertubeRacer.extractVideoId("  dQw4w9WgXcQ  "))
        assertEquals("dQw4w9WgXcQ", InnertubeRacer.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=3s"))
        assertEquals("dQw4w9WgXcQ", InnertubeRacer.extractVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", InnertubeRacer.extractVideoId("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", InnertubeRacer.extractVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ"))
        assertNull(InnertubeRacer.extractVideoId(""))
    }

    @Test
    fun `appends cpn to googlevideo urls only once`() {
        val url = "https://rr1.googlevideo.com/videoplayback?itag=140"
        assertEquals(
            "$url&cpn=ABC",
            InnertubeRacer.appendCPN(url, "ABC")
        )
        assertEquals(
            "$url&cpn=OLD",
            InnertubeRacer.appendCPN("$url&cpn=OLD", "NEW")
        )
    }

    @Test
    fun `visitor cache uses ttl, backoff and invalidation`() = runBlocking {
        val clock = AtomicLong(1_000L)
        val calls = AtomicInteger()
        var fail = false
        val cache = InnertubeRacer.VisitorCache(
            fetch = {
                calls.incrementAndGet()
                if (fail) null else "VISITOR_${calls.get()}"
            },
            now = { clock.get() }
        )

        assertEquals("VISITOR_1", cache.get())
        assertEquals("VISITOR_1", cache.get())
        assertEquals(1, calls.get())

        clock.addAndGet(InnertubeRacer.VISITOR_TTL_MS)
        assertEquals("VISITOR_2", cache.get())
        assertEquals(2, calls.get())

        fail = true
        clock.addAndGet(InnertubeRacer.VISITOR_TTL_MS)
        assertEquals("VISITOR_2", cache.get())
        assertEquals("VISITOR_2", cache.get())
        assertEquals(3, calls.get())

        fail = false
        cache.invalidate()
        assertEquals("VISITOR_4", cache.get())
        assertEquals(4, calls.get())
    }

    @Test
    fun `races clients in parallel and takes first playable response`() = runBlocking {
        val androidResponded = CompletableDeferred<Unit>()
        val allowVr = CompletableDeferred<Unit>()
        val visitorCache = InnertubeRacer.VisitorCache(fetch = { "VISITOR_RACE" })
        val transport = FakeTransport(
            postHandler = { _, body, _ ->
                when (clientOf(body)) {
                    "VISIONOS" -> {
                        // Nếu chạy tuần tự, test sẽ treo ở đây → chứng minh race song song.
                        androidResponded.await()
                        ok(playerJson(status = "UNPLAYABLE").toString())
                    }
                    "ANDROID" -> {
                        val result = ok(playerJson().toString())
                        androidResponded.complete(Unit)
                        result
                    }
                    else -> {
                        allowVr.await()
                        ok(playerJson().toString())
                    }
                }
            }
        )

        val result = withTimeout(5_000) {
            InnertubeRacer.extract("dQw4w9WgXcQ", transport, visitorCache)
        }
        allowVr.complete(Unit)
        assertNotNull(result)
        assertEquals("ANDROID", result!!.clientName)
        assertEquals(16, result.cpn.length)
        assertEquals(1, InnertubeRacer.captionTracksFrom(result.player).length())
    }

    @Test
    fun `rejects client failing tail range verification`() = runBlocking {
        val visionCpn = CompletableDeferred<String>()
        val capturedRange = AtomicReference<String>()
        val transport = FakeTransport(
            postHandler = { _, body, _ ->
                when (clientOf(body)) {
                    "VISIONOS" -> {
                        visionCpn.complete(cpnOf(body))
                        ok(playerJson().toString())
                    }
                    "ANDROID" -> ok(playerJson().toString())
                    else -> RacerHttpResponse(403, "bot")
                }
            },
            rangeHandler = { url, range ->
                capturedRange.set(range)
                // VISIONOS bị cắt ~60s → 403 ở đoạn cuối; ANDROID (params=2AMB) → 206.
                val badCpn = visionCpn.await()
                if (url.contains("cpn=$badCpn")) 403 else 206
            }
        )

        val result = InnertubeRacer.extract(
            "dQw4w9WgXcQ",
            transport,
            InnertubeRacer.VisitorCache(fetch = { "VISITOR_RANGE" })
        )
        assertNotNull(result)
        assertEquals("ANDROID", result!!.clientName)
        // Audio-only nhỏ nhất (contentLength 1500000) được chọn để verify.
        assertEquals("bytes=1349850-1349950", capturedRange.get())
    }

    @Test
    fun `falls back to separate caption request when player has none`() = runBlocking {
        val androidResponded = CompletableDeferred<Unit>()
        val allowVr = CompletableDeferred<Unit>()
        val fallbackCalls = AtomicInteger()
        val captionTracks = JSONArray().put(
            JSONObject()
                .put("baseUrl", "https://www.youtube.com/api/timedtext?v=dQw4w9WgXcQ&lang=vi")
                .put("languageCode", "vi")
                .put("kind", "asr")
                .put("name", JSONObject().put("simpleText", "Tiếng Việt"))
        )
        val transport = FakeTransport(
            postHandler = { url, body, _ ->
                when {
                    url == InnertubeRacer.PLAYER_URL_NO_PARAMS -> {
                        fallbackCalls.incrementAndGet()
                        ok(
                            JSONObject()
                                .put(
                                    "captions",
                                    JSONObject().put(
                                        "playerCaptionsTracklistRenderer",
                                        JSONObject().put("captionTracks", captionTracks)
                                    )
                                )
                                .toString()
                        )
                    }
                    clientOf(body) == "VISIONOS" -> {
                        androidResponded.await()
                        RacerHttpResponse(403, "bot")
                    }
                    clientOf(body) == "ANDROID" -> {
                        val response = ok(playerJson(withCaptions = false).toString())
                        androidResponded.complete(Unit)
                        response
                    }
                    else -> {
                        allowVr.await()
                        RacerHttpResponse(403, "bot")
                    }
                }
            }
        )

        val result = withTimeout(5_000) {
            InnertubeRacer.extract("dQw4w9WgXcQ", transport, InnertubeRacer.VisitorCache(fetch = { "V" }))
        }
        allowVr.complete(Unit)
        assertNotNull(result)
        assertEquals("ANDROID", result!!.clientName)
        assertEquals(1, fallbackCalls.get())
        val tracks = InnertubeRacer.captionTracksFrom(result.player)
        assertEquals(1, tracks.length())
        assertEquals("vi", tracks.getJSONObject(0).getString("languageCode"))
    }

    @Test
    fun `retries once on server errors`() = runBlocking {
        val calls = AtomicInteger()
        val androidRecovered = CompletableDeferred<Unit>()
        val transport = FakeTransport(
            postHandler = { _, body, _ ->
                when (clientOf(body)) {
                    "VISIONOS" -> {
                        androidRecovered.await()
                        ok(playerJson().toString())
                    }
                    "ANDROID" -> {
                        if (calls.incrementAndGet() == 1) {
                            RacerHttpResponse(503, "unavailable")
                        } else {
                            androidRecovered.complete(Unit)
                            ok(playerJson().toString())
                        }
                    }
                    else -> RacerHttpResponse(403, "bot")
                }
            }
        )

        val result = withTimeout(5_000) {
            InnertubeRacer.extract("dQw4w9WgXcQ", transport, InnertubeRacer.VisitorCache(fetch = { "V" }))
        }
        assertNotNull(result)
        assertEquals("ANDROID", result!!.clientName)
        assertEquals(2, calls.get())
    }

    @Test
    fun `picks smallest audio only format for verification`() {
        val formats = listOf(
            JSONObject().put("mimeType", "video/mp4; codecs=\"avc1.640028\"")
                .put("contentLength", "358608461").put("bitrate", 4_000_000) to "https://rr1.googlevideo.com/videoplayback?itag=137",
            JSONObject().put("mimeType", "audio/mp4; codecs=\"mp4a.40.2\"")
                .put("contentLength", "1500000").put("bitrate", 96_000) to "https://rr1.googlevideo.com/videoplayback?itag=140",
            JSONObject().put("mimeType", "audio/mp4; codecs=\"mp4a.40.2\"")
                .put("contentLength", "2400000").put("bitrate", 128_000) to "https://rr1.googlevideo.com/videoplayback?itag=141"
        )
        val picked = InnertubeRacer.pickVerifyStream(formats)
        assertNotNull(picked)
        assertTrue(picked!!.second.contains("itag=140"))
    }
}
