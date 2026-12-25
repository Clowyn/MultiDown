package com.reevita.multidown.data

import android.content.Context
import java.io.IOException

class UniversalMediaRepository(
    private val xVideoRepository: XVideoRepository = XVideoRepository()
) {
    suspend fun resolve(
        appContext: Context,
        rawInput: String,
        processId: String
    ): Result<ResolvedMediaResult> {
        val extracted = UniversalUrlParser.extract(rawInput)
            ?: return Result.failure(
                IllegalArgumentException("Geçerli bir video veya internet sitesi bağlantısı girin.")
            )

        if (!FeatureFlags.ENABLE_YOUTUBE &&
            (extracted.platform == SupportedPlatform.YOUTUBE || UniversalUrlParser.isYouTubeUrl(extracted.url))
        ) {
            return Result.failure(UnsupportedOperationException(FeatureFlags.YOUTUBE_DISABLED_MESSAGE))
        }

        // 1. Direct media URL fast-path (no Python/yt-dlp startup wait)
        if (extracted.isDirectMedia) {
            val ext = UniversalUrlParser.extractPathExtension(extracted.url) ?: "mp4"
            val isAudio = UniversalUrlParser.isAudioExtension(ext)
            val rawName = extracted.url
                .substringBefore('?')
                .substringAfterLast('/')
                .substringBeforeLast('.')
                .ifBlank { "media" }
            val host = UniversalUrlParser.extractHost(extracted.url) ?: "web"
            val option = MediaFormatOption(
                id = "direct_0",
                qualityLabel = if (isAudio) "Ses (${ext.uppercase()})" else "Orijinal (${ext.uppercase()})",
                detailText = if (isAudio) "Doğrudan ses" else "Doğrudan indirme",
                width = null,
                height = null,
                estimatedSizeBytes = null,
                isAudioOnly = isAudio,
                ext = ext,
                backend = DownloadBackend.DIRECT_HTTP,
                directUrl = extracted.url,
                formatSelector = null
            )
            val item = MediaItem(
                id = "direct_${extracted.url.hashCode()}",
                title = rawName,
                thumbnailUrl = null,
                durationSeconds = null,
                width = null,
                height = null,
                webpageUrl = extracted.url,
                variants = listOf(option)
            )
            return Result.success(
                ResolvedMediaResult(
                    sourceId = extracted.url.hashCode().toString(),
                    webpageUrl = extracted.url,
                    platform = SupportedPlatform.DIRECT_MEDIA,
                    title = rawName,
                    authorName = host,
                    authorSubtitle = "Doğrudan Medya",
                    authorAvatarUrl = null,
                    description = "",
                    items = listOf(item),
                    sourceProvider = "direct"
                )
            )
        }

        // 2. X / Twitter fast-path (FxTwitter/VxTwitter APIs, <1s response)
        if (extracted.platform == SupportedPlatform.X) {
            val fastResult = xVideoRepository.resolveTweet(extracted.url)
            if (fastResult.isSuccess && fastResult.getOrNull()?.items?.isNotEmpty() == true) {
                return fastResult
            }
            // Fall through to yt-dlp if fast API missed it
        }

        // 3. Universal yt-dlp path (YouTube, Instagram, TikTok, Snapchat, Facebook, Reddit, Vimeo, Twitch, HLS/DASH, All Websites)
        val jsonResult = YtDlpEngine.dumpJson(
            appContext = appContext,
            url = extracted.url,
            processId = processId
        )
        return jsonResult.fold(
            onSuccess = { stdout ->
                val parsed = YtDlpResponseParser.parseDumpJson(
                    rawStdout = stdout,
                    requestedUrl = extracted.url,
                    detectedPlatform = extracted.platform
                )
                if (parsed != null && parsed.items.isNotEmpty()) {
                    if (!FeatureFlags.ENABLE_YOUTUBE &&
                        (parsed.platform == SupportedPlatform.YOUTUBE || UniversalUrlParser.isYouTubeUrl(parsed.webpageUrl))
                    ) {
                        Result.failure(UnsupportedOperationException(FeatureFlags.YOUTUBE_DISABLED_MESSAGE))
                    } else {
                        Result.success(parsed)
                    }
                } else {
                    Result.failure(
                        IOException("Bu sayfada indirilebilir video bulunamadı. Tarayıcı sekmesinden sayfayı açıp videoyu oynatmayı deneyebilirsiniz.")
                    )
                }
            },
            onFailure = { error ->
                Result.failure(error)
            }
        )
    }
}
