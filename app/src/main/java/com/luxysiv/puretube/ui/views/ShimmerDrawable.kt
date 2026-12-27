package com.luxysiv.puretube.ui.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import com.luxysiv.puretube.R

/**
 * Nền shimmer trượt ngang cho skeleton, dùng cho cả nền sáng của Trang chủ và
 * nền tối của trình phát. Hiệu ứng chạy bằng [ValueAnimator] và tự dừng khi
 * view cha detach để không tiêu thụ CPU khi không hiển thị.
 */
class ShimmerDrawable(
    context: Context,
    private val circular: Boolean = false,
    dark: Boolean = false
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val boundsF = RectF()
    private val matrix = Matrix()
    private var gradient: LinearGradient? = null
    private var animator: ValueAnimator? = null
    private var progress = 0f
    private val cornerRadiusPx = context.dp(12f).toFloat()
    private val baseColor = ContextCompat.getColor(
        context,
        if (dark) R.color.pure_shimmer_player_base else R.color.pure_shimmer_base
    )
    private val highlightColor = ContextCompat.getColor(
        context,
        if (dark) R.color.pure_shimmer_player_highlight else R.color.pure_shimmer_highlight
    )

    val isRunning: Boolean get() = animator?.isRunning == true

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        boundsF.set(bounds)
        val width = bounds.width().coerceAtLeast(1).toFloat()
        val height = bounds.height().coerceAtLeast(1).toFloat()
        gradient = if (circular) {
            LinearGradient(
                0f, 0f, width, height,
                intArrayOf(baseColor, highlightColor, baseColor),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        } else {
            LinearGradient(
                0f, 0f, width, 0f,
                intArrayOf(baseColor, highlightColor, baseColor),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun draw(canvas: Canvas) {
        val g = gradient
        if (g != null) {
            val width = boundsF.width().coerceAtLeast(1f)
            // Dải sáng quét từ ngoài trái sang ngoài phải rồi lặp lại.
            g.getLocalMatrix(matrix)
            matrix.setTranslate(-width + progress * (2f * width), 0f)
            g.setLocalMatrix(matrix)
            paint.shader = g
        } else {
            paint.shader = null
            paint.color = baseColor
        }
        if (circular) {
            canvas.drawCircle(
                boundsF.centerX(),
                boundsF.centerY(),
                minOf(boundsF.width(), boundsF.height()) / 2f,
                paint
            )
        } else {
            canvas.drawRoundRect(boundsF, cornerRadiusPx, cornerRadiusPx, paint)
        }
    }

    fun start() {
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1400L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { animation ->
                progress = animation.animatedValue as Float
                invalidateSelf()
            }
            start()
        }
    }

    fun stop() {
        animator?.cancel()
        animator = null
        progress = 0f
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
