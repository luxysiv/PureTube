package com.luxysiv.puretube.ui.player

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.MixPlaylist
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.player.QueueUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
class PlayerNativeViewFullscreenSheetTest {

    private fun testVideo() = VideoItem(
        id = "dQw4w9WgXcQ",
        title = "Video kiểm thử",
        channelTitle = "PureTube"
    )

    /**
     * Fullscreen: cài đặt là thẻ nổi riêng, playlist là thanh riêng. Mở cái này
     * thì cái kia phải ẩn; cả hai đều không tạo BottomSheetDialog dùng chung với
     * sheet bình luận/mô tả của HUD.
     */
    private fun assertSeparatedFullscreenOverlays() {
        ShadowDialog.reset()
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val context = ContextThemeWrapper(baseContext, R.style.Theme_MyApplication)
        val playerView = PlayerNativeView(context)
        val video = testVideo()

        playerView.updateQueue(
            queue = QueueUiState(mix = MixPlaylist(id = "RDtest", videos = listOf(video))),
            favoriteIds = emptySet(),
            watchLaterIds = emptySet(),
            watchProgress = emptyMap()
        )
        playerView.updatePlayerState(
            state = PurePlayerState(currentVideo = video, isFullscreen = true),
            position = PlaybackPosition(),
            plan = null,
            failure = null
        )

        val settingsCard = playerView.findViewById<PlayerSettingsCardView>(R.id.player_settings_card)
        val playlistPanel = playerView.findViewById<ViewGroup>(R.id.player_activity_root)
            .children
            .filterIsInstance<PlayerFullscreenPanelView>()
            .single()
        assertNotNull(settingsCard)
        assertFalse(settingsCard.isShowing)
        assertFalse(playlistPanel.isShowing)

        // Cài đặt: thẻ bo bốn góc + tay nắm kéo xuống, không có dialog/panel.
        playerView.findViewById<View>(R.id.hud_settings).performClick()
        assertTrue(settingsCard.isShowing)
        assertFalse(playlistPanel.isShowing)
        assertTrue(settingsCard.content.childCount > 0)
        assertNotNull(settingsCard.findViewById<View>(R.id.player_settings_drag_handle))
        assertNull(ShadowDialog.getLatestDialog())
        assertEquals(View.GONE, playerView.findViewById<View>(R.id.hud_close).visibility)
        // Top chrome của YouTube giữ tiêu đề 18sp ở fullscreen kể cả khi mở cài đặt.
        assertEquals(View.VISIBLE, playerView.findViewById<View>(R.id.hud_title).visibility)
        assertEquals(View.VISIBLE, playerView.findViewById<View>(R.id.hud_bottom_controls).visibility)
        assertTrue(playerView.dismissOpenSheets())
        assertFalse(settingsCard.isShowing)

        // Playlist: dải thumbnail riêng, thẻ cài đặt phải biến mất.
        playerView.findViewById<View>(R.id.hud_mix).performClick()
        assertTrue(playlistPanel.isShowing)
        assertFalse(settingsCard.isShowing)
        assertEquals(View.VISIBLE, playlistPanel.visibility)
        assertTrue(playlistPanel.content.childCount > 0)
        assertEquals(View.VISIBLE, playerView.findViewById<View>(R.id.hud_title).visibility)
        assertTrue(
            playlistPanel.content.children.filterIsInstance<HorizontalScrollView>().any()
        )
        if (context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
            // Màn hình dọc: thanh playlist dính đáy và trong suốt để lộ khung hình.
            assertNull(playlistPanel.children.filterIsInstance<LinearLayout>().first().background)
        }

        // Nội dung nằm trong ScrollView dọc của panel: width=0 sẽ làm
        // toàn bộ danh sách vô hình dù child vẫn được dựng.
        val scrollView = playlistPanel.children
            .filterIsInstance<LinearLayout>()
            .first()
            .children
            .filterIsInstance<ScrollView>()
            .single()
        assertEquals(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (scrollView.layoutParams as LinearLayout.LayoutParams).width
        )
        assertNull(ShadowDialog.getLatestDialog())

        assertTrue(playerView.dismissOpenSheets())
        assertEquals(View.GONE, playlistPanel.visibility)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun `fullscreen portrait separates settings card from playlist panel`() {
        assertSeparatedFullscreenOverlays()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w840dp-h412dp-land")
    fun `fullscreen landscape separates settings card from playlist panel`() {
        assertSeparatedFullscreenOverlays()
    }
}
