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
import com.luxysiv.puretube.ui.views.dp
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
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
class PlayerNativeViewSettingsCardTest {

    /** Truyền thẳng toạ độ cho obtain: Robolectric ghi cả rawX/rawY từ tham số này. */
    private fun dragEvent(action: Int, y: Float, eventTime: Long = 0L): MotionEvent =
        MotionEvent.obtain(0L, eventTime, action, 8f, y, 0)

    private fun assertFloatingSettingsCard(expectedMenuBottomDp: Int) {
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

        // Chọn một mức cụ thể thì áp dụng và đóng hẳn thẻ cài đặt.
        card.content.children.first {
            it.contentDescription == context.getString(R.string.player_auto)
        }.performClick()
        ShadowLooper.idleMainLooper()
        assertFalse(card.isShowing)
        assertNull(ShadowDialog.getLatestDialog())

        // Mở lại để kiểm tra cử chỉ kéo.
        playerView.findViewById<View>(R.id.hud_settings).performClick()
        assertTrue(card.isShowing)
        ShadowLooper.idleMainLooper()

        // Kéo một đoạn ngắn: thẻ thu nhỏ theo chiều kéo, chân đứng yên, không nén nội dung.
        val handle = card.findViewById<View>(R.id.player_settings_drag_handle)
        assertNotNull(handle)
        val sheet = handle.parent?.parent as View // khung card bo góc
        // Robolectric có thể chưa layout; ép layout để có top/bottom thực.
        val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        card.measure(widthSpec, heightSpec)
        card.layout(0, 0, 1080, 1920)
        val fullHeight = sheet.height.takeIf { it > 0 } ?: 240
        val fullTop = sheet.top
        val fullBottom = fullTop + fullHeight
        val down = dragEvent(MotionEvent.ACTION_DOWN, 8f)
        val move = dragEvent(MotionEvent.ACTION_MOVE, 68f, 16L)
        assertTrue("rawY down=${down.rawY} move=${move.rawY}", down.rawY == 8f && move.rawY == 68f)
        handle.onTouchEvent(down)
        handle.onTouchEvent(move)
        val lp = sheet.layoutParams as android.widget.FrameLayout.LayoutParams
        val collapsedHeight = lp.height
        // Neo phải/dưới: bottomMargin cố định, chiều cao giảm nên đỉnh trượt xuống.
        val collapsedTop = card.height - lp.bottomMargin - collapsedHeight
        assertTrue("height=$collapsedHeight full=$fullHeight", collapsedHeight in 1 until fullHeight)
        assertTrue("top=$collapsedTop fullTop=$fullTop", collapsedTop > fullTop)
        assertEquals("bottom must stay fixed", fullBottom, card.height - lp.bottomMargin)
        assertEquals(0f, sheet.translationY, 0.01f)
        assertEquals(1f, sheet.scaleY, 0.01f)
        handle.onTouchEvent(dragEvent(MotionEvent.ACTION_UP, 68f, 32L))
        ShadowLooper.idleMainLooper()
        assertTrue(card.isShowing)
        val restoredLp = sheet.layoutParams as android.widget.FrameLayout.LayoutParams
        // Sau khi thả (chưa vượt ngưỡng) card về trạng thái bình thường để tự đo chiều cao.
        val expectedGravity = android.view.Gravity.BOTTOM or android.view.Gravity.END
        assertEquals(expectedGravity, restoredLp.gravity)
        assertEquals(android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, restoredLp.height)
        assertEquals(
            context.dp(com.luxysiv.puretube.ui.design.PureDesign.Player.settingsMenuRight.toFloat()),
            restoredLp.rightMargin
        )
        assertEquals(context.dp(expectedMenuBottomDp.toFloat()), restoredLp.bottomMargin)

        // Kéo đủ xa thì thẻ tự ẩn.
        handle.onTouchEvent(dragEvent(MotionEvent.ACTION_DOWN, 8f))
        handle.onTouchEvent(dragEvent(MotionEvent.ACTION_MOVE, 420f, 16L))
        handle.onTouchEvent(dragEvent(MotionEvent.ACTION_UP, 420f, 32L))
        ShadowLooper.idleMainLooper()
        assertFalse(card.isShowing)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
    fun `embedded portrait settings reuses card and option dismisses then drag hides`() {
        // Khung < 600dp dùng HUD mobile 3 dải: menu nằm trên dải time/fullscreen.
        val p = com.luxysiv.puretube.ui.design.PureDesign.Player
        assertFloatingSettingsCard(
            p.mobileBottomInset + p.mobileBottomHeight +
                com.luxysiv.puretube.ui.design.PureDesign.Space.sm
        )
    }

    @Test
    @Config(sdk = [36], qualifiers = "w840dp-h412dp-land")
    fun `embedded landscape settings reuses card and option dismisses then drag hides`() {
        // Khung ≥ 600dp dùng PC Delhi gọn: menu neo trên thanh tua 6px + chrome 64dp.
        val p = com.luxysiv.puretube.ui.design.PureDesign.Player
        assertFloatingSettingsCard(p.chromeBottomCompact + p.progressHeight)
    }
}
