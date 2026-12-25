package com.reevita.multidown.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TweetResponseParserTest {

    @Test
    fun parsesFxTwitterVideoFiltersM3u8DeduplicatesAndSortsDescending() {
        val json = """
            {
              "code": 200,
              "message": "OK",
              "tweet": {
                "id": "1845442658397049011",
                "text": "Mechazilla has caught the Super Heavy booster!",
                "author": {
                  "name": "SpaceX",
                  "screen_name": "SpaceX",
                  "avatar_url": "https://pbs.twimg.com/profile_images/1/avatar.jpg"
                },
                "media": {
                  "videos": [
                    {
                      "id": "1845442585206325256",
                      "type": "video",
                      "duration": 59.21,
                      "width": 1920,
                      "height": 1080,
                      "thumbnail_url": "https://pbs.twimg.com/thumb.jpg",
                      "url": "https://video.twimg.com/amplify_video/1/vid/avc1/1920x1080/hi.mp4?tag=16",
                      "formats": [
                        {"url": "https://video.twimg.com/amplify_video/1/pl/list.m3u8?tag=16", "container": "m3u8"},
                        {"url": "https://video.twimg.com/amplify_video/1/vid/avc1/640x360/lo.mp4?tag=16", "bitrate": 832000, "container": "mp4"},
                        {"url": "https://video.twimg.com/amplify_video/1/vid/avc1/1920x1080/hi.mp4?tag=16", "bitrate": 10368000, "container": "mp4"},
                        {"url": "https://video.twimg.com/amplify_video/1/vid/avc1/1280x720/md.mp4?tag=16", "bitrate": 2176000, "container": "mp4"}
                      ],
                      "variants": [
                        {"url": "https://video.twimg.com/amplify_video/1/pl/list.m3u8?tag=16", "bitrate": 0, "content_type": "application/x-mpegURL"},
                        {"url": "https://video.twimg.com/amplify_video/1/vid/avc1/1920x1080/hi.mp4?tag=16", "bitrate": 10368000, "content_type": "video/mp4"}
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val result = TweetResponseParser.parseFxTwitter(json, "fallback")
        assertNotNull(result)
        result!!
        assertEquals(SupportedPlatform.X, result.platform)
        assertEquals("@SpaceX", result.authorSubtitle)
        assertEquals(1, result.items.size)

        val video = result.items.first()
        assertFalse(video.isFromQuotedTweet)
        assertFalse(video.isGif)
        assertEquals(3, video.variants.size)
        assertEquals("1080p Full HD", video.variants[0].qualityLabel)
        assertEquals("1920×1080", video.variants[0].detailText)
        assertEquals(DownloadBackend.DIRECT_HTTP, video.variants[0].backend)
        assertEquals("720p HD", video.variants[1].qualityLabel)
        assertEquals("360p", video.variants[2].qualityLabel)
        assertTrue((video.variants[0].estimatedSizeBytes ?: 0L) > 70_000_000L)
    }

    @Test
    fun parsesFxTwitterQuotedTweetVideoAndGifFallback() {
        val quoteJson = """
            {
              "code": 200,
              "message": "OK",
              "tweet": {
                "id": "100",
                "text": "Alıntılandı",
                "author": {"name": "Ali", "screen_name": "ali"},
                "quote": {
                  "id": "200",
                  "media": {
                    "videos": [
                      {
                        "id": "gif_1",
                        "type": "gif",
                        "width": 480,
                        "height": 270,
                        "url": "https://video.twimg.com/tweet_video/sample.mp4"
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val result = TweetResponseParser.parseFxTwitter(quoteJson, "100")!!
        assertEquals(1, result.items.size)
        val video = result.items.first()
        assertTrue(video.isFromQuotedTweet)
        assertTrue(video.isGif)
        assertEquals(1, video.variants.size)
        assertEquals("GIF (MP4)", video.variants.first().qualityLabel)
    }

    @Test
    fun parsesFxTwitterTextOnlyTweetAndErrors() {
        val textOnly = """{"code":200,"message":"OK","tweet":{"id":"20","text":"just setting up my twttr","author":{"name":"jack","screen_name":"jack"}}}"""
        val parsed = TweetResponseParser.parseFxTwitter(textOnly, "20")
        assertNotNull(parsed)
        assertTrue(parsed!!.items.isEmpty())

        assertNull(TweetResponseParser.parseFxTwitter("""{"code":404,"message":"NOT_FOUND","tweet":null}""", "99"))
        assertNull(TweetResponseParser.parseFxTwitter("not-json", "99"))
    }

    @Test
    fun parsesVxTwitterVideoAndQuotedFallback() {
        val vxJson = """
            {
              "tweetID": "1845442658397049011",
              "text": "Quoted video",
              "user_name": "Reader",
              "user_screen_name": "reader",
              "media_extended": [],
              "qrt": {
                "tweetID": "1845442658397049000",
                "media_extended": [
                  {
                    "id_str": "vid_9",
                    "type": "video",
                    "url": "https://video.twimg.com/amplify_video/1/vid/avc1/1280x720/a.mp4",
                    "thumbnail_url": "https://pbs.twimg.com/t.jpg",
                    "duration_millis": 15000,
                    "size": {"width": 1280, "height": 720}
                  }
                ]
              }
            }
        """.trimIndent()

        val result = TweetResponseParser.parseVxTwitter(vxJson, "fallback")!!
        assertEquals("vxtwitter", result.sourceProvider)
        assertEquals(1, result.items.size)
        val video = result.items.first()
        assertTrue(video.isFromQuotedTweet)
        assertEquals(15.0, video.durationSeconds!!, 0.01)
        assertEquals("720p HD", video.variants.first().qualityLabel)
    }
}
