package com.luxysiv.puretube.ui.player

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * Thành phần sheet thông tin/nội dung của trang xem (dưới player).
 * Dùng chung ngôn ngữ giao diện với các sheet bình luận/mô tả/danh sách:
 * nền bo góc trên + tay nắm. Nội dung bên trong được PlayerNativeView bơm vào.
 */
class PlayerDetailsSheetView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr)
