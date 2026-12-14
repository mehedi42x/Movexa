package com.movexa.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.movexa.app.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.movexa.app.data.DownloadRecord
import com.movexa.app.data.MediaItem
import com.movexa.app.data.MediaKind
import com.movexa.app.data.Store
import com.movexa.app.data.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    BROWSE("Browse", Icons.Filled.Search),
    LIVE("Live TV", Icons.Filled.LiveTv),
    DOWNLOADS("Downloads", Icons.Filled.Download),
    SETTINGS("Settings", Icons.Filled.Settings),
}

private sealed interface Destination {
    data class Main(val tab: Tab) : Destination
    data class Details(val item: MediaItem) : Destination
    data object Downloads : Destination
    data object Library : Destination
    data object Extensions : Destination
    data object Settings : Destination
    data class Player(
        val item: MediaItem,
        val streams: List<StreamOption>,
        val index: Int,
        val startPositionMs: Long,
    ) : Destination
}

@Composable
fun NovaApp(state: AppState) {
    NovaTheme(accentIndex = state.settings.accentIndex) {
        val snackbarHost = remember { SnackbarHostState() }
        var stack by remember {
            mutableStateOf<List<Destination>>(listOf(Destination.Main(Tab.HOME)))
        }
        var refreshKey by remember { mutableIntStateOf(0) }
        var browseCategory by remember { mutableStateOf("All") }
        var resolvingPlayback by remember { mutableStateOf(false) }
        val current = stack.last()

        fun showMessage(message: String) {
            state.scope.launch { snackbarHost.showSnackbar(message) }
        }

        fun push(destination: Destination) {
            stack = stack + destination
        }

        fun pop() {
            if (stack.size > 1) {
                stack = stack.dropLast(1)
                refreshKey++
            }
        }

        fun openPlayer(
            item: MediaItem,
            streams: List<StreamOption>,
            index: Int,
        ) {
            if (streams.isEmpty()) {
                showMessage("No playable streams were found for this title.")
                return
            }
            Store.addHistory(item)
            val resume = Store.progressFor(item)
            val start = if (resume != null && resume.positionMs > 10_000) {
                resume.positionMs
            } else 0L
            push(Destination.Player(item, streams, index, start))
        }

        /** Resolve streams for an item, then open the player. */
        fun playItem(item: MediaItem) {
            if (resolvingPlayback) return
            val provider = state.providerFor(item)
            if (provider == null) {
                showMessage("This source is no longer available. Reinstall its extension.")
                return
            }
            resolvingPlayback = true
            state.scope.launch {
                try {
                    val streams = withContext(Dispatchers.IO) { provider.streams(item) }
                    if (streams.isEmpty()) {
                        showMessage("No playable streams were found for this title.")
                    } else {
                        openPlayer(
                            item, streams,
                            preferredStreamIndex(streams, state.settings.quality),
                        )
                    }
                } catch (e: Exception) {
                    showMessage("Could not load streams: ${e.message ?: "network error"}")
                } finally {
                    resolvingPlayback = false
                }
            }
        }

        fun openItem(item: MediaItem) {
            if (item.kind == MediaKind.LIVE) playItem(item)
            else push(Destination.Details(item))
        }

        LaunchedEffect(Unit) { state.loadHome() }

        BackHandler(enabled = stack.size > 1 && current !is Destination.Player) { pop() }

        Box(
            Modifier
                .fillMaxSize()
                .background(NovaColors.Background)
        ) {
            Column(Modifier.fillMaxSize()) {
                if (current is Destination.Main && current.tab == Tab.HOME) {
                    AppTopBar(
                        onSearch = {
                            browseCategory = "All"
                            stack = listOf(Destination.Main(Tab.BROWSE))
                        },
                        onProfile = { stack = listOf(Destination.Main(Tab.SETTINGS)) },
                    )
                } else if (current is Destination.Main) {
                    Spacer(Modifier.statusBarsPadding())
                }
                Box(Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = current,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "destination",
                    ) { destination ->
                        when (destination) {
                            is Destination.Main -> when (destination.tab) {
                                Tab.HOME -> HomeScreen(
                                    state = state,
                                    refreshKey = refreshKey,
                                    onItem = ::openItem,
                                    onPlay = ::playItem,
                                    onSeeAll = { collection ->
                                        browseCategory = collection
                                        stack = listOf(Destination.Main(Tab.BROWSE))
                                    },
                                    onCategory = { category ->
                                        val target = when (category) {
                                            "Live TV" -> Tab.LIVE
                                            else -> {
                                                browseCategory = if (category == "Favorites") "Favorites" else category
                                                Tab.BROWSE
                                            }
                                        }
                                        stack = listOf(Destination.Main(target))
                                    },
                                )
                                Tab.BROWSE -> BrowseScreen(
                                    state = state,
                                    initialCategory = browseCategory,
                                    onItem = ::openItem,
                                )
                                Tab.LIVE -> LiveTvScreen(state, onChannel = ::playItem)
                                Tab.DOWNLOADS -> DownloadsScreen(
                                    onBack = { stack = listOf(Destination.Main(Tab.HOME)) },
                                    onPlayOffline = { record ->
                                        openPlayer(record.item, listOf(StreamOption(label = "${record.streamLabel} · Offline", url = record.filePath)), 0)
                                    },
                                    showMessage = ::showMessage,
                                )
                                Tab.SETTINGS -> SettingsScreen(
                                    state = state,
                                    onBack = { stack = listOf(Destination.Main(Tab.HOME)) },
                                    showMessage = ::showMessage,
                                    onExtensions = { push(Destination.Extensions) },
                                    onLibrary = { push(Destination.Library) },
                                )
                            }
                            is Destination.Details -> DetailsScreen(
                                state = state,
                                initialItem = destination.item,
                                onBack = ::pop,
                                onPlay = { item, streams, index ->
                                    openPlayer(item, streams, index)
                                },
                                onItem = ::openItem,
                                showMessage = ::showMessage,
                            )
                            is Destination.Downloads -> DownloadsScreen(
                                onBack = ::pop,
                                onPlayOffline = { record: DownloadRecord ->
                                    openPlayer(
                                        record.item,
                                        listOf(
                                            StreamOption(
                                                label = "${record.streamLabel} · Offline",
                                                url = record.filePath,
                                            )
                                        ),
                                        0,
                                    )
                                },
                                showMessage = ::showMessage,
                            )
                            is Destination.Library -> LibraryScreen(
                                refreshKey = refreshKey,
                                onItem = ::openItem,
                                onPlay = ::playItem,
                            )
                            is Destination.Extensions -> ExtensionsScreen(
                                state = state,
                                onBack = ::pop,
                                showMessage = ::showMessage,
                            )
                            is Destination.Settings -> SettingsScreen(
                                state = state,
                                onBack = ::pop,
                                showMessage = ::showMessage,
                            )
                            is Destination.Player -> PlayerScreen(
                                item = destination.item,
                                streams = destination.streams,
                                initialStreamIndex = destination.index,
                                startPositionMs = destination.startPositionMs,
                                autoplay = state.settings.autoplay,
                                onClose = ::pop,
                                onProgress = { position, duration ->
                                    Store.saveProgress(destination.item, position, duration)
                                },
                            )
                        }
                    }
                    if (resolvingPlayback) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = LocalAccent.current.primary)
                                Spacer(Modifier.padding(8.dp))
                                Text(
                                    "Loading stream…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
                if (current is Destination.Main) {
                    BottomBar(
                        selected = current.tab,
                        onSelect = { tab ->
                            stack = listOf(Destination.Main(tab))
                            refreshKey++
                        },
                    )
                }
            }
            SnackbarHost(
                hostState = snackbarHost,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 86.dp, start = 18.dp, end = 18.dp),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = NovaColors.SurfaceElevated,
                    contentColor = NovaColors.TextPrimary,
                    shape = RoundedCornerShape(14.dp),
                )
            }
        }
    }
}

@Composable
private fun AppTopBar(onSearch: () -> Unit, onProfile: () -> Unit) {
    val accent = LocalAccent.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.movexa_logo),
            contentDescription = "Movexa logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)),
        )
        Spacer(Modifier.width(9.dp))
        Text("Move", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = NovaColors.TextPrimary)
        Text("xa", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = accent.primary)
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onSearch, modifier = Modifier.size(42.dp)) {
            Icon(Icons.Filled.Search, contentDescription = "Browse", tint = NovaColors.TextPrimary, modifier = Modifier.size(27.dp))
        }
        IconButton(onClick = {}, modifier = Modifier.size(42.dp)) {
            Icon(Icons.Filled.NotificationsNone, contentDescription = "Notifications", tint = NovaColors.TextPrimary, modifier = Modifier.size(26.dp))
        }
        IconButton(onClick = onProfile, modifier = Modifier.size(42.dp).clip(CircleShape).background(Brush.linearGradient(listOf(accent.primary, Color(0xFF14172C))))) {
            Icon(Icons.Filled.Person, contentDescription = "Profile and settings", tint = Color.White, modifier = Modifier.size(25.dp))
        }
    }
}

@Composable
private fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit) {
    val accent = LocalAccent.current
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 10.dp, end = 10.dp, bottom = 5.dp, top = 3.dp)
            .shadow(18.dp, RoundedCornerShape(30.dp), ambientColor = accent.primary.copy(alpha = 0.30f), spotColor = accent.primary.copy(alpha = 0.22f))
            .clip(RoundedCornerShape(30.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF101125), Color(0xFF050610))))
            .then(Modifier),
    ) {
        Row(
            Modifier.fillMaxWidth().height(70.dp).padding(horizontal = 5.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab.entries.forEach { tab ->
                val active = tab == selected
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(23.dp))
                        .background(if (active) Brush.verticalGradient(listOf(accent.primary.copy(alpha = 0.28f), accent.primary.copy(alpha = 0.05f))) else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)))
                        .clickable { onSelect(tab) }
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(tab.icon, contentDescription = tab.label, tint = if (active) accent.primary else NovaColors.TextSecondary, modifier = Modifier.size(if (active) 23.dp else 21.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(tab.label, style = MaterialTheme.typography.labelSmall, color = if (active) accent.primary else NovaColors.TextSecondary, maxLines = 1)
                }
            }
        }
    }
}
