package com.luxysiv.puretube.ui.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatSeekBar
import com.luxysiv.puretube.data.model.SponsorSegment
import kotlin.math.roundToInt

/**
 * Thanh tua có vạch màu các đoạn SponsorBlock, giống thanh tiến trình YouTube.
 *
 * Vạch được vẽ đè lên rãnh mặc định; màu lấy từ category của đoạn. Chỉ vẽ khi
 * biết tổng thời lượng để quy đổi giây sang tỉ lệ.
 */
class PlayerSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.seekBarStyle
) : AppCompatSeekBar(context, attrs, defStyleAttr) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var segments: List<SponsorSegment> = emptyList()
    private var durationSeconds: Float = 0f

    fun setSponsorSegments(segments: List<SponsorSegment>, durationSeconds: Float) {
        this.segments = segments
        this.durationSeconds = durationSeconds
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (segments.isNotEmpty() && durationSeconds > 0f) {
            val left = paddingLeft.toFloat()
            val right = (width - paddingRight).toFloat()
            val width = right - left
            val centerY = height / 2f
            val half = context.resources.displayMetrics.density * 2f
            segments.forEach { segment ->
                if (segment.isHighlight) return@forEach
                val start = (segment.startMs / 1000f / durationSeconds).coerceIn(0f, 1f)
                val end = (segment.endMs / 1000f / durationSeconds).coerceIn(0f, 1f)
                if (end <= start) return@forEach
                val color = segment.categoryInfo?.colorArgb ?: 0xFFFFC107
                paint.color = color.toInt()
                canvas.drawRect(
                    left + width * start,
                    centerY - half,
                    left + width * end,
                    centerY + half,
                    paint
                )
            }
        }
        super.onDraw(canvas)
    }

    fun progressFromFraction(fraction: Float): Int =
        (fraction.coerceIn(0f, 1f) * max).roundToInt()
}
