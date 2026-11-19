package com.luxysiv.puretube.data.repository

import com.luxysiv.puretube.data.model.SearchItem
import com.luxysiv.puretube.data.model.SearchPage
import com.luxysiv.puretube.data.model.VideoItem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Kiểm tra parse kết quả tìm kiếm và token continuation (không cần mạng). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YouTubeWebDataSourceSearchTest {

    @Test
    fun `parses search items and continuation token for infinite results`() {
        val root = JSONObject(
            """
            {
              "contents": {
                "twoColumnSearchResultsRenderer": {
                  "primaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "itemSectionRenderer": {
                            "contents": [
                              {
                                "videoRenderer": {
                                  "videoId": "abcdefghijk",
                                  "title": { "simpleText": "Video đầu tiên" },
                                  "ownerText": { "runs": [ { "text": "Kênh A" } ] },
                                  "viewCountText": { "simpleText": "1.234 lượt xem" },
                                  "publishedTimeText": { "simpleText": "2 ngày trước" },
                                  "lengthText": { "simpleText": "12:34" }
                                }
                              }
                            ]
                          }
                        },
                        {
                          "continuationItemRenderer": {
                            "continuationEndpoint": {
                              "continuationCommand": { "token": "next-search-page" }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
            """.trimIndent()
        )

        val page = YouTubeWebDataSource.parseSearchPage(root)

        assertEquals("next-search-page", page.nextToken)
        assertTrue(page.hasMore)
        assertEquals(1, page.items.size)
        val video = (page.items.first() as SearchItem.Video).video
        assertEquals("abcdefghijk", video.id)
        assertEquals("Video đầu tiên", video.title)
        assertEquals("Kênh A", video.channelTitle)
    }

    @Test
    fun `parses appended continuation response with a newer token`() {
        val root = JSONObject(
            """
            {
              "onResponseReceivedActions": [
                {
                  "appendContinuationItemsAction": {
                    "continuationItems": [
                      {
                        "videoRenderer": {
                          "videoId": "abcdefghijl",
                          "title": { "simpleText": "Video tiếp theo" }
                        }
                      },
                      {
                        "continuationItemRenderer": {
                          "continuationEndpoint": {
                            "continuationCommand": { "token": "page-three" }
                          }
                        }
                      }
                    ]
                  }
                }
              ]
            }
            """.trimIndent()
        )

        val page = YouTubeWebDataSource.parseSearchPage(root)

        assertEquals("page-three", page.nextToken)
        assertEquals(1, page.items.size)
        assertEquals("abcdefghijl", (page.items.first() as SearchItem.Video).video.id)
    }

    @Test
    fun `keeps continuation token when limiting a search page`() {
        val page = SearchPage(
            items = listOf(
                SearchItem.Video(
                    VideoItem(
                        id = "abcdefghijk",
                        title = "Video",
                        channelTitle = "Kênh A"
                    )
                )
            ),
            nextToken = "next-search-page"
        )

        val trimmed = page.take(0)

        assertTrue(trimmed.items.isEmpty())
        assertEquals("next-search-page", trimmed.nextToken)
        assertTrue(trimmed.hasMore)
    }
}
