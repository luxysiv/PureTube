package com.luxysiv.puretube.ui.player

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.luxysiv.puretube.data.model.CommentItem
import com.luxysiv.puretube.data.repository.YouTubeDataRepository
import com.luxysiv.puretube.ui.base.PureTubeViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel riêng cho trang xem video.
 *
 * Trạng thái phát/kế hoạch/hàng đợi dùng chung nằm ở [PureTubeViewModel]; lớp
 * này bổ sung phần bình luận và phản hồi gắn với video đang phát.
 */
class PlayerViewModel(application: Application) : PureTubeViewModel(application) {

    // Bình luận thật của video đang xem (phân trang qua CommentsExtractor)
    private val _comments = MutableStateFlow<List<CommentItem>>(emptyList())
    val comments: StateFlow<List<CommentItem>> = _comments.asStateFlow()

    private val _commentsLoading = MutableStateFlow(false)
    val commentsLoading: StateFlow<Boolean> = _commentsLoading.asStateFlow()

    private val _commentsHasMore = MutableStateFlow(false)
    val commentsHasMore: StateFlow<Boolean> = _commentsHasMore.asStateFlow()

    private val _commentsTotal = MutableStateFlow(0)
    val commentsTotal: StateFlow<Int> = _commentsTotal.asStateFlow()

    private val _commentsDisabled = MutableStateFlow(false)
    val commentsDisabled: StateFlow<Boolean> = _commentsDisabled.asStateFlow()

    private val _commentsError = MutableStateFlow(false)
    val commentsError: StateFlow<Boolean> = _commentsError.asStateFlow()

    /** Phản hồi thật theo id bình luận cha; chỉ chứa mục đã tải. */
    private val _commentReplies =
        MutableStateFlow<Map<String, List<CommentItem>>>(emptyMap())
    val commentReplies: StateFlow<Map<String, List<CommentItem>>> =
        _commentReplies.asStateFlow()

    private val _replyLoading = MutableStateFlow<Set<String>>(emptySet())
    val replyLoading: StateFlow<Set<String>> = _replyLoading.asStateFlow()

    private val _replyHasMore = MutableStateFlow<Set<String>>(emptySet())
    val replyHasMore: StateFlow<Set<String>> = _replyHasMore.asStateFlow()

    private val _replyError = MutableStateFlow<Set<String>>(emptySet())
    val replyError: StateFlow<Set<String>> = _replyError.asStateFlow()

    // Job tải bình luận + video id đang sở hữu kết quả (chống ghi đè khi đổi video nhanh)
    private var commentsJob: Job? = null
    private var commentsVideoId: String? = null
    private val replyJobs = mutableMapOf<String, Job>()

    init {
        viewModelScope.launch {
            playbackController.playback.collect { playback ->
                val videoId = playback.video?.id
                if (videoId != null && videoId != commentsVideoId) {
                    startComments(videoId)
                } else if (videoId == null && commentsVideoId != null) {
                    resetComments()
                }
            }
        }
    }

    /** Tải trang bình luận kế tiếp (nút "Xem thêm bình luận"). */
    fun loadMoreComments() {
        if (_commentsLoading.value || !_commentsHasMore.value) return
        val videoId = commentsVideoId ?: return
        _commentsLoading.value = true
        _commentsError.value = false
        commentsJob = viewModelScope.launch {
            val page = YouTubeDataRepository.getComments(videoId, loadMore = true)
            if (commentsVideoId != videoId) return@launch
            if (page == null) {
                _commentsError.value = true
            } else {
                val existingIds = _comments.value.mapTo(mutableSetOf()) { it.id }
                _comments.value = _comments.value +
                    page.comments.filter { it.id !in existingIds }
                _commentsHasMore.value = page.hasMore
                if (page.totalCount > 0) _commentsTotal.value = page.totalCount
            }
            _commentsLoading.value = false
        }
    }

    fun retryComments() {
        val videoId = playerState.value.currentVideo?.id ?: return
        startComments(videoId)
    }

    /**
     * Mở rộng "Xem N câu trả lời" (hoặc tải thêm phản hồi) bằng dữ liệu thật.
     * Gọi lại khi lỗi sẽ thử lại đúng trang đang dở.
     */
    fun loadReplies(commentId: String) {
        val videoId = commentsVideoId ?: return
        if (commentId in _replyLoading.value) return
        val alreadyLoaded = _commentReplies.value.containsKey(commentId)
        if (alreadyLoaded && commentId !in _replyHasMore.value) return

        _replyError.update { it - commentId }
        _replyLoading.update { it + commentId }
        val job = viewModelScope.launch {
            val page = YouTubeDataRepository.getCommentReplies(
                videoId = videoId,
                commentId = commentId,
                loadMore = alreadyLoaded
            )
            if (commentsVideoId != videoId) return@launch
            if (page == null) {
                _replyError.update { it + commentId }
            } else {
                val previous = _commentReplies.value[commentId].orEmpty()
                val merged = if (alreadyLoaded) {
                    val existingIds = previous.mapTo(mutableSetOf()) { it.id }
                    previous + page.comments.filter { it.id !in existingIds }
                } else {
                    page.comments
                }
                _commentReplies.update { it + (commentId to merged) }
                _replyHasMore.update {
                    if (page.hasMore) it + commentId else it - commentId
                }
            }
            _replyLoading.update { it - commentId }
            replyJobs.remove(commentId)
        }
        replyJobs[commentId] = job
    }

    fun retryReplies(commentId: String) {
        loadReplies(commentId)
    }

    override fun setHideComments(enabled: Boolean) {
        super.setHideComments(enabled)
        if (enabled) {
            // Không tải bình luận khi người dùng đã ẩn để tiết kiệm dữ liệu.
            commentsJob?.cancel()
            _commentsLoading.value = false
        } else if (_comments.value.isEmpty()) {
            // Bật lại sau khi ẩn: nạp bình luận cho video đang xem.
            playerState.value.currentVideo?.let { startComments(it.id) }
        }
    }

    /** Bắt đầu tải trang bình luận đầu tiên cho [videoId]. */
    private fun startComments(videoId: String) {
        commentsJob?.cancel()
        replyJobs.values.forEach { it.cancel() }
        replyJobs.clear()
        commentsVideoId = videoId
        _comments.value = emptyList()
        _commentsTotal.value = 0
        _commentsHasMore.value = false
        _commentsDisabled.value = false
        _commentsError.value = false
        _replyError.value = emptySet()
        _replyLoading.value = emptySet()
        _replyHasMore.value = emptySet()
        _commentReplies.value = emptyMap()
        if (settings.hideComments) {
            // Người dùng đã ẩn bình luận: không gọi mạng.
            _commentsLoading.value = false
            return
        }
        _commentsLoading.value = true
        commentsJob = viewModelScope.launch {
            val page = YouTubeDataRepository.getComments(videoId, loadMore = false)
            if (commentsVideoId != videoId) return@launch
            if (page == null) {
                _commentsError.value = true
            } else {
                _comments.value = page.comments
                _commentsHasMore.value = page.hasMore
                _commentsTotal.value = page.totalCount
                _commentsDisabled.value = page.isDisabled
            }
            _commentsLoading.value = false
        }
    }

    private fun resetComments() {
        commentsJob?.cancel()
        replyJobs.values.forEach { it.cancel() }
        replyJobs.clear()
        commentsVideoId = null
        _comments.value = emptyList()
        _commentsLoading.value = false
        _commentsHasMore.value = false
        _commentsTotal.value = 0
        _commentsDisabled.value = false
        _commentsError.value = false
        _replyError.value = emptySet()
        _replyLoading.value = emptySet()
        _replyHasMore.value = emptySet()
        _commentReplies.value = emptyMap()
    }

    override fun onCleared() {
        commentsJob?.cancel()
        replyJobs.values.forEach { it.cancel() }
        replyJobs.clear()
        super.onCleared()
    }
}
