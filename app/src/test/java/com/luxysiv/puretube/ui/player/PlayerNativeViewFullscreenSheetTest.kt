package com.luxysiv.puretube.ui.player

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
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
class PlayerNativeViewFullscreenSheetTest {

    private fun testVideo() = VideoItem(
        id = "dQw4w9WgXcQ",
        title = "Video kiểm thử",
        channelTitle = "PureTube"
    )

    /** Settings và danh sách phát phải mở từ đỉnh màn hình, không bị đẩy ra ngoài. */
    private fun assertSheetsOpenFromTop() {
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

        listOf(R.id.hud_settings, R.id.hud_mix).forEach { buttonId ->
            playerView.findViewById<View>(buttonId).performClick()
            val dialog = ShadowDialog.getLatestDialog() as? BottomSheetDialog
            assertNotNull(dialog)
            dialog!!.let {
                assertTrue(it.isShowing)
                assertEquals(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    it.window!!.attributes.height
                )
                assertEquals(0, it.behavior.expandedOffset)
                it.dismiss()
            }
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun `fullscreen portrait settings and playlist sheets open from top`() {
        assertSheetsOpenFromTop()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w840dp-h412dp-land")
    fun `fullscreen landscape settings and playlist sheets open from top`() {
        assertSheetsOpenFromTop()
    }
}
