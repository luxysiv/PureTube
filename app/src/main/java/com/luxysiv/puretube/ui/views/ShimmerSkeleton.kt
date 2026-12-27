package com.luxysiv.puretube.ui.views

import android.view.View
import android.view.ViewGroup

/**
 * Điều khiển shimmer cho mọi skeleton XML chỉ bằng `android:tag`:
 * - `shimmer`: khối bo góc 12dp (thay cho `@drawable/bg_skeleton`)
 * - `shimmer_circle`: hình tròn (thay cho `@drawable/bg_skeleton_circle`)
 * - `shimmer_dark`: khối bo góc trên nền tối của trình phát
 *
 * Gọi [start]/[stop] theo vòng đời của view (ViewHolder attach/detach, skeleton
 * hiện/ẩn) để hiệu ứng chỉ chạy khi người dùng thực sự nhìn thấy skeleton.
 */
object ShimmerSkeleton {

    private const val TAG_ROUND = "shimmer"
    private const val TAG_CIRCLE = "shimmer_circle"
    private const val TAG_DARK = "shimmer_dark"

    fun start(root: View?) = apply(root, running = true)

    fun stop(root: View?) = apply(root, running = false)

    /** Bật/tắt cả visibility lẫn animation của một skeleton overlay. */
    fun setVisible(view: View?, visible: Boolean) {
        if (view == null) return
        if (visible) {
            if (view.visibility != View.VISIBLE) view.visibility = View.VISIBLE
            start(view)
        } else {
            stop(view)
            if (view.visibility != View.GONE) view.visibility = View.GONE
        }
    }

    private fun apply(view: View?, running: Boolean) {
        if (view == null) return
        when (view.tag as? String) {
            TAG_ROUND, TAG_CIRCLE, TAG_DARK -> {
                val existing = view.background as? ShimmerDrawable
                val drawable = existing ?: ShimmerDrawable(
                    context = view.context,
                    circular = view.tag == TAG_CIRCLE,
                    dark = view.tag == TAG_DARK
                ).also { view.background = it }
                if (running) drawable.start() else drawable.stop()
            }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                apply(view.getChildAt(index), running)
            }
        }
    }
}
