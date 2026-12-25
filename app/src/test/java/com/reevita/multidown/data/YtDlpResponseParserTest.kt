package com.reevita.multidown.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpResponseParserTest {

    @Test
    fun parsesYoutubeDashFormatsMergesAudioAndAppendsMp3() {
        val json = """
            {"id":"dQw4w9WgXcQ","title":"Demo Video","uploader":"DemoChannel","uploader_id":"@demochannel","extractor_key":"Youtube","duration":100,"thumbnail":"https://i.ytimg.com/vi/1/hq.jpg","webpage_url":"https://www.youtube.com/watch?v=dQw4w9WgXcQ","formats":[{"format_id":"sb0","ext":"mhtml","protocol":"mhtml","vcodec":"none","acodec":"none"},{"format_id":"140","ext":"m4a","vcodec":"none","acodec":"mp4a.40.2","abr":128,"filesize":1600000},{"format_id":"18","ext":"mp4","vcodec":"avc1.42001E","acodec":"mp4a.40.2","width":640,"height":360,"tbr":500,"filesize":6250000},{"format_id":"136","ext":"mp4","vcodec":"avc1.4d401f","acodec":"none","width":1280,"height":720,"tbr":1500,"filesize":18750000},{"format_id":"137","ext":"mp4","vcodec":"avc1.640028","acodec":"none","width":1920,"height":1080,"tbr":3500,"filesize":43750000}]}
        """.trimIndent()

        val result = YtDlpResponseParser.parseDumpJson(json, "https://youtu.be/dQw4w9WgXcQ", SupportedPlatform.YOUTUBE)
        assertNotNull(result)
        result!!
        assertEquals(SupportedPlatform.YOUTUBE, result.platform)
        assertEquals("Demo Video", result.title)
        assertEquals("DemoChannel", result.authorName)
        assertEquals(1, result.items.size)

        val variants = result.items.first().variants
        assertEquals(4, variants.size) // 1080p, 720p, 360p, MP3
        assertEquals("1080p Full HD", variants[0].qualityLabel)
        assertTrue(variants[0].formatSelector!!.contains("137+bestaudio"))
        assertEquals(43750000L + 1600000L, variants[0].estimatedSizeBytes)
        assertEquals("720p HD", variants[1].qualityLabel)
        assertEquals("360p", variants[2].qualityLabel)
        assertEquals("18", variants[2].formatSelector) // muxed format kept directly
        assertTrue(variants[3].isAudioOnly)
        assertEquals("Ses (MP3)", variants[3].qualityLabel)
        assertEquals("mp3", variants[3].ext)
    }

    @Test
    fun parsesPortraitReelsAndInstagramCarouselMultiLineJson() {
        val line1 = """{"id":"ig1","title":"Reel 1","uploader":"user1","extractor_key":"Instagram","duration":12,"width":1080,"height":1920,"formats":[{"format_id":"v1","ext":"mp4","vcodec":"avc1","acodec":"mp4a","width":1080,"height":1920,"tbr":2000}]}"""
        val line2 = """{"id":"ig2","title":"Reel 2","uploader":"user1","extractor_key":"Instagram","duration":8,"width":720,"height":1280,"formats":[{"format_id":"v2","ext":"mp4","vcodec":"avc1","acodec":"mp4a","width":720,"height":1280,"tbr":1200}]}"""
        val stdout = "WARNING: harmless line\n$line1\n$line2"

        val result = YtDlpResponseParser.parseDumpJson(stdout, "https://www.instagram.com/p/abc/", SupportedPlatform.INSTAGRAM)!!
        assertEquals(2, result.items.size)
        assertEquals("1080p Full HD", result.items[0].variants.first().qualityLabel)
        assertEquals("720p HD", result.items[1].variants.first().qualityLabel)
    }

    @Test
    fun parsesGenericWebsiteWithFallbackWhenNoFormatsArray() {
        val json = """{"id":"vid1","title":"Haber Videosu","extractor_key":"generic","url":"https://example.com/stream.m3u8","webpage_url":"https://example.com/haber"}"""
        val result = YtDlpResponseParser.parseDumpJson(json, "https://example.com/haber", SupportedPlatform.WEB)!!
        assertEquals(SupportedPlatform.WEB, result.platform)
        assertEquals("En İyi Kalite (MP4)", result.items.first().variants.first().qualityLabel)
        assertEquals("bestvideo+bestaudio/best", result.items.first().variants.first().formatSelector)
    }

    @Test
    fun translatesCommonErrorsToTurkish() {
        assertTrue(YtDlpResponseParser.translateError("ERROR: This video is DRM protected").contains("DRM"))
        assertTrue(YtDlpResponseParser.translateError("ERROR: Sign in to confirm you're not a bot").contains("giriş"))
        assertTrue(YtDlpResponseParser.translateError("ERROR: Private video").contains("gizli"))
        assertTrue(YtDlpResponseParser.translateError("ERROR: Video unavailable").contains("bulunamadı"))
        assertTrue(YtDlpResponseParser.translateError("ERROR: Unsupported URL: https://x.example").contains("Tarayıcı"))
        assertTrue(YtDlpResponseParser.translateError("ERROR: Unable to resolve host").contains("Bağlantı"))
    }
}
