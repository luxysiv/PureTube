package com.luxysiv.puretube

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Test tạm thời để CI in ra stack trace nếu layout khung trang mới không
 * inflate được trên thiết bị. Có thể xoá sau khi Phase 1 ổn định.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PageLayoutInflateTest {

  @Test
  fun `activity_page inflates with app theme`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val themed = ContextThemeWrapper(context, R.style.Theme_MyApplication)
    val view = LayoutInflater.from(themed).inflate(R.layout.activity_page, null)
    assertNotNull(view)
  }

  @Test
  fun `mini player view constructs with app theme`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val themed = ContextThemeWrapper(context, R.style.Theme_MyApplication)
    val view = com.luxysiv.puretube.ui.scaffold.MiniPlayerView(themed)
    assertNotNull(view)
  }
}
