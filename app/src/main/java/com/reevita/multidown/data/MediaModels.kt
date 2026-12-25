package com.reevita.multidown.data

import android.net.Uri

enum class SupportedPlatform(val displayName: String) {
    YOUTUBE("YouTube"),
    INSTAGRAM("Instagram"),
    TIKTOK("TikTok"),
    SNAPCHAT("Snapchat"),
    X("X"),
    FACEBOOK("Facebook"),
    REDDIT("Reddit"),
    VIMEO("Vimeo"),
    TWITCH("Twitch"),
    DIRECT_MEDIA("Doğrudan Medya"),
    WEB("Web")
}

enum class DownloadBackend {
    DIRECT_HTTP,
    YT_DLP
}

data class MediaFormatOption(
    val id: String,
    val qualityLabel: String,
    val detailText: String,
    val width: Int?,
    val height: Int?,
    val estimatedSizeBytes: Long?,
    val isAudioOnly: Boolean,
    val ext: String,
    val backend: DownloadBackend,
    val directUrl: String?,
    val formatSelector: String?,
    val httpHeaders: Map<String, String> = emptyMap()
)

data class MediaItem(
    val id: String,
    val title: String?,
    val thumbnailUrl: String?,
    val durationSeconds: Double?,
    val width: Int?,
    val height: Int?,
    val isGif: Boolean = false,
    val isFromQuotedTweet: Boolean = false,
    val webpageUrl: String,
    val variants: List<MediaFormatOption>
)

data class ResolvedMediaResult(
    val sourceId: String,
    val webpageUrl: String,
    val platform: SupportedPlatform,
    val title: String,
    val authorName: String,
    val authorSubtitle: String,
    val authorAvatarUrl: String?,
    val description: String,
    val items: List<MediaItem>,
    val sourceProvider: String
)

sealed class ParsedUrlInput {
    data class StatusId(val id: String, val canonicalUrl: String) : ParsedUrlInput()
    data class ShortLink(val url: String) : ParsedUrlInput()
    data object Invalid : ParsedUrlInput()
}

data class DownloadedMediaItem(
    val id: Long,
    val contentUri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val durationMillis: Long,
    val dateAddedSeconds: Long,
    val isAudio: Boolean
)

data class SniffedWebMedia(
    val url: String,
    val title: String,
    val mimeOrExt: String,
    val isHlsOrDash: Boolean,
    val referer: String?,
    val userAgent: String?
)
