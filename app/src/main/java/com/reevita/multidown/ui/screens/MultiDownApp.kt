package com.reevita.multidown.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reevita.multidown.data.MediaItem
import com.reevita.multidown.data.SniffedWebMedia
import com.reevita.multidown.ui.MainViewModel
import com.reevita.multidown.ui.theme.AppColors

@Composable
fun MultiDownApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingDownloadItem by remember { mutableStateOf<MediaItem?>(null) }
    var pendingSniffedMedia by remember { mutableStateOf<SniffedWebMedia?>(null) }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pendingItem = pendingDownloadItem
        val pendingSniffed = pendingSniffedMedia
        pendingDownloadItem = null
        pendingSniffedMedia = null
        if (granted) {
            when {
                pendingItem != null -> viewModel.startDownload(context, pendingItem)
                pendingSniffed != null -> viewModel.downloadSniffedStream(context, pendingSniffed)
            }
        } else {
            viewModel.showMessage("Android 9 ve altında dosyayı kaydetmek için depolama izni gerekiyor.")
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshLibrary(context)
    }

    LaunchedEffect(uiState.selectedTab) {
        if (uiState.selectedTab == 2) {
            viewModel.refreshLibrary(context)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeSnackbar()
    }

    val ensureLegacyPermissionOrRun: (() -> Unit, () -> Unit) -> Unit = { onStorePending, onReady ->
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPermission) {
                onReady()
            } else {
                onStorePending()
                legacyPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        } else {
            onReady()
        }
    }

    val requestDownload: (MediaItem) -> Unit = { item ->
        ensureLegacyPermissionOrRun(
            { pendingDownloadItem = item },
            { viewModel.startDownload(context, item) }
        )
    }

    val requestSniffedDownload: (SniffedWebMedia) -> Unit = { sniffed ->
        ensureLegacyPermissionOrRun(
            { pendingSniffedMedia = sniffed },
            { viewModel.downloadSniffedStream(context, sniffed) }
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = AppColors.Background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = AppColors.Surface,
                tonalElevation = 0.dp
            ) {
                val itemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = AppColors.Primary,
                    selectedTextColor = AppColors.Primary,
                    unselectedIconColor = AppColors.OnSurfaceVariant,
                    unselectedTextColor = AppColors.OnSurfaceVariant,
                    indicatorColor = AppColors.PrimaryContainer
                )
                NavigationBarItem(
                    selected = uiState.selectedTab == 0,
                    onClick = { viewModel.onTabSelected(0) },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "İndir"
                        )
                    },
                    label = { Text("İndir") },
                    colors = itemColors
                )
                NavigationBarItem(
                    selected = uiState.selectedTab == 1,
                    onClick = { viewModel.onTabSelected(1) },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = "Tarayıcı"
                        )
                    },
                    label = { Text("Tarayıcı") },
                    colors = itemColors
                )
                NavigationBarItem(
                    selected = uiState.selectedTab == 2,
                    onClick = { viewModel.onTabSelected(2) },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (uiState.downloadedMedia.isNotEmpty()) {
                                    Badge(
                                        containerColor = AppColors.Primary,
                                        contentColor = AppColors.OnPrimary
                                    ) {
                                        Text(uiState.downloadedMedia.size.coerceAtMost(99).toString())
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VideoLibrary,
                                contentDescription = "İndirilenler"
                            )
                        }
                    },
                    label = { Text("İndirilenler") },
                    colors = itemColors
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (uiState.selectedTab) {
                0 -> DownloadTab(
                    uiState = uiState,
                    onUrlChanged = viewModel::onUrlChanged,
                    onClearUrl = viewModel::clearUrl,
                    onResolveClick = { viewModel.resolveCurrentUrl(context) },
                    onCancelResolve = viewModel::cancelResolve,
                    onSelectVariant = viewModel::selectVariant,
                    onDownloadClick = requestDownload,
                    onCancelDownload = viewModel::cancelDownload,
                    onUpdateEngine = { viewModel.updateYtDlpEngine(context) },
                    onRetryInit = { viewModel.retryInit(context) },
                    onOpenBrowser = { viewModel.onTabSelected(1) },
                    onPlayUri = { uri, isAudio -> openMedia(context, uri, isAudio, viewModel::showMessage) },
                    onShareUri = { uri, isAudio -> shareMedia(context, uri, isAudio, viewModel::showMessage) }
                )
                1 -> BrowserTab(
                    onResolvePage = { pageUrl -> viewModel.downloadFromBrowserPage(context, pageUrl) },
                    onDownloadSniffed = requestSniffedDownload
                )
                else -> LibraryTab(
                    items = uiState.downloadedMedia,
                    filterIndex = uiState.libraryFilter,
                    isLoading = uiState.isLoadingLibrary,
                    onFilterSelected = viewModel::onLibraryFilterSelected,
                    onRefresh = { viewModel.refreshLibrary(context) },
                    onPlay = { item -> openMedia(context, item.contentUri, item.isAudio, viewModel::showMessage) },
                    onShare = { item -> shareMedia(context, item.contentUri, item.isAudio, viewModel::showMessage) },
                    onDelete = { item -> viewModel.deleteMedia(context, item) }
                )
            }
        }
    }
}

private fun openMedia(
    context: Context,
    uri: Uri,
    isAudio: Boolean,
    onError: (String) -> Unit
) {
    val mimeType = if (isAudio) "audio/*" else "video/*"
    val title = if (isAudio) "Sesi oynat" else "Videoyu oynat"
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(intent, title))
    } catch (_: ActivityNotFoundException) {
        onError(if (isAudio) "Ses oynatabilecek uygulama bulunamadı." else "Video oynatabilecek uygulama bulunamadı.")
    } catch (_: Exception) {
        onError("Dosya açılamadı.")
    }
}

private fun shareMedia(
    context: Context,
    uri: Uri,
    isAudio: Boolean,
    onError: (String) -> Unit
) {
    val mimeType = if (isAudio) "audio/mpeg" else "video/mp4"
    val title = if (isAudio) "Sesi paylaş" else "Videoyu paylaş"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(intent, title))
    } catch (_: ActivityNotFoundException) {
        onError("Paylaşım uygulaması bulunamadı.")
    } catch (_: Exception) {
        onError("Dosya paylaşılamadı.")
    }
}
