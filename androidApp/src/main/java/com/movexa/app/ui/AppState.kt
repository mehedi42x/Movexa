package com.movexa.app.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.movexa.app.data.ContentRow
import com.movexa.app.data.Cs3PluginLoader
import com.movexa.app.data.ExtensionKind
import com.movexa.app.data.ExtensionSourceType
import com.movexa.app.data.GroupedSearchSection
import com.movexa.app.data.InstalledExtension
import com.movexa.app.data.JsExtensionProvider
import com.movexa.app.data.JsExtensionRuntime
import com.movexa.app.data.MediaItem
import com.movexa.app.data.MediaProvider
import com.movexa.app.data.Settings
import com.movexa.app.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>
    data class Ready<T>(val data: T) : LoadState<T>
    data class Error(val message: String) : LoadState<Nothing>
}

class AppState(private val appContext: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var settings by mutableStateOf(Store.settings())
        private set
    var extensions by mutableStateOf(Store.extensions())
        private set
    var homeState by mutableStateOf<LoadState<List<ContentRow>>>(LoadState.Loading)
        private set
    var heroItems by mutableStateOf<List<MediaItem>>(emptyList())
        private set
    var homeRefreshing by mutableStateOf(false)
        private set

    private fun extensionProviders(): List<Pair<InstalledExtension, MediaProvider>> =
        extensions.filter { it.isEnabled }.mapNotNull { ext ->
            val provider: MediaProvider? = when (ext.kind) {
                ExtensionKind.JS -> JsExtensionProvider(ext, appContext)
                ExtensionKind.CS3 -> runCatching { Cs3PluginLoader.loadProvider(appContext, ext) }.getOrNull()
            }
            provider?.let { ext to it }
        }

    val providers: List<MediaProvider>
        get() = extensionProviders().map { it.second }

    fun providerFor(item: MediaItem): MediaProvider? =
        providers.firstOrNull { it.id == item.providerId }

    fun updateSettings(new: Settings) { settings = new; Store.saveSettings(new) }

    fun reloadExtensions() {
        extensions = Store.extensions()
        homeState = LoadState.Loading
        heroItems = emptyList()
        loadHome(forceRefresh = true)
    }

    fun loadHome(forceRefresh: Boolean = false) {
        if (homeState is LoadState.Loading && !forceRefresh && heroItems.isNotEmpty()) return
        if (forceRefresh) homeRefreshing = true
        if (heroItems.isEmpty()) homeState = LoadState.Loading
        scope.launch {
            try {
                val primaryId = Store.defaultExtensionId()
                val sources = extensionProviders().sortedBy { (extension, _) ->
                    if (extension.id == primaryId) 0 else 1
                }
                val results = withContext(Dispatchers.IO) {
                    coroutineScope {
                        sources.map { (extension, provider) -> async {
                            try {
                                val rows = provider.homeRows().map { row ->
                                    row.copy(title = "${extension.title} · ${row.title}")
                                }
                                rows to null
                            } catch (e: Exception) {
                                emptyList<ContentRow>() to "${extension.title}: ${e.message ?: "Source request failed."}"
                            }
                        } }.awaitAll()
                    }
                }
                val errors = results.mapNotNull { it.second }
                val rows = results.flatMap { it.first }.filter { it.items.isNotEmpty() }
                if (rows.isEmpty()) {
                    homeState = LoadState.Error(
                        when {
                            sources.isEmpty() -> "Install or enable an extension to load Home categories."
                            errors.isNotEmpty() -> errors.joinToString("\n")
                            else -> "Enabled extensions returned no Home categories. Check Search or Live TV, or try again later."
                        }
                    )
                } else {
                    val all = rows.flatMap { it.items }.distinctBy { it.key }
                    heroItems = all.filter { it.kind.name == "MOVIE" }.take(6)
                    homeState = LoadState.Ready(rows)
                }
            } catch (e: Exception) {
                homeState = LoadState.Error(e.message ?: "Failed to load content.")
            } finally { homeRefreshing = false }
        }
    }

    /** Search only installed extensions; one broken source does not block the others. */
    suspend fun searchAll(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        extensionProviders().map { it.second }
            .map { provider -> async { runCatching { provider.search(query) }.getOrDefault(emptyList()) } }
            .awaitAll().flatten().distinctBy { it.key }
    }

    /** Live channels are ordinary extension-returned media items, not an app-owned playlist. */
    suspend fun liveItems(): List<MediaItem> = withContext(Dispatchers.IO) {
        extensionProviders().map { (_, provider) -> provider }
            .map { provider -> async {
                runCatching {
                    when (provider) {
                        is JsExtensionProvider -> provider.liveChannels()
                        else -> provider.homeRows().flatMap { it.items }.filter { it.kind.name == "LIVE" }
                    }
                }.getOrDefault(emptyList())
            } }
            .awaitAll().flatten().distinctBy { it.key }
    }

    suspend fun searchExtensions(query: String, onUpdate: (List<GroupedSearchSection>) -> Unit): List<GroupedSearchSection> {
        val providers = extensionProviders()
        val results = providers.map { (extension, _) ->
            GroupedSearchSection(extension.id, extension.title, isLoading = true)
        }.toMutableList()
        onUpdate(results.toList())
        coroutineScope {
            providers.mapIndexed { index, (extension, provider) -> launch {
                val section = withContext(Dispatchers.IO) {
                    try {
                        GroupedSearchSection(extension.id, extension.title, items = provider.search(query))
                    } catch (e: Exception) {
                        GroupedSearchSection(extension.id, extension.title, errorMessage = e.message ?: "Search failed")
                    }
                }
                results[index] = section
                onUpdate(results.toList())
            } }.joinAll()
        }
        return results.toList()
    }

}
