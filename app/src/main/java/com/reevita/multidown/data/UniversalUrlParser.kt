package com.reevita.multidown.data

object UniversalUrlParser {
    data class ExtractedUrl(
        val url: String,
        val platform: SupportedPlatform,
        val isDirectMedia: Boolean
    )

    private val httpUrlRegex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val bareDomainRegex = Regex("""^(?:[A-Za-z0-9-]+\.)+[A-Za-z]{2,}(?::\d{1,5})?(?:/[^\s<>"]*)?$""")
    private val hostExtractRegex = Regex("""^https?://(?:\[[^\]]+]|([^/:?#]+))""", RegexOption.IGNORE_CASE)
    private val trailingPunctuation = charArrayOf('.', ',', ';', ':', '!', '?', ')', ']', '}', '\'', '"')

    private val directMediaExtensions = setOf("mp4", "webm", "mov", "m4v", "mkv", "mp3", "m4a")

    fun extract(rawInput: String): ExtractedUrl? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null

        val candidate = httpUrlRegex.find(trimmed)?.value?.trimEnd(*trailingPunctuation)
            ?: if (bareDomainRegex.matches(trimmed)) {
                "https://${trimmed.trimEnd(*trailingPunctuation)}"
            } else {
                null
            }
            ?: return null

        val host = extractHost(candidate) ?: return null
        if (!host.contains('.')) return null

        val pathExt = extractPathExtension(candidate)
        val platform = detectPlatform(host, pathExt)
        val isDirectMedia = platform == SupportedPlatform.DIRECT_MEDIA

        return ExtractedUrl(
            url = candidate,
            platform = platform,
            isDirectMedia = isDirectMedia
        )
    }

    fun extractHost(url: String): String? {
        val match = hostExtractRegex.find(url.trim()) ?: return null
        return match.groupValues[1].lowercase().takeIf { it.isNotBlank() }
    }

    fun extractPathExtension(url: String): String? {
        val withoutQuery = url.substringBefore('?').substringBefore('#')
        val lastSegment = withoutQuery.substringAfterLast('/')
        val dotIndex = lastSegment.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex == lastSegment.lastIndex) return null
        return lastSegment.substring(dotIndex + 1).lowercase()
    }

    fun detectPlatform(host: String, pathExt: String? = null): SupportedPlatform {
        val h = host.lowercase()
        return when {
            matchesDomain(h, "youtube.com") ||
                matchesDomain(h, "youtu.be") ||
                matchesDomain(h, "youtube-nocookie.com") ||
                matchesDomain(h, "googlevideo.com") -> SupportedPlatform.YOUTUBE

            matchesDomain(h, "instagram.com") ||
                matchesDomain(h, "instagr.am") ||
                matchesDomain(h, "ddinstagram.com") -> SupportedPlatform.INSTAGRAM

            matchesDomain(h, "tiktok.com") -> SupportedPlatform.TIKTOK

            matchesDomain(h, "snapchat.com") -> SupportedPlatform.SNAPCHAT

            matchesDomain(h, "x.com") ||
                matchesDomain(h, "twitter.com") ||
                matchesDomain(h, "fxtwitter.com") ||
                matchesDomain(h, "vxtwitter.com") ||
                matchesDomain(h, "fixupx.com") ||
                matchesDomain(h, "fixvx.com") ||
                h == "t.co" -> SupportedPlatform.X

            matchesDomain(h, "facebook.com") ||
                matchesDomain(h, "fb.watch") ||
                matchesDomain(h, "fb.com") -> SupportedPlatform.FACEBOOK

            matchesDomain(h, "reddit.com") ||
                matchesDomain(h, "redd.it") -> SupportedPlatform.REDDIT

            matchesDomain(h, "vimeo.com") -> SupportedPlatform.VIMEO

            matchesDomain(h, "twitch.tv") -> SupportedPlatform.TWITCH

            pathExt != null && pathExt in directMediaExtensions -> SupportedPlatform.DIRECT_MEDIA

            else -> SupportedPlatform.WEB
        }
    }

    fun matchesExtractorKey(extractorKey: String?): SupportedPlatform? {
        val key = extractorKey?.lowercase()?.trim() ?: return null
        return when {
            key.contains("youtube") -> SupportedPlatform.YOUTUBE
            key.contains("instagram") -> SupportedPlatform.INSTAGRAM
            key.contains("tiktok") -> SupportedPlatform.TIKTOK
            key.contains("snapchat") -> SupportedPlatform.SNAPCHAT
            key.contains("twitter") || key == "x" -> SupportedPlatform.X
            key.contains("facebook") -> SupportedPlatform.FACEBOOK
            key.contains("reddit") -> SupportedPlatform.REDDIT
            key.contains("vimeo") -> SupportedPlatform.VIMEO
            key.contains("twitch") -> SupportedPlatform.TWITCH
            else -> null
        }
    }

    fun buildResolutionLabel(
        width: Int?,
        height: Int?,
        isGif: Boolean = false,
        indexFallback: Int = 0
    ): String {
        if (isGif) return "GIF (MP4)"
        val shortSide = when {
            width != null && height != null && width > 0 && height > 0 -> minOf(width, height)
            height != null && height > 0 -> height
            width != null && width > 0 -> width
            else -> null
        }
        return when {
            shortSide == null -> "Kalite ${indexFallback + 1}"
            shortSide >= 2160 -> "4K (2160p)"
            shortSide >= 1440 -> "2K (1440p)"
            shortSide >= 1080 -> "${shortSide}p Full HD"
            shortSide >= 720 -> "${shortSide}p HD"
            else -> "${shortSide}p"
        }
    }

    fun isAudioExtension(ext: String): Boolean {
        val lower = ext.lowercase()
        return lower == "mp3" || lower == "m4a" || lower == "aac" || lower == "ogg" || lower == "opus" || lower == "wav"
    }

    fun isYouTubeUrl(url: String): Boolean {
        val host = extractHost(url) ?: return false
        return matchesDomain(host, "youtube.com") ||
            matchesDomain(host, "youtu.be") ||
            matchesDomain(host, "youtube-nocookie.com") ||
            matchesDomain(host, "googlevideo.com")
    }

    private fun matchesDomain(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }
}
