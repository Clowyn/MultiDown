package com.reevita.multidown.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalUrlParserTest {

    @Test
    fun detectsYoutubeFormats() {
        val r1 = UniversalUrlParser.extract("https://www.youtube.com/watch?v=dQw4w9WgXcQ")!!
        val r2 = UniversalUrlParser.extract("https://youtu.be/dQw4w9WgXcQ?t=42")!!
        val r3 = UniversalUrlParser.extract("https://youtube.com/shorts/abc123def45")!!
        assertEquals(SupportedPlatform.YOUTUBE, r1.platform)
        assertEquals(SupportedPlatform.YOUTUBE, r2.platform)
        assertEquals(SupportedPlatform.YOUTUBE, r3.platform)
        assertFalse(r1.isDirectMedia)
    }

    @Test
    fun detectsInstagramTiktokSnapchatAndOthers() {
        assertEquals(SupportedPlatform.INSTAGRAM, UniversalUrlParser.extract("https://www.instagram.com/reel/Cxyz123/")?.platform)
        assertEquals(SupportedPlatform.INSTAGRAM, UniversalUrlParser.extract("https://instagram.com/p/Cxyz123/")?.platform)
        assertEquals(SupportedPlatform.TIKTOK, UniversalUrlParser.extract("https://vm.tiktok.com/ZM123456/")?.platform)
        assertEquals(SupportedPlatform.TIKTOK, UniversalUrlParser.extract("https://vt.tiktok.com/ZS123456/")?.platform)
        assertEquals(SupportedPlatform.SNAPCHAT, UniversalUrlParser.extract("https://www.snapchat.com/spotlight/W7_EDlXWTBiXAEEn")?.platform)
        assertEquals(SupportedPlatform.SNAPCHAT, UniversalUrlParser.extract("https://t.snapchat.com/AbCdEf")?.platform)
        assertEquals(SupportedPlatform.X, UniversalUrlParser.extract("https://x.com/SpaceX/status/1845442658397049011")?.platform)
        assertEquals(SupportedPlatform.REDDIT, UniversalUrlParser.extract("https://www.reddit.com/r/test/comments/123/")?.platform)
        assertEquals(SupportedPlatform.VIMEO, UniversalUrlParser.extract("https://vimeo.com/22439234")?.platform)
        assertEquals(SupportedPlatform.FACEBOOK, UniversalUrlParser.extract("https://fb.watch/abcd123/")?.platform)
        assertEquals(SupportedPlatform.TWITCH, UniversalUrlParser.extract("https://www.twitch.tv/videos/12345")?.platform)
    }

    @Test
    fun extractsUrlFromSharedCaptionAndHandlesBareDomains() {
        val shared = UniversalUrlParser.extract("Buna kesin bak! https://www.instagram.com/reel/ABC123/?igsh=xyz).")
        assertNotNull(shared)
        assertEquals("https://www.instagram.com/reel/ABC123/?igsh=xyz", shared!!.url)
        assertEquals(SupportedPlatform.INSTAGRAM, shared.platform)

        val bare = UniversalUrlParser.extract("www.tiktok.com/@user/video/12345")
        assertNotNull(bare)
        assertEquals("https://www.tiktok.com/@user/video/12345", bare!!.url)
        assertEquals(SupportedPlatform.TIKTOK, bare.platform)
    }

    @Test
    fun routesDirectMediaAndHlsAppropriately() {
        val mp4 = UniversalUrlParser.extract("https://cdn.example.com/media/clip.mp4?token=1")!!
        assertEquals(SupportedPlatform.DIRECT_MEDIA, mp4.platform)
        assertTrue(mp4.isDirectMedia)

        val webm = UniversalUrlParser.extract("https://cdn.example.com/clip.webm")!!
        assertEquals(SupportedPlatform.DIRECT_MEDIA, webm.platform)
        assertTrue(webm.isDirectMedia)

        val hls = UniversalUrlParser.extract("https://cdn.example.com/live/playlist.m3u8")!!
        assertEquals(SupportedPlatform.WEB, hls.platform)
        assertFalse(hls.isDirectMedia)
    }

    @Test
    fun preventsDomainSpoofingAndRejectsInvalidInput() {
        val spoof = UniversalUrlParser.extract("https://notyoutube.com/watch?v=123")!!
        assertEquals(SupportedPlatform.WEB, spoof.platform)

        assertNull(UniversalUrlParser.extract(""))
        assertNull(UniversalUrlParser.extract("sadece rastgele metin"))
        assertNull(UniversalUrlParser.extract("ftp://example.com/file.mp4"))
    }

    @Test
    fun identifiesYouTubeUrlsAndFeatureFlagDisabled() {
        assertFalse(FeatureFlags.ENABLE_YOUTUBE)
        assertTrue(UniversalUrlParser.isYouTubeUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(UniversalUrlParser.isYouTubeUrl("https://m.youtube.com/shorts/abc123"))
        assertTrue(UniversalUrlParser.isYouTubeUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertTrue(UniversalUrlParser.isYouTubeUrl("https://www.youtube-nocookie.com/embed/abc"))
        assertTrue(UniversalUrlParser.isYouTubeUrl("https://rr1---sn-test.googlevideo.com/videoplayback.mp4"))

        assertFalse(UniversalUrlParser.isYouTubeUrl("https://www.instagram.com/reel/abc/"))
        assertFalse(UniversalUrlParser.isYouTubeUrl("https://www.tiktok.com/@u/video/1"))
        assertFalse(UniversalUrlParser.isYouTubeUrl("https://notyoutube.com/watch?v=1"))
    }
}
