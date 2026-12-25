package com.reevita.multidown.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebMediaSnifferTest {

    @Test
    fun detectsDirectAndStreamingMedia() {
        val mp4 = WebMediaSniffer.inspectRequest("https://cdn.site.com/v/sample.mp4?exp=1", "Örnek Video", "https://site.com", "UA")
        assertNotNull(mp4)
        assertEquals("MP4", mp4!!.mimeOrExt)
        assertFalse(mp4.isHlsOrDash)

        val hls = WebMediaSniffer.inspectRequest("https://cdn.site.com/live/master.m3u8?auth=abc", "Canlı", "https://site.com", "UA")
        assertNotNull(hls)
        assertEquals("HLS (MP4)", hls!!.mimeOrExt)
        assertTrue(hls.isHlsOrDash)

        val mpd = WebMediaSniffer.inspectRequest("https://cdn.site.com/dash/manifest.mpd", null, null, null)
        assertNotNull(mpd)
        assertEquals("DASH (MP4)", mpd!!.mimeOrExt)
        assertTrue(mpd.isHlsOrDash)

        val mp3 = WebMediaSniffer.inspectRequest("https://cdn.site.com/audio/track.mp3", "Parça", null, null)
        assertNotNull(mp3)
        assertEquals("MP3", mp3!!.mimeOrExt)
    }

    @Test
    fun ignoresSegmentsStaticAssetsAdsAndNonHttpUrls() {
        assertNull(WebMediaSniffer.inspectRequest("https://cdn.site.com/hls/chunk_001.ts", null, null, null))
        assertNull(WebMediaSniffer.inspectRequest("https://cdn.site.com/dash/seg-4.m4s", null, null, null))
        assertNull(WebMediaSniffer.inspectRequest("https://cdn.site.com/app.js", null, null, null))
        assertNull(WebMediaSniffer.inspectRequest("https://cdn.site.com/thumb.webp", null, null, null))
        assertNull(WebMediaSniffer.inspectRequest("https://www.google-analytics.com/collect.mp4", null, null, null))
        assertNull(WebMediaSniffer.inspectRequest("blob:https://site.com/uuid-1234", null, null, null))
    }

    @Test
    fun blocksYouTubeStreamsWhenFeatureFlagDisabled() {
        assertFalse(FeatureFlags.ENABLE_YOUTUBE)
        assertNull(
            WebMediaSniffer.inspectRequest(
                url = "https://rr1---sn-abc.googlevideo.com/videoplayback.mp4",
                pageTitle = "Video",
                referer = "https://www.example.com",
                userAgent = "UA"
            )
        )
        assertNull(
            WebMediaSniffer.inspectRequest(
                url = "https://cdn.example.com/stream.mp4",
                pageTitle = "Video",
                referer = "https://m.youtube.com/watch?v=abc",
                userAgent = "UA"
            )
        )
    }
}
