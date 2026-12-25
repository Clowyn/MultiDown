package com.reevita.multidown.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.reevita.multidown.data.FeatureFlags
import com.reevita.multidown.data.MediaFormatOption
import com.reevita.multidown.data.MediaItem
import com.reevita.multidown.data.ResolvedMediaResult
import com.reevita.multidown.data.SupportedPlatform
import com.reevita.multidown.data.YtDlpEngine
import com.reevita.multidown.ui.FormatUtils
import com.reevita.multidown.ui.MainUiState
import com.reevita.multidown.ui.MediaDownloadUiState
import com.reevita.multidown.ui.theme.AppColors
import kotlin.math.roundToInt

@Composable
fun DownloadTab(
    uiState: MainUiState,
    onUrlChanged: (String) -> Unit,
    onClearUrl: () -> Unit,
    onResolveClick: () -> Unit,
    onCancelResolve: () -> Unit,
    onSelectVariant: (itemId: String, index: Int) -> Unit,
    onDownloadClick: (MediaItem) -> Unit,
    onCancelDownload: (itemId: String) -> Unit,
    onUpdateEngine: () -> Unit,
    onRetryInit: () -> Unit,
    onOpenBrowser: () -> Unit,
    onPlayUri: (Uri, Boolean) -> Unit,
    onShareUri: (Uri, Boolean) -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BrandHeader(
            engineStatus = uiState.engineStatus,
            isUpdatingEngine = uiState.isUpdatingEngine,
            onUpdateEngine = onUpdateEngine,
            onRetryInit = onRetryInit
        )

        SupportedPlatformsStrip()

        UrlInputCard(
            urlInput = uiState.urlInput,
            isResolving = uiState.isResolving,
            onUrlChanged = onUrlChanged,
            onClear = onClearUrl,
            onPaste = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val pasted = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                if (!pasted.isNullOrBlank()) {
                    onUrlChanged(pasted.trim())
                }
            },
            onResolve = {
                keyboardController?.hide()
                onResolveClick()
            },
            onCancelResolve = onCancelResolve
        )

        if (uiState.resolveError != null) {
            ErrorBanner(
                message = uiState.resolveError,
                onRetry = {
                    keyboardController?.hide()
                    onResolveClick()
                }
            )
        }

        val resolved = uiState.mediaResult
        if (resolved != null) {
            MediaResultCard(
                result = resolved,
                selectedVariantIndexByItemId = uiState.selectedVariantIndexByItemId,
                downloadStates = uiState.downloadStates,
                onSelectVariant = onSelectVariant,
                onDownloadClick = onDownloadClick,
                onCancelDownload = onCancelDownload,
                onPlayUri = onPlayUri,
                onShareUri = onShareUri
            )
        } else if (!uiState.isResolving) {
            QuickGuideCard(onOpenBrowser = onOpenBrowser)
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun BrandHeader(
    engineStatus: YtDlpEngine.EngineStatus,
    isUpdatingEngine: Boolean,
    onUpdateEngine: () -> Unit,
    onRetryInit: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = AppColors.PrimaryContainer,
                    border = BorderStroke(1.dp, AppColors.Primary.copy(alpha = 0.35f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = AppColors.Primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = "MultiDown",
                        style = MaterialTheme.typography.headlineSmall,
                        color = AppColors.OnBackground
                    )
                    Text(
                        text = if (FeatureFlags.ENABLE_YOUTUBE) {
                            "YouTube, IG, TikTok, Snap, X ve Tüm Siteler"
                        } else {
                            "Instagram, TikTok, Snap, X ve Web"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = onUpdateEngine,
                enabled = !isUpdatingEngine
            ) {
                if (isUpdatingEngine) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = AppColors.Primary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdateAlt,
                        contentDescription = "İndirme motorunu güncelle",
                        tint = AppColors.OnSurfaceVariant
                    )
                }
            }
        }

        when (engineStatus) {
            is YtDlpEngine.EngineStatus.Initializing -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(start = 2.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.6.dp,
                        color = AppColors.Primary
                    )
                    Text(
                        text = "yt-dlp ve FFmpeg motoru hazırlanıyor (ilk açılışta birkaç saniye sürer)...",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.OnSurfaceVariant
                    )
                }
            }
            is YtDlpEngine.EngineStatus.Error -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = engineStatus.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.Error,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onRetryInit,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Tekrar Dene",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.Primary
                        )
                    }
                }
            }
            is YtDlpEngine.EngineStatus.Ready -> Unit
        }
    }
}

@Composable
private fun SupportedPlatformsStrip() {
    val badges = buildList {
        if (FeatureFlags.ENABLE_YOUTUBE) {
            add("YouTube" to Color(0xFFFF3D3D))
        }
        add("Instagram" to Color(0xFFE1306C))
        add("TikTok" to Color(0xFF25F4EE))
        add("Snapchat" to Color(0xFFFFFC00))
        add("X" to Color(0xFF1D9BF0))
        add("MP3" to Color(0xFF10B981))
        add("Her Site" to Color(0xFF94A3B8))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        badges.forEach { (label, accent) ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = AppColors.Surface,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.OnBackground.copy(alpha = 0.9f)
                    )
                }
            }
        }
    }
}

@Composable
private fun UrlInputCard(
    urlInput: String,
    isResolving: Boolean,
    onUrlChanged: (String) -> Unit,
    onClear: () -> Unit,
    onPaste: () -> Unit,
    onResolve: () -> Unit,
    onCancelResolve: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.Surface),
        border = BorderStroke(1.dp, AppColors.Outline)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = urlInput,
                onValueChange = onUrlChanged,
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(
                        text = if (FeatureFlags.ENABLE_YOUTUBE) {
                            "YouTube, IG, TikTok, Snap, X veya site linki..."
                        } else {
                            "Instagram, TikTok, Snap, X veya site linki..."
                        },
                        color = AppColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = AppColors.Primary
                    )
                },
                trailingIcon = {
                    if (urlInput.isNotEmpty()) {
                        IconButton(onClick = onClear) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Temizle",
                                tint = AppColors.OnSurfaceVariant
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Search
                ),
                keyboardActions = KeyboardActions(onSearch = { onResolve() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AppColors.Primary,
                    unfocusedBorderColor = AppColors.Outline,
                    focusedContainerColor = AppColors.Background,
                    unfocusedContainerColor = AppColors.Background,
                    cursorColor = AppColors.Primary,
                    focusedTextColor = AppColors.OnBackground,
                    unfocusedTextColor = AppColors.OnBackground
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = if (isResolving) onCancelResolve else onPaste,
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (isResolving) AppColors.ErrorContainer else AppColors.SurfaceVariant,
                        contentColor = if (isResolving) Color(0xFFFECACA) else AppColors.OnBackground
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp)
                ) {
                    if (isResolving) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("İptal")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Yapıştır")
                    }
                }

                Button(
                    onClick = onResolve,
                    enabled = !isResolving,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.Primary,
                        contentColor = AppColors.OnPrimary
                    )
                ) {
                    if (isResolving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = AppColors.OnPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Çözümleniyor...")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Videoyu Bul")
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onRetry: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.ErrorContainer),
        border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = AppColors.Error
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFFECACA),
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRetry) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = Color(0xFFFECACA),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Tekrar", color = Color(0xFFFECACA))
            }
        }
    }
}

@Composable
private fun MediaResultCard(
    result: ResolvedMediaResult,
    selectedVariantIndexByItemId: Map<String, Int>,
    downloadStates: Map<String, MediaDownloadUiState>,
    onSelectVariant: (itemId: String, index: Int) -> Unit,
    onDownloadClick: (MediaItem) -> Unit,
    onCancelDownload: (itemId: String) -> Unit,
    onPlayUri: (Uri, Boolean) -> Unit,
    onShareUri: (Uri, Boolean) -> Unit
) {
    val platformAccent = platformColor(result.platform)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.Surface),
        border = BorderStroke(1.dp, AppColors.Outline)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!result.authorAvatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = result.authorAvatarUrl,
                        contentDescription = result.authorName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(AppColors.SurfaceVariant)
                    )
                } else {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape,
                        color = platformAccent.copy(alpha = 0.16f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = result.authorName.take(1).uppercase(),
                                style = MaterialTheme.typography.titleMedium,
                                color = platformAccent
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = result.authorName,
                        style = MaterialTheme.typography.titleMedium,
                        color = AppColors.OnBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = result.authorSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = platformAccent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, platformAccent.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = result.platform.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (result.platform == SupportedPlatform.SNAPCHAT) Color(0xFFFFF59D) else platformAccent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (result.title.isNotBlank()) {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppColors.OnBackground.copy(alpha = 0.92f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            result.items.forEachIndexed { idx, item ->
                if (idx > 0) {
                    HorizontalDivider(color = AppColors.Outline)
                }
                val selectedIdx = selectedVariantIndexByItemId[item.id] ?: 0
                val downloadState = downloadStates[item.id] ?: MediaDownloadUiState.Idle
                MediaItemSection(
                    item = item,
                    selectedVariantIndex = selectedIdx,
                    downloadState = downloadState,
                    onSelectVariant = { newIdx -> onSelectVariant(item.id, newIdx) },
                    onDownloadClick = { onDownloadClick(item) },
                    onCancelDownload = { onCancelDownload(item.id) },
                    onPlayUri = onPlayUri,
                    onShareUri = onShareUri
                )
            }
        }
    }
}

@Composable
private fun MediaItemSection(
    item: MediaItem,
    selectedVariantIndex: Int,
    downloadState: MediaDownloadUiState,
    onSelectVariant: (Int) -> Unit,
    onDownloadClick: () -> Unit,
    onCancelDownload: () -> Unit,
    onPlayUri: (Uri, Boolean) -> Unit,
    onShareUri: (Uri, Boolean) -> Unit
) {
    val selectedVariant = item.variants.getOrNull(selectedVariantIndex) ?: item.variants.firstOrNull()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(AppColors.SurfaceVariant)
        ) {
            if (!item.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = "Medya önizleme",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = AppColors.OnSurfaceVariant,
                    modifier = Modifier
                        .size(48.dp)
                        .align(Alignment.Center)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.25f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.45f)
                            )
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (item.isGif) {
                    BadgePill(text = "GIF", containerColor = Color.Black.copy(alpha = 0.72f))
                }
                if (item.isFromQuotedTweet) {
                    BadgePill(
                        text = "Alıntı Video",
                        containerColor = AppColors.Primary.copy(alpha = 0.88f)
                    )
                }
            }

            FormatUtils.formatDurationSeconds(item.durationSeconds)?.let { durationText ->
                BadgePill(
                    text = durationText,
                    containerColor = Color.Black.copy(alpha = 0.76f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                )
            }
        }

        if (item.variants.isNotEmpty()) {
            Text(
                text = "Kalite / Format Seçin",
                style = MaterialTheme.typography.titleSmall,
                color = AppColors.OnSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item.variants.forEachIndexed { index, variant ->
                    FormatOptionChip(
                        variant = variant,
                        selected = index == selectedVariantIndex,
                        enabled = downloadState !is MediaDownloadUiState.Downloading,
                        onClick = { onSelectVariant(index) }
                    )
                }
            }
        }

        when (downloadState) {
            is MediaDownloadUiState.Idle -> {
                Button(
                    onClick = onDownloadClick,
                    enabled = selectedVariant != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selectedVariant?.isAudioOnly == true) AppColors.Success else AppColors.Primary,
                        contentColor = if (selectedVariant?.isAudioOnly == true) Color(0xFF052016) else AppColors.OnPrimary
                    )
                ) {
                    Icon(
                        imageVector = if (selectedVariant?.isAudioOnly == true) Icons.Rounded.MusicNote else Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "İndir (${selectedVariant?.qualityLabel ?: "MP4"})",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            is MediaDownloadUiState.Error -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = downloadState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.Error
                    )
                    Button(
                        onClick = onDownloadClick,
                        enabled = selectedVariant != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AppColors.Primary,
                            contentColor = AppColors.OnPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Tekrar İndir (${selectedVariant?.qualityLabel ?: "MP4"})")
                    }
                }
            }

            is MediaDownloadUiState.Downloading -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = AppColors.SurfaceVariant,
                    border = BorderStroke(1.dp, AppColors.Outline)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val leftLabel = if (downloadState.progress != null && downloadState.statusText == "İndiriliyor...") {
                                "%${(downloadState.progress * 100f).roundToInt()} • ${downloadState.statusText}"
                            } else {
                                downloadState.statusText
                            }
                            Text(
                                text = leftLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = AppColors.Primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            val rightText = when {
                                downloadState.totalBytes > 0L ->
                                    "${FormatUtils.formatBytes(downloadState.downloadedBytes)} / ${FormatUtils.formatBytes(downloadState.totalBytes)}"
                                downloadState.etaSeconds > 0L ->
                                    "~${FormatUtils.formatEtaSeconds(downloadState.etaSeconds)}"
                                downloadState.downloadedBytes > 0L ->
                                    FormatUtils.formatBytes(downloadState.downloadedBytes)
                                else -> ""
                            }
                            if (rightText.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = rightText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppColors.OnSurfaceVariant
                                )
                            }
                        }

                        val progress = downloadState.progress
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = AppColors.Primary,
                                trackColor = AppColors.Background
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = AppColors.Primary,
                                trackColor = AppColors.Background
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = onCancelDownload,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("İptal", color = AppColors.Error)
                            }
                        }
                    }
                }
            }

            is MediaDownloadUiState.Completed -> {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = AppColors.SuccessContainer,
                        border = BorderStroke(1.dp, AppColors.Success.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = AppColors.Success,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (downloadState.isAudio) "Müzik klasörüne kaydedildi" else "Galeriye kaydedildi",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color(0xFFB3F4DA)
                                )
                                Text(
                                    text = downloadState.fileName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppColors.OnSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onPlayUri(downloadState.uri, downloadState.isAudio) },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppColors.Primary,
                                contentColor = AppColors.OnPrimary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Oynat")
                        }

                        OutlinedButton(
                            onClick = { onShareUri(downloadState.uri, downloadState.isAudio) },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AppColors.Outline)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                tint = AppColors.OnBackground,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Paylaş", color = AppColors.OnBackground)
                        }
                    }

                    if (selectedVariantIndex != downloadState.variantIndex && selectedVariant != null) {
                        FilledTonalButton(
                            onClick = onDownloadClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = AppColors.PrimaryContainer,
                                contentColor = AppColors.OnPrimaryContainer
                            )
                        ) {
                            Icon(
                                imageVector = if (selectedVariant.isAudioOnly) Icons.Rounded.MusicNote else Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Seçili Formatta İndir (${selectedVariant.qualityLabel})")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatOptionChip(
    variant: MediaFormatOption,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val accentColor = if (variant.isAudioOnly) AppColors.Success else AppColors.Primary
    val subLine = buildString {
        append(variant.detailText)
        if (variant.estimatedSizeBytes != null && variant.estimatedSizeBytes > 0L) {
            append(" • ~")
            append(FormatUtils.formatBytes(variant.estimatedSizeBytes))
        }
    }

    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        leadingIcon = if (variant.isAudioOnly) {
            {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (selected) AppColors.Success else AppColors.OnSurfaceVariant
                )
            }
        } else {
            null
        },
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = AppColors.Outline,
            selectedBorderColor = accentColor
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = AppColors.SurfaceVariant,
            selectedContainerColor = if (variant.isAudioOnly) AppColors.SuccessContainer else AppColors.PrimaryContainer,
            labelColor = AppColors.OnBackground,
            selectedLabelColor = if (variant.isAudioOnly) Color(0xFFB3F4DA) else AppColors.OnPrimaryContainer
        ),
        label = {
            Column(
                modifier = Modifier.padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = variant.qualityLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                )
                Text(
                    text = subLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) {
                        if (variant.isAudioOnly) Color(0xFFB3F4DA).copy(alpha = 0.85f) else AppColors.OnPrimaryContainer.copy(alpha = 0.85f)
                    } else {
                        AppColors.OnSurfaceVariant
                    }
                )
            }
        }
    )
}

@Composable
private fun BadgePill(
    text: String,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun QuickGuideCard(onOpenBrowser: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.Surface),
        border = BorderStroke(1.dp, AppColors.Outline)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Nasıl Kullanılır?",
                style = MaterialTheme.typography.titleMedium,
                color = AppColors.OnBackground
            )
            GuideStepRow(
                stepNumber = "1",
                title = "Paylaş menüsünden gönder",
                description = if (FeatureFlags.ENABLE_YOUTUBE) {
                    "YouTube, Instagram, TikTok, Snapchat veya X'te Paylaş → MultiDown seçeneğine dokunun."
                } else {
                    "Instagram, TikTok, Snapchat veya X'te Paylaş → MultiDown seçeneğine dokunun."
                }
            )
            GuideStepRow(
                stepNumber = "2",
                title = "Bağlantıyı yapıştır ve kalite seç",
                description = "4K/1080p/720p MP4 veya sadece ses (MP3) seçeneğini belirleyip indirin."
            )
            GuideStepRow(
                stepNumber = "3",
                title = "Herhangi bir web sitesi için Tarayıcı",
                description = "Video oynatıcısı gömülü sitelerde Tarayıcı sekmesinden videoyu açıp doğrudan yakalayın."
            )
            FilledTonalButton(
                onClick = onOpenBrowser,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = AppColors.SurfaceVariant,
                    contentColor = AppColors.OnBackground
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = AppColors.Primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Tarayıcıyı Aç")
            }
        }
    }
}

@Composable
private fun GuideStepRow(
    stepNumber: String,
    title: String,
    description: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            modifier = Modifier.size(28.dp),
            shape = CircleShape,
            color = AppColors.PrimaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = stepNumber,
                    style = MaterialTheme.typography.titleSmall,
                    color = AppColors.Primary
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = AppColors.OnBackground
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.OnSurfaceVariant
            )
        }
    }
}

private fun platformColor(platform: SupportedPlatform): Color {
    return when (platform) {
        SupportedPlatform.YOUTUBE -> Color(0xFFFF3D3D)
        SupportedPlatform.INSTAGRAM -> Color(0xFFE1306C)
        SupportedPlatform.TIKTOK -> Color(0xFF25F4EE)
        SupportedPlatform.SNAPCHAT -> Color(0xFFFFFC00)
        SupportedPlatform.X -> Color(0xFF1D9BF0)
        SupportedPlatform.FACEBOOK -> Color(0xFF1877F2)
        SupportedPlatform.REDDIT -> Color(0xFFFF4500)
        SupportedPlatform.VIMEO -> Color(0xFF1AB7EA)
        SupportedPlatform.TWITCH -> Color(0xFF9146FF)
        SupportedPlatform.DIRECT_MEDIA -> Color(0xFF10B981)
        SupportedPlatform.WEB -> Color(0xFF94A3B8)
    }
}
