package com.luxysiv.puretube.ui.adaptive

import org.junit.Assert.assertEquals
import org.junit.Test

/** Kiểm tra breakpoint và số cột lưới dùng chung cho giao diện thích ứng. */
class WindowSizeTest {

    @Test
    fun `width classes follow material breakpoints`() {
        assertEquals(WindowWidthClass.Compact, windowWidthClassForWidth(320))
        assertEquals(WindowWidthClass.Compact, windowWidthClassForWidth(599))
        assertEquals(WindowWidthClass.Medium, windowWidthClassForWidth(600))
        assertEquals(WindowWidthClass.Medium, windowWidthClassForWidth(839))
        assertEquals(WindowWidthClass.Expanded, windowWidthClassForWidth(840))
        assertEquals(WindowWidthClass.Expanded, windowWidthClassForWidth(1280))
    }

    @Test
    fun `video grid respects 310dp minimum cell`() {
        assertEquals(1, videoGridColumnsForWidth(360))
        assertEquals(1, videoGridColumnsForWidth(683))
        assertEquals(2, videoGridColumnsForWidth(684))
        assertEquals(2, videoGridColumnsForWidth(1009))
        assertEquals(3, videoGridColumnsForWidth(1010))
        assertEquals(3, videoGridColumnsForWidth(1335))
        assertEquals(4, videoGridColumnsForWidth(1336))
    }
}
