package com.reevita.multidown.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.reevita.multidown.data.FeatureFlags
import com.reevita.multidown.data.SniffedWebMedia
import com.reevita.multidown.data.UniversalUrlParser
import com.reevita.multidown.data.WebMediaSniffer
import com.reevita.multidown.ui.theme.AppColors
import org.json.JSONArray
import org.json.JSONTokener
import java.net.URLEncoder

private val quickLinks = buildList {
    if (FeatureFlags.ENABLE_YOUTUBE) {
        add("YouTube" to "https://m.youtube.com")
    }
    add("Instagram" to "https://www.instagram.com")
    add("TikTok" to "https://www.tiktok.com")
    add("Snapchat" to "https://www.snapchat.com/spotlight")
    add("X" to "https://x.com")
    if (!FeatureFlags.ENABLE_YOUTUBE) {
        add("Vimeo" to "https://vimeo.com")
    }
    add("Google" to "https://www.google.com")
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserTab(
    onResolvePage: (String) -> Unit,
    onDownloadSniffed: (SniffedWebMedia) -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var currentUrl by remember { mutableStateOf("https://www.google.com") }
    var addressInput by remember { mutableStateOf("https://www.google.com") }
    var pageTitle by remember { mutableStateOf("") }
    var pageProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }
    val detectedStreams = remember { mutableStateListOf<SniffedWebMedia>() }

    val webView = remember {
        WebView(context).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = true
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            setSupportMultipleWindowsCompat()
        }
    }

    fun addDetectedStream(media: SniffedWebMedia) {
        if (detectedStreams.any { it.url == media.url }) return
        if (detectedStreams.size >= 30) return
        detectedStreams.add(0, media)
    }

    fun navigateToInput(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val targetUrl = when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            !trimmed.contains(' ') && trimmed.contains('.') -> "https://$trimmed"
            else -> {
                val q = URLEncoder.encode(trimmed, "UTF-8")
                "https://www.google.com/search?q=$q"
            }
        }
        keyboardController?.hide()
        addressInput = targetUrl
        detectedStreams.clear()
        webView.loadUrl(targetUrl)
    }

    DisposableEffect(webView) {
        val ua = webView.settings.userAgentString
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                pageProgress = newProgress
                isLoading = newProgress in 1..99
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    pageTitle = title
                }
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (!url.isNullOrBlank()) {
                    val prevBase = currentUrl.substringBefore('#')
                    val newBase = url.substringBefore('#')
                    if (prevBase != newBase) {
                        detectedStreams.clear()
                    }
                    currentUrl = url
                    addressInput = url
                }
                isLoading = true
                canGoBack = view?.canGoBack() == true
                canGoForward = view?.canGoForward() == true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                isLoading = false
                if (!url.isNullOrBlank()) {
                    currentUrl = url
                    addressInput = url
                }
                canGoBack = view?.canGoBack() == true
                canGoForward = view?.canGoForward() == true

                val snapshotUrl = url ?: currentUrl
                val snapshotTitle = pageTitle
                view?.evaluateJavascript(WebMediaSniffer.DOM_VIDEO_SCAN_JS) { rawResult ->
                    if (rawResult.isNullOrBlank() || rawResult == "null") return@evaluateJavascript
                    runCatching {
                        val unwrapped = JSONTokener(rawResult).nextValue() as? String ?: return@runCatching
                        val array = JSONArray(unwrapped)
                        for (i in 0 until array.length()) {
                            val candidateUrl = array.optString(i)
                            val media = WebMediaSniffer.inspectRequest(
                                url = candidateUrl,
                                pageTitle = snapshotTitle,
                                referer = snapshotUrl,
                                userAgent = ua
                            )
                            if (media != null) {
                                addDetectedStream(media)
                            }
                        }
                    }
                }
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString()
                if (!reqUrl.isNullOrBlank()) {
                    val referer = request.requestHeaders["Referer"] ?: currentUrl
                    val media = WebMediaSniffer.inspectRequest(
                        url = reqUrl,
                        pageTitle = pageTitle.ifBlank { null },
                        referer = referer,
                        userAgent = ua
                    )
                    if (media != null) {
                        mainHandler.post { addDetectedStream(media) }
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }
        }

        webView.loadUrl(currentUrl)

        onDispose {
            webView.stopLoading()
            webView.destroy()
        }
    }

    BackHandler(enabled = canGoBack) {
        webView.goBack()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact toolbar
            Surface(color = AppColors.Surface) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { webView.goBack() },
                            enabled = canGoBack,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Geri",
                                tint = if (canGoBack) AppColors.OnBackground else AppColors.OnSurfaceVariant.copy(alpha = 0.35f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { webView.goForward() },
                            enabled = canGoForward,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "İleri",
                                tint = if (canGoForward) AppColors.OnBackground else AppColors.OnSurfaceVariant.copy(alpha = 0.35f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        OutlinedTextField(
                            value = addressInput,
                            onValueChange = { addressInput = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = AppColors.OnBackground),
                            placeholder = {
                                Text(
                                    text = "Adres veya ara...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppColors.OnSurfaceVariant
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(onGo = { navigateToInput(addressInput) }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AppColors.Primary,
                                unfocusedBorderColor = AppColors.Outline,
                                focusedContainerColor = AppColors.Background,
                                unfocusedContainerColor = AppColors.Background,
                                cursorColor = AppColors.Primary
                            )
                        )
                        IconButton(
                            onClick = { if (isLoading) webView.stopLoading() else webView.reload() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                contentDescription = if (isLoading) "Durdur" else "Yenile",
                                tint = AppColors.OnBackground,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Quick shortcut bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 10.dp, end = 10.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickLinks.forEach { (label, url) ->
                            Surface(
                                onClick = { navigateToInput(url) },
                                shape = RoundedCornerShape(16.dp),
                                color = AppColors.SurfaceVariant,
                                border = BorderStroke(1.dp, AppColors.Outline)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.OnBackground,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    if (isLoading) {
                        LinearProgressIndicator(
                            progress = { (pageProgress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp),
                            color = AppColors.Primary,
                            trackColor = AppColors.Background
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(AppColors.Outline)
                        )
                    }
                }
            }

            AndroidView(
                factory = { webView },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }

        // Floating download trigger button (hidden on YouTube when disabled)
        val isBlockedYouTubePage = !FeatureFlags.ENABLE_YOUTUBE && UniversalUrlParser.isYouTubeUrl(currentUrl)
        val streamCount = detectedStreams.size
        if (!isBlockedYouTubePage) {
            ExtendedFloatingActionButton(
                onClick = { showSheet = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 16.dp),
                containerColor = if (streamCount > 0) AppColors.Success else AppColors.Primary,
                contentColor = if (streamCount > 0) androidx.compose.ui.graphics.Color(0xFF052016) else AppColors.OnPrimary,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null
                    )
                },
                text = {
                    Text(
                        text = if (streamCount > 0) "Video Bulundu ($streamCount)" else "Bu Sayfadan İndir",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
        }
    }

    val isSheetBlocked = !FeatureFlags.ENABLE_YOUTUBE && UniversalUrlParser.isYouTubeUrl(currentUrl)
    if (showSheet && !isSheetBlocked) {
        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = AppColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Medya İndir",
                    style = MaterialTheme.typography.titleLarge,
                    color = AppColors.OnBackground
                )

                Button(
                    onClick = {
                        showSheet = false
                        onResolvePage(currentUrl)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.Primary,
                        contentColor = AppColors.OnPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sayfa Bağlantısını Çözümle (yt-dlp)")
                }

                if (detectedStreams.isNotEmpty()) {
                    Text(
                        text = "Yakalanan Akışlar (${detectedStreams.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = AppColors.OnSurfaceVariant
                    )
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 8.dp),
                        modifier = Modifier.height((detectedStreams.size.coerceAtMost(4) * 76).dp)
                    ) {
                        items(items = detectedStreams, key = { it.url }) { stream ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = AppColors.SurfaceVariant,
                                border = BorderStroke(1.dp, AppColors.Outline)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VideoFile,
                                        contentDescription = null,
                                        tint = AppColors.Success,
                                        modifier = Modifier.size(26.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stream.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = AppColors.OnBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${stream.mimeOrExt} • ${stream.url}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AppColors.OnSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            showSheet = false
                                            onDownloadSniffed(stream)
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = AppColors.Success,
                                            contentColor = androidx.compose.ui.graphics.Color(0xFF052016)
                                        )
                                    ) {
                                        Text("İndir", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Henüz doğrudan video akışı yakalanmadı. Sayfadaki videoyu oynatırsanız otomatik algılanır veya yukarıdan yt-dlp ile çözümleyebilirsiniz.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.OnSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun WebView.setSupportMultipleWindowsCompat() {
    settings.setSupportMultipleWindows(false)
}
