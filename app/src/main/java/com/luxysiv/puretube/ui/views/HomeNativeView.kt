package com.luxysiv.puretube.ui.views

import com.luxysiv.puretube.ui.adaptive.LayoutMetricsAwareView

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.database.PlaylistHistoryEntity
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.HomeMix
import com.luxysiv.puretube.data.model.PlaylistItem
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.error.AppError
import com.luxysiv.puretube.ui.adaptive.WindowWidthClass
import com.luxysiv.puretube.ui.adaptive.videoGridColumnsForWidth
import com.luxysiv.puretube.ui.adaptive.windowWidthClassForWidth
import com.luxysiv.puretube.ui.components.watchProgressMap
import com.luxysiv.puretube.ui.home.HomeUiState

/**
 * Nội dung Trang chủ native theo đúng cấu trúc `FEwhat_to_watch` của
 * m.youtube.com: chip bar dính phía trên + feed phẳng một cột trộn video và
 * thẻ Mix/Radio, không có tab "Dành cho bạn" hay kệ có tiêu đề riêng.
 *
 * Activity chỉ cần gọi [render] với một ảnh chụp [HomeUiState] duy nhất.
 */
class HomeNativeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr), LayoutMetricsAwareView {

    private val exploreChip: FrameLayout
    private val categoryList: RecyclerView
    private val trendingRefresh: SwipeRefreshLayout
    private val trendingList: RecyclerView

    private val categoryAdapter = CategoryAdapter()
    private var trendingAdapter: HomeAdapter? = null

    // Trạng thái do Activity đẩy vào.
    private var selectedCategory: VideoCategory = VideoCategory.ALL
    private var trendingVideos: List<VideoItem> = emptyList()
    private var history: List<VideoEntity> = emptyList()
    private var isLoadingFeed = false
    private var isLoadingMoreFeed = false
    private var hasMoreFeed = false
    private var feedLoadMoreError: AppError? = null
    private var isLoadingPersonalization = false
    private var isHistoryLoaded = false
    private var feedError: AppError? = null
    private var favoriteIds: Set<String> = emptySet()
    private var watchLaterIds: Set<String> = emptySet()
    private var savedPlaylistIds: Set<String> = emptySet()
    private var homeMixes: List<HomeMix> = emptyList()
    private var currentVideoId: String? = null

    private var columns = 1
    private var horizontalPadding = 16

    var onSearchClick: (() -> Unit)? = null
    var onYouClick: (() -> Unit)? = null
    var onSelectCategory: ((VideoCategory) -> Unit)? = null
    var onVideoClick: ((VideoItem) -> Unit)? = null
    var onPlaylistClick: ((PlaylistHistoryEntity) -> Unit)? = null
    var onHomeMixClick: ((HomeMix) -> Unit)? = null
    var onToggleFavorite: ((VideoItem) -> Unit)? = null
    var onToggleWatchLater: ((VideoItem) -> Unit)? = null
    var onToggleSavePlaylist: ((PlaylistItem) -> Unit)? = null
    var onPlayNext: ((VideoItem) -> Unit)? = null
    var onAddToQueue: ((VideoItem) -> Unit)? = null
    var onRefresh: (() -> Unit)? = null
    var onLoadMore: (() -> Unit)? = null
    var onRetryLoadMore: (() -> Unit)? = null

    init {
        LayoutInflater.from(context).inflate(R.layout.view_home, this, true)

        exploreChip = findViewById(R.id.home_explore_chip)
        categoryList = findViewById(R.id.home_category_list)
        trendingRefresh = findViewById(R.id.home_trending_refresh)
        trendingList = findViewById(R.id.home_trending_list)

        categoryList.layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
        categoryList.addItemDecoration(SpacingItemDecoration(context.dp(8f)))
        categoryList.adapter = categoryAdapter

        trendingRefresh.setColorSchemeColors(
            ContextCompat.getColor(context, R.color.pure_primary)
        )
        trendingRefresh.setOnRefreshListener { onRefresh?.invoke() }

        trendingList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                if (!hasMoreFeed || isLoadingFeed || isLoadingMoreFeed) return
                if (feedLoadMoreError != null) return
                val manager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val last = manager.findLastVisibleItemPosition()
                if (last >= (recyclerView.adapter?.itemCount ?: 0) - 3) {
                    onLoadMore?.invoke()
                }
            }
        })

        // Nút "Khám phá" đặt lại bộ lọc về "Tất cả" và đưa feed về đầu trang.
        exploreChip.setOnClickListener {
            trendingList.scrollToPosition(0)
            if (selectedCategory != VideoCategory.ALL) {
                onSelectCategory?.invoke(VideoCategory.ALL)
            }
        }

        findViewById<View>(R.id.home_search).setOnClickListener {
            onSearchClick?.invoke()
        }
        findViewById<TextView>(R.id.home_avatar).setOnClickListener {
            onYouClick?.invoke()
        }

        updateLayoutMetrics()
    }

    // ------------------------------------------------------------------
    // Trạng thái từ ViewModel
    // ------------------------------------------------------------------

    /** Render toàn bộ Trang chủ từ một ảnh chụp [HomeUiState]. */
    fun render(state: HomeUiState) {
        val previousCategory = selectedCategory

        selectedCategory = state.selectedCategory
        trendingVideos = state.trendingVideos
        history = state.history
        isLoadingFeed = state.isLoadingFeed
        isLoadingMoreFeed = state.isLoadingMoreFeed
        hasMoreFeed = state.hasMoreFeed
        feedLoadMoreError = state.feedLoadMoreError
        isLoadingPersonalization = state.isLoadingPersonalization
        isHistoryLoaded = state.historyLoaded
        feedError = state.feedError
        favoriteIds = state.favoriteIds
        watchLaterIds = state.watchLaterIds
        savedPlaylistIds = state.savedPlaylistIds
        homeMixes = state.homeMixes
        currentVideoId = state.currentVideoId

        if (previousCategory != selectedCategory) {
            val oldIndex = VideoCategory.entries.indexOf(previousCategory)
            val newIndex = VideoCategory.entries.indexOf(selectedCategory)
            if (oldIndex >= 0) categoryAdapter.notifyItemChanged(oldIndex)
            if (newIndex >= 0) categoryAdapter.notifyItemChanged(newIndex)
        }
        renderRows()
    }

    // ------------------------------------------------------------------
    // Dựng feed phẳng
    // ------------------------------------------------------------------

    private fun renderRows() {
        val actions = buildActions()
        val progress = watchProgressMap(history)
        trendingAdapter?.submit(
            rows = buildFeedRows(),
            favoriteIds = favoriteIds,
            watchLaterIds = watchLaterIds,
            savedPlaylistIds = savedPlaylistIds,
            watchProgress = progress,
            actions = actions,
            onRetry = { onRefresh?.invoke() },
            onRetryLoadMore = { onRetryLoadMore?.invoke() },
            onExploreTrending = { onSelectCategory?.invoke(VideoCategory.ALL) },
            onMixClick = { onHomeMixClick?.invoke(it) },
            onPlaylistClick = { onPlaylistClick?.invoke(it) },
            onToggleSavePlaylist = onToggleSavePlaylist
        )
        trendingRefresh.isRefreshing = isLoadingFeed && trendingVideos.isNotEmpty()
    }

    private fun buildActions(): VideoCardActions = videoCardActions(
        onClick = { onVideoClick?.invoke(it) },
        onToggleFavorite = onToggleFavorite,
        onToggleWatchLater = onToggleWatchLater,
        currentVideoId = currentVideoId,
        onPlayNext = onPlayNext,
        onAddToQueue = onAddToQueue
    )

    private fun buildFeedRows(): List<HomeRow> {
        val rows = ArrayList<HomeRow>()
        // Chip "Danh sách kết hợp": chỉ các Mix/Radio đã sinh từ lịch sử xem,
        // đúng kiểu lọc của chipbar trên m.youtube.com (không có section tiêu đề).
        if (selectedCategory == VideoCategory.MIXES) {
            when {
                homeMixes.isEmpty() && (!isHistoryLoaded || isLoadingPersonalization) ->
                    repeat(columns * 3) { rows += HomeRow.Skeleton }
                homeMixes.isEmpty() -> rows += HomeRow.Empty(EmptyKind.NO_HISTORY)
                else -> homeMixes.forEach { rows += HomeRow.MixCard(it) }
            }
            return rows
        }

        val error = feedError
        if (error != null && !isLoadingFeed) rows += HomeRow.Offline(error)

        when {
            isLoadingFeed && trendingVideos.isEmpty() -> {
                repeat(columns * 3) { rows += HomeRow.Skeleton }
            }

            trendingVideos.isEmpty() -> {
                rows += HomeRow.Empty(
                    kind = if (error == null) EmptyKind.EMPTY_FEED else EmptyKind.EMPTY_FEED_OFFLINE,
                    error = error
                )
            }

            else -> {
                // Feed phẳng một cột kiểu m.youtube.com: Mix/Radio được chen
                // thẳng vào dòng video (item đầu tiên là Mix của lịch sử gần
                // nhất), không tách thành kệ có tiêu đề riêng.
                val inlineMixes = if (columns == 1) homeMixes.take(2) else emptyList()
                var firstInserted = inlineMixes.isEmpty()
                var secondInserted = inlineMixes.size < 2
                trendingVideos.forEachIndexed { index, video ->
                    if (!firstInserted) {
                        rows += HomeRow.MixCard(inlineMixes[0])
                        firstInserted = true
                    }
                    rows += HomeRow.Video(video)
                    if (!secondInserted && index >= 5) {
                        rows += HomeRow.MixCard(inlineMixes[1])
                        secondInserted = true
                    }
                }
                if (!firstInserted) rows += HomeRow.MixCard(inlineMixes[0])
                val loadMoreError = feedLoadMoreError
                when {
                    loadMoreError != null -> rows += HomeRow.LoadMoreError(loadMoreError)
                    isLoadingMoreFeed -> rows += HomeRow.LoadingMore
                }
            }
        }
        return rows
    }

    // ------------------------------------------------------------------
    // Bố cục thích ứng
    // ------------------------------------------------------------------

    override fun onWindowWidthChanged(widthDp: Int) = updateLayoutMetrics(widthDp)

    fun updateLayoutMetrics(widthDp: Int = currentWindowWidthDp()) {
        val widthClass = windowWidthClassForWidth(widthDp)
        val compact = widthClass == WindowWidthClass.Compact
        val newColumns = videoGridColumnsForWidth(widthDp)
        val newPadding = context.dp(
            when (widthClass) {
                WindowWidthClass.Compact -> 16f
                WindowWidthClass.Medium -> 24f
                WindowWidthClass.Expanded -> 32f
            }
        )

        val metricsChanged = newColumns != columns || newPadding != horizontalPadding
        columns = newColumns
        horizontalPadding = newPadding

        categoryList.setPadding(newPadding, 0, newPadding, 0)

        if (metricsChanged || trendingAdapter == null) {
            trendingAdapter = homeAdapter(compact = compact)
            trendingList.layoutManager = gridLayoutManager(trendingAdapter!!)
            trendingList.adapter = trendingAdapter
        }

        if (trendingList.itemDecorationCount == 0) {
            trendingList.addItemDecoration(SpacingItemDecoration(context.dp(16f)))
        }

        val gridEdgePadding = newPadding - context.dp(8f)
        trendingList.setPadding(gridEdgePadding, 0, gridEdgePadding, context.dp(32f))

        renderRows()
    }

    private fun homeAdapter(compact: Boolean): HomeAdapter = HomeAdapter(
        cardWidthPx = context.dp(if (compact) 236f else 300f),
        mixCardWidthPx = context.dp(if (compact) 264f else 320f)
    )

    private fun gridLayoutManager(adapter: HomeAdapter): GridLayoutManager {
        val manager = GridLayoutManager(context, columns)
        manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                return if (adapter.isFullSpan(position)) columns else 1
            }
        }
        return manager
    }

    // ------------------------------------------------------------------
    // Chip danh mục
    // ------------------------------------------------------------------

    private inner class CategoryAdapter : RecyclerView.Adapter<CategoryHolder>() {

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): CategoryHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.view_category_chip, parent, false) as TextView
            return CategoryHolder(view)
        }

        override fun getItemCount(): Int = VideoCategory.entries.size

        override fun onBindViewHolder(holder: CategoryHolder, position: Int) {
            val category = VideoCategory.entries[position]
            val selected = category == selectedCategory
            val chip = holder.chip
            chip.text = category.displayName
            chip.contentDescription =
                context.getString(R.string.a11y_category_chip, category.displayName)
            chip.setBackgroundResource(
                if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip
            )
            chip.setTextColor(
                ContextCompat.getColor(
                    context,
                    if (selected) R.color.pure_surface else R.color.pure_on_surface
                )
            )
            chip.applyBold(selected)
            chip.setOnClickListener {
                val oldCategory = selectedCategory
                if (oldCategory == category) return@setOnClickListener
                val oldIndex = VideoCategory.entries.indexOf(oldCategory)
                selectedCategory = category
                if (oldIndex >= 0) notifyItemChanged(oldIndex)
                notifyItemChanged(position)
                onSelectCategory?.invoke(category)
            }
        }
    }

    private class CategoryHolder(val chip: TextView) : RecyclerView.ViewHolder(chip)
}
