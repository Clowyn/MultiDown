package com.reevita.multidown.data

import org.json.JSONArray
import org.json.JSONObject

object TweetResponseParser {

    fun parseFxTwitter(jsonBody: String, fallbackTweetId: String): ResolvedMediaResult? {
        val root = try {
            JSONObject(jsonBody)
        } catch (_: Exception) {
            return null
        }

        if (root.optInt("code", -1) != 200) return null
        val tweet = root.optJSONObject("tweet") ?: return null

        val tweetId = tweet.optNullableString("id") ?: fallbackTweetId
        val tweetUrl = tweet.optNullableString("url") ?: "https://x.com/i/status/$tweetId"
        val authorObj = tweet.optJSONObject("author")
        val authorName = authorObj?.optNullableString("name") ?: "X Kullanıcısı"
        val authorHandle = authorObj?.optNullableString("screen_name") ?: "x"
        val authorAvatarUrl = authorObj?.optNullableString("avatar_url")
        val text = tweet.optNullableString("text").orEmpty()

        val items = mutableListOf<MediaItem>()
        items += extractFxVideos(
            mediaObj = tweet.optJSONObject("media"),
            isFromQuoted = false,
            tweetId = tweetId,
            webpageUrl = tweetUrl
        )

        if (items.isEmpty()) {
            val quoteObj = tweet.optJSONObject("quote")
            if (quoteObj != null) {
                val quoteId = quoteObj.optNullableString("id") ?: "${tweetId}_quote"
                val quoteUrl = quoteObj.optNullableString("url") ?: tweetUrl
                items += extractFxVideos(
                    mediaObj = quoteObj.optJSONObject("media"),
                    isFromQuoted = true,
                    tweetId = quoteId,
                    webpageUrl = quoteUrl
                )
            }
        }

        return ResolvedMediaResult(
            sourceId = tweetId,
            webpageUrl = tweetUrl,
            platform = SupportedPlatform.X,
            title = text.ifBlank { "@$authorHandle videosu" },
            authorName = authorName,
            authorSubtitle = "@$authorHandle",
            authorAvatarUrl = authorAvatarUrl,
            description = text,
            items = items,
            sourceProvider = "fxtwitter"
        )
    }

    private fun extractFxVideos(
        mediaObj: JSONObject?,
        isFromQuoted: Boolean,
        tweetId: String,
        webpageUrl: String
    ): List<MediaItem> {
        if (mediaObj == null) return emptyList()

        val rawVideoObjects = mutableListOf<JSONObject>()
        val videosArray = mediaObj.optJSONArray("videos")
        if (videosArray != null && videosArray.length() > 0) {
            for (i in 0 until videosArray.length()) {
                videosArray.optJSONObject(i)?.let { rawVideoObjects.add(it) }
            }
        } else {
            val allArray = mediaObj.optJSONArray("all")
            if (allArray != null) {
                for (i in 0 until allArray.length()) {
                    val item = allArray.optJSONObject(i) ?: continue
                    val type = item.optNullableString("type")?.lowercase()
                    if (type == "video" || type == "gif") {
                        rawVideoObjects.add(item)
                    }
                }
            }
        }

        return rawVideoObjects.mapIndexedNotNull { idx, videoObj ->
            parseFxVideoItem(
                videoObj = videoObj,
                index = idx,
                isFromQuoted = isFromQuoted,
                tweetId = tweetId,
                webpageUrl = webpageUrl
            )
        }
    }

    private data class RawCandidate(
        val url: String,
        val bitrate: Long?
    )

    private fun parseFxVideoItem(
        videoObj: JSONObject,
        index: Int,
        isFromQuoted: Boolean,
        tweetId: String,
        webpageUrl: String
    ): MediaItem? {
        val type = videoObj.optNullableString("type")?.lowercase() ?: "video"
        val isGif = type == "gif"
        val videoId = videoObj.optNullableString("id") ?: "${tweetId}_v$index"
        val thumbnailUrl = videoObj.optNullableString("thumbnail_url")
        val durationSeconds = videoObj.optDouble("duration", Double.NaN)
            .takeIf { !it.isNaN() && it > 0.0 }
        val videoWidth = videoObj.optInt("width", 0).takeIf { it > 0 }
        val videoHeight = videoObj.optInt("height", 0).takeIf { it > 0 }

        val candidatesByKey = linkedMapOf<String, RawCandidate>()

        fun addCandidate(url: String?, bitrate: Long?) {
            if (url.isNullOrBlank()) return
            if (isHlsUrl(url)) return
            val key = url.substringBefore('?')
            val normalizedBitrate = bitrate?.takeIf { it > 0L }
            val existing = candidatesByKey[key]
            if (existing == null) {
                candidatesByKey[key] = RawCandidate(url = url, bitrate = normalizedBitrate)
            } else {
                val mergedBitrate = when {
                    existing.bitrate == null -> normalizedBitrate
                    normalizedBitrate == null -> existing.bitrate
                    else -> maxOf(existing.bitrate, normalizedBitrate)
                }
                val preferredUrl = if (!existing.url.contains('?') && url.contains('?')) url else existing.url
                candidatesByKey[key] = RawCandidate(url = preferredUrl, bitrate = mergedBitrate)
            }
        }

        collectFxCandidatesFromArray(videoObj.optJSONArray("formats"), isFormatsArray = true, ::addCandidate)
        collectFxCandidatesFromArray(videoObj.optJSONArray("variants"), isFormatsArray = false, ::addCandidate)

        if (candidatesByKey.isEmpty()) {
            addCandidate(videoObj.optNullableString("url"), bitrate = null)
        }

        if (candidatesByKey.isEmpty()) return null

        val rawCandidates = candidatesByKey.values.toList()
        val isSingleVariant = rawCandidates.size == 1

        data class IntermediateVariant(
            val url: String,
            val width: Int?,
            val height: Int?,
            val bitrate: Long?,
            val estimatedSizeBytes: Long?
        )

        val intermediates = rawCandidates.map { candidate ->
            val parsedRes = TweetUrlParser.extractResolutionFromUrl(candidate.url)
            val w = parsedRes?.first ?: if (isSingleVariant) videoWidth else null
            val h = parsedRes?.second ?: if (isSingleVariant) videoHeight else null
            val estSize = if (candidate.bitrate != null && candidate.bitrate > 0L && durationSeconds != null && durationSeconds > 0.0) {
                ((candidate.bitrate * durationSeconds) / 8.0).toLong()
            } else {
                null
            }
            IntermediateVariant(
                url = candidate.url,
                width = w,
                height = h,
                bitrate = candidate.bitrate,
                estimatedSizeBytes = estSize
            )
        }.sortedWith(
            compareByDescending<IntermediateVariant> {
                if (it.width != null && it.height != null) minOf(it.width, it.height) else -1
            }.thenByDescending { it.bitrate ?: -1L }
        )

        val variants = intermediates.mapIndexed { vIdx, item ->
            val label = TweetUrlParser.buildQualityLabel(
                width = item.width,
                height = item.height,
                isGif = isGif && isSingleVariant,
                indexFallback = vIdx
            )
            val resolutionText = if (item.width != null && item.height != null) {
                "${item.width}×${item.height}"
            } else {
                "MP4"
            }
            MediaFormatOption(
                id = "${videoId}_v$vIdx",
                qualityLabel = label,
                detailText = resolutionText,
                width = item.width,
                height = item.height,
                estimatedSizeBytes = item.estimatedSizeBytes,
                isAudioOnly = false,
                ext = "mp4",
                backend = DownloadBackend.DIRECT_HTTP,
                directUrl = item.url,
                formatSelector = null
            )
        }

        return MediaItem(
            id = videoId,
            title = null,
            thumbnailUrl = thumbnailUrl,
            durationSeconds = durationSeconds,
            width = videoWidth ?: variants.firstOrNull()?.width,
            height = videoHeight ?: variants.firstOrNull()?.height,
            isGif = isGif,
            isFromQuotedTweet = isFromQuoted,
            webpageUrl = webpageUrl,
            variants = variants
        )
    }

    private fun collectFxCandidatesFromArray(
        array: JSONArray?,
        isFormatsArray: Boolean,
        onCandidate: (url: String?, bitrate: Long?) -> Unit
    ) {
        if (array == null) return
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val url = obj.optNullableString("url") ?: continue
            if (isHlsUrl(url)) continue

            val isMp4 = if (isFormatsArray) {
                val container = obj.optNullableString("container")?.lowercase()
                val contentType = obj.optNullableString("content_type")?.lowercase()
                container == "mp4" || contentType == "video/mp4" || url.lowercase().contains(".mp4")
            } else {
                val contentType = obj.optNullableString("content_type")?.lowercase()
                contentType == "video/mp4" || url.lowercase().contains(".mp4")
            }
            if (!isMp4) continue

            val bitrate = if (obj.has("bitrate") && !obj.isNull("bitrate")) {
                obj.optLong("bitrate", 0L).takeIf { it > 0L }
            } else {
                null
            }
            onCandidate(url, bitrate)
        }
    }

    fun parseVxTwitter(jsonBody: String, fallbackTweetId: String): ResolvedMediaResult? {
        val root = try {
            JSONObject(jsonBody)
        } catch (_: Exception) {
            return null
        }

        val tweetId = root.optNullableString("tweetID") ?: fallbackTweetId
        if (!root.has("tweetID") && !root.has("media_extended")) {
            return null
        }

        val tweetUrl = root.optNullableString("tweetURL") ?: "https://x.com/i/status/$tweetId"
        val authorName = root.optNullableString("user_name") ?: "X Kullanıcısı"
        val authorHandle = root.optNullableString("user_screen_name") ?: "x"
        val authorAvatarUrl = root.optNullableString("user_profile_image_url")
        val text = root.optNullableString("text").orEmpty()

        val items = mutableListOf<MediaItem>()
        items += extractVxVideos(
            mediaExtended = root.optJSONArray("media_extended"),
            isFromQuoted = false,
            tweetId = tweetId,
            webpageUrl = tweetUrl
        )

        if (items.isEmpty()) {
            val qrt = root.optJSONObject("qrt")
            if (qrt != null) {
                val qrtId = qrt.optNullableString("tweetID") ?: "${tweetId}_qrt"
                val qrtUrl = qrt.optNullableString("tweetURL") ?: tweetUrl
                items += extractVxVideos(
                    mediaExtended = qrt.optJSONArray("media_extended"),
                    isFromQuoted = true,
                    tweetId = qrtId,
                    webpageUrl = qrtUrl
                )
            }
        }

        return ResolvedMediaResult(
            sourceId = tweetId,
            webpageUrl = tweetUrl,
            platform = SupportedPlatform.X,
            title = text.ifBlank { "@$authorHandle videosu" },
            authorName = authorName,
            authorSubtitle = "@$authorHandle",
            authorAvatarUrl = authorAvatarUrl,
            description = text,
            items = items,
            sourceProvider = "vxtwitter"
        )
    }

    private fun extractVxVideos(
        mediaExtended: JSONArray?,
        isFromQuoted: Boolean,
        tweetId: String,
        webpageUrl: String
    ): List<MediaItem> {
        if (mediaExtended == null) return emptyList()
        val result = mutableListOf<MediaItem>()

        for (i in 0 until mediaExtended.length()) {
            val item = mediaExtended.optJSONObject(i) ?: continue
            val type = item.optNullableString("type")?.lowercase()
            if (type != "video" && type != "gif") continue

            val url = item.optNullableString("url") ?: continue
            if (isHlsUrl(url)) continue

            val isGif = type == "gif"
            val id = item.optNullableString("id_str") ?: "${tweetId}_v$i"
            val thumbnailUrl = item.optNullableString("thumbnail_url")
            val durationMillis = item.optLong("duration_millis", 0L)
            val durationSeconds = durationMillis.takeIf { it > 0L }?.let { it / 1000.0 }

            val sizeObj = item.optJSONObject("size")
            val resFromUrl = TweetUrlParser.extractResolutionFromUrl(url)
            val width = sizeObj?.optInt("width", 0)?.takeIf { it > 0 } ?: resFromUrl?.first
            val height = sizeObj?.optInt("height", 0)?.takeIf { it > 0 } ?: resFromUrl?.second

            val label = TweetUrlParser.buildQualityLabel(
                width = width,
                height = height,
                isGif = isGif,
                indexFallback = 0
            )
            val resolutionText = if (width != null && height != null) "${width}×${height}" else "MP4"

            result.add(
                MediaItem(
                    id = id,
                    title = null,
                    thumbnailUrl = thumbnailUrl,
                    durationSeconds = durationSeconds,
                    width = width,
                    height = height,
                    isGif = isGif,
                    isFromQuotedTweet = isFromQuoted,
                    webpageUrl = webpageUrl,
                    variants = listOf(
                        MediaFormatOption(
                            id = "${id}_v0",
                            qualityLabel = label,
                            detailText = resolutionText,
                            width = width,
                            height = height,
                            estimatedSizeBytes = null,
                            isAudioOnly = false,
                            ext = "mp4",
                            backend = DownloadBackend.DIRECT_HTTP,
                            directUrl = url,
                            formatSelector = null
                        )
                    )
                )
            )
        }

        return result
    }

    private fun isHlsUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains(".m3u8") || lower.contains("mpegurl")
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key, "").trim()
        return value.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }
}
