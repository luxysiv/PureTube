package com.luxysiv.puretube.ui.player

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.luxysiv.puretube.R
import com.luxysiv.puretube.data.model.VideoItem
import com.luxysiv.puretube.player.AutoPlayMode
import com.luxysiv.puretube.player.PlaybackPosition
import com.luxysiv.puretube.player.PurePlayerState
import com.luxysiv.puretube.ui.design.PureDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * Khoá bố cục HUD theo ĐÚNG hai biến thể trong hai file watch `.mht`:
 * - PC `ytp-delhi-modern` (không scrim gradient): thanh tua 6dp `bottom: 72px`,
 *   chrome 72dp/64dp, volume ngang, pill frosted bo 28dp, menu bo 12dp.
 * - Mobile `ytm-watch-player-controls` (`new-controls bigbar`): 3 dải riêng,
 *   thanh tua 3dp lề 30px sát đáy với scrim riêng, chấm tua 12/16dp chỉ hiện
 *   khi kéo, overlay mũi tên khi vuốt ngang.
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

    private fun state(isPlaying: Boolean = false) = PurePlayerState(
        currentVideo = VideoItem(id = "v1", title = "Video", channelTitle = "Kênh"),
        isPlaying = isPlaying
    )

    private fun render(hud: PlayerHudView, isPlaying: Boolean = false) {
        hud.render(
            state = state(isPlaying),
            autoPlayMode = AutoPlayMode.NEXT,
            hasMix = false,
            isLive = false,
            failure = null
        )
    }

    private fun dispatchTap(hud: PlayerHudView, x: Float, downTime: Long, y: Float = 100f) {
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(downTime, downTime + 50L, MotionEvent.ACTION_UP, x, y, 0)
        hud.dispatchTouchEvent(down)
        hud.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    @Test
    fun `hud tokens match dimens resources`() {
        val c = context()
        val r = c.resources
        val p = PureDesign.Player
        assertEquals(dp(c, p.chromeBottomFull), r.getDimensionPixelSize(R.dimen.pure_player_chrome_bottom_full))
        assertEquals(dp(c, p.chromeBottomCompact), r.getDimensionPixelSize(R.dimen.pure_player_chrome_bottom_compact))
        assertEquals(dp(c, p.chromeInset), r.getDimensionPixelSize(R.dimen.pure_player_chrome_inset))
        assertEquals(dp(c, p.progressHeight), r.getDimensionPixelSize(R.dimen.pure_player_progress_height))
        assertEquals(dp(c, p.progressTouchHeight), r.getDimensionPixelSize(R.dimen.pure_player_progress_touch))
        assertEquals(dp(c, p.pillHeightFull), r.getDimensionPixelSize(R.dimen.pure_player_pill_height_full))
        assertEquals(dp(c, p.pillHeightCompact), r.getDimensionPixelSize(R.dimen.pure_player_pill_height_compact))
        assertEquals(dp(c, p.pillRadius), r.getDimensionPixelSize(R.dimen.pure_player_pill_radius))
        assertEquals(dp(c, p.volumeSliderWidth), r.getDimensionPixelSize(R.dimen.pure_player_volume_slider))
        assertEquals(dp(c, p.settingsRadius), r.getDimensionPixelSize(R.dimen.pure_player_settings_radius))
        assertEquals(dp(c, p.settingsItemHeight), r.getDimensionPixelSize(R.dimen.pure_player_settings_item))
        assertEquals(dp(c, p.settingsMenuRight), r.getDimensionPixelSize(R.dimen.pure_player_settings_right))
        assertEquals(dp(c, p.settingsMenuBottom), r.getDimensionPixelSize(R.dimen.pure_player_settings_bottom))
        assertEquals(dp(c, p.settingsMenuBottomCompact), r.getDimensionPixelSize(R.dimen.pure_player_settings_bottom_compact))
        assertEquals(dp(c, p.settingsPopupPadding), r.getDimensionPixelSize(R.dimen.pure_player_settings_popup_padding))
        assertEquals(dp(c, p.settingsContentMaxWidth), r.getDimensionPixelSize(R.dimen.pure_player_settings_content_max))
        assertEquals(dp(c, p.settingsMenuWidth), r.getDimensionPixelSize(R.dimen.pure_player_settings_menu_width))
        assertEquals(dp(c, p.mobileTopInset), r.getDimensionPixelSize(R.dimen.pure_player_mobile_top_inset))
        assertEquals(dp(c, p.mobileTopIcon), r.getDimensionPixelSize(R.dimen.pure_player_mobile_top_icon))
        assertEquals(dp(c, p.mobileTopIconPadding), r.getDimensionPixelSize(R.dimen.pure_player_mobile_top_icon_padding))
        assertEquals(dp(c, p.mobileCenterPlay), r.getDimensionPixelSize(R.dimen.pure_player_mobile_center_play))
        assertEquals(dp(c, p.mobileCenterSpacing), r.getDimensionPixelSize(R.dimen.pure_player_mobile_center_spacing))
        assertEquals(dp(c, p.mobilePrevNext), r.getDimensionPixelSize(R.dimen.pure_player_mobile_prev_next))
        assertEquals(dp(c, p.mobilePrevNextCircle), r.getDimensionPixelSize(R.dimen.pure_player_mobile_prev_next_circle))
        assertEquals(dp(c, p.mobileBottomInset), r.getDimensionPixelSize(R.dimen.pure_player_mobile_bottom_inset))
        assertEquals(dp(c, p.mobileBottomHeight), r.getDimensionPixelSize(R.dimen.pure_player_mobile_bottom_height))
        assertEquals(dp(c, p.mobileTimePillHeight), r.getDimensionPixelSize(R.dimen.pure_player_mobile_time_pill_height))
        assertEquals(dp(c, p.mobileTimePillRadius), r.getDimensionPixelSize(R.dimen.pure_player_mobile_time_pill_radius))
        assertEquals(dp(c, p.mobileProgressInset), r.getDimensionPixelSize(R.dimen.pure_player_mobile_progress_inset))
        assertEquals(dp(c, p.mobileProgressHeight), r.getDimensionPixelSize(R.dimen.pure_player_mobile_progress_height))
        assertEquals(dp(c, p.mobileProgressTrack), r.getDimensionPixelSize(R.dimen.pure_player_mobile_progress_track))
        assertEquals(dp(c, p.mobilePlayheadDot), r.getDimensionPixelSize(R.dimen.pure_player_mobile_playhead))
        assertEquals(dp(c, p.mobilePlayheadDotDragging), r.getDimensionPixelSize(R.dimen.pure_player_mobile_playhead_large))
        assertEquals(dp(c, p.mobileSeekArrow), r.getDimensionPixelSize(R.dimen.pure_player_mobile_seek_arrow))
        assertEquals(dp(c, p.mobileSeekOverlayInset), r.getDimensionPixelSize(R.dimen.pure_player_mobile_seek_overlay_inset))
        assertEquals(dp(c, p.mobileSeekOverlayGap), r.getDimensionPixelSize(R.dimen.pure_player_mobile_seek_overlay_gap))
    }

    @Test
    @Config(sdk = [36], qualifiers = "w840dp-h412dp-land")
    fun `desktop variant keeps delhi geometry without gradient scrim`() {
        val c = context()
        val hud = PlayerHudView(c)
        render(hud)
        assertTrue(hud.isDesktopVariant)
        assertEquals(View.VISIBLE, hud.findViewById<View>(R.id.hud_desktop_variant).visibility)
        assertEquals(View.GONE, hud.findViewById<View>(R.id.hud_mobile_variant).visibility)

        val bottom = hud.findViewById<LinearLayout>(R.id.hud_bottom_controls)
        assertEquals(LinearLayout.VERTICAL, bottom.orientation)
        assertEquals(2, bottom.childCount)
        assertEquals(R.id.hud_seek_container, bottom.getChildAt(0).id)
        assertEquals(R.id.hud_button_row, bottom.getChildAt(1).id)

        val p = PureDesign.Player
        val row = hud.findViewById<View>(R.id.hud_button_row)
        assertTrue(hud.findViewById<View>(R.id.hud_time_pill).parent === row)
        assertEquals(dp(c, p.chromeBottomFull), row.layoutParams.height)
        assertEquals(dp(c, p.progressTouchHeight), hud.findViewById<View>(R.id.hud_seek_container).layoutParams.height)
        // Rãnh 6dp nằm sát mép dưới của SeekBar 48dp (`bottom: 72px`).
        val seek = hud.findViewById<PlayerSeekBar>(R.id.hud_seek)
        assertEquals(dp(c, p.progressTouchHeight), seek.layoutParams.height)
        assertEquals(dp(c, p.progressTouchHeight - p.progressHeight), seek.paddingTop)
        assertEquals(0, seek.paddingBottom)
        assertNotNull(hud.findViewById<View>(R.id.hud_mute))
        assertNotNull(hud.findViewById<View>(R.id.hud_volume_seek))
        // PC Delhi tắt gradient scrim (`ytp-disable-bottom-gradient`): nhánh
        // PC chỉ có top chrome, nút play giữa và chrome dưới, không có scrim.
        val desktop = hud.findViewById<View>(R.id.hud_desktop_variant) as android.view.ViewGroup
        assertEquals(3, desktop.childCount)
        assertEquals(R.id.hud_top_bar, desktop.getChildAt(0).id)
        assertEquals(R.id.hud_center_controls, desktop.getChildAt(1).id)
        assertEquals(R.id.hud_bottom_controls, desktop.getChildAt(2).id)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w840dp-h412dp-land")
    fun `compact mode uses xsmall chrome and hides prev next`() {
        val c = context()
        val hud = PlayerHudView(c)
        render(hud)
        hud.setCompactMode(true)

        val p = PureDesign.Player
        assertEquals(dp(c, p.chromeBottomCompact), hud.findViewById<View>(R.id.hud_button_row).layoutParams.height)
        assertEquals(dp(c, p.pillHeightCompact), hud.findViewById<View>(R.id.hud_time_pill).layoutParams.height)
        assertEquals(dp(c, p.pillHeightCompact), hud.findViewById<View>(R.id.hud_right_controls).layoutParams.height)
        assertEquals(View.GONE, hud.findViewById<View>(R.id.hud_transport_pill).visibility)

        hud.setCompactMode(false)
        assertEquals(dp(c, p.chromeBottomFull), hud.findViewById<View>(R.id.hud_button_row).layoutParams.height)
        assertEquals(dp(c, p.pillHeightFull), hud.findViewById<View>(R.id.hud_time_pill).layoutParams.height)
        assertEquals(View.VISIBLE, hud.findViewById<View>(R.id.hud_transport_pill).visibility)
    }

    @Test
    fun `mobile variant keeps three separate bands and thirty dp inset seek bar`() {
        val c = context()
        val hud = PlayerHudView(c)
        render(hud)
        assertFalse(hud.isDesktopVariant)
        assertEquals(View.VISIBLE, hud.findViewById<View>(R.id.hud_mobile_variant).visibility)
        assertEquals(View.GONE, hud.findViewById<View>(R.id.hud_desktop_variant).visibility)

        val p = PureDesign.Player
        val topLp = hud.findViewById<View>(R.id.hud_mobile_top).layoutParams as android.widget.FrameLayout.LayoutParams
        assertEquals(android.view.Gravity.TOP or android.view.Gravity.END, topLp.gravity)
        assertEquals(dp(c, p.mobileTopInset), topLp.rightMargin)
        assertEquals(dp(c, p.mobileTopIcon), hud.findViewById<View>(R.id.hud_mobile_top).layoutParams.height)

        assertEquals(dp(c, p.mobileCenterPlay), hud.findViewById<View>(R.id.hud_mobile_play_pause).layoutParams.width)
        assertEquals(dp(c, p.mobileCenterSpacing),
            (hud.findViewById<View>(R.id.hud_mobile_play_pause).layoutParams as ViewGroup.MarginLayoutParams).leftMargin)
        assertEquals(dp(c, p.mobileTopIconPadding), hud.findViewById<View>(R.id.hud_mobile_captions).paddingLeft)

        val bottomLp = hud.findViewById<View>(R.id.hud_mobile_bottom).layoutParams as android.widget.FrameLayout.LayoutParams
        assertEquals(android.view.Gravity.BOTTOM, bottomLp.gravity)
        assertEquals(dp(c, p.mobileBottomInset), bottomLp.bottomMargin)
        assertEquals(dp(c, p.mobileBottomHeight), bottomLp.height)
        assertEquals(dp(c, p.mobileTimeLeft),
            hud.findViewById<View>(R.id.hud_mobile_time_row).paddingLeft)
        assertEquals(dp(c, p.mobileTimeRight),
            hud.findViewById<View>(R.id.hud_mobile_time_row).paddingRight)
        assertEquals(dp(c, p.mobileTimePillHeight),
            hud.findViewById<View>(R.id.hud_mobile_time_pill).layoutParams.height)
        assertEquals(dp(c, p.mobileFullscreenInset),
            (hud.findViewById<View>(R.id.hud_mobile_fullscreen).layoutParams as android.widget.FrameLayout.LayoutParams).rightMargin)
        assertEquals(dp(c, p.mobilePrevNextIconPadding),
            hud.findViewById<View>(R.id.hud_mobile_fullscreen).paddingLeft)

        val progressLp = hud.findViewById<View>(R.id.hud_mobile_progress).layoutParams as android.widget.FrameLayout.LayoutParams
        assertEquals(android.view.Gravity.BOTTOM, progressLp.gravity)
        assertEquals(dp(c, p.mobileProgressHeight), progressLp.height)
        assertEquals(dp(c, p.mobileProgressInset),
            (hud.findViewById<View>(R.id.hud_mobile_seek).layoutParams as android.widget.FrameLayout.LayoutParams).leftMargin)
        val seek = hud.findViewById<PlayerSeekBar>(R.id.hud_mobile_seek)
        assertEquals(dp(c, (p.mobileProgressHeight - p.mobileProgressTrack) / 2), seek.paddingTop)
        assertEquals(0, seek.thumb.alpha)
        assertNotNull(hud.findViewById<View>(R.id.hud_mobile_progress_scrim))
        assertNotNull(hud.findViewById<View>(R.id.hud_mobile_seek_overlay))
        assertEquals(dp(c, p.mobileSeekOverlayInset),
            (hud.findViewById<View>(R.id.hud_mobile_seek_back_group).layoutParams as android.widget.FrameLayout.LayoutParams).leftMargin)

        // Dải giữa hiện cùng HUD khi tap đơn, kể cả lúc video đang phát.
        render(hud, isPlaying = true)
        hud.hideControlsForMinimize()
        ShadowLooper.idleMainLooper()
        hud.showControlsAfterMinimizeCancel()
        ShadowLooper.idleMainLooper(1500, TimeUnit.MILLISECONDS)
        assertEquals(1f, hud.findViewById<View>(R.id.hud_mobile_middle).alpha, 0.01f)
        assertTrue(hud.findViewById<View>(R.id.hud_mobile_play_pause).isClickable)
    }

    @Test
    fun `single tap while playing reveals mobile progress and middle transport controls`() {
        val c = context()
        val hud = PlayerHudView(c)
        render(hud, isPlaying = true)
        hud.hideControlsForMinimize()
        ShadowLooper.idleMainLooper()

        val down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 100f, 100f, 0)
        val up = MotionEvent.obtain(0L, 50L, MotionEvent.ACTION_UP, 100f, 100f, 0)
        hud.dispatchTouchEvent(down)
        hud.dispatchTouchEvent(up)
        // Chạy xác nhận tap đơn (~300ms) và fade-in 700ms, trước hẹn tự ẩn 3.5s.
        ShadowLooper.idleMainLooper(1500, TimeUnit.MILLISECONDS)

        assertEquals(View.VISIBLE, hud.findViewById<View>(R.id.hud_mobile_progress).visibility)
        assertEquals(View.VISIBLE, hud.findViewById<View>(R.id.hud_mobile_bottom).visibility)
        val middle = hud.findViewById<View>(R.id.hud_mobile_middle)
        assertEquals(View.VISIBLE, middle.visibility)
        assertEquals(1f, middle.alpha, 0.01f)
        listOf(R.id.hud_mobile_previous, R.id.hud_mobile_play_pause, R.id.hud_mobile_next)
            .forEach { id -> assertTrue(hud.findViewById<View>(id).isClickable) }
        down.recycle()
        up.recycle()
    }

    @Test
    fun `smart double tap seek hides progress bar and controls`() {
        val c = context()
        val hud = PlayerHudView(c)
        render(hud, isPlaying = true)
        hud.renderPosition(PlaybackPosition(currentSeconds = 10f, durationSeconds = 120f))
        hud.hideControlsForMinimize()
        ShadowLooper.idleMainLooper()

        // Tap đơn bật HUD, rồi double-tap bên phải để tua 10 giây.
        dispatchTap(hud, x = 100f, downTime = 1000L)
        ShadowLooper.idleMainLooper(1500, TimeUnit.MILLISECONDS)
        assertEquals(View.VISIBLE, hud.findViewById<View>(R.id.hud_mobile_progress).visibility)

        val seekX = hud.width * 0.9f + 10f
        dispatchTap(hud, x = seekX, downTime = 3000L)
        dispatchTap(hud, x = seekX, downTime = 3150L)

        assertEquals(View.GONE, hud.findViewById<View>(R.id.hud_mobile_progress).visibility)
        assertEquals(View.GONE, hud.findViewById<View>(R.id.hud_mobile_bottom).visibility)
        assertEquals(View.GONE, hud.findViewById<View>(R.id.hud_mobile_top).visibility)
        assertEquals(View.GONE, hud.findViewById<View>(R.id.hud_mobile_middle).visibility)
        // Chỉ feedback mũi tên + số giây được hiện.
        assertEquals(View.VISIBLE, hud.findViewById<View>(R.id.hud_mobile_seek_overlay).visibility)
        assertEquals(View.VISIBLE, hud.findViewById<View>(R.id.hud_mobile_seek_forward_group).visibility)

        // Tap trong cửa sổ cộng dồn không làm HUD ló ra.
        dispatchTap(hud, x = 100f, downTime = 4200L)
        ShadowLooper.idleMainLooper(1500, TimeUnit.MILLISECONDS)
        assertEquals(View.GONE, hud.findViewById<View>(R.id.hud_mobile_progress).visibility)
        assertEquals(View.GONE, hud.findViewById<View>(R.id.hud_mobile_bottom).visibility)

        // Hết cửa sổ thông minh, tap đơn bật lại HUD bình thường.
        dispatchTap(hud, x = 100f, downTime = 6000L)
        ShadowLooper.idleMainLooper(1500, TimeUnit.MILLISECONDS)
        assertEquals(View.VISIBLE, hud.findViewById<View>(R.id.hud_mobile_progress).visibility)
    }

    @Test
    fun `smart double tap seek can be disabled`() {
        val c = context()
        val hud = PlayerHudView(c)
        hud.smartDoubleTapSeek = false
        render(hud, isPlaying = true)
        hud.renderPosition(PlaybackPosition(currentSeconds = 10f, durationSeconds = 120f))
        hud.hideControlsForMinimize()
        ShadowLooper.idleMainLooper()

        dispatchTap(hud, x = 100f, downTime = 1000L)
        ShadowLooper.idleMainLooper(1500, TimeUnit.MILLISECONDS)
        val seekX = hud.width * 0.9f + 10f
        dispatchTap(hud, x = seekX, downTime = 3000L)
        dispatchTap(hud, x = seekX, downTime = 3150L)

        assertEquals(View.VISIBLE, hud.findViewById<View>(R.id.hud_mobile_progress).visibility)
        assertEquals(View.VISIBLE, hud.findViewById<View>(R.id.hud_mobile_seek_overlay).visibility)
    }

    @Test
    fun `state renders never flash hidden mobile controls back on`() {
        val c = context()
        val hud = PlayerHudView(c)
        render(hud, isPlaying = true)
        hud.hideControlsForMinimize()
        ShadowLooper.idleMainLooper()
        val progress = hud.findViewById<View>(R.id.hud_mobile_progress)
        val bottom = hud.findViewById<View>(R.id.hud_mobile_bottom)
        assertEquals(View.GONE, progress.visibility)
        assertEquals(View.GONE, bottom.visibility)

        // Mỗi lần state đổi (buffering / play-pause / duration) đều gọi render();
        // không được làm hud_mobile_progress hiện lên rồi tự ẩn theo chu kỳ.
        repeat(4) { index ->
            render(hud, isPlaying = index % 2 == 0)
            ShadowLooper.idleMainLooper()
            assertEquals(View.GONE, progress.visibility)
            assertEquals(View.GONE, bottom.visibility)
            assertEquals(1f, progress.alpha, 0.01f)
        }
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
        assertEquals(
            ContextCompat.getColor(c, R.color.pure_player_track_desktop),
            android.graphics.Color.parseColor("#99282828")
        )
        assertEquals(
            ContextCompat.getColor(c, R.color.pure_player_scrim_mobile_60),
            android.graphics.Color.parseColor("#99000000")
        )
    }

    @Test
    @Config(sdk = [36], qualifiers = "w840dp-h412dp-land")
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
            dp(c, PureDesign.Player.chromeBottomFull + PureDesign.Player.progressHeight),
            lp.bottomMargin
        )
        assertEquals(dp(c, PureDesign.Player.settingsMenuWidth), lp.width)
    }

    @Test
    fun `mobile settings menu clears the mobile bottom band`() {
        val c = context()
        val card = PlayerSettingsCardView(c)
        card.setMobileVariant(true)
        val cardShell = card.content.parent?.parent?.parent as View
        val lp = cardShell.layoutParams as android.widget.FrameLayout.LayoutParams
        val p = PureDesign.Player
        assertEquals(
            dp(c, p.mobileBottomInset + p.mobileBottomHeight + PureDesign.Space.sm),
            lp.bottomMargin
        )
    }
}
