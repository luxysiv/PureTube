package com.luxysiv.puretube.data.repository

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Kiểm tra các tiện ích InnerTube dùng chung: đọc số kiểu Việt Nam, MIME/codec
 * và nonce phát an toàn cho URL.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InnerTubeSupportTest {

    @Test
    fun `parses Vietnamese compact counts`() {
        assertEquals(1_834_597_073L, InnerTubeJson.parseCount("1.834.597.073 lượt xem"))
        assertEquals(671_000L, InnerTubeJson.parseCount("671 N"))
        assertEquals(2_400L, InnerTubeJson.parseCount("2,4 N"))
        assertEquals(2_400_000L, InnerTubeJson.parseCount("2,4 Tr"))
        assertEquals(1_500_000L, InnerTubeJson.parseCount("1,5 triệu"))
        assertEquals(1_800_000_000L, InnerTubeJson.parseCount("1,8 T"))
        assertEquals(1_234L, InnerTubeJson.parseCount("1.234"))
        assertEquals(0L, InnerTubeJson.parseCount("Không có"))
        assertEquals(0L, InnerTubeJson.parseCount(null))
    }

    @Test
    fun `picks the largest thumbnail and adds the https scheme`() {
        val thumbnail = JSONObject(
            """
            {
              "thumbnails": [
                { "url": "//yt3.googleusercontent.com/a=s48", "width": 48, "height": 48 },
                { "url": "//yt3.googleusercontent.com/a=s208", "width": 208, "height": 208 }
              ]
            }
            """.trimIndent()
        )

        assertEquals(
            "https://yt3.googleusercontent.com/a=s208",
            InnerTubeJson.bestThumbnailUrl(thumbnail)
        )
        assertEquals(
            "https://yt3.googleusercontent.com/a=s88",
            InnerTubeJson.bestThumbnailUrl(
                JSONObject().put("url", "//yt3.googleusercontent.com/a=s88")
            )
        )
    }

    @Test
    fun `splits mime type and codec`() {
        val mime = "video/mp4; codecs=\"avc1.640028\""
        assertEquals("video/mp4", InnerTubeJson.mimeBase(mime))
        assertEquals("avc1.640028", InnerTubeJson.mimeCodec(mime))
    }

    @Test
    fun `generates url safe content playback nonce`() {
        val cpn = InnerTubeHttp.generateContentPlaybackNonce()

        assertEquals(16, cpn.length)
        assertTrue(cpn.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertEquals(12, InnerTubeHttp.generateTParameter().length)
    }

}
