package com.luxysiv.puretube.data.repository

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Canary trích xuất thật với YouTube, chỉ chạy khi đặt `PURETUBE_CANARY=1`
 * (workflow `.github/workflows/canary.yml`, cứ 6 giờ một lần).
 *
 * Kiểm chứng toàn bộ đường ống thuần Kotlin: visitorData, race 3 client,
 * `params=2AMB`, `cpn` và tail-Range 206.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InnertubeRacerCanaryTest {

    @Test
    fun liveExtraction() = runBlocking {
        if (System.getenv("PURETUBE_CANARY") != "1") return@runBlocking

        val videoId = "dQw4w9WgXcQ"
        val result = InnertubeRacer.extract(videoId)
        assertNotNull("InnertubeRacer không trả được luồng cho $videoId", result)

        val streams = YouTubePlayerDataSource.parseMediaStreams(result!!.player, result.cpn)
        val captions = InnertubeRacer.captionTracksFrom(result.player)
        val hls = streams.hlsUrl != null

        println(
            "CANARY client=${result.clientName} " +
                "videos=${streams.dashVideos.size} audios=${streams.dashAudios.size} " +
                "progressive=${streams.progressive.size} captions=${captions.length()} " +
                "hls=$hls duration=${streams.durationSeconds}s"
        )
        assertTrue("thiếu luồng video DASH", streams.dashVideos.isNotEmpty())
        assertTrue("thiếu luồng audio DASH", streams.dashAudios.isNotEmpty())
        assertTrue("thiếu playable plan", YouTubePlayerDataSource.playback(videoId) != null)
    }
}
