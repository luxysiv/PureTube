package com.luxysiv.puretube.ui.player

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import coil.load
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.ui.views.VideoCardActions

/**
 * Thẻ video nhỏ cho lưới danh sách phát trong panel fullscreen.
 *
 * Thumbnail 16:9 ở trên, tiêu đề tối đa hai dòng ở dưới; bỏ phần kênh/meta để
 * vừa hai hàng trong panel landscape điện thoại mà vẫn giữ nhãn "Đang phát",
 * thời lượng và tiến độ xem.
 */
class QueueGridCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val thumbnail: ImageView
    private val durationView: TextView
    private val progressView: ProgressBar
    private val titleView: TextView
    private val nowPlayingView: TextView

    private var video: VideoItem? = null
    private var isCurrent = false
    private var actions: VideoCardActions? = null
    private var thumbnailUrl: String? = null

    init {
        orientation = VERTICAL
        LayoutInflater.from(context).inflate(R.layout.view_player_queue_grid_card, this, true)
        thumbnail = findViewById(R.id.queue_card_thumbnail)
        durationView = findViewById(R.id.queue_card_duration)
        progressView = findViewById(R.id.queue_card_progress)
        titleView = findViewById(R.id.queue_card_title)
        nowPlayingView = findViewById(R.id.queue_card_now_playing)

        val ripple = TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true) &&
            ripple.resourceId != 0
        ) {
            foreground = ContextCompat.getDrawable(context, ripple.resourceId)
        }

        setOnClickListener {
            if (isCurrent) return@setOnClickListener
            video?.let { actions?.onClick?.invoke(it) }
        }
    }

    fun bind(
        video: VideoItem,
        isFavorite: Boolean = false,
        isWatchLater: Boolean = false,
        progressFraction: Float = 0f,
        isCurrent: Boolean = false,
        lightText: Boolean = false,
        actions: VideoCardActions
    ) {
        this.video = video
        this.isCurrent = isCurrent
        this.actions = actions

        titleView.text = video.title
        titleView.setTextColor(
            ContextCompat.getColor(
                context,
                when {
                    isCurrent -> R.color.pure_primary
                    lightText -> R.color.pure_player_on_scrim
                    else -> R.color.pure_on_surface
                }
            )
        )
        val shadowColor = ContextCompat.getColor(context, R.color.pure_player_scrim_panel)
        titleView.setShadowLayer(if (lightText) 3f else 0f, 0f, 1f, shadowColor)
        nowPlayingView.visibility = if (isCurrent) View.VISIBLE else View.GONE

        val duration = video.duration
        if (duration.isBlank() || duration == "--:--") {
            durationView.visibility = View.GONE
        } else {
            durationView.visibility = View.VISIBLE
            durationView.text = duration
            val isLive = duration.contains("TRỰC TIẾP", ignoreCase = true) ||
                duration.contains("LIVE", ignoreCase = true)
            durationView.setBackgroundResource(
                if (isLive) R.drawable.bg_live_badge else R.drawable.bg_duration
            )
        }

        val progress = (progressFraction.coerceIn(0f, 1f) * 100).toInt()
        progressView.progress = progress
        progressView.visibility = if (progress > 0) View.VISIBLE else View.GONE

        thumbnail.contentDescription = video.title
        val url = video.thumbnailUrl
        if (url != thumbnailUrl) {
            thumbnailUrl = url
            if (url.isBlank()) {
                thumbnail.setImageDrawable(null)
            } else {
                thumbnail.load(url) {
                    crossfade(true)
                }
            }
        }
    }
}
