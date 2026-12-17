package com.luxysiv.puretube.ui.player

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
class PlayerNativeViewSettingsCardTest {

    private fun assertFloatingSettingsCard() {
        ShadowDialog.reset()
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

        playerView.findViewById<View>(R.id.hud_settings).performClick()
        val card = playerView.findViewById<PlayerSettingsCardView>(R.id.player_settings_card)
        assertNotNull(card)
        assertTrue(card.isShowing)
        assertTrue(card.content.childCount > 0)
        assertNull(ShadowDialog.getLatestDialog())
        // Chế độ nhúng: HUD và tiêu đề video vẫn hiện, không bị sheet chiếm chỗ.
        assertEquals(View.VISIBLE, playerView.findViewById<View>(R.id.hud_close).visibility)
        assertEquals(View.VISIBLE, playerView.findViewById<View>(R.id.hud_bottom_controls).visibility)

        // Kéo tay nắm xuống đủ xa thì thẻ tự ẩn.
        val handle = card.findViewById<View>(R.id.player_settings_drag_handle)
        assertNotNull(handle)
        handle.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 8f, 8f, 0))
        handle.onTouchEvent(MotionEvent.obtain(0, 16, MotionEvent.ACTION_MOVE, 8f, 420f, 0))
        handle.onTouchEvent(MotionEvent.obtain(0, 32, MotionEvent.ACTION_UP, 8f, 420f, 0))
        ShadowLooper.idleMainLooper()
        assertFalse(card.isShowing)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun `embedded portrait settings is a floating card with drag handle`() {
        assertFloatingSettingsCard()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w840dp-h412dp-land")
    fun `embedded landscape settings is a floating card with drag handle`() {
        assertFloatingSettingsCard()
    }
}
