package com.luxysiv.puretube.ui.views

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.luxysiv.puretube.R
import com.luxysiv.puretube.ui.design.ContentMetrics

/**
 * Skeleton shimmer cho lần tải đầu của Kênh và Danh sách phát.
 *
 * Dùng đúng số cột ([ContentMetrics.videoColumns]), lề và khoảng đệm
 * [applyGridSpacing] của danh sách thật để không bị nhảy bố cục khi dữ liệu về:
 * - 1 cột: thẻ hàng ngang compact ([R.layout.view_video_card_compact_skeleton])
 *   giống `CompactVideoCardView`.
 * - Nhiều cột: lưới thẻ rich 16:9 ([R.layout.view_home_skeleton]) giống
 *   `VideoCardView` ở Trang chủ.
 * Header kênh/playlist đã hiển thị sẵn phía trên nên không vẽ banner giả.
 */
class VideoListSkeletonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : RecyclerView(context, attrs, defStyleAttr) {

    private var columns = 1
    private val skeletonAdapter = SkeletonAdapter()

    init {
        overScrollMode = OVER_SCROLL_NEVER
        clipToPadding = false
        isNestedScrollingEnabled = false
        isClickable = false
        isFocusable = false
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutManager = GridLayoutManager(context, columns)
        adapter = skeletonAdapter
    }

    /** Đồng bộ cột và lề với danh sách thật ngay trên cùng một [ContentMetrics]. */
    fun updateLayout(metrics: ContentMetrics) {
        val newColumns = metrics.videoColumns
        val edge = context.dp(metrics.edgePaddingDp.toFloat())
        val spacing = context.dp(metrics.gridGapDp.toFloat())
        val changed = newColumns != columns || layoutManager == null

        if (changed) {
            columns = newColumns
            layoutManager = GridLayoutManager(context, columns)
        }

        applyGridSpacing(
            horizontalSpacingPx = if (columns > 1) spacing else 0,
            verticalSpacingPx = if (columns > 1) spacing else context.dp(8f),
            edgePaddingPx = edge,
            bottomEdgePx = spacing + context.dp(16f)
        )

        if (changed) {
            skeletonAdapter.notifyDataSetChanged()
        }
        if (visibility == View.VISIBLE) {
            ShimmerSkeleton.start(this)
        }
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = false

    override fun onTouchEvent(event: MotionEvent): Boolean = false

    override fun onDetachedFromWindow() {
        ShimmerSkeleton.stop(this)
        super.onDetachedFromWindow()
    }

    private class SkeletonHolder(view: View) : ViewHolder(view)

    private inner class SkeletonAdapter : Adapter<SkeletonHolder>() {
        override fun getItemViewType(position: Int): Int =
            if (columns > 1) TYPE_GRID else TYPE_COMPACT

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SkeletonHolder {
            val layoutRes = if (viewType == TYPE_GRID) {
                R.layout.view_home_skeleton
            } else {
                R.layout.view_video_card_compact_skeleton
            }
            val item = LayoutInflater.from(parent.context).inflate(layoutRes, parent, false)
            return SkeletonHolder(item)
        }

        override fun onBindViewHolder(holder: SkeletonHolder, position: Int) {
            ShimmerSkeleton.start(holder.itemView)
        }

        override fun onViewAttachedToWindow(holder: SkeletonHolder) {
            super.onViewAttachedToWindow(holder)
            ShimmerSkeleton.start(holder.itemView)
        }

        override fun onViewDetachedFromWindow(holder: SkeletonHolder) {
            ShimmerSkeleton.stop(holder.itemView)
            super.onViewDetachedFromWindow(holder)
        }

        override fun getItemCount(): Int = columns * 8
    }

    private companion object {
        const val TYPE_GRID = 0
        const val TYPE_COMPACT = 1
    }
}
