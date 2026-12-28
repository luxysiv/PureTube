package com.luxysiv.puretube.ui.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kiểm tra nguồn token thiết kế duy nhất và hình học bản lề không đè lên hinge. */
class PureDesignTest {

    @Test
    fun `content metrics subtract navigation and hinge`() {
        // Cửa sổ 900dp là Expanded, nhưng sau khi trừ nav 84dp và hinge 40dp
        // thì pane nội dung chỉ còn 776dp → Medium, đúng chuẩn 2 cột.
        val metrics = ContentMetrics.of(windowWidthDp = 900, sideNavWidthDp = 84, hingeWidthDp = 40)
        assertEquals(776, metrics.contentWidthDp)
        assertEquals(DesignWidthClass.Medium, metrics.widthClass)
        assertEquals(24, metrics.edgePaddingDp)
        assertEquals(16, metrics.gridEdgePaddingDp)
        assertEquals(2, metrics.videoColumns)
    }

    @Test
    fun `compact content keeps 16dp edge and one column`() {
        val metrics = ContentMetrics.of(windowWidthDp = 360, sideNavWidthDp = 0)
        assertEquals(DesignWidthClass.Compact, metrics.widthClass)
        assertEquals(16, metrics.edgePaddingDp)
        assertEquals(8, metrics.gridEdgePaddingDp)
        assertEquals(1, metrics.videoColumns)
    }

    @Test
    fun `vertical panes never cover the hinge`() {
        val (left, right) = verticalPanes(1200, 800, 560, 600, gapPx = 16)!!
        assertEquals(560, left.right)
        assertEquals(616, right.left)
        assertEquals(1200, right.right)
        assertEquals(0, left.top)
        assertEquals(800, right.bottom)
        assertTrue(left.isValid && right.isValid)
        assertNull(verticalPanes(600, 800, 580, 600, gapPx = 16))
    }

    @Test
    fun `horizontal panes respect actual hinge position`() {
        val (top, bottom) = horizontalPanes(1200, 1800, 880, 920, gapPx = 16)!!
        assertEquals(880, top.bottom)
        assertEquals(936, bottom.top)
        assertEquals(1800, bottom.bottom)
        assertNull(horizontalPanes(1200, 900, 880, 920, gapPx = 16))
    }

    @Test
    fun `phone rotation switches between one and two video columns`() {
        // Điện thoại dọc luôn 1 cột; xoay ngang (~800-915dp) lên 2 cột.
        assertEquals(1, videoColumnsFor(360))
        assertEquals(1, videoColumnsFor(412))
        assertEquals(1, videoColumnsFor(683))
        assertEquals(2, videoColumnsFor(800))
        assertEquals(2, videoColumnsFor(915))
        assertEquals(3, videoColumnsFor(1010))
    }

    @Test
    fun `video height leaves room for details`() {
        assertEquals(360, constrainedVideoHeight(640, 1000, 200))
        assertEquals(720, constrainedVideoHeight(1280, 1000, 200))
        // Chiều cao 16:9 bị giới hạn để vẫn chừa 200dp cho phần chi tiết.
        assertEquals(700, constrainedVideoHeight(1280, 900, 200))
    }
}
