package com.reevita.multidown.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

object MediaDownloader {
    private const val FOLDER_NAME = "MultiDown"
    private const val BUFFER_SIZE = 16 * 1024
    private const val PROGRESS_BYTE_STEP = 64 * 1024L
    private const val PROGRESS_TIME_STEP_MS = 80L

    private val downloadClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    sealed class DownloadProgress {
        data class Running(
            val progress: Float?,
            val statusText: String,
            val downloadedBytes: Long = 0L,
            val totalBytes: Long = -1L,
            val etaSeconds: Long = -1L
        ) : DownloadProgress()

        data class Success(
            val uri: Uri,
            val fileName: String,
            val sizeBytes: Long,
            val isAudio: Boolean
        ) : DownloadProgress()

        data class Failed(val message: String) : DownloadProgress()
    }

    suspend fun downloadOption(
        context: Context,
        item: MediaItem,
        option: MediaFormatOption,
        titleHint: String,
        processId: String,
        onProgress: (DownloadProgress.Running) -> Unit
    ): DownloadProgress = withContext(Dispatchers.IO) {
        val safeTitle = TweetUrlParser.sanitizeFileNameSegment(titleHint, maxLen = 28)
        val safeQuality = TweetUrlParser.sanitizeFileNameSegment(option.qualityLabel, maxLen = 16)
        val timestamp = System.currentTimeMillis() / 1000
        val filePrefix = "MD_${safeTitle}_${safeQuality}_$timestamp"

        if (option.backend == DownloadBackend.DIRECT_HTTP && !option.directUrl.isNullOrBlank()) {
            val ext = option.ext.lowercase().ifBlank { "mp4" }
            val isAudio = option.isAudioOnly || UniversalUrlParser.isAudioExtension(ext)
            val fileName = "$filePrefix.$ext"
            val mimeType = mimeTypeForExtension(ext, isAudio)
            return@withContext downloadDirectHttp(
                context = context,
                videoUrl = option.directUrl,
                fileName = fileName,
                mimeType = mimeType,
                isAudio = isAudio,
                headers = option.httpHeaders,
                onProgress = onProgress
            )
        }

        val tempDir = File(context.cacheDir, "dl_$processId")
        try {
            val targetUrl = item.webpageUrl.ifBlank { option.directUrl.orEmpty() }
            if (targetUrl.isBlank()) {
                return@withContext DownloadProgress.Failed("Geçerli indirme bağlantısı bulunamadı.")
            }

            val dlResult = YtDlpEngine.downloadToTempDir(
                appContext = context.applicationContext,
                url = targetUrl,
                outputDir = tempDir,
                fileNamePrefix = filePrefix,
                formatSelector = option.formatSelector,
                isAudioOnly = option.isAudioOnly,
                processId = processId,
                referer = option.httpHeaders["Referer"],
                userAgent = option.httpHeaders["User-Agent"],
                onProgress = { fraction, label, eta ->
                    onProgress(
                        DownloadProgress.Running(
                            progress = fraction,
                            statusText = label,
                            etaSeconds = eta
                        )
                    )
                }
            )

            val tempFile = dlResult.getOrElse { err ->
                return@withContext DownloadProgress.Failed(
                    err.message ?: "Medya indirilemedi."
                )
            }

            val finalExt = tempFile.extension.lowercase().ifBlank { option.ext.ifBlank { "mp4" } }
            val isAudio = option.isAudioOnly || UniversalUrlParser.isAudioExtension(finalExt)
            val finalFileName = "$filePrefix.$finalExt"
            val mimeType = mimeTypeForExtension(finalExt, isAudio)

            onProgress(
                DownloadProgress.Running(
                    progress = 1f,
                    statusText = "Galeriye kaydediliyor..."
                )
            )

            FileInputStream(tempFile).use { input ->
                saveStreamToDevice(
                    context = context,
                    fileName = finalFileName,
                    mimeType = mimeType,
                    isAudio = isAudio,
                    inputStream = input,
                    totalBytes = tempFile.length(),
                    reportProgress = false,
                    onProgress = onProgress
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            DownloadProgress.Failed("Depolama izni verilmediği için dosya kaydedilemedi.")
        } catch (e: Exception) {
            DownloadProgress.Failed("Dosya kaydedilemedi: ${e.localizedMessage ?: "Bilinmeyen hata"}")
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
    }

    private suspend fun downloadDirectHttp(
        context: Context,
        videoUrl: String,
        fileName: String,
        mimeType: String,
        isAudio: Boolean,
        headers: Map<String, String>,
        onProgress: (DownloadProgress.Running) -> Unit
    ): DownloadProgress {
        val requestBuilder = Request.Builder()
            .url(videoUrl)
            .header("User-Agent", headers["User-Agent"] ?: XVideoRepository.USER_AGENT)
            .get()
        headers.forEach { (key, value) ->
            if (!key.equals("User-Agent", ignoreCase = true)) {
                requestBuilder.header(key, value)
            }
        }

        val call = downloadClient.newCall(requestBuilder.build())
        val job = currentCoroutineContext()[kotlinx.coroutines.Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                call.cancel()
            }
        }

        return try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    return DownloadProgress.Failed(
                        "Medya sunucudan indirilemedi (HTTP ${response.code})."
                    )
                }
                val body = response.body
                    ?: return DownloadProgress.Failed("Boş yanıt alındı.")
                saveStreamToDevice(
                    context = context,
                    fileName = fileName,
                    mimeType = mimeType,
                    isAudio = isAudio,
                    inputStream = body.byteStream(),
                    totalBytes = body.contentLength(),
                    reportProgress = true,
                    onProgress = onProgress
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            DownloadProgress.Failed("İndirme sırasında bağlantı hatası oluştu. Lütfen tekrar deneyin.")
        } catch (_: SecurityException) {
            DownloadProgress.Failed("Depolama izni verilmediği için dosya kaydedilemedi.")
        } catch (e: Exception) {
            DownloadProgress.Failed("Dosya kaydedilemedi: ${e.localizedMessage ?: "Bilinmeyen hata"}")
        } finally {
            cancelHandle?.dispose()
        }
    }

    private suspend fun saveStreamToDevice(
        context: Context,
        fileName: String,
        mimeType: String,
        isAudio: Boolean,
        inputStream: InputStream,
        totalBytes: Long,
        reportProgress: Boolean,
        onProgress: (DownloadProgress.Running) -> Unit
    ): DownloadProgress {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveWithMediaStore(
                context = context,
                fileName = fileName,
                mimeType = mimeType,
                isAudio = isAudio,
                inputStream = inputStream,
                totalBytes = totalBytes,
                reportProgress = reportProgress,
                onProgress = onProgress
            )
        } else {
            saveLegacyFile(
                context = context,
                fileName = fileName,
                mimeType = mimeType,
                isAudio = isAudio,
                inputStream = inputStream,
                totalBytes = totalBytes,
                reportProgress = reportProgress,
                onProgress = onProgress
            )
        }
    }

    private suspend fun saveWithMediaStore(
        context: Context,
        fileName: String,
        mimeType: String,
        isAudio: Boolean,
        inputStream: InputStream,
        totalBytes: Long,
        reportProgress: Boolean,
        onProgress: (DownloadProgress.Running) -> Unit
    ): DownloadProgress {
        val resolver = context.contentResolver
        val baseDir = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        val collectionUri = if (isAudio) {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$baseDir/$FOLDER_NAME")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(collectionUri, values)
            ?: return DownloadProgress.Failed("Galeriye kayıt oluşturulamadı.")

        try {
            val bytesCopied = resolver.openOutputStream(itemUri)?.use { output ->
                copyStreamWithProgress(
                    input = inputStream,
                    output = output,
                    totalBytes = totalBytes,
                    reportProgress = reportProgress,
                    onProgress = onProgress
                )
            } ?: throw IOException("Çıktı akışı açılamadı.")

            val finishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(itemUri, finishValues, null, null)
            return DownloadProgress.Success(
                uri = itemUri,
                fileName = fileName,
                sizeBytes = bytesCopied,
                isAudio = isAudio
            )
        } catch (e: CancellationException) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw e
        } catch (e: Exception) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw e
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun saveLegacyFile(
        context: Context,
        fileName: String,
        mimeType: String,
        isAudio: Boolean,
        inputStream: InputStream,
        totalBytes: Long,
        reportProgress: Boolean,
        onProgress: (DownloadProgress.Running) -> Unit
    ): DownloadProgress {
        val baseDirName = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        val targetDir = File(Environment.getExternalStoragePublicDirectory(baseDirName), FOLDER_NAME)
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            return DownloadProgress.Failed("$baseDirName/$FOLDER_NAME klasörü oluşturulamadı.")
        }
        val targetFile = File(targetDir, fileName)

        try {
            val bytesCopied = FileOutputStream(targetFile).use { output ->
                copyStreamWithProgress(
                    input = inputStream,
                    output = output,
                    totalBytes = totalBytes,
                    reportProgress = reportProgress,
                    onProgress = onProgress
                )
            }
            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetFile.absolutePath),
                arrayOf(mimeType),
                null
            )
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                targetFile
            )
            return DownloadProgress.Success(
                uri = contentUri,
                fileName = fileName,
                sizeBytes = bytesCopied,
                isAudio = isAudio
            )
        } catch (e: CancellationException) {
            runCatching { targetFile.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { targetFile.delete() }
            throw e
        }
    }

    private suspend fun copyStreamWithProgress(
        input: InputStream,
        output: OutputStream,
        totalBytes: Long,
        reportProgress: Boolean,
        onProgress: (DownloadProgress.Running) -> Unit
    ): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var bytesCopied = 0L
        var lastReportedBytes = 0L
        var lastReportTime = 0L

        if (reportProgress) {
            onProgress(
                DownloadProgress.Running(
                    progress = if (totalBytes > 0L) 0f else null,
                    statusText = "İndiriliyor...",
                    downloadedBytes = 0L,
                    totalBytes = totalBytes
                )
            )
        }

        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            bytesCopied += read

            if (reportProgress) {
                val now = System.currentTimeMillis()
                if (bytesCopied - lastReportedBytes >= PROGRESS_BYTE_STEP || now - lastReportTime >= PROGRESS_TIME_STEP_MS) {
                    val progress = if (totalBytes > 0L) {
                        (bytesCopied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        null
                    }
                    onProgress(
                        DownloadProgress.Running(
                            progress = progress,
                            statusText = "İndiriliyor...",
                            downloadedBytes = bytesCopied,
                            totalBytes = totalBytes
                        )
                    )
                    lastReportedBytes = bytesCopied
                    lastReportTime = now
                }
            }
        }
        output.flush()
        if (reportProgress) {
            onProgress(
                DownloadProgress.Running(
                    progress = 1f,
                    statusText = "Tamamlandı",
                    downloadedBytes = bytesCopied,
                    totalBytes = if (totalBytes > 0L) totalBytes else bytesCopied
                )
            )
        }
        return bytesCopied
    }

    suspend fun listDownloadedMedia(context: Context): List<DownloadedMediaItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val videos = queryMediaStoreCollection(
                context = context,
                collectionUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                isAudio = false
            )
            val audios = queryMediaStoreCollection(
                context = context,
                collectionUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                isAudio = true
            )
            (videos + audios).sortedByDescending { it.dateAddedSeconds }
        } else {
            val videos = listLegacyFolder(context, Environment.DIRECTORY_MOVIES, isAudio = false)
            val audios = listLegacyFolder(context, Environment.DIRECTORY_MUSIC, isAudio = true)
            (videos + audios).sortedByDescending { it.dateAddedSeconds }
        }
    }

    private fun queryMediaStoreCollection(
        context: Context,
        collectionUri: Uri,
        isAudio: Boolean
    ): List<DownloadedMediaItem> {
        val items = mutableListOf<DownloadedMediaItem>()
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.DATE_ADDED
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0"
        val selectionArgs = arrayOf("%$FOLDER_NAME%")
        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(collectionUri, mediaId)
                    val stableId = if (isAudio) -(mediaId + 1_000_000_000L) else mediaId
                    items.add(
                        DownloadedMediaItem(
                            id = stableId,
                            contentUri = uri,
                            displayName = cursor.getString(nameCol) ?: if (isAudio) "audio.mp3" else "video.mp4",
                            sizeBytes = cursor.getLong(sizeCol),
                            durationMillis = cursor.getLong(durationCol),
                            dateAddedSeconds = cursor.getLong(dateCol),
                            isAudio = isAudio
                        )
                    )
                }
            }
        }
        return items
    }

    @Suppress("DEPRECATION")
    private fun listLegacyFolder(
        context: Context,
        directoryType: String,
        isAudio: Boolean
    ): List<DownloadedMediaItem> {
        val allowedExts = if (isAudio) setOf("mp3", "m4a", "aac", "ogg", "opus") else setOf("mp4", "webm", "mov", "mkv", "m4v")
        val targetDir = File(Environment.getExternalStoragePublicDirectory(directoryType), FOLDER_NAME)
        if (!targetDir.exists()) return emptyList()
        val files = targetDir.listFiles { file ->
            file.isFile && file.extension.lowercase() in allowedExts
        }?.sortedByDescending { it.lastModified() } ?: return emptyList()

        return files.map { file ->
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            DownloadedMediaItem(
                id = file.absolutePath.hashCode().toLong(),
                contentUri = uri,
                displayName = file.name,
                sizeBytes = file.length(),
                durationMillis = readDurationMillis(context, uri),
                dateAddedSeconds = file.lastModified() / 1000L,
                isAudio = isAudio
            )
        }
    }

    suspend fun deleteDownloadedMedia(context: Context, item: DownloadedMediaItem): Boolean = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                context.contentResolver.delete(item.contentUri, null, null) > 0
            }.getOrDefault(false)
        } else {
            @Suppress("DEPRECATION")
            val dirType = if (item.isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
            @Suppress("DEPRECATION")
            val targetDir = File(Environment.getExternalStoragePublicDirectory(dirType), FOLDER_NAME)
            val targetFile = File(targetDir, item.displayName)
            val deleted = targetFile.exists() && targetFile.delete()
            if (deleted) {
                MediaScannerConnection.scanFile(context, arrayOf(targetFile.absolutePath), null, null)
            }
            deleted
        }
    }

    suspend fun loadVideoThumbnail(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return@withContext context.contentResolver.loadThumbnail(uri, Size(320, 180), null)
            } catch (_: Exception) {
                // Fall back to MediaMetadataRetriever
            }
        }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.getFrameAtTime(0)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun readDurationMillis(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun mimeTypeForExtension(ext: String, isAudio: Boolean): String {
        return when (ext.lowercase()) {
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "ogg", "opus" -> "audio/ogg"
            "webm" -> if (isAudio) "audio/webm" else "video/webm"
            "mov" -> "video/quicktime"
            "mkv" -> "video/x-matroska"
            else -> if (isAudio) "audio/mpeg" else "video/mp4"
        }
    }
}
