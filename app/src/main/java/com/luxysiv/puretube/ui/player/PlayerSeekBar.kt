package com.luxysiv.puretube.ui.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatSeekBar
import androidx.core.content.ContextCompat
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.SponsorSegment

/**
 * Thanh tua có vạch màu các đoạn SponsorBlock theo ngôn ngữ riêng của PureTube.
 *
 * Đoạn đã phát dùng đúng gradient của YouTube
 * `linear-gradient(90deg, #ff0033 80%, #ff2791)` tính theo chiều rộng **toàn**
 * thanh (không phải theo chiều dài đã phát), nên màu không đổi khi tua.
 * Vạch SponsorBlock vẽ đè lên rãnh, lấy màu theo category của đoạn.
 */
class PlayerSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.seekBarStyle
) : AppCompatSeekBar(context, attrs, defStyleAttr) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gradientPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var segments: List<SponsorSegment> = emptyList()
    private var durationSeconds: Float = 0f

    fun setSponsorSegments(segments: List<SponsorSegment>, durationSeconds: Float) {
        this.segments = segments
        this.durationSeconds = durationSeconds
        invalidate()
    }

    /**
     * Ẩn/hiện núm tua. Mobile chỉ hiện chấm đỏ 12/16px khi đang kéo
     * (`.ytProgressBarPlayheadProgressBarPlayheadDotHide`), PC luôn hiện.
     */
    fun setThumbVisible(visible: Boolean) {
        thumb?.alpha = if (visible) 255 else 0
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawProgressGradient(canvas)
        drawSponsorMarkers(canvas)
        // Vẽ lại núm tua sau cùng: marker SponsorBlock nằm trên rãnh nhưng
        // không được cắt ngang núm tua khi nó trùng vị trí đoạn. AbsSeekBar
        // vẽ thumb trong hệ toạ độ đã dịch (paddingLeft - thumbOffset,
        // paddingTop) nên phải dịch y hệt.
        val thumbDrawable = thumb
        if (thumbDrawable != null) {
            val saveCount = canvas.save()
            canvas.translate(
                (paddingLeft - thumbOffset).toFloat(),
                paddingTop.toFloat()
            )
            thumbDrawable.draw(canvas)
            canvas.restoreToCount(saveCount)
        }
    }

    /** Gradient đỏ 80% → hồng của `.ytp-play-progress`, neo theo toàn rãnh. */
    private fun drawProgressGradient(canvas: Canvas) {
        val max = max.coerceAtLeast(1)
        val fraction = (progress.toFloat() / max).coerceIn(0f, 1f)
        if (fraction <= 0f) return
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        if (right <= left) return
        val trackWidth = right - left
        val centerY = trackCenterY()
        val half = trackHalfHeight()
        val filledRight = left + trackWidth * fraction
        gradientPaint.shader = LinearGradient(
            left, 0f, right, 0f,
            intArrayOf(
                ContextCompat.getColor(context, R.color.pure_player_accent),
                ContextCompat.getColor(context, R.color.pure_player_accent),
                ContextCompat.getColor(context, R.color.pure_player_accent_end)
            ),
            floatArrayOf(0f, 0.8f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(
            left,
            centerY - half,
            filledRight,
            centerY + half,
            half,
            half,
            gradientPaint
        )
    }

    private fun trackCenterY(): Float =
        paddingTop + (height - paddingTop - paddingBottom) / 2f

    private fun trackHalfHeight(): Float =
        ((height - paddingTop - paddingBottom) / 2f).coerceAtLeast(1f)

    private fun drawSponsorMarkers(canvas: Canvas) {
        if (segments.isEmpty() || durationSeconds <= 0f) return
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        if (right <= left) return
        val trackWidth = right - left
        val centerY = trackCenterY()
        val density = context.resources.displayMetrics.density
        val half = (density * 1.8f).coerceAtMost(trackHalfHeight() * 0.7f)
        val radius = half
        segments.forEach { segment ->
            if (segment.isHighlight) return@forEach
            val start = (segment.startMs / 1000f / durationSeconds).coerceIn(0f, 1f)
            val end = (segment.endMs / 1000f / durationSeconds).coerceIn(0f, 1f)
            if (end <= start) return@forEach
            // Đoạn cực ngắn vẫn cần một chấm nhìn thấy được.
            val startX = left + trackWidth * start
            val endX = (left + trackWidth * end).coerceAtLeast(startX + density)
            val colorRes = segment.categoryInfo?.colorRes ?: R.color.pure_sponsor_sponsor
            paint.color = ContextCompat.getColor(context, colorRes)
            canvas.drawRoundRect(
                startX,
                centerY - half,
                endX,
                centerY + half,
                radius,
                radius,
                paint
            )
        }
    }
}
