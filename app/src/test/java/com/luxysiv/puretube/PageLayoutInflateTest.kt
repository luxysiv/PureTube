package com.luxysiv.puretube

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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

  @Test
  fun `playlist card view constructs with app theme`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val themed = ContextThemeWrapper(context, R.style.Theme_MyApplication)
    val view = com.luxysiv.puretube.ui.views.PlaylistCardView(themed)
    assertNotNull(view)
  }

  @Test
  fun `playlist detail view constructs with app theme`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val themed = ContextThemeWrapper(context, R.style.Theme_MyApplication)
    val view = com.luxysiv.puretube.ui.views.PlaylistNativeView(themed)
    assertNotNull(view)
  }

  @Test
  fun `library view renders playlist history without crashing`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val themed = ContextThemeWrapper(context, R.style.Theme_MyApplication)
    val view = com.luxysiv.puretube.ui.views.LibraryNativeView(themed)
    view.setContent(
      favorites = emptyList(),
      history = emptyList(),
      playlists = listOf(
        com.luxysiv.puretube.data.database.PlaylistHistoryEntity(
          playlistId = "PL1",
          title = "Danh sách",
          lastVideoId = "v1",
          lastVideoTitle = "Video 1",
          updatedAt = System.currentTimeMillis()
        )
      ),
      savedPlaylists = emptyList(),
      savedPlaylistIds = emptySet(),
      watchLater = emptyList()
    )
    assertNotNull(view)
  }

  @Test
  fun `library watch later renders saved playlists separately`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val themed = ContextThemeWrapper(context, R.style.Theme_MyApplication)
    val view = com.luxysiv.puretube.ui.views.LibraryNativeView(themed)
    view.selectTab(2)
    view.setContent(
      favorites = emptyList(),
      history = emptyList(),
      playlists = emptyList(),
      savedPlaylists = listOf(
        com.luxysiv.puretube.data.database.SavedPlaylistEntity(
          playlistId = "PL2",
          title = "Playlist đã lưu",
          videoCount = 3,
          savedAt = System.currentTimeMillis()
        )
      ),
      savedPlaylistIds = setOf("PL2"),
      watchLater = emptyList()
    )
    assertNotNull(view)
  }

  @Test
  fun `redesigned native pages inflate cleanly on phone and tablet widths`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val themed = ContextThemeWrapper(context, R.style.Theme_MyApplication)
    assertNotNull(com.luxysiv.puretube.ui.views.ChannelNativeView(themed))
    assertNotNull(com.luxysiv.puretube.ui.views.SearchNativeView(themed))
    assertNotNull(com.luxysiv.puretube.ui.views.SettingsNativeView(themed))
    assertNotNull(com.luxysiv.puretube.ui.views.SubscriptionsNativeView(themed))
    assertNotNull(com.luxysiv.puretube.ui.views.HomeNativeView(themed))
  }

  @Test
  @Config(sdk = [36], qualifiers = "w900dp-h700dp")
  fun `tablet layout metrics apply cleanly on expanded screen`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val themed = ContextThemeWrapper(context, R.style.Theme_MyApplication)
    assertNotNull(LayoutInflater.from(themed).inflate(R.layout.activity_page, null))
    assertNotNull(com.luxysiv.puretube.ui.views.HomeNativeView(themed))
    assertNotNull(com.luxysiv.puretube.ui.views.ChannelNativeView(themed))
    assertNotNull(com.luxysiv.puretube.ui.views.PlaylistNativeView(themed))
    assertNotNull(com.luxysiv.puretube.ui.views.LibraryNativeView(themed))
    assertNotNull(com.luxysiv.puretube.ui.views.SearchNativeView(themed))
    assertNotNull(com.luxysiv.puretube.ui.views.SettingsNativeView(themed))
  }

  @Test
  fun `home chips are vertically centered in 48dp mobile chip bar`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val themed = ContextThemeWrapper(context, R.style.Theme_MyApplication)
    val home = com.luxysiv.puretube.ui.views.HomeNativeView(themed)
    val chipBar = home.findViewById<android.view.View>(R.id.home_chip_bar)
    val chips = home.findViewById<android.view.View>(R.id.home_category_list)

    val density = themed.resources.displayMetrics.density
    assertEquals(48f * density, chipBar.layoutParams.height.toFloat(), 1f)
    assertEquals(8f * density, chips.paddingTop.toFloat(), 1f)
    assertEquals(8f * density, chips.paddingBottom.toFloat(), 1f)
  }

  @Test
  fun `home grid switches span count when content width changes on rotation`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val themed = ContextThemeWrapper(context, R.style.Theme_MyApplication)
    val home = com.luxysiv.puretube.ui.views.HomeNativeView(themed)
    val list = home.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.home_trending_list)

    home.updateLayoutMetrics(840)
    assertEquals(2, (list.layoutManager as androidx.recyclerview.widget.GridLayoutManager).spanCount)
    home.updateLayoutMetrics(360)
    assertEquals(1, (list.layoutManager as androidx.recyclerview.widget.GridLayoutManager).spanCount)
  }

  @Test
  fun `skeleton layouts and list skeleton grid match video list columns`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val themed = ContextThemeWrapper(context, R.style.Theme_MyApplication)
    assertNotNull(LayoutInflater.from(themed).inflate(R.layout.view_home_skeleton, null))
    assertNotNull(
      LayoutInflater.from(themed).inflate(R.layout.view_video_card_compact_skeleton, null)
    )
    assertNotNull(LayoutInflater.from(themed).inflate(R.layout.view_list_skeleton, null))

    val channel = com.luxysiv.puretube.ui.views.ChannelNativeView(themed)
    val playlist = com.luxysiv.puretube.ui.views.PlaylistNativeView(themed)
    val channelList = channel.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.channel_page_list)
    val channelSkeleton = channel.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.channel_page_skeleton)
    val playlistList = playlist.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.playlist_list)
    val playlistSkeleton = playlist.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.playlist_skeleton)

    for (widthDp in listOf(360, 800, 1010, 1400)) {
      channel.updateLayoutMetrics(widthDp)
      playlist.updateLayoutMetrics(widthDp)
      val expected = (channelList.layoutManager as androidx.recyclerview.widget.GridLayoutManager).spanCount
      assertEquals(expected, (channelSkeleton.layoutManager as androidx.recyclerview.widget.GridLayoutManager).spanCount)
      assertEquals(expected, (playlistList.layoutManager as androidx.recyclerview.widget.GridLayoutManager).spanCount)
      assertEquals(expected, (playlistSkeleton.layoutManager as androidx.recyclerview.widget.GridLayoutManager).spanCount)
    }
  }

  @Test
  @Config(sdk = [36], qualifiers = "w1280dp-h800dp")
  fun `home chips are vertically centered in 56dp desktop chip bar`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val themed = ContextThemeWrapper(context, R.style.Theme_MyApplication)
    val home = com.luxysiv.puretube.ui.views.HomeNativeView(themed)
    val chipBar = home.findViewById<android.view.View>(R.id.home_chip_bar)
    val chips = home.findViewById<android.view.View>(R.id.home_category_list)

    val density = themed.resources.displayMetrics.density
    assertEquals(56f * density, chipBar.layoutParams.height.toFloat(), 1f)
    assertEquals(12f * density, chips.paddingTop.toFloat(), 1f)
    assertEquals(12f * density, chips.paddingBottom.toFloat(), 1f)
  }
}
