package com.luxysiv.puretube

import androidx.test.core.app.ApplicationProvider
import com.luxysiv.puretube.ui.home.HomeActivity
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Test tạm thời: khởi động HomeActivity giống lúc người dùng mở app để CI in
 * ra stack trace nếu màn hình đầu tiên crash. Có thể xoá sau Phase 1.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeActivityLaunchTest {

  @Test
  fun `home activity starts without crashing`() {
    ApplicationProvider.getApplicationContext<android.content.Context>()
    val controller = Robolectric.buildActivity(HomeActivity::class.java)
    controller.setup()
    shadowOf(controller.get().mainLooper).idle()
    assertFalse(controller.get().isFinishing)
  }
}
