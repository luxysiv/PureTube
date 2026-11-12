package com.luxysiv.puretube.ui.views

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.ui.adaptive.videoGridColumnsForWidth

/**
 * Nội dung trang Đăng ký native.
 *
 * Feed lấy từ các video đã lưu, kèm dải chip lọc theo kênh và lưới video thích
 * ứng số cột giống bản Compose.
 */
class SubscriptionsNativeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val channelList: RecyclerView
    private val grid: RecyclerView
    private val emptyView: View

    private val channelAdapter = ChannelAdapter()
    private val gridAdapter = VideoGridAdapter()

    private var videos: List<VideoItem> = emptyList()
    private var favoriteIds: Set<String> = emptySet()
    private var watchLaterIds: Set<String> = emptySet()
    private var watchProgress: Map<String, Float> = emptyMap()
    private var selectedChannel: String? = null

    private var columns = 1
    private var horizontalPadding = 16

    private var actions: VideoCardActions? = null

    var onVideoClick: ((VideoItem) -> Unit)? = null
    var onToggleFavorite: ((VideoItem) -> Unit)? = null
    var onToggleWatchLater: ((VideoItem) -> Unit)? = null
    var onSearchClick: (() -> Unit)? = null
    var onExplore: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        LayoutInflater.from(context).inflate(R.layout.view_subscriptions, this, true)

        channelList = findViewById(R.id.subscriptions_channels)
        grid = findViewById(R.id.subscriptions_grid)
        emptyView = findViewById(R.id.subscriptions_empty)

        channelList.layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
        channelList.adapter = channelAdapter
        grid.adapter = gridAdapter

        findViewById<ImageButton>(R.id.subscriptions_search).setOnClickListener {
            onSearchClick?.invoke()
        }
        emptyView.findViewById<View>(R.id.subscriptions_explore).setOnClickListener {
            onExplore?.invoke()
        }

        updateLayoutMetrics()
    }

    // ------------------------------------------------------------------
    // Trạng thái từ ViewModel
    // ------------------------------------------------------------------

    fun setContent(
        videos: List<VideoItem>,
        favoriteIds: Set<String>,
        watchLaterIds: Set<String>,
        watchProgress: Map<String, Float>
    ) {
        this.videos = videos
        this.favoriteIds = favoriteIds
        this.watchLaterIds = watchLaterIds
        this.watchProgress = watchProgress
        render()
    }

    fun updateLayoutMetrics() {
        val widthDp = resources.configuration.screenWidthDp
        val newColumns = videoGridColumnsForWidth(widthDp)
        val compact = widthDp < 600
        val newPadding = context.dp(if (compact) 16f else 24f)

        val columnsChanged = newColumns != columns
        columns = newColumns
        horizontalPadding = newPadding

        if (columnsChanged || grid.layoutManager == null) {
            grid.layoutManager = GridLayoutManager(context, columns)
            if (grid.itemDecorationCount == 0) {
                grid.addItemDecoration(SpacingItemDecoration(context.dp(16f)))
            }
        }
        grid.setPadding(
            newPadding - context.dp(8f),
            0,
            newPadding - context.dp(8f),
            context.dp(32f)
        )
        channelList.setPadding(newPadding, context.dp(8f), newPadding, context.dp(8f))

        render()
    }

    private fun render() {
        actions = VideoCardActions(
            onClick = { onVideoClick?.invoke(it) },
            onToggleFavorite = onToggleFavorite?.let { callback -> { video -> callback(video) } },
            onToggleWatchLater = onToggleWatchLater?.let { callback -> { video -> callback(video) } }
        )

        val isEmpty = videos.isEmpty()
        emptyView.visibility = if (isEmpty) View.VISIBLE else View.GONE
        channelList.visibility = if (isEmpty) View.GONE else View.VISIBLE
        grid.visibility = if (isEmpty) View.GONE else View.VISIBLE

        val channels = videos.map { it.channelTitle }
            .filter { it.isNotBlank() }
            .distinct()
            .take(10)
        if (selectedChannel != null && !channels.contains(selectedChannel)) {
            selectedChannel = null
        }
        channelAdapter.submit(channels, selectedChannel)

        val filtered = selectedChannel?.let { channel ->
            videos.filter { it.channelTitle == channel }
        } ?: videos
        gridAdapter.submit(filtered)
    }

    // ------------------------------------------------------------------
    // Adapter kênh
    // ------------------------------------------------------------------

    private inner class ChannelAdapter : RecyclerView.Adapter<ChannelHolder>() {
        private var channels: List<String> = emptyList()
        private var selected: String? = null

        fun submit(newChannels: List<String>, newSelected: String?) {
            val oldChannels = channels
            val oldSelected = selected
            val oldLabels = listOf(null) + oldChannels
            val newLabels = listOf(null) + newChannels
            val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = oldLabels.size
                override fun getNewListSize(): Int = newLabels.size
                override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldLabels[oldItemPosition] == newLabels[newItemPosition]
                override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldLabels[oldItemPosition] == newLabels[newItemPosition] &&
                        (oldLabels[oldItemPosition] == oldSelected) ==
                        (newLabels[newItemPosition] == newSelected)
            })
            channels = newChannels
            selected = newSelected
            diff.dispatchUpdatesTo(this)
        }

        override fun getItemCount(): Int = channels.size + 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChannelHolder {
            val chip = LayoutInflater.from(parent.context)
                .inflate(R.layout.view_category_chip, parent, false) as TextView
            return ChannelHolder(chip)
        }

        override fun onBindViewHolder(holder: ChannelHolder, position: Int) {
            val label = if (position == 0) {
                context.getString(R.string.subscriptions_all)
            } else {
                channels[position - 1]
            }
            val isSelected = if (position == 0) {
                selected == null
            } else {
                selected == channels[position - 1]
            }

            val chip = holder.chip
            chip.text = label
            chip.setBackgroundResource(
                if (isSelected) R.drawable.bg_chip_selected else R.drawable.bg_chip
            )
            chip.setTextColor(
                ContextCompat.getColor(
                    context,
                    if (isSelected) R.color.pure_surface else R.color.pure_on_surface
                )
            )
            chip.typeface = Typeface.create(
                Typeface.DEFAULT,
                if (isSelected) Typeface.BOLD else Typeface.NORMAL
            )
            val params = chip.layoutParams as ViewGroup.MarginLayoutParams
            params.marginEnd = context.dp(8f)
            chip.layoutParams = params
            chip.setOnClickListener {
                selectedChannel = when (position) {
                    0 -> null
                    else -> channels[position - 1].let {
                        if (selectedChannel == it) null else it
                    }
                }
                render()
            }
        }
    }

    private class ChannelHolder(val chip: TextView) : RecyclerView.ViewHolder(chip)

    // ------------------------------------------------------------------
    // Adapter lưới video
    // ------------------------------------------------------------------

    private inner class VideoGridAdapter : RecyclerView.Adapter<VideoHolder>() {
        private var items: List<VideoItem> = emptyList()

        fun submit(newItems: List<VideoItem>) {
            val oldItems = items
            val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = oldItems.size
                override fun getNewListSize(): Int = newItems.size
                override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldItems[oldItemPosition].id == newItems[newItemPosition].id
                override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldItems[oldItemPosition] == newItems[newItemPosition]
            })
            items = newItems
            diff.dispatchUpdatesTo(this)
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VideoHolder {
            val card = VideoCardView(parent.context)
            card.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            return VideoHolder(card)
        }

        override fun onBindViewHolder(holder: VideoHolder, position: Int) {
            val currentActions = actions ?: return
            val video = items[position]
            holder.card.bind(
                video = video,
                isFavorite = favoriteIds.contains(video.id),
                isWatchLater = watchLaterIds.contains(video.id),
                progressFraction = watchProgress[video.id] ?: 0f,
                actions = currentActions
            )
        }
    }

    private class VideoHolder(val card: VideoCardView) : RecyclerView.ViewHolder(card)
}
