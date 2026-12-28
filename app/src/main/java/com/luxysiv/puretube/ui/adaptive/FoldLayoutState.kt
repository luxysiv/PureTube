package com.luxysiv.puretube.ui.adaptive

import android.graphics.Rect
import androidx.window.layout.FoldingFeature

/**
 * Trạng thái gập được đẩy từ `PageActivity` xuống các View nhạy fold.
 *
 * Không đoán posture bằng breakpoint: mọi giá trị đều đến từ `FoldingFeature`
 * của Jetpack WindowManager. Với màn hình thường, [NONE] là giá trị mặc định.
 */
data class FoldLayoutState(
    val isSeparating: Boolean = false,
    val isBook: Boolean = false,
    val isTabletop: Boolean = false,
    val isFullOcclusion: Boolean = false,
    /** Vùng hinge tính theo pixel cửa sổ; dùng để cắt pane, không chồng control lên hinge. */
    val hingeBounds: Rect? = null
) {
    val hingeWidthPx: Int get() = hingeBounds?.width()?.coerceAtLeast(0) ?: 0
    val hingeHeightPx: Int get() = hingeBounds?.height()?.coerceAtLeast(0) ?: 0
    val hingeStartX: Int get() = hingeBounds?.left ?: 0
    val hingeEndX: Int get() = hingeBounds?.right ?: 0
    val hingeStartY: Int get() = hingeBounds?.top ?: 0
    val hingeEndY: Int get() = hingeBounds?.bottom ?: 0

    /** Đường gập nằm ngang (tabletop): bounds rộng và thấp, chia màn hình trên/dưới. */
    val isHorizontalHinge: Boolean
        get() = hingeBounds != null && hingeWidthPx > hingeHeightPx && hingeHeightPx > 0

    /** Đường gập nằm dọc (book / dual-screen): bounds cao và hẹp, chia trái/phải. */
    val isVerticalHinge: Boolean
        get() = hingeBounds != null && hingeHeightPx > hingeWidthPx && hingeWidthPx > 0

    /** Book: tách pane trái/phải quanh đường gập dọc. */
    val separatesHorizontally: Boolean get() = isSeparating && isVerticalHinge
    /** Tabletop: tách pane trên/dưới quanh đường gập ngang. */
    val separatesVertically: Boolean get() = isSeparating && isHorizontalHinge

    companion object {
        val NONE = FoldLayoutState()

        fun from(feature: FoldingFeature?): FoldLayoutState {
            if (feature == null) return NONE
            val isHorizontal =
                feature.orientation == FoldingFeature.Orientation.HORIZONTAL
            return FoldLayoutState(
                isSeparating = feature.isSeparating,
                isBook = feature.isSeparating &&
                    feature.orientation == FoldingFeature.Orientation.VERTICAL,
                isTabletop = feature.isSeparating && isHorizontal &&
                    feature.state == FoldingFeature.State.HALF_OPENED,
                isFullOcclusion =
                    feature.occlusionType == FoldingFeature.OcclusionType.FULL,
                // Giữ bounds cả khi không separating để biết vị trí nếp gập.
                hingeBounds = Rect(feature.bounds)
            )
        }
    }
}

/** View muốn nhận trạng thái gập thì implement interface này. */
interface FoldAwareView {
    fun onFoldLayoutChanged(state: FoldLayoutState)
}
