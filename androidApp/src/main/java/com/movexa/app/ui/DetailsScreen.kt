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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.movexa.app.data.Downloads
import com.movexa.app.data.MediaKind
import com.movexa.app.data.MediaItem
import com.movexa.app.data.QualityPref
import com.movexa.app.data.Store
import com.movexa.app.data.StreamOption
import com.movexa.app.data.formatViews
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private data class EpisodeChoice(val season: Int, val episode: Int, val title: String)
private data class DetailsLoadResult(
    val item: MediaItem,
    val streams: List<StreamOption>,
    val related: List<MediaItem>,
    val episode: EpisodeChoice?,
)

private fun extensionEpisodes(detailsJson: String?): List<EpisodeChoice> {
    if (detailsJson.isNullOrBlank()) return emptyList()
    return runCatching {
        val array = JSONObject(detailsJson).optJSONArray("episodes") ?: return@runCatching emptyList()
        (0 until array.length()).mapNotNull { index ->
            val episode = array.optJSONObject(index) ?: return@mapNotNull null
            val seasonNumber = episode.optInt("season", 0)
            val episodeNumber = episode.optInt("episode", 0)
            if (episodeNumber <= 0) null else EpisodeChoice(
                seasonNumber,
                episodeNumber,
                episode.optString("title").ifBlank { "Episode $episodeNumber" },
            )
        }.distinctBy { it.season to it.episode }.sortedWith(compareBy({ it.season }, { it.episode }))
    }.getOrDefault(emptyList())
}

private fun itemForEpisode(item: MediaItem, episode: EpisodeChoice): MediaItem {
    val details = runCatching { JSONObject(item.detailsJson ?: item.extensionPayload ?: "{}") }
        .getOrElse { JSONObject() }
    details.put("season", episode.season).put("episode", episode.episode)
    return item.copy(detailsJson = details.toString())
}

/** Pick the stream index matching the user's quality preference. */
fun preferredStreamIndex(streams: List<StreamOption>, quality: QualityPref): Int {
    if (streams.isEmpty()) return 0
    return when (quality) {
        QualityPref.HIGHEST, QualityPref.AUTO -> 0 // providers order best-first
        QualityPref.DATA_SAVER -> streams.indices.minByOrNull {
            streams[it].sizeBytes ?: Long.MAX_VALUE
        } ?: 0
    }
}

@Composable
fun DetailsScreen(
    state: AppState,
    initialItem: MediaItem,
    onBack: () -> Unit,
    onPlay: (item: MediaItem, streams: List<StreamOption>, index: Int) -> Unit,
    onItem: (MediaItem) -> Unit,
    showMessage: (String) -> Unit,
) {
    val accent = LocalAccent.current
    var item by remember(initialItem.key) { mutableStateOf(initialItem) }
    var streamsState by remember(initialItem.key) {
        mutableStateOf<LoadState<List<StreamOption>>>(LoadState.Loading)
    }
    var related by remember(initialItem.key) { mutableStateOf<List<MediaItem>>(emptyList()) }
    var selectedSeason by remember(initialItem.key) { mutableStateOf(0) }
    var selectedEpisode by remember(initialItem.key) { mutableStateOf(0) }
    var bookmarked by remember(initialItem.key) { mutableStateOf(Store.isBookmarked(initialItem)) }
    var downloaded by remember(initialItem.key) {
        mutableStateOf(Downloads.completedFor(initialItem) != null)
    }
    val provider = remember(initialItem.key, state.extensions) { state.providerFor(initialItem) }
    val resume = remember(initialItem.key) { Store.progressFor(initialItem) }

    fun load() {
        streamsState = LoadState.Loading
        state.scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val detailed = provider?.details(initialItem) ?: initialItem
                    val episode = if (detailed.kind == MediaKind.SERIES) extensionEpisodes(detailed.detailsJson).firstOrNull() else null
                    val playable = episode?.let { itemForEpisode(detailed, it) } ?: detailed
                    val streams = provider?.streams(playable) ?: emptyList()
                    val rel = provider?.related(detailed) ?: emptyList()
                    DetailsLoadResult(playable, streams, rel, episode)
                }
                item = loaded.item
                selectedSeason = loaded.episode?.season ?: 0
                selectedEpisode = loaded.episode?.episode ?: 0
                related = loaded.related
                streamsState = if (loaded.streams.isEmpty()) {
                    LoadState.Error("No playable streams were found for this title.")
                } else {
                    LoadState.Ready(loaded.streams)
                }
            } catch (e: Exception) {
                streamsState = LoadState.Error(e.message ?: "Failed to load streams.")
            }
        }
    }

    fun selectEpisode(choice: EpisodeChoice) {
        if (choice.season == selectedSeason && choice.episode == selectedEpisode) return
        selectedSeason = choice.season
        selectedEpisode = choice.episode
        streamsState = LoadState.Loading
        state.scope.launch {
            try {
                val selectedItem = itemForEpisode(item, choice)
                val streams = withContext(Dispatchers.IO) { provider?.streams(selectedItem).orEmpty() }
                item = selectedItem
                streamsState = if (streams.isEmpty()) LoadState.Error("No playable streams were found for this episode.")
                    else LoadState.Ready(streams)
            } catch (e: Exception) {
                streamsState = LoadState.Error(e.message ?: "Could not resolve this episode.")
            }
        }
    }
    LaunchedEffect(initialItem.key) { load() }

    val episodeChoices = remember(item.detailsJson) { extensionEpisodes(item.detailsJson) }
    val seasonChoices = remember(episodeChoices) { episodeChoices.map { it.season }.distinct().sorted() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // Header backdrop
        Box(Modifier.fillMaxWidth().height(360.dp)) {
            AsyncImage(
                model = item.backdropUrl ?: item.posterUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.45f),
                        0.5f to Color.Transparent,
                        1f to NovaColors.Background,
                    )
                )
            )
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .padding(10.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back",
                    tint = Color.White,
                )
            }
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(
                    Modifier
                        .width(104.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, NovaColors.CardBorder, RoundedCornerShape(12.dp))
                ) {
                    PosterImage(item.posterUrl, item.title, Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Badge(item.providerName.uppercase(), accent.primary)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        item.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = NovaColors.TextPrimary,
                    )
                    Spacer(Modifier.height(5.dp))
                    val meta = listOfNotNull(
                        item.year, item.runtime,
                        item.views?.let { formatViews(it) },
                    ).joinToString("  ·  ")
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NovaColors.TextSecondary,
                    )
                }
            }
        }

        Column(Modifier.padding(horizontal = 18.dp)) {
            if (item.genres.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(item.genres) { genre ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(NovaColors.SurfaceElevated)
                                .border(1.dp, NovaColors.CardBorder, RoundedCornerShape(20.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                genre,
                                style = MaterialTheme.typography.labelMedium,
                                color = NovaColors.TextPrimary,
                            )
                        }
                    }
                }
            }

            item.overview?.let { overview ->
                Spacer(Modifier.height(16.dp))
                Text(
                    overview,
                    style = MaterialTheme.typography.bodyLarge,
                    color = NovaColors.TextSecondary,
                )
            }

            if (item.kind == MediaKind.SERIES && episodeChoices.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text("Episodes", style = MaterialTheme.typography.titleMedium, color = NovaColors.TextPrimary)
                if (seasonChoices.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(seasonChoices) { season ->
                            val active = season == selectedSeason
                            Box(
                                Modifier.clip(RoundedCornerShape(20.dp))
                                    .background(if (active) accent.primary else NovaColors.SurfaceElevated)
                                    .border(1.dp, if (active) accent.primary else NovaColors.CardBorder, RoundedCornerShape(20.dp))
                                    .clickable { episodeChoices.firstOrNull { it.season == season }?.let(::selectEpisode) }
                                    .padding(horizontal = 13.dp, vertical = 8.dp)
                            ) {
                                Text("Season $season", color = if (active) Color.White else NovaColors.TextPrimary, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(episodeChoices.filter { it.season == selectedSeason }, key = { "${it.season}-${it.episode}" }) { choice ->
                        val active = choice.episode == selectedEpisode
                        Box(
                            Modifier.clip(RoundedCornerShape(20.dp))
                                .background(if (active) accent.primary else NovaColors.SurfaceElevated)
                                .border(1.dp, if (active) accent.primary else NovaColors.CardBorder, RoundedCornerShape(20.dp))
                                .clickable { selectEpisode(choice) }
                                .padding(horizontal = 13.dp, vertical = 8.dp)
                        ) {
                            Text("Episode ${choice.episode}", color = if (active) Color.White else NovaColors.TextPrimary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            when (val streams = streamsState) {
                is LoadState.Loading -> Row(
                    Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(color = accent.primary, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Finding streams…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NovaColors.TextSecondary,
                    )
                }
                is LoadState.Error -> ErrorState(streams.message, onRetry = { load() })
                is LoadState.Ready -> {
                    val preferred = preferredStreamIndex(streams.data, state.settings.quality)
                    Button(
                        onClick = { onPlay(item, streams.data, preferred) },
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent.primary),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (resume != null) {
                                val min = resume.positionMs / 60_000
                                "Resume from $min min"
                            } else "Play",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { bookmarked = Store.toggleBookmark(item) },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = NovaColors.TextPrimary
                            ),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp, NovaColors.CardBorder
                            ),
                        ) {
                            Icon(
                                if (bookmarked) Icons.Filled.Check else Icons.Filled.Add,
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (bookmarked) "In My List" else "My List")
                        }
                        OutlinedButton(
                            onClick = {
                                try {
                                    Downloads.enqueue(item, streams.data[preferred])
                                    showMessage("Download started. See Downloads in the More tab.")
                                } catch (e: Exception) {
                                    showMessage(e.message ?: "Download failed to start.")
                                }
                            },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = NovaColors.TextPrimary
                            ),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp, NovaColors.CardBorder
                            ),
                        ) {
                            Icon(
                                if (downloaded) Icons.Filled.DownloadDone
                                else Icons.Filled.Download,
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (downloaded) "Downloaded" else "Download")
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                    Text(
                        "Sources",
                        style = MaterialTheme.typography.titleLarge,
                        color = NovaColors.TextPrimary,
                    )
                    Spacer(Modifier.height(10.dp))
                    streams.data.forEachIndexed { index, stream ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(NovaColors.Surface)
                                .border(1.dp, NovaColors.CardBorder, RoundedCornerShape(14.dp))
                                .clickable { onPlay(item, streams.data, index) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(40.dp).clip(CircleShape)
                                    .background(accent.primary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow, contentDescription = "Play",
                                    tint = accent.primary,
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    stream.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NovaColors.TextPrimary,
                                )
                                Text(
                                    listOfNotNull(
                                        stream.sizeLabel,
                                        if (stream.subtitleUrl != null) "Subtitles available" else null,
                                        if (index == preferred) "Recommended for your settings" else null,
                                    ).joinToString("  ·  "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NovaColors.TextSecondary,
                                )
                            }
                            IconButton(onClick = {
                                try {
                                    Downloads.enqueue(item, stream)
                                    showMessage("Download started.")
                                } catch (e: Exception) {
                                    showMessage(e.message ?: "Download failed to start.")
                                }
                            }) {
                                Icon(
                                    Icons.Filled.Download, contentDescription = "Download",
                                    tint = NovaColors.TextSecondary,
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            if (related.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "More Like This",
                    style = MaterialTheme.typography.titleLarge,
                    color = NovaColors.TextPrimary,
                )
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                ) {
                    items(related, key = { it.key }) { rel ->
                        MediaCard(rel, onClick = { onItem(rel) }, modifier = Modifier.width(128.dp))
                    }
                }
            }
            Spacer(Modifier.height(36.dp))
        }
    }
}
