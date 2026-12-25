package com.reevita.multidown.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TweetUrlParserTest {

    @Test
    fun parsesStandardXUrl() {
        val result = TweetUrlParser.parse("https://x.com/SpaceX/status/1845442658397049011")
        assertTrue(result is ParsedUrlInput.StatusId)
        assertEquals("1845442658397049011", (result as ParsedUrlInput.StatusId).id)
    }

    @Test
    fun parsesTwitterAndMobileUrlsWithSuffixAndQuery() {
        val r1 = TweetUrlParser.parse("https://twitter.com/elonmusk/status/1585341984679469056/video/1?s=20&t=abc")
        val r2 = TweetUrlParser.parse("https://mobile.x.com/i/status/1845442658397049011?s=46")
        assertEquals("1585341984679469056", (r1 as ParsedUrlInput.StatusId).id)
        assertEquals("1845442658397049011", (r2 as ParsedUrlInput.StatusId).id)
    }

    @Test
    fun parsesFixupDomainsAndExtraShareText() {
        val r1 = TweetUrlParser.parse("Bu videoya bak! https://fxtwitter.com/user/status/1234567890123456 harika")
        val r2 = TweetUrlParser.parse("https://vxtwitter.com/user/status/9876543210123456")
        val r3 = TweetUrlParser.parse("https://fixupx.com/user/status/1122334455667788")
        assertEquals("1234567890123456", (r1 as ParsedUrlInput.StatusId).id)
        assertEquals("9876543210123456", (r2 as ParsedUrlInput.StatusId).id)
        assertEquals("1122334455667788", (r3 as ParsedUrlInput.StatusId).id)
    }

    @Test
    fun parsesShortTcoLink() {
        val result = TweetUrlParser.parse("Paylaşım: https://t.co/6R5YatSVJX")
        assertTrue(result is ParsedUrlInput.ShortLink)
        assertEquals("https://t.co/6R5YatSVJX", (result as ParsedUrlInput.ShortLink).url)
    }

    @Test
    fun parsesBareStatusId() {
        val result = TweetUrlParser.parse("1845442658397049011")
        assertEquals("1845442658397049011", (result as ParsedUrlInput.StatusId).id)
    }

    @Test
    fun rejectsInvalidInputs() {
        assertEquals(ParsedUrlInput.Invalid, TweetUrlParser.parse(""))
        assertEquals(ParsedUrlInput.Invalid, TweetUrlParser.parse("https://example.com/video.mp4"))
        assertEquals(ParsedUrlInput.Invalid, TweetUrlParser.parse("123"))
    }

    @Test
    fun extractsResolutionAndBuildsLabels() {
        assertEquals(1920 to 1080, TweetUrlParser.extractResolutionFromUrl("https://video.twimg.com/amplify_video/1/vid/avc1/1920x1080/a.mp4?tag=16"))
        assertNull(TweetUrlParser.extractResolutionFromUrl("https://video.twimg.com/tweet_video/abc.mp4"))

        assertEquals("1080p Full HD", TweetUrlParser.buildQualityLabel(1920, 1080, isGif = false, indexFallback = 0))
        assertEquals("1080p Full HD", TweetUrlParser.buildQualityLabel(1080, 1920, isGif = false, indexFallback = 0))
        assertEquals("720p HD", TweetUrlParser.buildQualityLabel(720, 1280, isGif = false, indexFallback = 0))
        assertEquals("360p", TweetUrlParser.buildQualityLabel(640, 360, isGif = false, indexFallback = 0))
        assertEquals("GIF (MP4)", TweetUrlParser.buildQualityLabel(480, 270, isGif = true, indexFallback = 0))
        assertEquals("Kalite 2", TweetUrlParser.buildQualityLabel(null, null, isGif = false, indexFallback = 1))
    }

    @Test
    fun sanitizesFileNameSegments() {
        assertEquals("SpaceX_TR-1", TweetUrlParser.sanitizeFileNameSegment("SpaceX_TR-1!/?*"))
        assertEquals("x", TweetUrlParser.sanitizeFileNameSegment("///"))
        assertEquals("abcdef", TweetUrlParser.sanitizeFileNameSegment("abcdefghijkl", maxLen = 6))
    }
}
