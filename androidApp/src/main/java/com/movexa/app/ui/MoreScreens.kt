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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.imageLoader
import androidx.compose.ui.platform.LocalContext
import com.movexa.app.data.Downloads
import com.movexa.app.data.Http
import com.movexa.app.data.InstalledExtension
import com.movexa.app.data.DohProvider
import com.movexa.app.data.QualityPref
import com.movexa.app.data.Store
import com.movexa.app.data.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MoreScreen(
    state: AppState,
    onDownloads: () -> Unit,
    onExtensions: () -> Unit,
    onSettings: () -> Unit,
) {
    val accent = LocalAccent.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
    ) {
        ScreenTitle("More", "Downloads, extensions and settings")
        // Profile-style header card
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.horizontalGradient(listOf(accent.primary, accent.secondary))
                )
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(56.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.PlayCircleFilled, contentDescription = null,
                    tint = Color.White, modifier = Modifier.size(34.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    "Movexa",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )
                Text(
                    "${state.providers.size} sources active · " +
                        "${state.extensions.count { it.enabled }} extensions enabled",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.88f),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        MenuRow(
            icon = Icons.Filled.Download,
            title = "Downloads",
            subtitle = "${Downloads.records().size} items · " +
                "${formatBytes(Downloads.totalDownloadedBytes())} on device",
            onClick = onDownloads,
        )
        MenuRow(
            icon = Icons.Filled.Extension,
            title = "Extensions",
            subtitle = "${state.extensions.size} installed · Worker catalog",
            onClick = onExtensions,
        )
        MenuRow(
            icon = Icons.Filled.Settings,
            title = "Settings",
            subtitle = "Appearance, playback, storage",
            onClick = onSettings,
        )
        Spacer(Modifier.height(24.dp))
        Text(
            "Extension-driven sources",
            style = MaterialTheme.typography.titleLarge,
            color = NovaColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 18.dp),
        )
        Text(
            "Movexa does not contain hard-coded video catalogs. Enabled extensions provide discovery, search, metadata, stream URLs, headers and subtitles.",
            style = MaterialTheme.typography.bodyMedium,
            color = NovaColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
        )
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(NovaColors.Surface)
            .border(1.dp, NovaColors.CardBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(13.dp))
                .background(LocalAccent.current.primary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = LocalAccent.current.primary)
        }
        Spacer(Modifier.width(15.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = NovaColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = NovaColors.TextSecondary)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
            tint = NovaColors.TextTertiary,
        )
    }
}

@Composable
fun SubScreenHeader(title: String, subtitle: String, onBack: () -> Unit) {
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
            Text(title, style = MaterialTheme.typography.headlineMedium, color = NovaColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary)
        }
    }
}

@Composable
fun SettingsScreen(
    state: AppState,
    onBack: () -> Unit,
    showMessage: (String) -> Unit,
    onExtensions: () -> Unit = {},
    onLibrary: () -> Unit = {},
) {
    val context = LocalContext.current
    val settings = state.settings
    var confirmClear by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        SubScreenHeader("Settings", "Appearance, playback and storage", onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            SettingsSection("Personal library & sources")
            SettingsActionRow(
                title = "My List & Watch History",
                subtitle = "Saved titles, continue watching and recent plays",
                onClick = onLibrary,
            )
            SettingsActionRow(
                title = "Manage content sources",
                subtitle = "${state.extensions.size} JavaScript extensions",
                onClick = onExtensions,
            )

            SettingsSection("Appearance")
            Text(
                "Accent colour",
                style = MaterialTheme.typography.bodyLarge,
                color = NovaColors.TextPrimary,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ACCENTS.forEachIndexed { index, accentOption ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(accentOption.primary, accentOption.secondary)
                                    )
                                )
                                .border(
                                    width = if (settings.accentIndex == index) 3.dp else 1.dp,
                                    color = if (settings.accentIndex == index) {
                                        Color.White
                                    } else NovaColors.CardBorder,
                                    shape = CircleShape,
                                )
                                .clickable {
                                    state.updateSettings(settings.copy(accentIndex = index))
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (settings.accentIndex == index) {
                                Icon(
                                    Icons.Filled.PlayCircleFilled, contentDescription = "Selected",
                                    tint = Color.White, modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(
                            accentOption.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = NovaColors.TextSecondary,
                        )
                    }
                }
            }

            SettingsSection("Playback")
            SettingsSwitchRow(
                title = "Autoplay",
                subtitle = "Start playing automatically when a title opens",
                checked = settings.autoplay,
                onCheckedChange = {
                    state.updateSettings(settings.copy(autoplay = it))
                },
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "Default quality",
                style = MaterialTheme.typography.bodyLarge,
                color = NovaColors.TextPrimary,
            )
            Spacer(Modifier.height(10.dp))
            QualityPref.entries.forEach { quality ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            if (settings.quality == quality) {
                                LocalAccent.current.primary.copy(alpha = 0.14f)
                            } else NovaColors.Surface
                        )
                        .border(
                            1.dp,
                            if (settings.quality == quality) {
                                LocalAccent.current.primary
                            } else NovaColors.CardBorder,
                            RoundedCornerShape(13.dp),
                        )
                        .clickable { state.updateSettings(settings.copy(quality = quality)) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        quality.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = NovaColors.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (settings.quality == quality) {
                        Badge("ACTIVE", LocalAccent.current.primary)
                    }
                }
                Spacer(Modifier.height(9.dp))
            }

            SettingsSection("Network & Decoder")
            Text(
                "DNS-over-HTTPS (DoH)",
                style = MaterialTheme.typography.bodyLarge,
                color = NovaColors.TextPrimary,
            )
            Spacer(Modifier.height(8.dp))
            DohProvider.entries.forEach { doh ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            if (settings.dohProvider == doh) {
                                LocalAccent.current.primary.copy(alpha = 0.14f)
                            } else NovaColors.Surface
                        )
                        .border(
                            1.dp,
                            if (settings.dohProvider == doh) {
                                LocalAccent.current.primary
                            } else NovaColors.CardBorder,
                            RoundedCornerShape(13.dp),
                        )
                        .clickable { state.updateSettings(settings.copy(dohProvider = doh)) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        doh.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = NovaColors.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (settings.dohProvider == doh) {
                        Badge("ACTIVE", LocalAccent.current.primary)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            SettingsSwitchRow(
                title = "Prefer software decoder",
                subtitle = "Fallback/extension decoder preference for incompatible hardware codecs",
                checked = settings.preferSoftwareDecoder,
                onCheckedChange = {
                    state.updateSettings(settings.copy(preferSoftwareDecoder = it))
                },
            )
            SettingsSwitchRow(
                title = "Ignore SSL certificate errors",
                subtitle = "Opt-in only for sources with expired or self-signed certificates",
                checked = settings.ignoreSsl,
                onCheckedChange = {
                    state.updateSettings(settings.copy(ignoreSsl = it))
                },
            )

            SettingsSection("Storage")
            SettingsActionRow(
                title = "Clear watch history",
                subtitle = "Removes history and Continue Watching",
                onClick = { confirmClear = "history" },
            )
            SettingsActionRow(
                title = "Clear recent searches",
                subtitle = "${Store.recentSearches().size} saved searches",
                onClick = {
                    Store.clearRecentSearches()
                    showMessage("Recent searches cleared.")
                },
            )
            SettingsActionRow(
                title = "Clear image & data cache",
                subtitle = "Cached posters and lists · ${formatBytes(Http.cacheSizeBytes())}",
                onClick = {
                    Http.clearCache()
                    runCatching {
                        context.imageLoader.memoryCache?.clear()
                        context.imageLoader.diskCache?.clear()
                    }
                    showMessage("Cache cleared.")
                },
            )
            SettingsActionRow(
                title = "Delete all downloads",
                subtitle = "${Downloads.records().size} items · " +
                    formatBytes(Downloads.totalDownloadedBytes()),
                onClick = { confirmClear = "downloads" },
            )

            SettingsSection("About")
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NovaColors.Surface)
                    .border(1.dp, NovaColors.CardBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Text(
                    "Movexa 2.2",
                    style = MaterialTheme.typography.titleMedium,
                    color = NovaColors.TextPrimary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "A clean, extension-based media center. Built-in sources: " +
                        "public-domain classics from the Internet Archive and live " +
                        "channels from the iptv-org public collection. Add your own " +
                        "sources from the Extensions screen.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NovaColors.TextSecondary,
                )
            }
            Spacer(Modifier.height(36.dp))
        }
    }

    confirmClear?.let { which ->
        AlertDialog(
            onDismissRequest = { confirmClear = null },
            containerColor = NovaColors.SurfaceElevated,
            title = {
                Text(
                    if (which == "history") "Clear watch history?" else "Delete all downloads?",
                    color = NovaColors.TextPrimary,
                )
            },
            text = {
                Text(
                    if (which == "history") {
                        "Your watch history and Continue Watching list will be removed."
                    } else {
                        "All downloaded videos will be deleted from this device."
                    },
                    color = NovaColors.TextSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (which == "history") {
                        Store.clearHistory()
                        showMessage("Watch history cleared.")
                    } else {
                        Downloads.clearAll()
                        showMessage("All downloads deleted.")
                    }
                    confirmClear = null
                }) { Text("Clear", color = Color(0xFFFF8A80), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SettingsSection(title: String) {
    Spacer(Modifier.height(26.dp))
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = LocalAccent.current.primary,
    )
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(NovaColors.Surface)
            .border(1.dp, NovaColors.CardBorder, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = NovaColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = NovaColors.TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = LocalAccent.current.primary,
            ),
        )
    }
}

@Composable
private fun SettingsActionRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(NovaColors.Surface)
            .border(1.dp, NovaColors.CardBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = NovaColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = NovaColors.TextSecondary)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
            tint = NovaColors.TextTertiary,
        )
    }
}
