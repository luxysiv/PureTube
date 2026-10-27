package com.example.data

import com.example.data.model.parseDurationSeconds
import com.example.data.repository.YouTubeDataRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Kiểm tra các hàm parse thuần Kotlin (không cần thiết bị/Android). */
class VideoParsingTest {

    @Test
    fun `parseDurationSeconds supports hours minutes and seconds`() {
        assertEquals(3723, parseDurationSeconds("01:02:03"))
        assertEquals(245, parseDurationSeconds("4:05"))
        assertEquals(45, parseDurationSeconds("45"))
        assertEquals(0, parseDurationSeconds("--:--"))
        assertEquals(0, parseDurationSeconds("TRỰC TIẾP"))
        assertEquals(0, parseDurationSeconds(""))
    }

    @Test
    fun `extractVideoId supports common YouTube urls`() {
        val id = "dQw4w9WgXcQ"
        val inputs = listOf(
            id,
            "https://www.youtube.com/watch?v=$id",
            "https://youtube.com/watch?v=$id",
            "https://m.youtube.com/watch?v=$id&t=42s",
            "https://music.youtube.com/watch?v=$id",
            "https://youtu.be/$id",
            "https://youtu.be/$id?t=30",
            "https://www.youtube.com/shorts/$id",
            "https://www.youtube.com/live/$id",
            "https://www.youtube.com/embed/$id",
            "http://youtube-nocookie.com/embed/$id"
        )

        inputs.forEach { input ->
            assertEquals(input, id, YouTubeDataRepository.extractVideoId(input))
        }
    }

    @Test
    fun `extractVideoId rejects text and non YouTube links`() {
        assertNull(YouTubeDataRepository.extractVideoId(""))
        assertNull(YouTubeDataRepository.extractVideoId("xin chào thế giới"))
        assertNull(YouTubeDataRepository.extractVideoId("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(YouTubeDataRepository.extractVideoId("https://vimeo.com/123456789"))
    }
}
