package com.luxysiv.puretube.ui.player

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * Thành phần khung video/HUD của trang xem. PlayerHudView được gắn vào đây
 * lúc khởi tạo để tách riêng player với sheet nội dung bên dưới.
 */
class PlayerVideoStageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr)
