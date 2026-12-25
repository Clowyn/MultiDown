package com.reevita.multidown.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reevita.multidown.data.DownloadedMediaItem
import com.reevita.multidown.data.MediaDownloader
import com.reevita.multidown.ui.FormatUtils
import com.reevita.multidown.ui.theme.AppColors

@Composable
fun LibraryTab(
    items: List<DownloadedMediaItem>,
    filterIndex: Int,
    isLoading: Boolean,
    onFilterSelected: (Int) -> Unit,
    onRefresh: () -> Unit,
    onPlay: (DownloadedMediaItem) -> Unit,
    onShare: (DownloadedMediaItem) -> Unit,
    onDelete: (DownloadedMediaItem) -> Unit
) {
    var pendingDelete by remember { mutableStateOf<DownloadedMediaItem?>(null) }

    val filteredItems = remember(items, filterIndex) {
        when (filterIndex) {
            1 -> items.filter { !it.isAudio }
            2 -> items.filter { it.isAudio }
            else -> items
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "İndirilenler",
                    style = MaterialTheme.typography.headlineSmall,
                    color = AppColors.OnBackground
                )
                Text(
                    text = "Movies/MultiDown • Music/MultiDown",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.OnSurfaceVariant
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Yenile",
                    tint = AppColors.OnBackground
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Tümü", "Videolar", "Sesler").forEachIndexed { idx, label ->
                FilterChip(
                    selected = filterIndex == idx,
                    onClick = { onFilterSelected(idx) },
                    label = { Text(label) },
                    shape = RoundedCornerShape(12.dp),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = filterIndex == idx,
                        borderColor = AppColors.Outline,
                        selectedBorderColor = AppColors.Primary
                    ),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = AppColors.Surface,
                        selectedContainerColor = AppColors.PrimaryContainer,
                        labelColor = AppColors.OnSurfaceVariant,
                        selectedLabelColor = AppColors.OnPrimaryContainer
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        when {
            isLoading && items.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = AppColors.Primary)
                }
            }

            filteredItems.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 28.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(64.dp),
                            shape = RoundedCornerShape(18.dp),
                            color = AppColors.SurfaceVariant
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (filterIndex == 2) Icons.Rounded.MusicNote else Icons.Rounded.VideoLibrary,
                                    contentDescription = null,
                                    tint = AppColors.OnSurfaceVariant,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        Text(
                            text = when (filterIndex) {
                                1 -> "İndirilen video yok"
                                2 -> "İndirilen ses dosyası yok"
                                else -> "Henüz indirilen dosya yok"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = AppColors.OnBackground
                        )
                        Text(
                            text = "Videolar Movies/MultiDown, MP3 ses dosyaları Music/MultiDown klasörüne kaydedilir.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.OnSurfaceVariant
                        )
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(items = filteredItems, key = { it.id }) { item ->
                        DownloadedMediaCard(
                            item = item,
                            onPlay = { onPlay(item) },
                            onShare = { onShare(item) },
                            onDeleteClick = { pendingDelete = item }
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = AppColors.Surface,
            title = {
                Text(
                    text = "Dosyayı sil?",
                    color = AppColors.OnBackground
                )
            },
            text = {
                Text(
                    text = "\"${target.displayName}\" cihazınızdan kalıcı olarak silinecek.",
                    color = AppColors.OnSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDelete(target)
                    }
                ) {
                    Text("Sil", color = AppColors.Error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Vazgeç", color = AppColors.OnBackground)
                }
            }
        )
    }
}

@Composable
private fun DownloadedMediaCard(
    item: DownloadedMediaItem,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val context = LocalContext.current
    val thumbnail by produceState<Bitmap?>(initialValue = null, key1 = item.contentUri, key2 = item.isAudio) {
        value = if (item.isAudio) null else MediaDownloader.loadVideoThumbnail(context, item.contentUri)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = AppColors.Surface),
        border = BorderStroke(1.dp, AppColors.Outline),
        onClick = onPlay
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(104.dp)
                        .height(64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (item.isAudio) {
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF0D281E), Color(0xFF10B981).copy(alpha = 0.55f))
                                )
                            } else {
                                Brush.linearGradient(
                                    colors = listOf(AppColors.SurfaceVariant, AppColors.SurfaceVariant)
                                )
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.isAudio) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = "Ses dosyası",
                            tint = Color(0xFFB3F4DA),
                            modifier = Modifier.size(30.dp)
                        )
                    } else {
                        val bmp = thumbnail
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = item.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color.Black.copy(alpha = 0.55f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(20.dp)
                            )
                        }
                    }

                    FormatUtils.formatDurationMillis(item.durationMillis)?.let { duration ->
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp),
                            shape = RoundedCornerShape(4.dp),
                            color = Color.Black.copy(alpha = 0.78f)
                        ) {
                            Text(
                                text = duration,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = AppColors.OnBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildString {
                        if (item.isAudio) append("MP3 • ")
                        append(FormatUtils.formatBytes(item.sizeBytes))
                        val date = FormatUtils.formatDateSeconds(item.dateAddedSeconds)
                        if (date.isNotEmpty()) {
                            append(" • ")
                            append(date)
                        }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onPlay,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = AppColors.Primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Oynat", color = AppColors.Primary)
                }

                TextButton(
                    onClick = onShare,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        tint = AppColors.OnBackground,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Paylaş", color = AppColors.OnBackground)
                }

                TextButton(
                    onClick = onDeleteClick,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = AppColors.Error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Sil", color = AppColors.Error)
                }
            }
        }
    }
}
