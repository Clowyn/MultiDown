package com.reevita.multidown.data

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

object YtDlpEngine {

    private const val PREFS_NAME = "youtubedl-android"
    private const val KEY_DLP_VERSION = "dlpVersion"
    private const val KEY_DLP_VERSION_NAME = "dlpVersionName"
    private const val GITHUB_LATEST_URL = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest"

    sealed class EngineStatus {
        data object Initializing : EngineStatus()
        data class Ready(val version: String?) : EngineStatus()
        data class Error(val message: String) : EngineStatus()
    }

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initLock = Any()

    private val updateHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    @Volatile
    private var initDeferred: CompletableDeferred<Unit>? = null

    private val _status = MutableStateFlow<EngineStatus>(EngineStatus.Initializing)
    val status: StateFlow<EngineStatus> = _status.asStateFlow()

    fun startInitialization(appContext: Context) {
        val ctx = appContext.applicationContext
        val shouldLaunch: Boolean
        val deferred: CompletableDeferred<Unit>
        synchronized(initLock) {
            val existing = initDeferred
            if (existing != null && !existing.isCompleted) {
                return
            }
            if (existing != null && !existing.isCancelled && _status.value is EngineStatus.Ready) {
                return
            }
            deferred = CompletableDeferred()
            initDeferred = deferred
            shouldLaunch = true
        }
        if (shouldLaunch) {
            _status.value = EngineStatus.Initializing
            engineScope.launch {
                try {
                    YoutubeDL.getInstance().init(ctx)
                    FFmpeg.getInstance().init(ctx)
                    val version = runCatching { YoutubeDL.getInstance().versionName(ctx) }.getOrNull()
                    _status.value = EngineStatus.Ready(version)
                    deferred.complete(Unit)
                } catch (e: Throwable) {
                    val detail = describeThrowable(e)
                    val msg = "İndirme motoru başlatılamadı: $detail"
                    _status.value = EngineStatus.Error(msg)
                    deferred.completeExceptionally(IOException(msg, e))
                }
            }
        }
    }

    suspend fun awaitReady(appContext: Context) {
        val deferred = synchronized(initLock) { initDeferred }
        if (deferred == null || _status.value is EngineStatus.Error) {
            startInitialization(appContext)
        }
        val active = synchronized(initLock) { initDeferred }
            ?: throw IOException("İndirme motoru başlatılamadı.")
        active.await()
    }

    suspend fun dumpJson(
        appContext: Context,
        url: String,
        processId: String,
        referer: String? = null,
        userAgent: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            awaitReady(appContext)
        } catch (e: Exception) {
            return@withContext Result.failure(IOException(e.message ?: "İndirme motoru hazır değil.", e))
        }

        val request = YoutubeDLRequest(url).apply {
            addOption("--dump-json")
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--socket-timeout", "20")
            if (!referer.isNullOrBlank()) {
                addOption("--referer", referer)
            }
            if (!userAgent.isNullOrBlank()) {
                addOption("--user-agent", userAgent)
            }
        }

        val job = currentCoroutineContext()[kotlinx.coroutines.Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                cancelProcess(processId)
            }
        }

        try {
            val response = YoutubeDL.getInstance().execute(request, processId, null)
            val output = response.out.orEmpty()
            if (output.isBlank()) {
                val errText = YtDlpResponseParser.translateError(response.err)
                Result.failure(IOException(errText))
            } else {
                Result.success(output)
            }
        } catch (e: YoutubeDL.CanceledException) {
            throw CancellationException("İstek iptal edildi.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: YoutubeDLException) {
            val raw = e.message.orEmpty()
            if (raw.contains("canceled", ignoreCase = true) || raw.contains("cancelled", ignoreCase = true)) {
                throw CancellationException("İstek iptal edildi.", e)
            }
            Result.failure(IOException(YtDlpResponseParser.translateError(raw), e))
        } catch (e: Exception) {
            Result.failure(IOException(YtDlpResponseParser.translateError(e.message), e))
        } finally {
            cancelHandle?.dispose()
        }
    }

    suspend fun downloadToTempDir(
        appContext: Context,
        url: String,
        outputDir: File,
        fileNamePrefix: String,
        formatSelector: String?,
        isAudioOnly: Boolean,
        processId: String,
        referer: String? = null,
        userAgent: String? = null,
        onProgress: (progressFraction: Float?, statusLabel: String, etaSeconds: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            awaitReady(appContext)
        } catch (e: Exception) {
            return@withContext Result.failure(IOException(e.message ?: "İndirme motoru hazır değil.", e))
        }

        if (outputDir.exists()) {
            outputDir.deleteRecursively()
        }
        if (!outputDir.mkdirs()) {
            return@withContext Result.failure(IOException("Geçici indirme klasörü oluşturulamadı."))
        }

        val request = YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--newline")
            addOption("--no-mtime")
            addOption("--socket-timeout", "25")
            addOption("--retries", "3")
            addOption("-o", "${outputDir.absolutePath}/$fileNamePrefix.%(ext)s")

            if (isAudioOnly) {
                addOption("-f", "bestaudio/best")
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
            } else {
                addOption("-f", formatSelector ?: "bestvideo+bestaudio/best")
                addOption("--merge-output-format", "mp4")
            }

            if (!referer.isNullOrBlank()) {
                addOption("--referer", referer)
            }
            if (!userAgent.isNullOrBlank()) {
                addOption("--user-agent", userAgent)
            }
        }

        val job = currentCoroutineContext()[kotlinx.coroutines.Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                cancelProcess(processId)
            }
        }

        onProgress(0f, "Hazırlanıyor...", -1L)

        try {
            YoutubeDL.getInstance().execute(request, processId) { progress, etaInSeconds, line ->
                val lowerLine = line.lowercase()
                when {
                    lowerLine.contains("[extractaudio]") ->
                        onProgress(null, "MP3'e dönüştürülüyor...", -1L)
                    lowerLine.contains("[merger]") || lowerLine.contains("[ffmpeg]") ->
                        onProgress(null, "Birleştiriliyor (FFmpeg)...", -1L)
                    progress in 0f..100f ->
                        onProgress(
                            (progress / 100f).coerceIn(0f, 1f),
                            "İndiriliyor...",
                            if (etaInSeconds > 0L) etaInSeconds else -1L
                        )
                    else ->
                        onProgress(null, "İndiriliyor...", -1L)
                }
            }

            val mediaExtensions = setOf("mp4", "mp3", "m4a", "webm", "mkv", "mov", "ogg", "opus")
            val producedFile = outputDir.listFiles()
                ?.filter { file ->
                    file.isFile &&
                        !file.name.endsWith(".part", ignoreCase = true) &&
                        !file.name.endsWith(".ytdl", ignoreCase = true) &&
                        !file.name.endsWith(".temp", ignoreCase = true) &&
                        file.extension.lowercase() in mediaExtensions
                }
                ?.maxByOrNull { it.length() }

            if (producedFile == null || producedFile.length() == 0L) {
                Result.failure(IOException("İndirilen dosya oluşturulamadı."))
            } else {
                Result.success(producedFile)
            }
        } catch (e: YoutubeDL.CanceledException) {
            throw CancellationException("İndirme iptal edildi.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: YoutubeDLException) {
            val raw = e.message.orEmpty()
            if (raw.contains("canceled", ignoreCase = true) || raw.contains("cancelled", ignoreCase = true)) {
                throw CancellationException("İndirme iptal edildi.", e)
            }
            Result.failure(IOException(YtDlpResponseParser.translateError(raw), e))
        } catch (e: Exception) {
            Result.failure(IOException(YtDlpResponseParser.translateError(e.message), e))
        } finally {
            cancelHandle?.dispose()
        }
    }

    fun cancelProcess(processId: String) {
        runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }
    }

    suspend fun updateEngine(appContext: Context): Result<String> = withContext(Dispatchers.IO) {
        val ctx = appContext.applicationContext
        try {
            awaitReady(ctx)
        } catch (e: Exception) {
            return@withContext Result.failure(
                IOException(e.message ?: "İndirme motoru başlatılamadığı için güncellenemedi.", e)
            )
        }

        // 1. Primary: built-in updater
        val builtInAttempt = runCatching {
            YoutubeDL.getInstance().updateYoutubeDL(ctx, YoutubeDL.UpdateChannel.STABLE)
        }
        if (builtInAttempt.isSuccess) {
            val updateStatus = builtInAttempt.getOrNull()
            val version = runCatching { YoutubeDL.getInstance().versionName(ctx) }.getOrNull()
            _status.value = EngineStatus.Ready(version)
            val message = when (updateStatus) {
                YoutubeDL.UpdateStatus.DONE ->
                    if (!version.isNullOrBlank()) "İndirme motoru güncellendi ($version)!" else "İndirme motoru güncellendi!"
                else ->
                    if (!version.isNullOrBlank()) "İndirme motoru zaten güncel ($version)." else "İndirme motoru zaten güncel."
            }
            return@withContext Result.success(message)
        }

        // 2. Fallback: resilient OkHttp updater (60s timeout + explicit User-Agent)
        return@withContext updateViaOkHttp(ctx)
    }

    private fun updateViaOkHttp(ctx: Context): Result<String> {
        val tempFile = File.createTempFile("ytdlp_update_", ".bin", ctx.cacheDir)
        try {
            val metaRequest = Request.Builder()
                .url(GITHUB_LATEST_URL)
                .header("User-Agent", XVideoRepository.USER_AGENT)
                .header("Accept", "application/vnd.github+json")
                .get()
                .build()

            val releaseJson = updateHttpClient.newCall(metaRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(
                        IOException("Güncelleme kontrolü başarısız (HTTP ${response.code}).")
                    )
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return Result.failure(IOException("Boş güncelleme yanıtı alındı."))
                }
                JSONObject(body)
            }

            val tagName = releaseJson.optString("tag_name", "").trim()
            val releaseName = releaseJson.optString("name", tagName).trim().ifBlank { tagName }
            if (tagName.isEmpty()) {
                return Result.failure(IOException("Sürüm bilgisi okunamadı."))
            }

            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val currentTag = prefs.getString(KEY_DLP_VERSION, null)
            if (currentTag == tagName) {
                _status.value = EngineStatus.Ready(releaseName)
                return Result.success("İndirme motoru zaten güncel ($releaseName).")
            }

            val assets = releaseJson.optJSONArray("assets")
                ?: return Result.failure(IOException("Güncelleme dosyaları bulunamadı."))

            var downloadUrl = ""
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                if (asset.optString("name") == YoutubeDL.ytdlpBin) {
                    downloadUrl = asset.optString("browser_download_url", "")
                    break
                }
            }
            if (downloadUrl.isBlank()) {
                return Result.failure(IOException("yt-dlp indirme bağlantısı bulunamadı."))
            }

            val binRequest = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", XVideoRepository.USER_AGENT)
                .get()
                .build()

            updateHttpClient.newCall(binRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(
                        IOException("Güncelleme indirilemedi (HTTP ${response.code}).")
                    )
                }
                val body = response.body
                    ?: return Result.failure(IOException("Boş güncelleme dosyası alındı."))
                FileOutputStream(tempFile).use { output ->
                    body.byteStream().use { input ->
                        input.copyTo(output)
                    }
                }
            }

            if (tempFile.length() < 100_000L) {
                return Result.failure(IOException("İndirilen güncelleme dosyası eksik görünüyor."))
            }

            val baseDir = File(ctx.noBackupFilesDir, YoutubeDL.baseName)
            val ytdlpDir = File(baseDir, YoutubeDL.ytdlpDirName)
            if (ytdlpDir.exists()) {
                ytdlpDir.deleteRecursively()
            }
            if (!ytdlpDir.mkdirs()) {
                return Result.failure(IOException("Motor klasörü oluşturulamadı."))
            }
            val targetBinary = File(ytdlpDir, YoutubeDL.ytdlpBin)
            tempFile.copyTo(targetBinary, overwrite = true)
            targetBinary.setReadable(true, false)
            targetBinary.setExecutable(true, false)

            prefs.edit()
                .putString(KEY_DLP_VERSION, tagName)
                .putString(KEY_DLP_VERSION_NAME, releaseName)
                .apply()

            _status.value = EngineStatus.Ready(releaseName)
            return Result.success("İndirme motoru güncellendi ($releaseName)!")
        } catch (e: IOException) {
            return Result.failure(
                IOException("Güncelleme başarısız: ${e.message ?: "Bağlantı hatası."}", e)
            )
        } catch (e: Exception) {
            return Result.failure(
                IOException("Güncelleme başarısız: ${describeThrowable(e)}", e)
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun describeThrowable(throwable: Throwable): String {
        var current: Throwable = throwable
        var depth = 0
        while (current.cause != null && depth < 6) {
            current = current.cause!!
            depth++
        }
        val msg = current.message?.takeIf { it.isNotBlank() }
            ?: throwable.message?.takeIf { it.isNotBlank() }
        return if (msg != null) "${current.javaClass.simpleName}: $msg" else current.javaClass.simpleName
    }
}
