package com.luxysiv.puretube.ui.views

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.database.VideoEntity
import com.luxysiv.puretube.data.model.HomeMix
import com.luxysiv.puretube.data.model.VideoCategory
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.data.model.parseDurationSeconds
import com.luxysiv.puretube.error.AppError
import com.luxysiv.puretube.ui.adaptive.videoGridColumnsForWidth
import com.luxysiv.puretube.ui.components.watchProgressMap
import com.luxysiv.puretube.ui.home.HomeTab

/**
 * Nội dung Trang chủ native.
 *
 * Giữ nguyên hai tab và toàn bộ hành vi của bản Compose: chip danh mục, lưới
 * thịnh hành, Xem tiếp, Danh sách kết hợp và Đề xuất cho bạn. Activity chỉ cần
 * đẩy trạng thái từ ViewModel vào các hàm `set...` bên dưới.
 */
class HomeNativeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val tabTrending: LinearLayout
    private val tabForYou: LinearLayout
    private val tabTrendingLabel: TextView
    private val tabForYouLabel: TextView
    private val tabTrendingIndicator: View
    private val tabForYouIndicator: View

    private val categoryList: RecyclerView
    private val trendingRefresh: SwipeRefreshLayout
    private val forYouRefresh: SwipeRefreshLayout
    private val trendingList: RecyclerView
    private val forYouList: RecyclerView

    private val categoryAdapter = CategoryAdapter()

    private var trendingAdapter: HomeAdapter? = null
    private var forYouAdapter: HomeAdapter? = null

    // Trạng thái do Activity đẩy vào.
    private var selectedTab: HomeTab = HomeTab.TRENDING
    private var selectedCategory: VideoCategory = VideoCategory.ALL
    private var trendingVideos: List<VideoItem> = emptyList()
    private var history: List<VideoEntity> = emptyList()
    private var isLoadingFeed = false
    private var isLoadingPersonalization = false
    private var isHistoryLoaded = false
    private var feedError: AppError? = null
    private var favoriteIds: Set<String> = emptySet()
    private var watchLaterIds: Set<String> = emptySet()
    private var homeMixes: List<HomeMix> = emptyList()
    private var homeSuggestions: List<VideoItem> = emptyList()
    private var currentVideoId: String? = null

    private var columns = 1
    private var horizontalPadding = 16
    private var continueCardWidth = 236
    private var mixCardWidth = 264

    var onSearchClick: (() -> Unit)? = null
    var onYouClick: (() -> Unit)? = null
    var onSelectTab: ((HomeTab) -> Unit)? = null
    var onSelectCategory: ((VideoCategory) -> Unit)? = null
    var onVideoClick: ((VideoItem) -> Unit)? = null
    var onHomeMixClick: ((HomeMix) -> Unit)? = null
    var onToggleFavorite: ((VideoItem) -> Unit)? = null
    var onToggleWatchLater: ((VideoItem) -> Unit)? = null
    var onPlayNext: ((VideoItem) -> Unit)? = null
    var onAddToQueue: ((VideoItem) -> Unit)? = null
    var onRefresh: (() -> Unit)? = null

    init {
        LayoutInflater.from(context).inflate(R.layout.view_home, this, true)

        tabTrending = findViewById(R.id.home_tab_trending)
        tabForYou = findViewById(R.id.home_tab_for_you)
        tabTrendingLabel = findViewById(R.id.home_tab_trending_label)
        tabForYouLabel = findViewById(R.id.home_tab_for_you_label)
        tabTrendingIndicator = findViewById(R.id.home_tab_trending_indicator)
        tabForYouIndicator = findViewById(R.id.home_tab_for_you_indicator)

        categoryList = findViewById(R.id.home_category_list)
        trendingRefresh = findViewById(R.id.home_trending_refresh)
        forYouRefresh = findViewById(R.id.home_for_you_refresh)
        trendingList = findViewById(R.id.home_trending_list)
        forYouList = findViewById(R.id.home_for_you_list)

        categoryList.layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
        categoryList.addItemDecoration(SpacingItemDecoration(context.dp(8f)))
        categoryList.adapter = categoryAdapter

        trendingRefresh.setColorSchemeColors(
            ContextCompat.getColor(context, R.color.pure_primary)
        )
        forYouRefresh.setColorSchemeColors(
            ContextCompat.getColor(context, R.color.pure_primary)
        )
        trendingRefresh.setOnRefreshListener { onRefresh?.invoke() }
        forYouRefresh.setOnRefreshListener { onRefresh?.invoke() }

        tabTrending.setOnClickListener { onSelectTab?.invoke(HomeTab.TRENDING) }
        tabForYou.setOnClickListener { onSelectTab?.invoke(HomeTab.FOR_YOU) }

        findViewById<ImageButton>(R.id.home_search).setOnClickListener {
            onSearchClick?.invoke()
        }
        findViewById<TextView>(R.id.home_avatar).setOnClickListener {
            onYouClick?.invoke()
        }

        updateLayoutMetrics()
        applyTabUi()
    }

    // ------------------------------------------------------------------
    // Trạng thái từ ViewModel
    // ------------------------------------------------------------------

    fun setTab(tab: HomeTab) {
        selectedTab = tab
        applyTabUi()
    }

    fun setCategory(category: VideoCategory) {
        val oldCategory = selectedCategory
        if (oldCategory == category) return
        val oldIndex = VideoCategory.entries.indexOf(oldCategory)
        val newIndex = VideoCategory.entries.indexOf(category)
        selectedCategory = category
        if (oldIndex >= 0) categoryAdapter.notifyItemChanged(oldIndex)
        if (newIndex >= 0) categoryAdapter.notifyItemChanged(newIndex)
    }

    fun setTrending(videos: List<VideoItem>, isLoading: Boolean, error: AppError?) {
        trendingVideos = videos
        isLoadingFeed = isLoading
        feedError = error
        render()
    }

    fun setPersonalization(
        history: List<VideoEntity>,
        mixes: List<HomeMix>,
        suggestions: List<VideoItem>,
        isLoading: Boolean,
        historyLoaded: Boolean,
        error: AppError?
    ) {
        this.history = history
        homeMixes = mixes
        homeSuggestions = suggestions
        isLoadingPersonalization = isLoading
        isHistoryLoaded = historyLoaded
        feedError = error
        render()
    }

    fun setLibrary(favorites: Set<String>, watchLater: Set<String>) {
        favoriteIds = favorites
        watchLaterIds = watchLater
        render()
    }

    fun setCurrentVideo(videoId: String?) {
        currentVideoId = videoId
        render()
    }

    // ------------------------------------------------------------------
    // Dựng dữ liệu lưới
    // ------------------------------------------------------------------

    private fun render() {
        val actions = buildActions()
        val progress = watchProgressMap(history)

        trendingAdapter?.submit(
            rows = buildTrendingRows(),
            favoriteIds = favoriteIds,
            watchLaterIds = watchLaterIds,
            watchProgress = progress,
            actions = actions,
            onRetry = { onRefresh?.invoke() },
            onExploreTrending = { onSelectTab?.invoke(HomeTab.TRENDING) },
            onMixClick = { onHomeMixClick?.invoke(it) }
        )
        forYouAdapter?.submit(
            rows = buildForYouRows(),
            favoriteIds = favoriteIds,
            watchLaterIds = watchLaterIds,
            watchProgress = progress,
            actions = actions,
            onRetry = { onRefresh?.invoke() },
            onExploreTrending = { onSelectTab?.invoke(HomeTab.TRENDING) },
            onMixClick = { onHomeMixClick?.invoke(it) }
        )

        trendingRefresh.isRefreshing = isLoadingFeed && trendingVideos.isNotEmpty()
        forYouRefresh.isRefreshing = isLoadingPersonalization && history.isNotEmpty()
    }

    private fun buildActions(): VideoCardActions = VideoCardActions(
        onClick = { onVideoClick?.invoke(it) },
        onToggleFavorite = onToggleFavorite?.let { callback -> { video -> callback(video) } },
        onToggleWatchLater = onToggleWatchLater?.let { callback -> { video -> callback(video) } },
        currentVideoId = currentVideoId,
        onPlayNext = onPlayNext?.let { callback -> { video -> callback(video) } },
        onAddToQueue = onAddToQueue?.let { callback -> { video -> callback(video) } }
    )

    private fun buildTrendingRows(): List<HomeRow> {
        val rows = ArrayList<HomeRow>()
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

            else -> trendingVideos.forEach { rows += HomeRow.Video(it) }
        }
        return rows
    }

    private fun buildForYouRows(): List<HomeRow> {
        val rows = ArrayList<HomeRow>()
        val error = feedError
        if (error != null && !isLoadingPersonalization) rows += HomeRow.Offline(error)

        val continueWatching = continueWatching()
        val hasHistory = history.isNotEmpty()

        if (!hasHistory) {
            if (!isHistoryLoaded || isLoadingPersonalization) {
                repeat(columns * 3) { rows += HomeRow.Skeleton }
            } else {
                rows += HomeRow.Empty(EmptyKind.NO_HISTORY)
            }
            return rows
        }

        if (continueWatching.isNotEmpty()) {
            rows += HomeRow.Header(context.getString(R.string.home_continue_watching))
            rows += HomeRow.Continue(continueWatching)
        }
        if (homeMixes.isNotEmpty()) {
            rows += HomeRow.Header(context.getString(R.string.home_mixes))
            rows += HomeRow.Mixes(homeMixes)
        }
        if (homeSuggestions.isNotEmpty()) {
            rows += HomeRow.Header(context.getString(R.string.home_suggestions))
            homeSuggestions.forEach { rows += HomeRow.Video(it) }
        } else if (isLoadingPersonalization) {
            rows += HomeRow.Header(context.getString(R.string.home_suggestions))
            repeat(columns * 2) { rows += HomeRow.Skeleton }
        } else if (continueWatching.isEmpty() && homeMixes.isEmpty()) {
            rows += HomeRow.Empty(
                kind = if (error == null) EmptyKind.NO_SUGGESTIONS else EmptyKind.OFFLINE_SUGGESTIONS,
                error = error
            )
        }
        return rows
    }

    private fun continueWatching(): List<VideoItem> = history
        .filter { entity ->
            if (entity.watchProgressSeconds <= 0L) return@filter false
            val total = parseDurationSeconds(entity.duration)
            total <= 0 || entity.watchProgressSeconds < total - 5L
        }
        .take(10)
        .map { it.toVideoItem() }

    // ------------------------------------------------------------------
    // Bố cục thích ứng
    // ------------------------------------------------------------------

    fun updateLayoutMetrics() {
        val widthDp = resources.configuration.screenWidthDp
        val compact = widthDp < 600
        val newColumns = videoGridColumnsForWidth(widthDp)
        val newPadding = context.dp(if (compact) 16f else 24f)
        val newContinueWidth = context.dp(if (compact) 236f else 300f)
        val newMixWidth = context.dp(if (compact) 264f else 320f)

        val metricsChanged = newColumns != columns || newPadding != horizontalPadding
        columns = newColumns
        horizontalPadding = newPadding
        continueCardWidth = newContinueWidth
        mixCardWidth = newMixWidth

        categoryList.setPadding(newPadding, context.dp(8f), newPadding, context.dp(8f))

        if (metricsChanged || trendingAdapter == null) {
            trendingAdapter = homeAdapter(compact = compact)
            forYouAdapter = homeAdapter(compact = compact)

            trendingList.layoutManager = gridLayoutManager(trendingAdapter!!)
            forYouList.layoutManager = gridLayoutManager(forYouAdapter!!)
            trendingList.adapter = trendingAdapter
            forYouList.adapter = forYouAdapter
        }

        trendingList.setPadding(newPadding, 0, newPadding, context.dp(32f))
        forYouList.setPadding(
            newPadding,
            context.dp(8f),
            newPadding,
            context.dp(32f)
        )

        render()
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

    private fun applyTabUi() {
        val trending = selectedTab == HomeTab.TRENDING
        trendingRefresh.visibility = if (trending) View.VISIBLE else View.GONE
        forYouRefresh.visibility = if (trending) View.GONE else View.VISIBLE
        categoryList.visibility = if (trending) View.VISIBLE else View.GONE

        styleTab(tabTrendingLabel, tabTrendingIndicator, trending)
        styleTab(tabForYouLabel, tabForYouIndicator, !trending)
    }

    private fun styleTab(label: TextView, indicator: View, selected: Boolean) {
        label.setTextColor(
            ContextCompat.getColor(
                context,
                if (selected) R.color.pure_on_surface else R.color.pure_on_surface_variant
            )
        )
        label.typeface = Typeface.create(
            Typeface.DEFAULT,
            if (selected) Typeface.BOLD else Typeface.NORMAL
        )
        indicator.visibility = if (selected) View.VISIBLE else View.INVISIBLE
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
            chip.setBackgroundResource(
                if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip
            )
            chip.setTextColor(
                ContextCompat.getColor(
                    context,
                    if (selected) R.color.pure_surface else R.color.pure_on_surface
                )
            )
            chip.typeface = Typeface.create(
                Typeface.DEFAULT,
                if (selected) Typeface.BOLD else Typeface.NORMAL
            )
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
