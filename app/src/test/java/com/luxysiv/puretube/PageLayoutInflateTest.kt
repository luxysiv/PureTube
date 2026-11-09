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
 * Kiểm thử hồi quy: khung trang và mini player phải inflate được với theme ứng
 * dụng, tránh lỗi khởi động do layout.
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
