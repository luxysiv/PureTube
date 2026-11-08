package com.luxysiv.puretube.ui.subscriptions

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.ui.base.PureTubeViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * ViewModel riêng cho trang Đăng ký.
 *
 * PureTube không có tài khoản YouTube nên feed "Đăng ký" lấy từ video đã lưu:
 * ưu tiên Yêu thích, nếu trống thì dùng Xem sau (giữ nguyên hành vi cũ).
 */
class SubscriptionsViewModel(application: Application) : PureTubeViewModel(application) {

    val videos: StateFlow<List<VideoItem>> =
        combine(favorites, watchLater) { favoriteEntities, watchLaterEntities ->
            val source = if (favoriteEntities.isNotEmpty()) {
                favoriteEntities
            } else {
                watchLaterEntities
            }
            source.map { it.toVideoItem() }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )
}
