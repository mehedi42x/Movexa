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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.movexa.app.data.ContentRow
import com.movexa.app.data.MediaKind
import com.movexa.app.data.MediaItem
import com.movexa.app.data.GroupedSearchSection
import com.movexa.app.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ScreenTitle(title: String, subtitle: String? = null) {
    Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            color = NovaColors.TextPrimary,
        )
        subtitle?.let {
            Spacer(Modifier.height(3.dp))
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = NovaColors.TextSecondary,
            )
        }
    }
}

@Composable
fun ChipRow(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    val accent = LocalAccent.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        items(options) { option ->
            val isSelected = option == selected
            Box(
                Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (isSelected) accent.primary else NovaColors.SurfaceElevated)
                    .border(
                        1.dp,
                        if (isSelected) accent.primary else NovaColors.CardBorder,
                        RoundedCornerShape(22.dp),
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text(
                    option,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) Color.White else NovaColors.TextPrimary,
                )
            }
        }
    }
}

@Composable
fun LiveTvScreen(state: AppState, onChannel: (MediaItem) -> Unit) {
    var group by remember { mutableStateOf("All") }
    var query by remember { mutableStateOf("") }
    var loadState by remember {
        mutableStateOf<LoadState<List<MediaItem>>>(LoadState.Loading)
    }

    fun load() {
        loadState = LoadState.Loading
        state.scope.launch {
            loadState = try {
                val channels = withContext(Dispatchers.IO) { state.liveItems() }
                LoadState.Ready(channels)
            } catch (e: Exception) {
                LoadState.Error(e.message ?: "Could not load the channel list.")
            }
        }
    }
    LaunchedEffect(state.extensions) {
        group = "All"
        load()
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Live TV", "Live channels supplied by enabled extensions")
        SearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search channels…",
            onSearch = {},
            modifier = Modifier.padding(horizontal = 18.dp),
        )
        Spacer(Modifier.height(12.dp))

        when (val result = loadState) {
            is LoadState.Loading -> Box(
                Modifier.fillMaxSize(), contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = LocalAccent.current.primary)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Loading channels…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NovaColors.TextSecondary,
                    )
                }
            }
            is LoadState.Error -> ErrorState(result.message, onRetry = { load() })
            is LoadState.Ready -> {
                val groups = remember(result.data) {
                    listOf("All") + result.data.mapNotNull { it.group }
                        .flatMap { it.split(";") }.map { it.trim() }
                        .filter { it.isNotBlank() && it != "Undefined" }
                        .distinct().sorted()
                }
                if (groups.size > 1) {
                    ChipRow(options = groups, selected = group, onSelect = { group = it })
                    Spacer(Modifier.height(12.dp))
                }
                val filtered = result.data.filter { channel ->
                    (group == "All" || channel.group?.contains(group, true) == true) &&
                        (query.isBlank() || channel.title.contains(query, true))
                }
                if (filtered.isEmpty()) {
                    EmptyState(
                        "No channels found",
                        "Enable an extension that returns live items from getHome, or try a different search.",
                    )
                } else {
                    Text(
                        "${filtered.size} channels",
                        style = MaterialTheme.typography.bodySmall,
                        color = NovaColors.TextTertiary,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 158.dp),
                        contentPadding = PaddingValues(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(13.dp),
                        verticalArrangement = Arrangement.spacedBy(13.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(filtered, key = { it.key }) { channel ->
                            ChannelCard(channel, onClick = { onChannel(channel) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = NovaColors.TextTertiary) },
        leadingIcon = {
            Icon(Icons.Filled.Search, contentDescription = null, tint = NovaColors.TextSecondary)
        },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear", tint = NovaColors.TextSecondary)
                }
            }
        } else null,
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = NovaColors.Surface,
            unfocusedContainerColor = NovaColors.Surface,
            focusedBorderColor = LocalAccent.current.primary,
            unfocusedBorderColor = NovaColors.CardBorder,
            focusedTextColor = NovaColors.TextPrimary,
            unfocusedTextColor = NovaColors.TextPrimary,
            cursorColor = LocalAccent.current.primary,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun SearchScreen(
    state: AppState,
    onItem: (MediaItem) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var recent by remember { mutableStateOf(Store.recentSearches()) }
    var resultState by remember {
        mutableStateOf<LoadState<List<MediaItem>>?>(null)
    }

    fun runSearch(raw: String) {
        val q = raw.trim()
        if (q.isBlank()) return
        query = q
        Store.addRecentSearch(q)
        recent = Store.recentSearches()
        resultState = LoadState.Loading
        state.scope.launch {
            resultState = try { LoadState.Ready(state.searchAll(q)) }
            catch (e: Exception) { LoadState.Error(e.message ?: "Search failed.") }
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Search", "Movies, classics, live channels and extensions")
        SearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search titles and channels…",
            onSearch = { runSearch(query) },
            modifier = Modifier.padding(horizontal = 18.dp),
        )
        Spacer(Modifier.height(14.dp))

        when (val result = resultState) {
            null -> {
                if (recent.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.History, contentDescription = null,
                            tint = NovaColors.TextSecondary, modifier = Modifier.size(19.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Recent searches",
                            style = MaterialTheme.typography.titleMedium,
                            color = NovaColors.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "Clear",
                            style = MaterialTheme.typography.labelLarge,
                            color = LocalAccent.current.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    Store.clearRecentSearches()
                                    recent = emptyList()
                                }
                                .padding(6.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    ChipRow(
                        options = recent,
                        selected = "",
                        onSelect = { runSearch(it) },
                    )
                }
                Spacer(Modifier.height(30.dp))
                EmptyState(
                    "Find something to watch",
                    "Try \"Chaplin\", \"Popeye\", \"film noir\" or a channel name like \"ATN\".",
                )
            }
            is LoadState.Loading -> Box(
                Modifier.fillMaxSize(), contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = LocalAccent.current.primary)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Searching all sources…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NovaColors.TextSecondary,
                    )
                }
            }
            is LoadState.Error -> ErrorState(result.message, onRetry = { runSearch(query) })
            is LoadState.Ready -> {
                if (result.data.isEmpty()) {
                    EmptyState(
                        "No results for \"$query\"",
                        "Check the spelling or try a shorter title.",
                    )
                } else {
                    Text(
                        "${result.data.size} results",
                        style = MaterialTheme.typography.bodySmall,
                        color = NovaColors.TextTertiary,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 118.dp),
                        contentPadding = PaddingValues(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(13.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(result.data, key = { it.key }) { item ->
                            if (item.kind.name == "LIVE") {
                                ChannelCard(item, onClick = { onItem(item) })
                            } else {
                                MediaCard(item, onClick = { onItem(item) }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }
    }
}


/** Dedicated movie/library discovery surface. Filters stay limited to metadata the active sources provide. */
@Composable
fun BrowseScreen(
    state: AppState,
    initialCategory: String,
    onItem: (MediaItem) -> Unit,
) {
    var selected by remember(initialCategory) { mutableStateOf(initialCategory) }
    var query by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf<List<GroupedSearchSection>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var favoriteItems by remember { mutableStateOf(Store.bookmarks()) }

    LaunchedEffect(Unit) {
        if (state.homeState is LoadState.Loading && state.heroItems.isEmpty()) state.loadHome()
    }

    val rows = (state.homeState as? LoadState.Ready<List<ContentRow>>)?.data.orEmpty()
    val allItems = remember(rows, state.heroItems) {
        (state.heroItems + rows.flatMap { it.items }).distinctBy { it.key }
    }
    val genres = remember(allItems) { allItems.flatMap { it.genres }.filter(String::isNotBlank).distinct().sorted() }
    val years = remember(allItems) { allItems.mapNotNull { it.year }.distinct().sortedDescending() }
    val options = remember(rows, genres, years) {
        (listOf("All", "Movies", "Web Series", "TV Shows", "Drama", "Anime", "Live TV", "Favorites") +
            rows.map { it.title } + genres + years).distinct()
    }

    fun runSearch(raw: String) {
        val term = raw.trim()
        if (term.isBlank()) {
            searched = null
            return
        }
        searched = state.extensions.filter { it.isEnabled }.map {
            GroupedSearchSection(it.id, it.title, isLoading = true)
        }
        state.scope.launch {
            state.searchExtensions(term) { sections -> searched = sections }
        }
    }

    val categoryItems = when {
        searched != null -> emptyList()
        selected == "Movies" -> allItems.filter { it.kind == MediaKind.MOVIE }
        selected == "Web Series" || selected == "TV Shows" -> allItems.filter { it.kind == MediaKind.SERIES }
        selected == "Live TV" -> allItems.filter { it.kind == MediaKind.LIVE }
        selected == "Favorites" -> favoriteItems
        selected == "All" -> allItems
        selected in genres -> allItems.filter { item -> item.genres.any { it.equals(selected, true) } }
        selected in years -> allItems.filter { it.year == selected }
        selected in rows.map { it.title } -> rows.firstOrNull { it.title == selected }?.items.orEmpty()
        else -> allItems.filter { item ->
            item.title.contains(selected, true) || item.genres.any { it.contains(selected, true) } ||
                item.group?.contains(selected, true) == true
        }
    }
    val filtered = categoryItems.filter { item ->
        query.isBlank() || item.title.contains(query, true) || item.genres.any { it.contains(query, true) }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Browse", "Explore movies, channels, genres and collections")
        SearchField(
            value = query,
            onValueChange = { query = it; if (it.isBlank()) searched = null },
            placeholder = "Search titles, genres, channels…",
            onSearch = { runSearch(query) },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(9.dp))
        ChipRow(options = options, selected = selected, onSelect = {
            selected = it
            searched = null
            if (it == "Favorites") favoriteItems = Store.bookmarks()
        })
        Spacer(Modifier.height(10.dp))
        when {
            searched != null -> {
                Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp)) {
                    if (searched.orEmpty().isEmpty()) Text("No enabled extensions. Add or enable a source in Settings → Extensions.", color = NovaColors.TextSecondary, modifier = Modifier.padding(vertical = 18.dp))
                    searched.orEmpty().forEach { section ->
                        Text(section.extensionTitle, style = MaterialTheme.typography.titleMedium, color = NovaColors.TextPrimary, modifier = Modifier.padding(top = 12.dp, bottom = 7.dp))
                        when {
                            section.isLoading -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = LocalAccent.current.primary)
                            section.errorMessage != null -> Text("Search failed: ${section.errorMessage}", color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodySmall)
                            section.items.isEmpty() -> Text("No results from this extension.", color = NovaColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(section.items, key = { it.key }) { item ->
                                    if (item.kind == MediaKind.LIVE) ChannelCard(item, onClick = { onItem(item) })
                                    else MediaCard(item, onClick = { onItem(item) }, modifier = Modifier.width(145.dp))
                                }
                            }
                        }
                    }
                }
            }
            state.homeState is LoadState.Error && allItems.isEmpty() -> {
                val error = state.homeState as LoadState.Error
                ErrorState(error.message, onRetry = { state.loadHome(forceRefresh = true) })
            }
            filtered.isEmpty() -> EmptyState(
                if (selected in setOf("Web Series", "TV Shows", "Drama", "Anime")) "No ${selected.lowercase()} in available sources yet" else "No matching titles",
                if (selected == "Favorites") "Add titles to My List from their detail screens." else "Try another category, genre, year or search term.",
            )
            else -> {
                Text("${filtered.size} titles", style = MaterialTheme.typography.bodySmall, color = NovaColors.TextTertiary, modifier = Modifier.padding(horizontal = 18.dp, vertical = 3.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 145.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(filtered, key = { it.key }) { item ->
                        if (item.kind == MediaKind.LIVE) ChannelCard(item, onClick = { onItem(item) })
                        else MediaCard(item, onClick = { onItem(item) }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}
