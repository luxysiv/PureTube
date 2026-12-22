package com.luxysiv.puretube.ui.views

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import coil.load
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.repository.InnerTubeJson

/**
 * Avatar kênh native: nền màu ổn định theo tên, chữ cái dự phòng và ảnh thật
 * (nếu YouTube trả về) phủ lên trên.
 */
class ChannelAvatarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val image: ImageView
    private val initial: TextView

    /** URL avatar đã bind lần cuối. */
    private var boundAvatarUrl: String? = null

    init {
        LayoutInflater.from(context).inflate(R.layout.view_channel_avatar, this, true)
        image = findViewById(R.id.avatar_image)
        initial = findViewById(R.id.avatar_initial)
        clipToOutline = true
    }

    fun bind(name: String, avatarUrl: String) {
        val safeName = name.trim()
        val safeAvatarUrl = InnerTubeJson.normalizeUrl(avatarUrl)
        initial.text = safeName.firstOrNull()?.uppercase()
            ?: context.getString(R.string.channel_avatar_fallback)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(
                ContextCompat.getColor(
                    context,
                    avatarPalette[(safeName.hashCode() and Int.MAX_VALUE) % avatarPalette.size]
                )
            )
        }

        if (safeAvatarUrl.isBlank()) {
            boundAvatarUrl = null
            image.load(null)
            image.setImageDrawable(null)
            image.visibility = GONE
            return
        }

        if (safeAvatarUrl == boundAvatarUrl && image.drawable != null) {
            image.visibility = VISIBLE
            return
        }

        boundAvatarUrl = safeAvatarUrl
        image.visibility = INVISIBLE
        image.load(safeAvatarUrl) {
            crossfade(true)
            listener(
                onStart = {
                    if (boundAvatarUrl == safeAvatarUrl) image.visibility = INVISIBLE
                },
                onSuccess = { _, _ ->
                    if (boundAvatarUrl == safeAvatarUrl) image.visibility = VISIBLE
                },
                onError = { _, _ ->
                    if (boundAvatarUrl == safeAvatarUrl) {
                        image.setImageDrawable(null)
                        image.visibility = GONE
                    }
                },
                onCancel = {
                    if (boundAvatarUrl == safeAvatarUrl) image.visibility = GONE
                }
            )
        }
    }

    /** Chữ cái dự phòng luôn theo sp để tôn trọng font scale của hệ thống. */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val metrics = resources.displayMetrics
        val maxPx = h * 0.42f
        // Từ API 34 font scale phi tuyến nên scaledDensity không còn chính xác;
        // deriveDimension chuyển px → sp đúng cong của hệ thống.
        val maxSp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            TypedValue.deriveDimension(TypedValue.COMPLEX_UNIT_SP, maxPx, metrics)
        } else {
            @Suppress("DEPRECATION")
            maxPx / metrics.scaledDensity
        }
        initial.setTextSize(TypedValue.COMPLEX_UNIT_SP, maxSp.coerceAtLeast(10f))
    }

    companion object {
        private val avatarPalette = listOf(
            R.color.pure_avatar_1,
            R.color.pure_avatar_2,
            R.color.pure_avatar_3,
            R.color.pure_avatar_4,
            R.color.pure_avatar_5,
            R.color.pure_avatar_6
        )
    }
}
