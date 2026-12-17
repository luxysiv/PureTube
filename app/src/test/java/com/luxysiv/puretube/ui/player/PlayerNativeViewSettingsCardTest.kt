package com.luxysiv.puretube.ui.player

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.core.view.children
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

    /** Truyền thẳng toạ độ cho obtain: Robolectric ghi cả rawX/rawY từ tham số này. */
    private fun dragEvent(action: Int, y: Float, eventTime: Long = 0L): MotionEvent =
        MotionEvent.obtain(0L, eventTime, action, 8f, y, 0)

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
        assertNull(ShadowDialog.getLatestDialog())
        // Để animation hiện thẻ chạy xong, tránh frame của nó ghi đè scaleY khi kéo.
        ShadowLooper.idleMainLooper()
        // Chế độ nhúng: HUD và tiêu đề video vẫn hiện, không bị sheet chiếm chỗ.
        assertEquals(View.VISIBLE, playerView.findViewById<View>(R.id.hud_close).visibility)
        assertEquals(View.VISIBLE, playerView.findViewById<View>(R.id.hud_bottom_controls).visibility)

        val title = card.findViewById<TextView>(R.id.player_settings_title)
        assertEquals(context.getString(R.string.player_settings), title.text.toString())
        assertTrue(card.content.childCount >= 3)

        // Chọn chất lượng: cùng một thẻ đổi tiêu đề và thay nội dung bằng danh
        // sách mức chất lượng, không mở hộp thoại Material riêng.
        val qualityRow = card.content.children.first {
            it.contentDescription == context.getString(R.string.player_quality)
        }
        qualityRow.performClick()
        assertTrue(card.isShowing)
        assertNull(ShadowDialog.getLatestDialog())
        assertEquals(context.getString(R.string.player_quality), title.text.toString())
        assertTrue(
            card.content.children.any {
                it.contentDescription == context.getString(R.string.player_auto)
            }
        )

        // Chọn một mức thì quay lại danh sách cài đặt chính trong cùng thẻ.
        card.content.children.first {
            it.contentDescription == context.getString(R.string.player_auto)
        }.performClick()
        assertEquals(context.getString(R.string.player_settings), title.text.toString())
        assertNull(ShadowDialog.getLatestDialog())

        // Kéo một đoạn ngắn: thẻ co theo chiều dọc, chân cố định (không dịch).
        val handle = card.findViewById<View>(R.id.player_settings_drag_handle)
        assertNotNull(handle)
        val down = dragEvent(MotionEvent.ACTION_DOWN, 8f)
        val move = dragEvent(MotionEvent.ACTION_MOVE, 68f, 16L)
        val dragInfo = "downRaw=${down.rawY} moveRaw=${move.rawY} cardH=${card.height} pivot=${card.pivotY} scaleBefore=${card.scaleY} handleVis=${handle.visibility} slop=${android.view.ViewConfiguration.get(context).scaledTouchSlop} density=${context.resources.displayMetrics.density}"
        val downResult = handle.onTouchEvent(down)
        val scaleAfterDown = card.scaleY
        val moveResult = handle.onTouchEvent(move)
        assertTrue(
            "$dragInfo downResult=$downResult scaleAfterDown=$scaleAfterDown moveResult=$moveResult scaleAfter=${card.scaleY} trans=${card.translationY} show=${card.isShowing}",
            card.scaleY < 1f
        )
        assertEquals(0f, card.translationY, 0f)
        handle.onTouchEvent(dragEvent(MotionEvent.ACTION_UP, 68f, 32L))
        ShadowLooper.idleMainLooper()

        // Kéo đủ xa thì thẻ tự ẩn.
        handle.onTouchEvent(dragEvent(MotionEvent.ACTION_DOWN, 8f))
        handle.onTouchEvent(dragEvent(MotionEvent.ACTION_MOVE, 420f, 16L))
        handle.onTouchEvent(dragEvent(MotionEvent.ACTION_UP, 420f, 32L))
        ShadowLooper.idleMainLooper()
        assertFalse(card.isShowing)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun `embedded portrait settings reuses card for quality and drag hides it`() {
        assertFloatingSettingsCard()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w840dp-h412dp-land")
    fun `embedded landscape settings reuses card for quality and drag hides it`() {
        assertFloatingSettingsCard()
    }
}
