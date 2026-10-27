package com.example.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Kiểm tra parse phản hồi SponsorBlock (dùng org.json thật của Robolectric). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SponsorBlockParsingTest {

    @Test
    fun `parses skip segments and ignores other action types`() {
        val json = """
            [
              {"UUID":"a","segment":[10.5,20.25],"category":"sponsor","actionType":"skip"},
              {"UUID":"b","segment":[30,35],"category":"selfpromo","actionType":"mute"},
              {"UUID":"c","segment":[40,40],"category":"sponsor","actionType":"skip"}
            ]
        """.trimIndent()

        val segments = SponsorBlockDataSource.parseSegments(json)

        assertEquals(1, segments.size)
        assertEquals(10_500L, segments[0].startMs)
        assertEquals(20_250L, segments[0].endMs)
        assertEquals("sponsor", segments[0].category)
        assertEquals("a", segments[0].uuid)
    }

    @Test
    fun `empty json array yields no segments`() {
        assertEquals(0, SponsorBlockDataSource.parseSegments("[]").size)
    }
}
