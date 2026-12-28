package com.luxysiv.puretube.ui.player

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.ui.design.PureDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Khoá bố cục HUD theo `ytp-delhi-modern` trong watch `.mht`: thanh tua 6dp
 * nằm ngay trên chrome 72dp/64dp, thời gian nằm cùng hàng với nút điều khiển
 * trong pill frosted bo 28dp, menu cài đặt bo 12dp/hàng 48dp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-port")
class PlayerHudDesignTest {

    private fun context(): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        return ContextThemeWrapper(base, R.style.Theme_MyApplication)
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    @Test
    fun `hud tokens match dimens resources`() {
        val c = context()
        val r = c.resources
        val p = PureDesign.Player
        assertEquals(dp(c, p.chromeBottomFull), r.getDimensionPixelSize(R.dimen.pure_player_chrome_bottom_full))
        assertEquals(dp(c, p.chromeBottomCompact), r.getDimensionPixelSize(R.dimen.pure_player_chrome_bottom_compact))
        assertEquals(dp(c, p.progressHeight), r.getDimensionPixelSize(R.dimen.pure_player_progress_height))
        assertEquals(dp(c, p.progressTouchHeight), r.getDimensionPixelSize(R.dimen.pure_player_progress_touch))
        assertEquals(dp(c, p.pillHeightFull), r.getDimensionPixelSize(R.dimen.pure_player_pill_height_full))
        assertEquals(dp(c, p.pillHeightCompact), r.getDimensionPixelSize(R.dimen.pure_player_pill_height_compact))
        assertEquals(dp(c, p.pillRadius), r.getDimensionPixelSize(R.dimen.pure_player_pill_radius))
        assertEquals(dp(c, p.gradientTop), r.getDimensionPixelSize(R.dimen.pure_player_gradient_top))
        assertEquals(dp(c, p.gradientBottom), r.getDimensionPixelSize(R.dimen.pure_player_gradient_bottom))
        assertEquals(dp(c, p.settingsRadius), r.getDimensionPixelSize(R.dimen.pure_player_settings_radius))
        assertEquals(dp(c, p.settingsItemHeight), r.getDimensionPixelSize(R.dimen.pure_player_settings_item))
        assertEquals(dp(c, p.settingsMenuRight), r.getDimensionPixelSize(R.dimen.pure_player_settings_right))
        assertEquals(dp(c, p.settingsMenuBottom), r.getDimensionPixelSize(R.dimen.pure_player_settings_bottom))
        assertEquals(dp(c, p.settingsMenuBottomCompact), r.getDimensionPixelSize(R.dimen.pure_player_settings_bottom_compact))
        assertEquals(dp(c, p.settingsPopupPadding), r.getDimensionPixelSize(R.dimen.pure_player_settings_popup_padding))
        assertEquals(dp(c, p.settingsContentMaxWidth), r.getDimensionPixelSize(R.dimen.pure_player_settings_content_max))
        assertEquals(dp(c, p.settingsMenuWidth), r.getDimensionPixelSize(R.dimen.pure_player_settings_menu_width))
    }

    @Test
    fun `seek sits above button row and time display lives inside it`() {
        val c = context()
        val hud = PlayerHudView(c)
        val bottom = hud.findViewById<LinearLayout>(R.id.hud_bottom_controls)
        assertEquals(LinearLayout.VERTICAL, bottom.orientation)
        assertEquals(2, bottom.childCount)
        assertEquals(R.id.hud_seek_container, bottom.getChildAt(0).id)
        assertEquals(R.id.hud_button_row, bottom.getChildAt(1).id)

        val row = hud.findViewById<View>(R.id.hud_button_row)
        val timePill = hud.findViewById<View>(R.id.hud_time_pill)
        assertNotNull(timePill.parent)
        assertTrue(timePill.parent === row)
        assertEquals(
            dp(c, PureDesign.Player.chromeBottomFull),
            row.layoutParams.height
        )
        assertEquals(
            dp(c, PureDesign.Player.progressTouchHeight),
            hud.findViewById<View>(R.id.hud_seek_container).layoutParams.height
        )
        // Rãnh 6dp nằm sát mép dưới của SeekBar 48dp.
        val seek = hud.findViewById<View>(R.id.hud_seek)
        assertEquals(dp(c, PureDesign.Player.progressTouchHeight), seek.layoutParams.height)
        assertEquals(dp(c, PureDesign.Player.progressTouchHeight - PureDesign.Player.progressHeight), seek.paddingTop)
    }

    @Test
    fun `compact mode uses xsmall chrome and hides prev next`() {
        val c = context()
        val hud = PlayerHudView(c)
        hud.render(
            state = PurePlayerState(currentVideo = VideoItem(id = "v1", title = "Video", channelTitle = "Kênh")),
            autoPlayMode = com.luxysiv.puretube.player.AutoPlayMode.NEXT,
            hasMix = false,
            isLive = false,
            failure = null
        )
        hud.setCompactMode(true)

        val p = PureDesign.Player
        assertEquals(dp(c, p.chromeBottomCompact), hud.findViewById<View>(R.id.hud_button_row).layoutParams.height)
        assertEquals(dp(c, p.pillHeightCompact), hud.findViewById<View>(R.id.hud_time_pill).layoutParams.height)
        assertEquals(dp(c, p.pillHeightCompact), hud.findViewById<View>(R.id.hud_right_controls).layoutParams.height)
        assertEquals(View.GONE, hud.findViewById<View>(R.id.hud_transport_pill).visibility)
        assertEquals(dp(c, p.gradientTop), hud.findViewById<View>(R.id.hud_top_gradient).layoutParams.height)
        assertEquals(dp(c, p.gradientBottom), hud.findViewById<View>(R.id.hud_bottom_gradient).layoutParams.height)

        hud.setCompactMode(false)
        assertEquals(dp(c, p.chromeBottomFull), hud.findViewById<View>(R.id.hud_button_row).layoutParams.height)
        assertEquals(dp(c, p.pillHeightFull), hud.findViewById<View>(R.id.hud_time_pill).layoutParams.height)
        assertEquals(View.VISIBLE, hud.findViewById<View>(R.id.hud_transport_pill).visibility)
    }

    @Test
    fun `youtube red progress and live dot colors are theme independent`() {
        val c = context()
        assertEquals(
            ContextCompat.getColor(c, R.color.pure_player_accent),
            android.graphics.Color.parseColor("#FFFF0033")
        )
        assertEquals(
            ContextCompat.getColor(c, R.color.pure_player_accent_end),
            android.graphics.Color.parseColor("#FFFF2791")
        )
        assertEquals(
            ContextCompat.getColor(c, R.color.pure_player_live_badge),
            android.graphics.Color.parseColor("#FFE1002D")
        )
        assertEquals(
            ContextCompat.getColor(c, R.color.pure_player_pill),
            android.graphics.Color.parseColor("#4D000000")
        )
    }

    @Test
    fun `settings menu uses youtube dark popup twelve dp radius and right bottom anchor`() {
        val c = context()
        val card = PlayerSettingsCardView(c)
        assertEquals(dp(c, PureDesign.Player.settingsPopupPadding), card.content.paddingLeft)
        assertEquals(dp(c, PureDesign.Player.settingsPopupPadding), card.content.paddingRight)
        val cardShell = card.content.parent?.parent?.parent as View
        val background = cardShell.background as? android.graphics.drawable.GradientDrawable
        assertNotNull(background)
        assertEquals(dp(c, PureDesign.Player.settingsRadius).toFloat(), background!!.cornerRadius, 1f)
        assertEquals(
            ContextCompat.getColor(c, R.color.pure_player_scrim_panel),
            background.color!!.defaultColor
        )
        val lp = cardShell.layoutParams as android.widget.FrameLayout.LayoutParams
        assertEquals(android.view.Gravity.BOTTOM or android.view.Gravity.END, lp.gravity)
        assertEquals(dp(c, PureDesign.Player.settingsMenuRight), lp.rightMargin)
        assertEquals(
            dp(c, PureDesign.Player.chromeBottomCompact + PureDesign.Player.progressHeight),
            lp.bottomMargin
        )
        assertEquals(dp(c, PureDesign.Player.settingsMenuWidth), lp.width)
    }
}
