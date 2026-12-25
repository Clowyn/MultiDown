package com.reevita.multidown.data

import org.json.JSONArray
import org.json.JSONObject

object YtDlpResponseParser {

    private const val MAX_PLAYLIST_ENTRIES = 10
    private const val MAX_VIDEO_RESOLUTIONS = 6

    fun parseDumpJson(
        rawStdout: String,
        requestedUrl: String,
        detectedPlatform: SupportedPlatform
    ): ResolvedMediaResult? {
        val entries = mutableListOf<JSONObject>()

        rawStdout.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("{") && it.endsWith("}") }
            .forEach { line ->
                val obj = try {
                    JSONObject(line)
                } catch (_: Exception) {
                    return@forEach
                }
                val type = obj.optNullableString("_type")
                if (type == "playlist") {
                    val playlistEntries = obj.optJSONArray("entries")
                    if (playlistEntries != null) {
                        for (i in 0 until playlistEntries.length()) {
                            if (entries.size >= MAX_PLAYLIST_ENTRIES) break
                            playlistEntries.optJSONObject(i)?.let { entries.add(it) }
                        }
                    }
                } else {
                    entries.add(obj)
                }
            }

        if (entries.isEmpty()) return null

        val first = entries.first()
        val resolvedPlatform = if (detectedPlatform == SupportedPlatform.WEB) {
            UniversalUrlParser.matchesExtractorKey(first.optNullableString("extractor_key"))
                ?: UniversalUrlParser.matchesExtractorKey(first.optNullableString("extractor"))
                ?: UniversalUrlParser.extractHost(first.optNullableString("webpage_url") ?: requestedUrl)
                    ?.let { UniversalUrlParser.detectPlatform(it) }
                ?: SupportedPlatform.WEB
        } else {
            detectedPlatform
        }

        val mediaItems = entries.mapIndexedNotNull { idx, entry ->
            parseEntryToMediaItem(entry, index = idx, fallbackUrl = requestedUrl)
        }
        if (mediaItems.isEmpty()) return null

        val title = first.optNullableString("title")
            ?: first.optNullableString("fulltitle")
            ?: "${resolvedPlatform.displayName} Videosu"

        val authorName = first.optNullableString("uploader")
            ?: first.optNullableString("channel")
            ?: first.optNullableString("creator")
            ?: resolvedPlatform.displayName

        val uploaderId = first.optNullableString("uploader_id")
        val authorSubtitle = when {
            !uploaderId.isNullOrBlank() && uploaderId != authorName -> uploaderId
            else -> resolvedPlatform.displayName
        }

        val description = first.optNullableString("description").orEmpty()
        val sourceId = first.optNullableString("id") ?: requestedUrl.hashCode().toString()
        val webpageUrl = first.optNullableString("webpage_url") ?: requestedUrl

        return ResolvedMediaResult(
            sourceId = sourceId,
            webpageUrl = webpageUrl,
            platform = resolvedPlatform,
            title = title,
            authorName = authorName,
            authorSubtitle = authorSubtitle,
            authorAvatarUrl = null,
            description = description,
            items = mediaItems,
            sourceProvider = "yt-dlp"
        )
    }

    private data class RawFormat(
        val formatId: String,
        val ext: String,
        val protocol: String,
        val vcodec: String?,
        val acodec: String?,
        val width: Int?,
        val height: Int?,
        val tbr: Double?,
        val abr: Double?,
        val fileSize: Long?,
        val url: String?,
        val headers: Map<String, String>
    ) {
        val hasVideo: Boolean
            get() = (vcodec != null && vcodec != "none") || ((height ?: 0) > 0 && vcodec != "none")

        val hasAudio: Boolean
            get() = acodec != null && acodec != "none"

        val isAudioOnly: Boolean
            get() = !hasVideo && hasAudio

        val isMuxed: Boolean
            get() = hasVideo && hasAudio

        val isH264: Boolean
            get() = vcodec?.lowercase()?.startsWith("avc") == true ||
                vcodec?.lowercase()?.contains("h264") == true

        val shortSide: Int
            get() = when {
                width != null && height != null && width > 0 && height > 0 -> minOf(width, height)
                height != null && height > 0 -> height
                width != null && width > 0 -> width
                else -> 0
            }
    }

    private fun parseEntryToMediaItem(
        entry: JSONObject,
        index: Int,
        fallbackUrl: String
    ): MediaItem? {
        val entryId = entry.optNullableString("id") ?: "item_$index"
        val title = entry.optNullableString("title") ?: entry.optNullableString("fulltitle")
        val thumbnailUrl = entry.optNullableString("thumbnail") ?: pickBestThumbnail(entry.optJSONArray("thumbnails"))
        val durationSeconds = entry.optDouble("duration", Double.NaN)
            .takeIf { !it.isNaN() && it > 0.0 }
        val entryWidth = entry.optInt("width", 0).takeIf { it > 0 }
        val entryHeight = entry.optInt("height", 0).takeIf { it > 0 }
        val webpageUrl = entry.optNullableString("webpage_url") ?: fallbackUrl
        val entryHeaders = extractHeaders(entry.optJSONObject("http_headers"))

        val rawFormats = parseFormatsArray(entry.optJSONArray("formats"), entryHeaders)
        val audioOnlyFormats = rawFormats.filter { it.isAudioOnly }
        val bestAudio = audioOnlyFormats.sortedWith(
            compareByDescending<RawFormat> { it.ext.equals("m4a", ignoreCase = true) }
                .thenByDescending { it.abr ?: it.tbr ?: 0.0 }
        ).firstOrNull()

        val estimatedBestAudioBytes = bestAudio?.let { estimateBytes(it, durationSeconds) }

        val videoFormats = rawFormats.filter { it.hasVideo }
        val options = mutableListOf<MediaFormatOption>()

        if (videoFormats.isNotEmpty()) {
            val grouped = videoFormats.groupBy { it.shortSide }
            val chosenByResolution = grouped.entries
                .sortedByDescending { it.key }
                .map { (_, candidates) -> pickBestCandidate(candidates) }
                .take(MAX_VIDEO_RESOLUTIONS)

            chosenByResolution.forEachIndexed { vIdx, fmt ->
                val estVideoBytes = estimateBytes(fmt, durationSeconds)
                val totalEstBytes = when {
                    fmt.isMuxed -> estVideoBytes
                    estVideoBytes != null && estimatedBestAudioBytes != null -> estVideoBytes + estimatedBestAudioBytes
                    else -> estVideoBytes
                }

                val formatSelector = if (fmt.isMuxed) {
                    fmt.formatId
                } else {
                    val heightCap = fmt.height?.takeIf { it > 0 }
                    if (heightCap != null) {
                        "${fmt.formatId}+bestaudio[ext=m4a]/${fmt.formatId}+bestaudio/bestvideo[height<=$heightCap]+bestaudio/best[height<=$heightCap]"
                    } else {
                        "${fmt.formatId}+bestaudio[ext=m4a]/${fmt.formatId}+bestaudio/best"
                    }
                }

                val label = UniversalUrlParser.buildResolutionLabel(
                    width = fmt.width ?: entryWidth,
                    height = fmt.height ?: entryHeight,
                    indexFallback = vIdx
                )

                val detailParts = mutableListOf<String>()
                if (fmt.width != null && fmt.height != null) {
                    detailParts.add("${fmt.width}×${fmt.height}")
                }
                detailParts.add("MP4")

                options.add(
                    MediaFormatOption(
                        id = "${entryId}_${fmt.formatId}",
                        qualityLabel = label,
                        detailText = detailParts.joinToString(" • "),
                        width = fmt.width,
                        height = fmt.height,
                        estimatedSizeBytes = totalEstBytes,
                        isAudioOnly = false,
                        ext = "mp4",
                        backend = DownloadBackend.YT_DLP,
                        directUrl = fmt.url,
                        formatSelector = formatSelector,
                        httpHeaders = fmt.headers
                    )
                )
            }
        }

        if (options.isEmpty()) {
            val fallbackLabel = if (entryWidth != null && entryHeight != null) {
                UniversalUrlParser.buildResolutionLabel(entryWidth, entryHeight)
            } else {
                "En İyi Kalite (MP4)"
            }
            val fallbackDetail = if (entryWidth != null && entryHeight != null) {
                "${entryWidth}×${entryHeight} • MP4"
            } else {
                "MP4"
            }
            options.add(
                MediaFormatOption(
                    id = "${entryId}_best",
                    qualityLabel = fallbackLabel,
                    detailText = fallbackDetail,
                    width = entryWidth,
                    height = entryHeight,
                    estimatedSizeBytes = null,
                    isAudioOnly = false,
                    ext = "mp4",
                    backend = DownloadBackend.YT_DLP,
                    directUrl = entry.optNullableString("url"),
                    formatSelector = "bestvideo+bestaudio/best",
                    httpHeaders = entryHeaders
                )
            )
        }

        val hasAnyAudio = bestAudio != null ||
            videoFormats.any { it.isMuxed } ||
            rawFormats.isEmpty()

        if (hasAnyAudio) {
            options.add(
                MediaFormatOption(
                    id = "${entryId}_mp3",
                    qualityLabel = "Ses (MP3)",
                    detailText = "Sadece ses",
                    width = null,
                    height = null,
                    estimatedSizeBytes = estimatedBestAudioBytes,
                    isAudioOnly = true,
                    ext = "mp3",
                    backend = DownloadBackend.YT_DLP,
                    directUrl = null,
                    formatSelector = "bestaudio/best",
                    httpHeaders = entryHeaders
                )
            )
        }

        return MediaItem(
            id = entryId,
            title = title,
            thumbnailUrl = thumbnailUrl,
            durationSeconds = durationSeconds,
            width = entryWidth ?: options.firstOrNull()?.width,
            height = entryHeight ?: options.firstOrNull()?.height,
            webpageUrl = webpageUrl,
            variants = options
        )
    }

    private fun parseFormatsArray(
        formatsArray: JSONArray?,
        defaultHeaders: Map<String, String>
    ): List<RawFormat> {
        if (formatsArray == null) return emptyList()
        val result = mutableListOf<RawFormat>()

        for (i in 0 until formatsArray.length()) {
            val obj = formatsArray.optJSONObject(i) ?: continue
            val formatId = obj.optNullableString("format_id") ?: continue
            val ext = obj.optNullableString("ext")?.lowercase() ?: "mp4"
            val protocol = obj.optNullableString("protocol")?.lowercase().orEmpty()

            if (ext == "mhtml" || protocol == "mhtml") continue

            val vcodec = obj.optNullableString("vcodec")
            val acodec = obj.optNullableString("acodec")
            if (vcodec == "none" && acodec == "none") continue

            val width = obj.optInt("width", 0).takeIf { it > 0 }
            val height = obj.optInt("height", 0).takeIf { it > 0 }
            val tbr = obj.optDouble("tbr", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
            val abr = obj.optDouble("abr", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
            val fileSize = obj.optLong("filesize", 0L).takeIf { it > 0L }
                ?: obj.optLong("filesize_approx", 0L).takeIf { it > 0L }
            val url = obj.optNullableString("url")
            val headers = extractHeaders(obj.optJSONObject("http_headers")).ifEmpty { defaultHeaders }

            result.add(
                RawFormat(
                    formatId = formatId,
                    ext = ext,
                    protocol = protocol,
                    vcodec = vcodec,
                    acodec = acodec,
                    width = width,
                    height = height,
                    tbr = tbr,
                    abr = abr,
                    fileSize = fileSize,
                    url = url,
                    headers = headers
                )
            )
        }
        return result
    }

    private fun pickBestCandidate(candidates: List<RawFormat>): RawFormat {
        return candidates.sortedWith(
            compareByDescending<RawFormat> { it.isMuxed && it.ext == "mp4" && it.isH264 }
                .thenByDescending { it.isMuxed && it.ext == "mp4" }
                .thenByDescending { it.ext == "mp4" && it.isH264 }
                .thenByDescending { it.ext == "mp4" }
                .thenByDescending { it.isH264 }
                .thenByDescending { it.isMuxed }
                .thenByDescending { it.tbr ?: 0.0 }
        ).first()
    }

    private fun estimateBytes(format: RawFormat, durationSeconds: Double?): Long? {
        if (format.fileSize != null && format.fileSize > 0L) return format.fileSize
        val bitrateKbps = format.tbr ?: format.abr ?: return null
        if (durationSeconds == null || durationSeconds <= 0.0) return null
        return ((bitrateKbps * 1000.0 * durationSeconds) / 8.0).toLong()
    }

    private fun pickBestThumbnail(thumbnails: JSONArray?): String? {
        if (thumbnails == null || thumbnails.length() == 0) return null
        var bestUrl: String? = null
        var bestScore = -1
        for (i in 0 until thumbnails.length()) {
            val obj = thumbnails.optJSONObject(i) ?: continue
            val url = obj.optNullableString("url") ?: continue
            val w = obj.optInt("width", 0)
            val h = obj.optInt("height", 0)
            val score = if (w > 0 && h > 0) w * h else i
            if (score >= bestScore) {
                bestScore = score
                bestUrl = url
            }
        }
        return bestUrl
    }

    private fun extractHeaders(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val map = linkedMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.optNullableString(key) ?: continue
            map[key] = value
        }
        return map
    }

    fun translateError(rawError: String?): String {
        val msg = rawError?.lowercase().orEmpty()
        return when {
            msg.contains("drm") ->
                "Bu içerik DRM korumalı olduğu için indirilemez."

            msg.contains("private video") ||
                msg.contains("login required") ||
                msg.contains("sign in") ||
                msg.contains("members-only") ||
                msg.contains("cookies") ||
                msg.contains("authentication") ->
                "Bu içerik gizli veya giriş gerektiriyor. Yalnızca herkese açık videolar indirilebilir."

            msg.contains("video unavailable") ||
                msg.contains("http error 404") ||
                msg.contains("not found") ||
                msg.contains("been removed") ||
                msg.contains("does not exist") ->
                "Video bulunamadı. Silinmiş veya erişime kapalı olabilir."

            msg.contains("unsupported url") ||
                msg.contains("no video formats found") ->
                "Bu sayfada doğrudan video bulunamadı. Tarayıcı sekmesinden sayfayı açıp videoyu oynatarak yakalamayı deneyebilirsiniz."

            msg.contains("unable to resolve host") ||
                msg.contains("timed out") ||
                msg.contains("connection") ||
                msg.contains("network is unreachable") ->
                "Bağlantı hatası. İnternet bağlantınızı kontrol edip tekrar deneyin."

            else ->
                "Video çözümlenemedi. Bağlantıyı kontrol edip tekrar deneyin."
        }
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key, "").trim()
        return value.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }
}
