package com.reevita.multidown.data

object WebMediaSniffer {

    private val ignoredExtensions = setOf(
        "js", "mjs", "css", "png", "jpg", "jpeg", "webp", "gif", "svg", "ico",
        "woff", "woff2", "ttf", "otf", "eot", "json", "xml", "html", "htm",
        "ts", "m4s", "vtt", "srt", "map", "wasm"
    )

    private val blockedHosts = setOf(
        "google-analytics.com",
        "googletagmanager.com",
        "doubleclick.net",
        "googlesyndication.com",
        "facebook.net"
    )

    private val directVideoExtensions = setOf("mp4", "webm", "mov", "m4v", "mkv")
    private val directAudioExtensions = setOf("mp3", "m4a")

    const val DOM_VIDEO_SCAN_JS = """
        (function() {
            var urls = [];
            var seen = {};
            function add(u) {
                if (!u || typeof u !== 'string') return;
                if (u.indexOf('http://') !== 0 && u.indexOf('https://') !== 0) return;
                if (seen[u]) return;
                seen[u] = true;
                urls.push(u);
            }
            var vids = document.querySelectorAll('video');
            for (var i = 0; i < vids.length; i++) {
                add(vids[i].currentSrc);
                add(vids[i].src);
            }
            var sources = document.querySelectorAll('video source');
            for (var j = 0; j < sources.length; j++) {
                add(sources[j].src);
            }
            var metas = document.querySelectorAll('meta[property="og:video"], meta[property="og:video:secure_url"]');
            for (var k = 0; k < metas.length; k++) {
                add(metas[k].getAttribute('content'));
            }
            return JSON.stringify(urls);
        })();
    """

    fun inspectRequest(
        url: String,
        pageTitle: String?,
        referer: String?,
        userAgent: String?
    ): SniffedWebMedia? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }

        val host = UniversalUrlParser.extractHost(trimmed) ?: return null
        if (blockedHosts.any { host == it || host.endsWith(".$it") }) return null
        if (!FeatureFlags.ENABLE_YOUTUBE &&
            (UniversalUrlParser.isYouTubeUrl(trimmed) || (referer != null && UniversalUrlParser.isYouTubeUrl(referer)))
        ) {
            return null
        }

        val lowerPath = trimmed.substringBefore('?').substringBefore('#').lowercase()
        val lastSegment = lowerPath.substringAfterLast('/')
        if (lastSegment.startsWith("seg-") || lastSegment.startsWith("chunk-")) return null

        val ext = UniversalUrlParser.extractPathExtension(trimmed) ?: return null
        if (ext in ignoredExtensions) return null

        val isHlsOrDash: Boolean
        val label: String
        when {
            ext == "m3u8" -> {
                isHlsOrDash = true
                label = "HLS (MP4)"
            }
            ext == "mpd" -> {
                isHlsOrDash = true
                label = "DASH (MP4)"
            }
            ext in directVideoExtensions -> {
                isHlsOrDash = false
                label = ext.uppercase()
            }
            ext in directAudioExtensions -> {
                isHlsOrDash = false
                label = ext.uppercase()
            }
            else -> return null
        }

        val cleanTitle = pageTitle?.trim()?.takeIf { it.isNotBlank() }
            ?: lastSegment.substringBeforeLast('.').takeIf { it.isNotBlank() }
            ?: "Web Medyası"

        return SniffedWebMedia(
            url = trimmed,
            title = cleanTitle.take(80),
            mimeOrExt = label,
            isHlsOrDash = isHlsOrDash,
            referer = referer,
            userAgent = userAgent
        )
    }
}
