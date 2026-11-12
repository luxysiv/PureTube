package com.luxysiv.puretube.ui.views

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import coil.load
import com.luxysiv.puretube.R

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

    /** URL avatar đang hiển thị, tránh nạp lại ảnh khi rebind cùng kênh. */
    private var avatarUrl: String? = null

    init {
        LayoutInflater.from(context).inflate(R.layout.view_channel_avatar, this, true)
        image = findViewById(R.id.avatar_image)
        initial = findViewById(R.id.avatar_initial)
        clipToOutline = true
    }

    fun bind(name: String, avatarUrl: String) {
        val safeName = name.trim()
        initial.text = safeName.firstOrNull()?.uppercase() ?: "Y"
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(avatarPalette[(safeName.hashCode() and Int.MAX_VALUE) % avatarPalette.size])
        }

        if (avatarUrl.isBlank()) {
            this.avatarUrl = avatarUrl
            image.setImageDrawable(null)
            image.visibility = GONE
        } else {
            image.visibility = VISIBLE
            if (avatarUrl != this.avatarUrl) {
                this.avatarUrl = avatarUrl
                image.load(avatarUrl) {
                    crossfade(true)
                    // Avatar cũng nằm trong ảnh chụp nền thu nhỏ (canvas
                    // phần mềm) nên không được dùng bitmap HARDWARE.
                    allowHardware(false)
                }
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        initial.setTextSize(TypedValue.COMPLEX_UNIT_PX, h * 0.42f)
    }

    private companion object {
        val avatarPalette = intArrayOf(
            0xFFB3261E.toInt(),
            0xFF1565C0.toInt(),
            0xFF2E7D32.toInt(),
            0xFF6A1B9A.toInt(),
            0xFFEF6C00.toInt(),
            0xFF00838F.toInt(),
            0xFF4E342E.toInt(),
            0xFF37474F.toInt()
        )
    }
}
