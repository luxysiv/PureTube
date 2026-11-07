package com.luxysiv.puretube.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.VideoStream

/**
 * Kiểm tra manifest DASH tự dựng — nguồn duy nhất chứa đủ track video nhiều
 * độ phân giải để nút chọn chất lượng hoạt động.
 */
class DashManifestBuilderTest {

    private fun videoStream(
        itag: Int,
        format: MediaFormat = MediaFormat.MPEG_4,
        height: Int,
        bitrate: Int = 2_000_000,
        codec: String = "avc1.640028",
        fps: Int = 30,
        initStart: Int = 0,
        initEnd: Int = 799,
        indexStart: Int = 800,
        indexEnd: Int = 1_999,
        url: String = "https://rr1.googlevideo.com/videoplayback?itag=$itag&mime=video%2Fmp4"
    ): VideoStream {
        val item = ItagItem(itag, ItagItem.ItagType.VIDEO_ONLY, format, "${height}p", fps).apply {
            setBitrate(bitrate)
            setWidth(height * 16 / 9)
            setHeight(height)
            setCodec(codec)
            setInitStart(initStart)
            setInitEnd(initEnd)
            setIndexStart(indexStart)
            setIndexEnd(indexEnd)
        }
        return VideoStream.Builder()
            .setId(itag.toString())
            .setContent(url, true)
            .setMediaFormat(format)
            .setDeliveryMethod(DeliveryMethod.DASH)
            .setIsVideoOnly(true)
            .setResolution("${height}p")
            .setItagItem(item)
            .build()
    }

    private fun audioStream(
        itag: Int,
        format: MediaFormat = MediaFormat.M4A,
        bitrate: Int = 128_000,
        codec: String = "mp4a.40.2",
        trackType: AudioTrackType? = AudioTrackType.ORIGINAL,
        drc: Boolean = false,
        approxDurationMs: Long = -1,
        url: String = "https://rr1.googlevideo.com/videoplayback?itag=$itag&mime=audio%2Fmp4"
    ): AudioStream {
        val item = ItagItem(itag, ItagItem.ItagType.AUDIO, format, bitrate).apply {
            setBitrate(bitrate)
            setCodec(codec)
            setInitStart(0)
            setInitEnd(599)
            setIndexStart(600)
            setIndexEnd(1_199)
            setSampleRate(48_000)
            setAudioChannels(2)
            setIsDrc(drc)
            setApproxDurationMs(approxDurationMs)
        }
        return AudioStream.Builder()
            .setId(itag.toString())
            .setContent(url, true)
            .setMediaFormat(format)
            .setDeliveryMethod(DeliveryMethod.DASH)
            .setAverageBitrate(bitrate)
            .setAudioTrackType(trackType)
            .setItagItem(item)
            .build()
    }

    @Test
    fun `builds one representation per video track plus audio`() {
        val manifest = DashManifestBuilder.build(
            videoStreams = listOf(
                videoStream(137, height = 1080, bitrate = 4_000_000),
                videoStream(136, height = 720, bitrate = 2_000_000)
            ),
            audioStreams = listOf(audioStream(140)),
            durationSeconds = 213
        )

        requireNotNull(manifest)
        assertEquals(listOf(1080, 720), manifest.videoHeights)
        assertEquals(3, Regex("<Representation").findAll(manifest.xml).count())
        assertTrue(manifest.xml.contains("mediaPresentationDuration=\"PT213.000S\""))
        assertTrue(manifest.xml.contains("indexRange=\"800-1999\""))
        assertTrue(manifest.xml.contains("<Initialization range=\"0-799\""))
        assertTrue(manifest.xml.contains("mimeType=\"audio/mp4\""))
        assertTrue(manifest.xml.contains("<AudioChannelConfiguration"))
    }

    @Test
    fun `escapes ampersands in googlevideo urls`() {
        val manifest = DashManifestBuilder.build(
            videoStreams = listOf(videoStream(137, height = 1080)),
            audioStreams = listOf(audioStream(140)),
            durationSeconds = 60
        )

        requireNotNull(manifest)
        assertTrue(manifest.xml.contains("&amp;mime=video%2Fmp4"))
        assertFalse(manifest.xml.contains("?itag=137&mime="))
    }

    @Test
    fun `emits a single video adaptation set`() {
        val manifest = DashManifestBuilder.build(
            videoStreams = listOf(
                videoStream(248, format = MediaFormat.WEBM, height = 1080, codec = "vp9"),
                videoStream(137, format = MediaFormat.MPEG_4, height = 1080)
            ),
            audioStreams = listOf(audioStream(140)),
            durationSeconds = 60
        )

        requireNotNull(manifest)
        // Hai AdaptationSet video sẽ khiến Media3 đổi TrackGroup khi đổi chất
        // lượng; trên cùng độ phân giải, H.264 được ưu tiên.
        assertEquals(1, Regex("mimeType=\"video/").findAll(manifest.xml).count())
        assertTrue(manifest.xml.contains("mimeType=\"video/mp4\""))
        assertFalse(manifest.xml.contains("mimeType=\"video/webm\""))
    }

    @Test
    fun `picks the codec family with the highest available quality`() {
        val manifest = DashManifestBuilder.build(
            videoStreams = listOf(
                videoStream(137, format = MediaFormat.MPEG_4, height = 1080),
                videoStream(313, format = MediaFormat.WEBM, height = 2160, codec = "vp09.00.51.08")
            ),
            audioStreams = listOf(audioStream(140)),
            durationSeconds = 60
        )

        requireNotNull(manifest)
        assertEquals(listOf(2160), manifest.videoHeights)
        assertTrue(manifest.xml.contains("mimeType=\"video/webm\""))
        assertFalse(manifest.xml.contains("mimeType=\"video/mp4\""))
    }

    @Test
    fun `prefers original non-DRC AAC with the highest bitrate`() {
        val manifest = DashManifestBuilder.build(
            videoStreams = listOf(videoStream(137, height = 1080)),
            audioStreams = listOf(
                audioStream(251, format = MediaFormat.WEBMA_OPUS, bitrate = 160_000, codec = "opus"),
                audioStream(140, bitrate = 128_000),
                audioStream(141, bitrate = 256_000, drc = true),
                audioStream(
                    139,
                    bitrate = 48_000,
                    trackType = AudioTrackType.DUBBED
                )
            ),
            durationSeconds = 60
        )

        requireNotNull(manifest)
        assertTrue(manifest.xml.contains("<Representation id=\"140\""))
        assertFalse(manifest.xml.contains("<Representation id=\"141\""))
        assertFalse(manifest.xml.contains("<Representation id=\"251\""))
        assertFalse(manifest.xml.contains("<Representation id=\"139\""))
    }

    @Test
    fun `keeps only the chosen codec family`() {
        val manifest = DashManifestBuilder.build(
            videoStreams = listOf(
                videoStream(137, height = 1080, codec = "avc1"),
                videoStream(248, format = MediaFormat.WEBM, height = 1080, codec = "vp9"),
                videoStream(136, height = 720, codec = "avc1")
            ),
            audioStreams = listOf(audioStream(140)),
            durationSeconds = 60
        )

        requireNotNull(manifest)
        assertEquals(listOf(1080, 720), manifest.videoHeights)
        // 2 representation video H.264 + 1 audio; representation VP9 bị loại.
        assertEquals(3, Regex("<Representation").findAll(manifest.xml).count())
        assertFalse(manifest.xml.contains("itag=248"))
    }

    @Test
    fun `drops streams without byte ranges`() {
        val manifest = DashManifestBuilder.build(
            videoStreams = listOf(videoStream(137, height = 1080, indexStart = -1, indexEnd = -1)),
            audioStreams = listOf(audioStream(140)),
            durationSeconds = 60
        )

        assertNull(manifest)
    }

    @Test
    fun `needs both video and audio`() {
        assertNull(
            DashManifestBuilder.build(
                videoStreams = emptyList(),
                audioStreams = listOf(audioStream(140)),
                durationSeconds = 60
            )
        )
        assertNull(
            DashManifestBuilder.build(
                videoStreams = listOf(videoStream(137, height = 1080)),
                audioStreams = emptyList(),
                durationSeconds = 60
            )
        )
    }

    @Test
    fun `falls back to approx duration from the streams`() {
        val manifest = DashManifestBuilder.build(
            videoStreams = listOf(videoStream(137, height = 1080)),
            audioStreams = listOf(audioStream(140, approxDurationMs = 90_000))
        )

        requireNotNull(manifest)
        assertTrue(manifest.xml.contains("mediaPresentationDuration=\"PT90.000S\""))
    }

    @Test
    fun `returns null when duration is unknown`() {
        assertNull(
            DashManifestBuilder.build(
                videoStreams = listOf(videoStream(137, height = 1080)),
                audioStreams = listOf(audioStream(140))
            )
        )
    }
}
