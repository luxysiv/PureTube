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
     * Settings và danh sách phát ở fullscreen phải dùng panel riêng, không tạo
     * BottomSheetDialog dùng chung với sheet bình luận/mô tả của HUD.
     */
    private fun assertDedicatedFullscreenPanel() {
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

        val panel = playerView.findViewById<ViewGroup>(R.id.player_activity_root)
            .children
            .filterIsInstance<PlayerFullscreenPanelView>()
            .single()

        listOf(R.id.hud_settings, R.id.hud_mix).forEach { buttonId ->
            playerView.findViewById<View>(buttonId).performClick()
            assertTrue(panel.isShowing)
            assertEquals(View.VISIBLE, panel.visibility)
            assertTrue(panel.content.childCount > 0)
            // Fullscreen: không còn tiêu đề video/chevron; khi mở playlist thì
            // thanh trên chỉ giữ tên danh sách.
            assertEquals(View.GONE, playerView.findViewById<View>(R.id.hud_close).visibility)
            assertEquals(
                if (buttonId == R.id.hud_mix) View.VISIBLE else View.GONE,
                playerView.findViewById<View>(R.id.hud_title).visibility
            )
            if (buttonId == R.id.hud_mix) {
                assertTrue(
                    panel.content.children.filterIsInstance<HorizontalScrollView>().any()
                )
            }
            if (context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
                // Màn hình dọc: panel dính đáy và trong suốt để lộ khung hình.
                assertNull(panel.children.filterIsInstance<LinearLayout>().first().background)
            }

            // Nội dung nằm trong ScrollView dọc của panel: width=0 sẽ làm
            // toàn bộ danh sách/cài đặt vô hình dù child vẫn được dựng.
            val scrollView = panel.children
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

            // Back/đóng panel phải trả lại HUD bình thường.
            assertTrue(playerView.dismissOpenSheets())
            assertEquals(View.GONE, panel.visibility)
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun `fullscreen portrait uses dedicated panel for settings and playlist`() {
        assertDedicatedFullscreenPanel()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w840dp-h412dp-land")
    fun `fullscreen landscape uses dedicated panel for settings and playlist`() {
        assertDedicatedFullscreenPanel()
    }
}
