package com.luxysiv.puretube.ui.design

import kotlin.math.max
import kotlin.math.min

/**
 * Nguồn duy nhất cho mọi token bố cục và luật thích ứng của PureTube.
 *
 * Mọi màn hình (trang chủ, tìm kiếm, thư viện, kênh, danh sách phát, cài đặt,
 * trình phát) và mọi trạng thái gập đều đọc từ đây thay vì tự nhân bản
 * breakpoint, padding, khoảng cách lưới hay hình học bản lề. Các hàm thuần
 * Kotlin ở file này không phụ thuộc Android để có thể kiểm thử trực tiếp.
 */
object PureDesign {

    /** Thang khoảng cách 4dp, bám Material 3 và CSS của m.youtube.com. */
    object Space {
        const val xs = 4
        const val sm = 8
        const val md = 12
        const val lg = 16
        const val xl = 24
        const val xxl = 32
        const val xxxl = 48
        const val divider = 1
        const val touchTarget = 48
        const val chipHeight = 32
        const val chipBarCompact = 48
        const val chipBarWide = 56
        const val topBarCompact = 56
        const val topBarWide = 64
        const val bottomNav = 68
        const val rail = 84
        const val drawer = 256
        const val searchFilterPane = 240
        const val miniPlayer = 66
    }

    /** Bán kính bo góc dùng chung cho toàn app. */
    object Radius {
        const val chip = 8
        const val thumbnail = 12
        const val sheet = 16
        const val card = 20
        const val hero = 24
        const val pill = 100
    }

    /** Breakpoint & kích thước lưới trích từ CSS YouTube (`.mht`). */
    object Breakpoint {
        const val CompactMax = 600
        const val ExpandedMin = 840
        const val WatchDesktopMin = 1024
        const val VideoMinCell = 310
        const val SidebarMin = 300
        const val SidebarMax = 402
        const val PrimaryMax = 1280
        const val GridGap = 16
        const val PageMargin = 24
        const val RowGap = 32
        const val SubscriptionTwoColumns = 684
        const val SubscriptionThreeColumns = 1010
        const val LibraryTwoColumns = 720
    }

    /**
     * Token HUD trình phát trích trực tiếp từ Hai biến thể trong `.mht` watch:
     * - **PC** `ytp-delhi-modern`: chrome dưới 72px (xsmall 64px), rãnh 6px ngay
     *   mép trên chrome, pill frosted `rgba(0,0,0,.3)` bo 28px, không gradient
     *   scrim (`ytp-disable-bottom-gradient`), menu cài đặt bo 12px.
     * - **Mobile** `ytm-watch-player-controls` (`new-controls bigbar`): ba dải
     *   riêng — trên CC+settings (`right 24px`), giữa prev/play 56/next, dưới
     *   time pill 24px + fullscreen 48px (`bottom 30px`), thanh tua 3px lề 30px
     *   sát đáy với scrim riêng.
     * Đồng bộ với `@dimen/pure_player_*` trong `res/values/dimens.xml`.
     */
    object Player {
        // PC Delhi
        const val chromeBottomFull = 72
        const val chromeBottomCompact = 64
        const val chromeInset = 12
        const val progressHeight = 6
        const val progressTouchHeight = 48
        const val pillHeightFull = 48
        const val pillHeightCompact = 40
        const val pillRadius = 28
        const val volumeSliderWidth = 40
        const val topBar = 56
        const val centerButtonWidth = 68
        const val centerButtonHeight = 48
        const val settingsRadius = 12
        const val settingsItemHeight = 48
        const val settingsMenuRight = 12
        const val settingsMenuBottom = 78
        const val settingsMenuBottomCompact = 70
        const val settingsPopupPadding = 8
        const val settingsContentMaxWidth = 250
        const val settingsMenuWidth = 266
        const val liveDot = 6

        // Mobile 3 dải
        const val mobileTopInset = 24
        const val mobileTopIcon = 48
        const val mobileTopIconPadding = 12
        const val mobileCenterPlay = 56
        const val mobileCenterPlayPadding = 10
        const val mobileCenterSpacing = 34
        const val mobilePrevNext = 48
        const val mobilePrevNextCircle = 36
        const val mobilePrevNextIconPadding = 12
        const val mobileBottomInset = 30
        const val mobileBottomHeight = 44
        const val mobileTimeLeft = 12
        const val mobileTimeRight = 78
        const val mobileTimePillHeight = 24
        const val mobileTimePillRadius = 16
        const val mobileTimePaddingHorizontal = 6
        const val mobileTimePaddingVertical = 4
        const val mobileTimeText = 14
        const val mobileFullscreenInset = 24
        const val mobileFullscreenCircle = 36
        const val mobileProgressInset = 30
        const val mobileProgressHeight = 44
        const val mobileProgressTrack = 3
        const val mobilePlayheadDot = 12
        const val mobilePlayheadDotDragging = 16
        const val mobileSeekArrow = 22
        const val mobileSeekOverlayInset = 48
        const val mobileSeekOverlayGap = 20
        const val mobileSeekDurationText = 20
    }
}

enum class DesignWidthClass { Compact, Medium, Expanded }

fun designWidthClassFor(widthDp: Int): DesignWidthClass = when {
    widthDp < PureDesign.Breakpoint.CompactMax -> DesignWidthClass.Compact
    widthDp < PureDesign.Breakpoint.ExpandedMin -> DesignWidthClass.Medium
    else -> DesignWidthClass.Expanded
}

/** Lề ngang của nội dung theo lớp kích thước của **pane nội dung**. */
fun designEdgePaddingFor(widthDp: Int): Int = when (designWidthClassFor(widthDp)) {
    DesignWidthClass.Compact -> PureDesign.Space.lg
    DesignWidthClass.Medium -> PureDesign.Space.xl
    DesignWidthClass.Expanded -> PureDesign.Space.xxl
}

/**
 * Số cột lưới video: tối thiểu 310dp/ô, lề 24dp, gap 16dp như
 * `ytd-rich-grid-renderer` trong bản desktop `.mht`.
 * 2 cột từ 684dp, 3 cột từ 1010dp, 4 cột từ 1336dp.
 */
fun videoColumnsFor(widthDp: Int): Int {
    val b = PureDesign.Breakpoint
    val margin = 2 * b.PageMargin
    val minForColumns = { n: Int -> n * b.VideoMinCell + (n - 1) * b.GridGap + margin }
    return when {
        widthDp >= minForColumns(4) -> 4
        widthDp >= minForColumns(3) -> 3
        widthDp >= minForColumns(2) -> 2
        else -> 1
    }
}

fun subscriptionColumnsFor(widthDp: Int): Int = when {
    widthDp >= PureDesign.Breakpoint.SubscriptionThreeColumns -> 3
    widthDp >= PureDesign.Breakpoint.SubscriptionTwoColumns -> 2
    else -> 1
}

fun libraryColumnsFor(widthDp: Int): Int =
    if (widthDp >= PureDesign.Breakpoint.LibraryTwoColumns) 2 else 1

/**
 * Thông số bố cục đã trừ thanh điều hướng và bản lề, dùng chung cho 7 màn hình.
 * `contentWidthDp` là chiều rộng thực của pane nội dung, không phải cửa sổ.
 */
data class ContentMetrics(
    val windowWidthDp: Int,
    val sideNavWidthDp: Int,
    val hingeWidthDp: Int = 0,
    val hasFilterPane: Boolean = false
) {
    val contentWidthDp: Int
        get() = max(1, windowWidthDp - sideNavWidthDp - hingeWidthDp)

    val gridWidthDp: Int
        get() = max(1, contentWidthDp - if (hasFilterPane) PureDesign.Space.searchFilterPane else 0)

    val widthClass: DesignWidthClass get() = designWidthClassFor(contentWidthDp)
    val edgePaddingDp: Int get() = designEdgePaddingFor(contentWidthDp)
    val gridGapDp: Int get() = PureDesign.Breakpoint.GridGap
    val rowGapDp: Int
        get() = if (widthClass == DesignWidthClass.Compact) PureDesign.Space.xl
        else PureDesign.Breakpoint.RowGap

    /** Padding lưới để ô đầu/cuối thẳng hàng với lề nội dung dù item có half-gap. */
    val gridEdgePaddingDp: Int get() = edgePaddingDp - gridGapDp / 2
    val videoColumns: Int get() = videoColumnsFor(gridWidthDp)
    val subscriptionColumns: Int get() = subscriptionColumnsFor(contentWidthDp)
    val libraryColumns: Int get() = libraryColumnsFor(contentWidthDp)

    /** Search dùng pane bộ lọc ở màn hình đủ rộng sau khi đã trừ nav. */
    val useFilterPane: Boolean get() = widthClass == DesignWidthClass.Expanded

    companion object {
        fun of(
            windowWidthDp: Int,
            sideNavWidthDp: Int,
            hingeWidthDp: Int = 0,
            hasFilterPane: Boolean = false
        ) = ContentMetrics(windowWidthDp, sideNavWidthDp, hingeWidthDp, hasFilterPane)

        /** Khi đã biết chiều rộng thực của pane nội dung (sau khi trừ nav/hinge). */
        fun ofContent(contentWidthDp: Int): ContentMetrics =
            ContentMetrics(contentWidthDp, 0)
    }
}

/** Hình chữ nhật pane tính bằng pixel cửa sổ; [right]/[bottom] là tọa độ độc quyền. */
data class PaneRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = max(0, right - left)
    val height: Int get() = max(0, bottom - top)
    val isValid: Boolean get() = width > 0 && height > 0
}

/**
 * Cắt cửa sổ theo bản lề dọc (book): trái bản lề / phải bản lề, không ôm
 * vùng hinge. Trả về null nếu một trong hai pane không còn đủ chỗ.
 */
fun verticalPanes(width: Int, height: Int, hingeLeft: Int, hingeRight: Int, gapPx: Int = 0): Pair<PaneRect, PaneRect>? {
    val left = PaneRect(0, 0, min(max(hingeLeft, 0), width), height)
    val rightStart = min(max(hingeRight, 0) + max(gapPx, 0), width)
    val right = PaneRect(rightStart, 0, width, height)
    return if (left.isValid && right.isValid) left to right else null
}

/** Cắt cửa sổ theo bản lề ngang (tabletop): trên bản lề / dưới bản lề. */
fun horizontalPanes(width: Int, height: Int, hingeTop: Int, hingeBottom: Int, gapPx: Int = 0): Pair<PaneRect, PaneRect>? {
    val top = PaneRect(0, 0, width, min(max(hingeTop, 0), height))
    val bottomStart = min(max(hingeBottom, 0) + max(gapPx, 0), height)
    val bottom = PaneRect(0, bottomStart, width, height)
    return if (top.isValid && bottom.isValid) top to bottom else null
}

/** Tính chiều cao video 16:9 nhưng luôn chừa tối thiểu [minDetailsHeightPx] cho phần chi tiết. */
fun constrainedVideoHeight(
    videoWidthPx: Int,
    availableHeightPx: Int,
    minDetailsHeightPx: Int
): Int {
    val ratioHeight = (videoWidthPx.toLong() * 9 / 16).toInt()
    val maxVideo = max(1, availableHeightPx - max(0, minDetailsHeightPx))
    return max(1, min(ratioHeight, maxVideo))
}
