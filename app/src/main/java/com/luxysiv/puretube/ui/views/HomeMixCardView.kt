package com.luxysiv.puretube.ui.views

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import coil.load
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.HomeMix
import com.luxysiv.puretube.ui.components.mixDisplayTitle

/**
 * Thẻ "Danh sách kết hợp" (RD mix) kiểu m.youtube collection lockup:
 * stack 2 lớp + thumbnail 16:9 + badge "Tuyển tập", metadata bên dưới.
 */
class HomeMixCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val thumb: ImageView
    private val titleView: TextView
    private val subtitleView: TextView
    private val badgeText: TextView
    private val badgeIcon: ImageView
    private var thumbnailUrl: String? = null

    init {
        orientation = VERTICAL
        LayoutInflater.from(context).inflate(R.layout.view_home_mix_card, this, true)
        thumb = findViewById(R.id.mix_cover_image)
        titleView = findViewById(R.id.mix_title)
        subtitleView = findViewById(R.id.mix_subtitle)
        badgeText = findViewById(R.id.mix_badge_text)
        badgeIcon = findViewById(R.id.mix_badge_icon)
    }

    /**
     * Kiểu `ytd-rich-grid-renderer` desktop: tiêu đề 1.6rem/500 (16sp),
     * metadata 1.2rem/#606060, cùng kích thước ô với card video.
     */
    fun setDesktopStyle() {
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        titleView.setLineSpacing(0f, 1.35f)
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
    }

    fun bind(mix: HomeMix, onClick: () -> Unit) {
        val seed = mix.seed
        val cover = mix.playlist.videos.firstOrNull()?.thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: seed.thumbnailUrl
        if (cover != thumbnailUrl) {
            thumbnailUrl = cover
            if (cover.isBlank()) thumb.setImageDrawable(null)
            else thumb.load(cover) { crossfade(true) }
        }

        titleView.text = mixDisplayTitle(mix.playlist.title, seed.title)
        // m.youtube mix: byline nghệ sĩ/kênh, nhãn "Danh sách phát".
        val byline = seed.channelTitle.takeIf { it.isNotBlank() }
        subtitleView.text = listOfNotNull(byline, context.getString(R.string.playlist_label))
            .joinToString(" • ")

        badgeText.text = context.getString(R.string.playlist_label_mix)
        badgeIcon.setImageResource(R.drawable.ic_playlist_play)
        setOnClickListener { onClick() }
    }
}
