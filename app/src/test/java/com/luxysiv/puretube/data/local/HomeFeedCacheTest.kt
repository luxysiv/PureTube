package com.luxysiv.puretube.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.luxysiv.puretube.data.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Kiểm tra bản xem trước của feed Trang chủ khớp đúng seed lịch sử. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeFeedCacheTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun video(id: String) = VideoItem(
        id = id,
        title = "Video $id",
        channelTitle = "Channel"
    )

    @Before
    fun clearPreferences() {
        context.getSharedPreferences("home_feed_cache", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `tra ve feed da luu khi seed khong doi`() {
        val cache = HomeFeedCache(context)
        val videos = listOf(video("a"), video("b"))
        cache.save("seed-1", videos)

        assertEquals(videos.map { it.id }, cache.load("seed-1").map { it.id })
        assertEquals("Video a", cache.load("seed-1").first().title)
    }

    @Test
    fun `bo qua cache khi seed lich su thay doi`() {
        val cache = HomeFeedCache(context)
        cache.save("seed-1", listOf(video("a")))

        assertTrue(cache.load("seed-2").isEmpty())
        assertTrue(cache.load("").isEmpty())
    }

    @Test
    fun `chi luu so video xem truoc gioi han`() {
        val cache = HomeFeedCache(context)
        val videos = (0 until 40).map { video("v$it") }
        cache.save("seed-1", videos)

        assertEquals(24, cache.load("seed-1").size)
        assertEquals("v0", cache.load("seed-1").first().id)
    }
}
