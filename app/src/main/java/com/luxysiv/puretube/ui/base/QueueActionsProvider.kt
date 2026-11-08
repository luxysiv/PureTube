package com.luxysiv.puretube.ui.base

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxysiv.puretube.ui.components.LocalQueueActions
import com.luxysiv.puretube.ui.components.QueueActions

/**
 * Cung cấp "Phát tiếp theo" / "Thêm vào hàng đợi" cho mọi thẻ video.
 *
 * Trước đây màn hình chính cũ bọc toàn bộ giao diện trong CompositionLocal
 * này. Khi tách mỗi trang thành một Activity, mỗi trang cần tự bọc lại để
 * menu ngữ cảnh trên thẻ video vẫn hoạt động như cũ.
 */
@Composable
fun ProvideQueueActions(
    viewModel: PureTubeViewModel,
    content: @Composable () -> Unit
) {
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    // Chỉ video đang phát mới cần cho menu thẻ video; dùng derivedStateOf để
    // thay đổi isPlaying/buffering không làm recompose toàn bộ nội dung trang.
    val currentVideoId by remember {
        derivedStateOf { playerState.currentVideo?.id }
    }
    CompositionLocalProvider(
        LocalQueueActions provides QueueActions(
            currentVideoId = currentVideoId,
            onPlayNext = viewModel::playNextInQueue,
            onAddToQueue = viewModel::addToQueue
        )
    ) {
        content()
    }
}
