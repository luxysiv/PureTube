package com.luxysiv.puretube

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Kiểm thử hồi quy: mọi màu nền/chip/shimmer dùng trong chế độ tối phải có bản
 * tối riêng, không được rơi về màu trắng/xám sáng từ values/colors.xml.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "night")
class DarkThemeColorsTest {

  @Test
  fun `night resources resolve dark surfaces and high contrast selected chip`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals(
      Configuration.UI_MODE_NIGHT_YES,
      context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    )

    val darkSurfaces = listOf(
      R.color.pure_background,
      R.color.pure_surface,
      R.color.pure_chip_background,
      R.color.pure_shimmer_base,
      R.color.pure_shimmer_highlight,
      R.color.pure_up_next_surface,
      R.color.pure_up_next_icon,
      R.color.pure_mix_stack_1,
      R.color.pure_mix_stack_2
    )
    darkSurfaces.forEach { colorRes ->
      val color = ContextCompat.getColor(context, colorRes)
      assertTrue(
        "Màu $colorRes phải tối trong chế độ tối, thực tế #${color.toString(16)}",
        Color.luminance(color) < 0.2f
      )
    }

    // Chip được chọn có nền sáng + chữ pure_surface tối (ngược với chế độ sáng).
    assertTrue(Color.luminance(ContextCompat.getColor(context, R.color.pure_chip_selected)) > 0.7f)
    assertTrue(Color.luminance(ContextCompat.getColor(context, R.color.pure_on_surface)) > 0.7f)

    // Tương phản chữ trên các nền đặc phải đạt WCAG AA (4.5:1).
    assertTrue(
      "Nút đặc phải đạt AA",
      contrast(R.color.pure_primary, R.color.pure_on_primary) >= 4.5
    )
    assertTrue(
      "Chip chọn ở Đăng ký phải đạt AA",
      contrast(R.color.pure_chip_selected, R.color.pure_surface) >= 4.5
    )
    assertTrue(
      "Huy hiệu LIVE phải đạt AA",
      contrast(R.color.pure_player_live_badge, R.color.pure_player_on_scrim) >= 4.5
    )
  }

  private fun contrast(backgroundRes: Int, foregroundRes: Int): Double {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val a = Color.luminance(ContextCompat.getColor(context, backgroundRes)).toDouble()
    val b = Color.luminance(ContextCompat.getColor(context, foregroundRes)).toDouble()
    return (kotlin.math.max(a, b) + 0.05) / (kotlin.math.min(a, b) + 0.05)
  }
}

/** Huy hiệu LIVE và màu đỏ nút đặc ở chế độ sáng cũng phải đạt AA. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "notnight")
class DayThemeContrastTest {
  @Test
  fun `filled button and live badge meet AA in day mode`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val primary = ContextCompat.getColor(context, R.color.pure_primary)
    val onPrimary = ContextCompat.getColor(context, R.color.pure_on_primary)
    val live = ContextCompat.getColor(context, R.color.pure_player_live_badge)
    val onScrim = ContextCompat.getColor(context, R.color.pure_player_on_scrim)

    fun ratio(bg: Int, fg: Int): Double {
      val a = Color.luminance(bg).toDouble()
      val b = Color.luminance(fg).toDouble()
      return (kotlin.math.max(a, b) + 0.05) / (kotlin.math.min(a, b) + 0.05)
    }
    assertTrue("Nút đặc sáng", ratio(primary, onPrimary) >= 4.5)
    assertTrue("Huy hiệu LIVE sáng", ratio(live, onScrim) >= 4.5)
    // Đỏ nhãn hiệu YouTube (.ytp-live-badge::before / --static-brand-red).
    assertTrue("Huy hiệu LIVE không đổi giữa sáng/tối", live == Color.parseColor("#E1002D"))
  }
}
