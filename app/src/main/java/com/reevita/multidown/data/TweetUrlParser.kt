package com.reevita.multidown.data

object TweetUrlParser {
    private val statusUrlRegex = Regex(
        pattern = """https?://(?:(?:www|mobile)\.)?(?:x\.com|twitter\.com|fxtwitter\.com|vxtwitter\.com|fixupx\.com|fixvx\.com)/(?:[^/\s?#]+/)?status(?:es)?/(\d{5,22})""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val shortLinkRegex = Regex(
        pattern = """https?://t\.co/[A-Za-z0-9]+""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val bareStatusIdRegex = Regex("""^\d{5,22}$""")

    private val resolutionRegex = Regex("""/(\d{2,4})x(\d{2,4})/""")

    private val unsafeFileNameChars = Regex("""[^A-Za-z0-9_-]""")

    fun parse(rawInput: String): ParsedUrlInput {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ParsedUrlInput.Invalid

        statusUrlRegex.find(trimmed)?.let { match ->
            val id = match.groupValues[1]
            return ParsedUrlInput.StatusId(
                id = id,
                canonicalUrl = "https://x.com/i/status/$id"
            )
        }

        shortLinkRegex.find(trimmed)?.let { match ->
            return ParsedUrlInput.ShortLink(url = match.value)
        }

        if (bareStatusIdRegex.matches(trimmed)) {
            return ParsedUrlInput.StatusId(
                id = trimmed,
                canonicalUrl = "https://x.com/i/status/$trimmed"
            )
        }

        return ParsedUrlInput.Invalid
    }

    fun extractResolutionFromUrl(url: String): Pair<Int, Int>? {
        val match = resolutionRegex.find(url) ?: return null
        val width = match.groupValues[1].toIntOrNull() ?: return null
        val height = match.groupValues[2].toIntOrNull() ?: return null
        if (width <= 0 || height <= 0) return null
        return width to height
    }

    fun buildQualityLabel(
        width: Int?,
        height: Int?,
        isGif: Boolean,
        indexFallback: Int
    ): String {
        if (isGif) return "GIF (MP4)"
        if (width != null && height != null && width > 0 && height > 0) {
            val shortSide = minOf(width, height)
            return when {
                shortSide >= 1080 -> "${shortSide}p Full HD"
                shortSide >= 720 -> "${shortSide}p HD"
                else -> "${shortSide}p"
            }
        }
        return "Kalite ${indexFallback + 1}"
    }

    fun sanitizeFileNameSegment(value: String, maxLen: Int = 24): String {
        val cleaned = unsafeFileNameChars
            .replace(value.trim(), "")
            .take(maxLen)
            .trim('_', '-')
        return cleaned.ifEmpty { "x" }
    }
}
