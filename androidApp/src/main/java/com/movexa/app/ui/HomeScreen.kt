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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.movexa.app.data.ContinueEntry
import com.movexa.app.data.MediaItem
import com.movexa.app.data.Store
import com.movexa.app.data.formatViews
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: AppState,
    refreshKey: Int,
    onItem: (MediaItem) -> Unit,
    onPlay: (MediaItem) -> Unit,
    onCategory: (String) -> Unit,
    onSeeAll: (String) -> Unit,
) {
    when (val home = state.homeState) {
        is LoadState.Loading -> HomeSkeleton()
        is LoadState.Error -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ErrorState(home.message, onRetry = { state.loadHome(forceRefresh = true) })
        }
        is LoadState.Ready -> {
            PullToRefreshBox(
                isRefreshing = state.homeRefreshing,
                onRefresh = { state.loadHome(forceRefresh = true) },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(Modifier.fillMaxSize()) {
                    if (state.heroItems.isNotEmpty()) {
                        item(key = "hero") {
                            HeroCarousel(
                                items = state.heroItems,
                                onPlay = onPlay,
                                onDetails = onItem,
                            )
                        }
                    }
                    item(key = "categories") { CategoryShortcuts(onCategory) }
                    item(key = "continue") {
                        ContinueWatchingRow(refreshKey, onPlay)
                    }
                    items(home.data, key = { it.title }) { row ->
                        Spacer(Modifier.height(25.dp))
                        ContentRowSection(row, onItem, onSeeAll = { onSeeAll(row.title) })
                    }
                    item(key = "footer") {
                        Spacer(Modifier.height(36.dp))
                        Text(
                            "Movexa · Movies, series & live TV",
                            style = MaterialTheme.typography.bodySmall,
                            color = NovaColors.TextTertiary,
                            modifier = Modifier.padding(horizontal = 18.dp),
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroCarousel(
    items: List<MediaItem>,
    onPlay: (MediaItem) -> Unit,
    onDetails: (MediaItem) -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { items.size })
    LaunchedEffect(items.size) {
        if (items.size <= 1) return@LaunchedEffect
        while (true) {
            delay(6000)
            val next = (pagerState.currentPage + 1) % items.size
            pagerState.animateScrollToPage(next)
        }
    }
    Box(Modifier.fillMaxWidth().height(350.dp).padding(horizontal = 14.dp, vertical = 7.dp).clip(RoundedCornerShape(26.dp)).border(1.dp, Brush.horizontalGradient(listOf(Color(0xFF00C8FF), Color(0xFFB900FF))), RoundedCornerShape(26.dp))) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            HeroPage(items[page], onPlay, onDetails)
        }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items.forEachIndexed { index, _ ->
                val selected = index == pagerState.currentPage
                Box(
                    Modifier
                        .height(4.dp)
                        .width(if (selected) 22.dp else 8.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (selected) LocalAccent.current.primary
                            else Color.White.copy(alpha = 0.35f)
                        )
                )
            }
        }
    }
}

@Composable
private fun HeroPage(
    item: MediaItem,
    onPlay: (MediaItem) -> Unit,
    onDetails: (MediaItem) -> Unit,
) {
    val accent = LocalAccent.current
    var bookmarked by remember(item.key) { mutableStateOf(Store.isBookmarked(item)) }
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)).clickable { onDetails(item) }
    ) {
        AsyncImage(
            model = item.backdropUrl ?: item.posterUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.35f),
                    0.45f to Color.Transparent,
                    0.70f to NovaColors.Background.copy(alpha = 0.82f),
                    1f to NovaColors.Background,
                )
            )
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 34.dp)
        ) {
            Badge(item.providerName.uppercase(), accent.primary)
            Spacer(Modifier.height(10.dp))
            Text(
                item.title,
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            val meta = listOfNotNull(
                item.year,
                item.runtime,
                item.genres.firstOrNull(),
                item.views?.let { formatViews(it) },
            ).joinToString("  ·  ")
            Text(
                meta,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.82f),
                maxLines = 1,
            )
            item.overview?.let { overview ->
                Spacer(Modifier.height(8.dp))
                Text(
                    overview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { onPlay(item) },
                    colors = ButtonDefaults.buttonColors(containerColor = accent.primary),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 13.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text("Play", color = Color.White, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { bookmarked = Store.toggleBookmark(item) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 13.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = Color.White,
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp, Color.White.copy(alpha = 0.35f)
                    ),
                ) {
                    Icon(
                        if (bookmarked) Icons.Filled.Check else Icons.Filled.Add,
                        contentDescription = null,
                        tint = Color.White,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (bookmarked) "In My List" else "My List", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun CategoryShortcuts(onCategory: (String) -> Unit) {
    val tiles = listOf(
        Triple("Movies", Icons.Filled.Movie, Color(0xFF00BFFF)),
        Triple("Web Series", Icons.Filled.VideoLibrary, Color(0xFF7B4DFF)),
        Triple("Drama", Icons.Filled.Favorite, Color(0xFFEF38D0)),
        Triple("Live TV", Icons.Filled.LiveTv, Color(0xFFFF7138)),
        Triple("Favorites", Icons.Filled.Favorite, Color(0xFFFFB323)),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        items(tiles, key = { it.first }) { (label, icon, color) ->
            Column(
                Modifier.width(67.dp).height(74.dp).clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(color.copy(alpha = 0.24f), NovaColors.Surface)))
                    .border(1.dp, color.copy(alpha = 0.62f), RoundedCornerShape(16.dp))
                    .clickable { onCategory(label) }
                    .padding(vertical = 7.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(23.dp))
                Spacer(Modifier.height(4.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, color = NovaColors.TextPrimary, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun ContinueWatchingRow(refreshKey: Int, onPlay: (MediaItem) -> Unit) {
    var entries by remember(refreshKey) { mutableStateOf(Store.continueWatching()) }
    if (entries.isEmpty()) return
    Column {
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.width(5.dp).height(22.dp).clip(RoundedCornerShape(3.dp))
                    .background(Brush.verticalGradient(listOf(LocalAccent.current.secondary, LocalAccent.current.primary)))
            )
            Spacer(Modifier.width(9.dp))
            Text(
                "Continue Watching",
                style = MaterialTheme.typography.titleLarge,
                color = NovaColors.TextPrimary,
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            items(entries, key = { it.item.key }) { entry ->
                ContinueCard(
                    entry = entry,
                    onClick = { onPlay(entry.item) },
                    onRemove = {
                        Store.removeContinue(entry.item)
                        entries = Store.continueWatching()
                    },
                )
            }
        }
    }
}

@Composable
private fun ContinueCard(entry: ContinueEntry, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.width(330.dp).height(104.dp).clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF11182E), Color(0xFF17102A))))
            .border(1.dp, Brush.horizontalGradient(listOf(Color(0xFF00BFFF), Color(0xFF9D22FF))), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(150.dp).fillMaxHeight()) {
            PosterImage(entry.item.backdropUrl ?: entry.item.posterUrl, entry.item.title, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.25f)))))
            Box(Modifier.align(Alignment.Center).size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.62f)).border(1.dp, Color.White.copy(alpha = 0.78f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Resume", tint = Color.White, modifier = Modifier.size(27.dp))
            }
            LinearProgressIndicator(
                progress = { entry.progress },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
                color = LocalAccent.current.primary,
                trackColor = Color.White.copy(alpha = 0.3f),
            )
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(entry.item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = NovaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val remainingMin = ((entry.durationMs - entry.positionMs) / 60_000).coerceAtLeast(0)
            Text("${entry.item.year ?: "Continue"}  ·  $remainingMin min left", style = MaterialTheme.typography.bodySmall, color = NovaColors.TextSecondary, maxLines = 1)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.clip(RoundedCornerShape(18.dp)).background(Brush.horizontalGradient(listOf(Color(0xFF00BFFF), Color(0xFF971BFF)))).clickable(onClick = onClick).padding(horizontal = 15.dp, vertical = 7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Resume", style = MaterialTheme.typography.labelLarge, color = Color.White)
                }
            }
        }
        IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.Top).size(31.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Remove", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(17.dp))
        }
    }
}
