package com.reevita.multidown.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.reevita.multidown.data.DownloadBackend
import com.reevita.multidown.data.DownloadedMediaItem
import com.reevita.multidown.data.MediaDownloader
import com.reevita.multidown.data.MediaFormatOption
import com.reevita.multidown.data.MediaItem
import com.reevita.multidown.data.ResolvedMediaResult
import com.reevita.multidown.data.SniffedWebMedia
import com.reevita.multidown.data.SupportedPlatform
import com.reevita.multidown.data.UniversalMediaRepository
import com.reevita.multidown.data.UniversalUrlParser
import com.reevita.multidown.data.YtDlpEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

sealed class MediaDownloadUiState {
    data object Idle : MediaDownloadUiState()
    data class Downloading(
        val progress: Float?,
        val statusText: String,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = -1L,
        val etaSeconds: Long = -1L
    ) : MediaDownloadUiState()

    data class Completed(
        val uri: Uri,
        val fileName: String,
        val isAudio: Boolean,
        val variantIndex: Int
    ) : MediaDownloadUiState()

    data class Error(val message: String) : MediaDownloadUiState()
}

data class MainUiState(
    val urlInput: String = "",
    val isResolving: Boolean = false,
    val resolveError: String? = null,
    val mediaResult: ResolvedMediaResult? = null,
    val selectedVariantIndexByItemId: Map<String, Int> = emptyMap(),
    val downloadStates: Map<String, MediaDownloadUiState> = emptyMap(),
    val downloadedMedia: List<DownloadedMediaItem> = emptyList(),
    val isLoadingLibrary: Boolean = false,
    val libraryFilter: Int = 0, // 0 = Tümü, 1 = Videolar, 2 = Sesler
    val selectedTab: Int = 0,  // 0 = İndir, 1 = Tarayıcı, 2 = İndirilenler
    val engineStatus: YtDlpEngine.EngineStatus = YtDlpEngine.EngineStatus.Initializing,
    val isUpdatingEngine: Boolean = false,
    val snackbarMessage: String? = null
)

class MainViewModel(
    private val repository: UniversalMediaRepository = UniversalMediaRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var resolveJob: Job? = null
    private var resolveProcessId: String? = null
    private val activeDownloadJobs = mutableMapOf<String, Job>()
    private val activeDownloadProcessIds = mutableMapOf<String, String>()

    init {
        viewModelScope.launch {
            YtDlpEngine.status.collect { engineStatus ->
                _uiState.update { it.copy(engineStatus = engineStatus) }
            }
        }
    }

    fun onTabSelected(index: Int) {
        _uiState.update { it.copy(selectedTab = index) }
    }

    fun onLibraryFilterSelected(filterIndex: Int) {
        _uiState.update { it.copy(libraryFilter = filterIndex) }
    }

    fun onUrlChanged(text: String) {
        _uiState.update {
            it.copy(
                urlInput = text,
                resolveError = if (text.isBlank()) null else it.resolveError
            )
        }
    }

    fun clearUrl() {
        cancelResolve()
        _uiState.update {
            it.copy(
                urlInput = "",
                isResolving = false,
                resolveError = null,
                mediaResult = null,
                selectedVariantIndexByItemId = emptyMap(),
                downloadStates = emptyMap()
            )
        }
    }

    fun cancelResolve() {
        resolveProcessId?.let { YtDlpEngine.cancelProcess(it) }
        resolveProcessId = null
        resolveJob?.cancel()
        resolveJob = null
        _uiState.update { it.copy(isResolving = false) }
    }

    fun onSharedTextReceived(context: Context, text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        _uiState.update {
            it.copy(
                selectedTab = 0,
                urlInput = cleaned,
                resolveError = null
            )
        }
        resolveCurrentUrl(context.applicationContext)
    }

    fun downloadFromBrowserPage(context: Context, pageUrl: String) {
        val cleaned = pageUrl.trim()
        if (cleaned.isEmpty()) return
        _uiState.update {
            it.copy(
                selectedTab = 0,
                urlInput = cleaned,
                resolveError = null
            )
        }
        resolveCurrentUrl(context.applicationContext)
    }

    fun downloadSniffedStream(context: Context, sniffed: SniffedWebMedia) {
        val appContext = context.applicationContext
        val ext = if (sniffed.isHlsOrDash) {
            "mp4"
        } else {
            UniversalUrlParser.extractPathExtension(sniffed.url) ?: "mp4"
        }
        val isAudio = UniversalUrlParser.isAudioExtension(ext)
        val headers = buildMap {
            if (!sniffed.referer.isNullOrBlank()) put("Referer", sniffed.referer)
            if (!sniffed.userAgent.isNullOrBlank()) put("User-Agent", sniffed.userAgent)
        }
        val host = UniversalUrlParser.extractHost(sniffed.url) ?: "web"
        val itemId = "sniff_${sniffed.url.hashCode()}"
        val option = MediaFormatOption(
            id = "${itemId}_0",
            qualityLabel = sniffed.mimeOrExt,
            detailText = if (sniffed.isHlsOrDash) "FFmpeg ile MP4'e birleştirilir" else "Tarayıcıdan yakalandı",
            width = null,
            height = null,
            estimatedSizeBytes = null,
            isAudioOnly = isAudio,
            ext = ext,
            backend = if (sniffed.isHlsOrDash) DownloadBackend.YT_DLP else DownloadBackend.DIRECT_HTTP,
            directUrl = sniffed.url,
            formatSelector = if (sniffed.isHlsOrDash) "best" else null,
            httpHeaders = headers
        )
        val item = MediaItem(
            id = itemId,
            title = sniffed.title,
            thumbnailUrl = null,
            durationSeconds = null,
            width = null,
            height = null,
            webpageUrl = sniffed.url,
            variants = listOf(option)
        )
        val result = ResolvedMediaResult(
            sourceId = itemId,
            webpageUrl = sniffed.url,
            platform = SupportedPlatform.WEB,
            title = sniffed.title,
            authorName = host,
            authorSubtitle = "Tarayıcıdan Yakalandı",
            authorAvatarUrl = null,
            description = "",
            items = listOf(item),
            sourceProvider = "sniffer"
        )

        cancelResolve()
        _uiState.update {
            it.copy(
                selectedTab = 0,
                urlInput = sniffed.url,
                isResolving = false,
                resolveError = null,
                mediaResult = result,
                selectedVariantIndexByItemId = mapOf(item.id to 0),
                downloadStates = emptyMap()
            )
        }
        startDownload(appContext, item)
    }

    fun resolveCurrentUrl(context: Context) {
        val appContext = context.applicationContext
        val query = _uiState.value.urlInput.trim()
        if (query.isEmpty()) {
            _uiState.update {
                it.copy(resolveError = "Lütfen önce bir video veya site bağlantısı yapıştırın.")
            }
            return
        }

        cancelResolve()
        val procId = "resolve_${UUID.randomUUID()}"
        resolveProcessId = procId

        resolveJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isResolving = true,
                    resolveError = null,
                    mediaResult = null,
                    selectedVariantIndexByItemId = emptyMap(),
                    downloadStates = emptyMap()
                )
            }

            try {
                val result = repository.resolve(appContext, query, procId)
                result.fold(
                    onSuccess = { resolved ->
                        val defaultSelections = resolved.items.associate { it.id to 0 }
                        _uiState.update {
                            it.copy(
                                isResolving = false,
                                mediaResult = resolved,
                                selectedVariantIndexByItemId = defaultSelections,
                                resolveError = null
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isResolving = false,
                                resolveError = error.message ?: "Video bilgileri alınamadı."
                            )
                        }
                    }
                )
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isResolving = false) }
            } finally {
                if (resolveProcessId == procId) {
                    resolveProcessId = null
                }
            }
        }
    }

    fun selectVariant(itemId: String, index: Int) {
        _uiState.update { state ->
            state.copy(
                selectedVariantIndexByItemId = state.selectedVariantIndexByItemId + (itemId to index)
            )
        }
    }

    fun startDownload(context: Context, item: MediaItem) {
        val state = _uiState.value
        val resolved = state.mediaResult ?: return
        val selectedIndex = state.selectedVariantIndexByItemId[item.id] ?: 0
        val option = item.variants.getOrNull(selectedIndex) ?: item.variants.firstOrNull() ?: return
        val appContext = context.applicationContext

        cancelDownload(item.id)
        val procId = "dl_${UUID.randomUUID().toString().take(8)}"
        activeDownloadProcessIds[item.id] = procId

        val titleHint = item.title?.takeIf { it.isNotBlank() } ?: resolved.title

        val job = viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    downloadStates = current.downloadStates + (
                        item.id to MediaDownloadUiState.Downloading(
                            progress = 0f,
                            statusText = "Başlatılıyor..."
                        )
                    )
                )
            }

            try {
                val outcome = MediaDownloader.downloadOption(
                    context = appContext,
                    item = item,
                    option = option,
                    titleHint = titleHint,
                    processId = procId,
                    onProgress = { running ->
                        _uiState.update { current ->
                            current.copy(
                                downloadStates = current.downloadStates + (
                                    item.id to MediaDownloadUiState.Downloading(
                                        progress = running.progress,
                                        statusText = running.statusText,
                                        downloadedBytes = running.downloadedBytes,
                                        totalBytes = running.totalBytes,
                                        etaSeconds = running.etaSeconds
                                    )
                                )
                            )
                        }
                    }
                )

                when (outcome) {
                    is MediaDownloader.DownloadProgress.Success -> {
                        val savedLocation = if (outcome.isAudio) "Music/MultiDown" else "Movies/MultiDown"
                        _uiState.update { current ->
                            current.copy(
                                downloadStates = current.downloadStates + (
                                    item.id to MediaDownloadUiState.Completed(
                                        uri = outcome.uri,
                                        fileName = outcome.fileName,
                                        isAudio = outcome.isAudio,
                                        variantIndex = selectedIndex
                                    )
                                ),
                                snackbarMessage = "Kaydedildi ($savedLocation)"
                            )
                        }
                        refreshLibrary(appContext)
                    }
                    is MediaDownloader.DownloadProgress.Failed -> {
                        _uiState.update { current ->
                            current.copy(
                                downloadStates = current.downloadStates + (
                                    item.id to MediaDownloadUiState.Error(outcome.message)
                                )
                            )
                        }
                    }
                    is MediaDownloader.DownloadProgress.Running -> Unit
                }
            } catch (_: CancellationException) {
                _uiState.update { current ->
                    current.copy(
                        downloadStates = current.downloadStates + (item.id to MediaDownloadUiState.Idle)
                    )
                }
            } finally {
                activeDownloadJobs.remove(item.id)
                activeDownloadProcessIds.remove(item.id)
            }
        }
        activeDownloadJobs[item.id] = job
    }

    fun cancelDownload(itemId: String) {
        activeDownloadProcessIds.remove(itemId)?.let { YtDlpEngine.cancelProcess(it) }
        activeDownloadJobs.remove(itemId)?.cancel()
        _uiState.update { current ->
            current.copy(
                downloadStates = current.downloadStates + (itemId to MediaDownloadUiState.Idle)
            )
        }
    }

    fun retryInit(context: Context) {
        YtDlpEngine.startInitialization(context.applicationContext)
    }

    fun updateYtDlpEngine(context: Context) {
        if (_uiState.value.isUpdatingEngine) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingEngine = true) }
            val result = YtDlpEngine.updateEngine(appContext)
            result.fold(
                onSuccess = { msg ->
                    _uiState.update { it.copy(isUpdatingEngine = false, snackbarMessage = msg) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isUpdatingEngine = false,
                            snackbarMessage = err.message ?: "Motor güncellenemedi."
                        )
                    }
                }
            )
        }
    }

    fun refreshLibrary(context: Context) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingLibrary = true) }
            val items = MediaDownloader.listDownloadedMedia(appContext)
            _uiState.update {
                it.copy(
                    downloadedMedia = items,
                    isLoadingLibrary = false
                )
            }
        }
    }

    fun deleteMedia(context: Context, item: DownloadedMediaItem) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val deleted = MediaDownloader.deleteDownloadedMedia(appContext, item)
            if (deleted) {
                _uiState.update { it.copy(snackbarMessage = "Dosya silindi.") }
                refreshLibrary(appContext)
            } else {
                _uiState.update { it.copy(snackbarMessage = "Dosya silinemedi.") }
            }
        }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        cancelResolve()
        activeDownloadProcessIds.values.forEach { YtDlpEngine.cancelProcess(it) }
        activeDownloadProcessIds.clear()
        activeDownloadJobs.values.forEach { it.cancel() }
        activeDownloadJobs.clear()
    }
}
