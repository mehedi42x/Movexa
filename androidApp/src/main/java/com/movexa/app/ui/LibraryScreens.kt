package com.movexa.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.movexa.app.data.DownloadRecord
import com.movexa.app.data.DownloadStatus
import com.movexa.app.data.Downloads
import com.movexa.app.data.MediaItem
import com.movexa.app.data.Store
import com.movexa.app.data.formatBytes
import kotlinx.coroutines.delay

@Composable
fun LibraryScreen(
    refreshKey: Int,
    onItem: (MediaItem) -> Unit,
    onPlay: (MediaItem) -> Unit,
) {
    var tab by remember { mutableStateOf("My List") }
    var bookmarks by remember(refreshKey) { mutableStateOf(Store.bookmarks()) }
    var history by remember(refreshKey) { mutableStateOf(Store.history()) }
    var continueEntries by remember(refreshKey) { mutableStateOf(Store.continueWatching()) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Library", "Your list, history and downloads on this device")
        ChipRow(
            options = listOf("My List", "Continue", "History"),
            selected = tab,
            onSelect = { tab = it },
        )
        Spacer(Modifier.height(14.dp))

        when (tab) {
            "My List" -> {
                if (bookmarks.isEmpty()) {
                    EmptyState(
                        "Your list is empty",
                        "Tap \"My List\" on any title and it will appear here.",
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(bookmarks, key = { it.key }) { item ->
                            LibraryRow(
                                item = item,
                                subtitle = listOfNotNull(item.year, item.runtime, item.providerName)
                                    .joinToString("  ·  "),
                                onClick = { onItem(item) },
                                onRemove = {
                                    Store.removeBookmark(item)
                                    bookmarks = Store.bookmarks()
                                },
                            )
                        }
                    }
                }
            }
            "Continue" -> {
                if (continueEntries.isEmpty()) {
                    EmptyState(
                        "Nothing in progress",
                        "Titles you start watching will appear here so you can resume.",
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(continueEntries, key = { it.item.key }) { entry ->
                            Column {
                                LibraryRow(
                                    item = entry.item,
                                    subtitle = "${((entry.durationMs - entry.positionMs) / 60_000).coerceAtLeast(0)} min left · ${entry.item.providerName}",
                                    onClick = { onPlay(entry.item) },
                                    onRemove = {
                                        Store.removeContinue(entry.item)
                                        continueEntries = Store.continueWatching()
                                    },
                                )
                                Spacer(Modifier.height(6.dp))
                                ProgressBarWithLabel(
                                    progress = entry.progress,
                                    label = "${(entry.progress * 100).toInt()}% watched",
                                )
                            }
                        }
                    }
                }
            }
            else -> {
                if (history.isEmpty()) {
                    EmptyState(
                        "No watch history",
                        "Everything you play will be listed here.",
                    )
                } else {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${history.size} titles",
                            style = MaterialTheme.typography.bodySmall,
                            color = NovaColors.TextTertiary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "Clear history",
                            style = MaterialTheme.typography.labelLarge,
                            color = LocalAccent.current.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    Store.clearHistory()
                                    history = emptyList()
                                    continueEntries = emptyList()
                                }
                                .padding(6.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(history, key = { it.key }) { item ->
                            LibraryRow(
                                item = item,
                                subtitle = listOfNotNull(item.year, item.providerName)
                                    .joinToString("  ·  "),
                                onClick = { onItem(item) },
                                onRemove = {
                                    Store.removeHistory(item)
                                    history = Store.history()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryRow(
    item: MediaItem,
    subtitle: String,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(NovaColors.Surface)
            .border(1.dp, NovaColors.CardBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(54.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(9.dp))
        ) {
            PosterImage(item.posterUrl, item.title, Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleMedium,
                color = NovaColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = NovaColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                Icons.Filled.Close, contentDescription = "Remove",
                tint = NovaColors.TextSecondary,
            )
        }
    }
}

@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    onPlayOffline: (DownloadRecord) -> Unit,
    showMessage: (String) -> Unit,
) {
    var records by remember { mutableStateOf(Downloads.records()) }

    // Poll DownloadManager progress while the screen is open.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            records = Downloads.records()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back",
                    tint = NovaColors.TextPrimary,
                )
            }
            Column {
                Text(
                    "Downloads",
                    style = MaterialTheme.typography.headlineMedium,
                    color = NovaColors.TextPrimary,
                )
                Text(
                    "${records.size} items · ${formatBytes(Downloads.totalDownloadedBytes())} on device",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NovaColors.TextSecondary,
                )
            }
        }

        if (records.isEmpty()) {
            EmptyState(
                "No downloads yet",
                "Open any title and tap Download to watch it offline.",
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(records, key = { it.downloadId }) { record ->
                    DownloadRow(
                        record = record,
                        onPlay = { onPlayOffline(record) },
                        onCancel = {
                            Downloads.cancel(record)
                            records = Downloads.records()
                            showMessage("Download removed.")
                        },
                        onRetry = {
                            runCatching { Downloads.retry(record) }
                                .onFailure { showMessage(it.message ?: "Retry failed.") }
                            records = Downloads.records()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(
    record: DownloadRecord,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    val accent = LocalAccent.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(NovaColors.Surface)
            .border(1.dp, NovaColors.CardBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(54.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(9.dp))
            ) {
                PosterImage(record.item.posterUrl, record.item.title, Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    record.item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NovaColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "${record.streamLabel} · ${statusLabel(record)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = NovaColors.TextSecondary,
                )
            }
            if (record.status == DownloadStatus.COMPLETED && record.existsOnDisk) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(accent.primary)
                        .clickable(onClick = onPlay),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.PlayArrow, contentDescription = "Play offline",
                        tint = Color.White,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        when (record.status) {
            DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED, DownloadStatus.PAUSED -> {
                ProgressBarWithLabel(
                    progress = record.progress,
                    label = "${formatBytes(record.downloadedBytes)} of " +
                        "${if (record.totalBytes > 0) formatBytes(record.totalBytes) else "…"} " +
                        "(${(record.progress * 100).toInt()}%)",
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onCancel,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NovaColors.SurfaceElevated,
                        contentColor = NovaColors.TextPrimary,
                    ),
                    shape = RoundedCornerShape(11.dp),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Cancel download")
                }
            }
            DownloadStatus.COMPLETED -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Download, contentDescription = null,
                        tint = accent.secondary, modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        "Ready offline · ${formatBytes(record.file.length())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = NovaColors.TextSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onCancel) {
                        Icon(
                            Icons.Filled.Delete, contentDescription = "Delete download",
                            tint = NovaColors.TextSecondary,
                        )
                    }
                }
            }
            DownloadStatus.FAILED -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Download failed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFF8A80),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = accent.primary),
                        shape = RoundedCornerShape(11.dp),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry", color = Color.White)
                    }
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = onCancel) {
                        Icon(
                            Icons.Filled.Delete, contentDescription = "Remove",
                            tint = NovaColors.TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

private fun statusLabel(record: DownloadRecord): String = when (record.status) {
    DownloadStatus.QUEUED -> "Queued"
    DownloadStatus.DOWNLOADING -> "Downloading"
    DownloadStatus.PAUSED -> "Paused by system"
    DownloadStatus.COMPLETED -> "Downloaded"
    DownloadStatus.FAILED -> "Failed"
}
