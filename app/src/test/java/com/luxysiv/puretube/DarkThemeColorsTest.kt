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
        "Màu $colorRes phải tối trong chế độ tối, thực tế ${Color.toHexString(color)}",
        Color.luminance(color) < 0.2f
      )
    }

    // Chip được chọn có nền sáng + chữ pure_surface tối (ngược với chế độ sáng).
    assertTrue(Color.luminance(ContextCompat.getColor(context, R.color.pure_chip_selected)) > 0.7f)
    assertTrue(Color.luminance(ContextCompat.getColor(context, R.color.pure_on_surface)) > 0.7f)
  }
}
