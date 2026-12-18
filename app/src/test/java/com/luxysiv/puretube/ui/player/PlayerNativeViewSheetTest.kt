package com.luxysiv.puretube.ui.player

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.player.QueueUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h412dp-land")
class PlayerNativeViewSheetTest {

    @Test
    fun `description and comments sheets anchor to right column before first show message in landscape`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val context = ContextThemeWrapper(baseContext, R.style.Theme_MyApplication)
        val playerView = PlayerNativeView(context)
        val video = VideoItem(
            id = "dQw4w9WgXcQ",
            title = "Video kiểm thử",
            channelTitle = "PureTube"
        )
        playerView.updatePlayerState(
            state = PurePlayerState(currentVideo = video),
            position = PlaybackPosition(),
            plan = null,
            failure = null
        )

        val metrics = context.resources.displayMetrics
        val expectedVideoWidth = (metrics.widthPixels * 0.6f).toInt().coerceAtLeast(1)
        val expectedContentWidth = (metrics.widthPixels - expectedVideoWidth).coerceAtLeast(1)

        // Mở sheet giới thiệu từ tiêu đề video (trước khi ShadowLooper chạy OnShowListener).
        playerView.findViewById<View>(R.id.player_info_title).performClick()
        val descriptionDialog = ShadowDialog.getLatestDialog() as? BottomSheetDialog
        assertNotNull(descriptionDialog)
        val descAttrs = descriptionDialog!!.window!!.attributes
        assertEquals(Gravity.TOP or Gravity.LEFT, descAttrs.gravity)
        assertEquals(expectedVideoWidth, descAttrs.x)
        assertEquals(expectedContentWidth, descAttrs.width)
        descriptionDialog.dismiss()

        // Mở sheet bình luận từ thẻ bình luận (trước khi ShadowLooper chạy OnShowListener).
        playerView.findViewById<View>(R.id.player_comments_view_all).performClick()
        val commentsDialog = ShadowDialog.getLatestDialog() as? BottomSheetDialog
        assertNotNull(commentsDialog)
        val commentsAttrs = commentsDialog!!.window!!.attributes
        assertEquals(Gravity.TOP or Gravity.LEFT, commentsAttrs.gravity)
        assertEquals(expectedVideoWidth, commentsAttrs.x)
        assertEquals(expectedContentWidth, commentsAttrs.width)
        commentsDialog.dismiss()
    }

    private fun View.descendants(): List<View> {
        val result = mutableListOf<View>()
        fun walk(view: View) {
            result.add(view)
            if (view is ViewGroup) view.children.forEach(::walk)
        }
        walk(this)
        return result
    }

    /**
     * Khi chưa vào fullscreen, playlist vẫn là BottomSheetDialog thẳng đứng như
     * cũ ở cả hai hướng: HUD giữ tiêu đề video, chevron và bộ điều khiển; chỉ
     * fullscreen mới dùng thanh grid ngang trong suốt.
     */
    private fun assertEmbeddedPlaylistSheet() {
        ShadowDialog.reset()
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val context = ContextThemeWrapper(baseContext, R.style.Theme_MyApplication)
        val playerView = PlayerNativeView(context)
        val video = VideoItem(
            id = "dQw4w9WgXcQ",
            title = "Video kiểm thử",
            channelTitle = "PureTube"
        )
        playerView.updateQueue(
            queue = QueueUiState(mix = MixPlaylist(id = "RDtest", videos = listOf(video))),
            favoriteIds = emptySet(),
            watchLaterIds = emptySet(),
            watchProgress = emptyMap()
        )
        playerView.updatePlayerState(
            state = PurePlayerState(currentVideo = video),
            position = PlaybackPosition(),
            plan = null,
            failure = null
        )

        val title = playerView.findViewById<TextView>(R.id.hud_title)
        assertEquals("Video kiểm thử", title.text.toString())
        assertEquals(View.VISIBLE, playerView.findViewById<View>(R.id.hud_close).visibility)

        playerView.findViewById<View>(R.id.hud_mix).performClick()
        val dialog = ShadowDialog.getLatestDialog() as? BottomSheetDialog
        assertNotNull(dialog)
        // HUD không bị lớp playlist chiếm chỗ khi chưa fullscreen.
        assertEquals("Video kiểm thử", title.text.toString())
        assertEquals(View.VISIBLE, playerView.findViewById<View>(R.id.hud_close).visibility)
        assertEquals(
            View.VISIBLE,
            playerView.findViewById<View>(R.id.hud_bottom_controls).visibility
        )

        val views = dialog!!.window!!.decorView.descendants()
        assertTrue(views.none { it is HorizontalScrollView })
        assertTrue(views.any { it is ScrollView })
        assertTrue(
            views.filterIsInstance<ViewGroup>()
                .any { it.background != null }
        )
        dialog.dismiss()
    }

    /**
     * Giới thiệu và bình luận dùng cùng form với sheet thông tin chung: khung
     * đầy chiều cao, thân cuộn chiếm phần còn lại và chừa khoảng đáy như trang
     * player. Nội dung ngắn không làm card lùn, nội dung dài vẫn cuộn hết.
     */
    @Test
    fun `description and comments sheets use full height scroll body`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val context = ContextThemeWrapper(baseContext, R.style.Theme_MyApplication)
        val inflater = LayoutInflater.from(context)

        val description = inflater.inflate(
            R.layout.view_player_description_sheet,
            null,
            false
        ) as ViewGroup
        val descriptionScroll = description.descendants().filterIsInstance<ScrollView>().single()
        assertEquals(0, descriptionScroll.layoutParams.height)
        assertEquals(
            1f,
            (descriptionScroll.layoutParams as LinearLayout.LayoutParams).weight,
            0f
        )
        assertTrue(description.findViewById<View?>(R.id.description_sheet_close) == null)
        assertTrue(description.findViewById<View?>(R.id.player_sheet_footer_close) == null)

        val comments = inflater.inflate(
            R.layout.view_player_comments_sheet,
            null,
            false
        ) as ViewGroup
        val commentList = comments.findViewById<View>(R.id.comment_sheet_list)
        assertNotNull(commentList)
        assertEquals(0, commentList.layoutParams.height)
        assertEquals(
            1f,
            (commentList.layoutParams as LinearLayout.LayoutParams).weight,
            0f
        )
        assertTrue(comments.findViewById<View?>(R.id.comment_sheet_close) == null)
        assertTrue(comments.findViewById<View?>(R.id.player_sheet_footer_close) == null)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun `embedded portrait playlist keeps old vertical sheet`() {
        assertEmbeddedPlaylistSheet()
    }

    @Test
    fun `embedded landscape playlist keeps old vertical sheet`() {
        assertEmbeddedPlaylistSheet()
    }
}
