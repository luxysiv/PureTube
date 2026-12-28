package com.luxysiv.puretube.ui.views

import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.max

/**
 * Bộ đệm lưới dùng chung: mỗi ô có nửa khoảng cách ở 4 cạnh, hàng full-span
 * không bị thụt ngang, và RecyclerView tự bù padding để mép ngoài thẳng hàng
 * với lề nội dung. Thay thế mọi công thức `edge - half` nhân bản ở 7 màn hình.
 */
internal fun RecyclerView.applyGridSpacing(
    horizontalSpacingPx: Int,
    edgePaddingPx: Int,
    verticalSpacingPx: Int = horizontalSpacingPx,
    topEdgePx: Int = verticalSpacingPx / 2,
    bottomEdgePx: Int = verticalSpacingPx / 2
) {
    val hHalf = horizontalSpacingPx / 2
    val vHalf = verticalSpacingPx / 2
    for (i in itemDecorationCount - 1 downTo 0) {
        if (getItemDecorationAt(i) is GridSpacingDecoration) removeItemDecorationAt(i)
    }
    addItemDecoration(GridSpacingDecoration(horizontalSpacingPx, verticalSpacingPx))
    clipToPadding = false
    setPadding(
        max(0, edgePaddingPx - hHalf),
        max(0, topEdgePx - vHalf),
        max(0, edgePaddingPx - hHalf),
        max(0, bottomEdgePx - vHalf)
    )
}

private class GridSpacingDecoration(
    private val horizontalSpacing: Int,
    private val verticalSpacing: Int
) : RecyclerView.ItemDecoration() {

    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State
    ) {
        val manager = parent.layoutManager as? GridLayoutManager
        val position = parent.getChildAdapterPosition(view)
        val fullSpan = manager != null && position != RecyclerView.NO_POSITION &&
            manager.spanSizeLookup.getSpanSize(position) >= manager.spanCount
        val halfHorizontal = if (fullSpan) 0 else horizontalSpacing / 2
        val halfVertical = verticalSpacing / 2
        outRect.set(halfHorizontal, halfVertical, halfHorizontal, halfVertical)
    }
}
