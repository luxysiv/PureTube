package com.luxysiv.puretube.ui.adaptive

import android.graphics.Rect
import com.luxysiv.puretube.ui.design.horizontalPanes
import com.luxysiv.puretube.ui.design.verticalPanes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kiểm thử hình học màn hình gập: không được đặt control lên vùng hinge. */
class FoldLayoutStateTest {

    @Test
    fun `book fold has vertical hinge and separates left and right panes`() {
        val state = FoldLayoutState(
            isSeparating = true,
            isBook = true,
            hingeBounds = Rect(560, 0, 600, 1200)
        )
        assertTrue(state.isVerticalHinge)
        assertFalse(state.isHorizontalHinge)
        assertTrue(state.separatesHorizontally)
        assertFalse(state.separatesVertically)
        assertEquals(40, state.hingeWidthPx)

        val (left, right) = verticalPanes(1200, 1200, state.hingeStartX, state.hingeEndX)!!
        assertEquals(560, left.width)
        assertEquals(600, right.left)
        assertEquals(600, right.width)
    }

    @Test
    fun `tabletop fold has horizontal hinge and separates top and bottom panes`() {
        val state = FoldLayoutState(
            isSeparating = true,
            isTabletop = true,
            hingeBounds = Rect(0, 580, 1200, 620)
        )
        assertTrue(state.isHorizontalHinge)
        assertFalse(state.isVerticalHinge)
        assertTrue(state.separatesVertically)
        assertFalse(state.separatesHorizontally)
        assertEquals(40, state.hingeHeightPx)

        val (top, bottom) = horizontalPanes(1200, 1200, state.hingeStartY, state.hingeEndY, 16)!!
        assertEquals(580, top.height)
        assertEquals(636, bottom.top)
        assertEquals(564, bottom.height)
    }

    @Test
    fun `non separating state has no hinge bounds`() {
        assertFalse(FoldLayoutState.NONE.isHorizontalHinge)
        assertFalse(FoldLayoutState.NONE.isVerticalHinge)
        assertNull(FoldLayoutState.NONE.hingeBounds)
    }
}
