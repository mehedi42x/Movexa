package com.movexa.app.data

import android.content.Context
import com.lagradost.cloudstream3.DrmExtractorLink
import com.lagradost.cloudstream3.ExtractorLink
import com.lagradost.cloudstream3.ExtractorLinkType
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.plugins.Plugin
import dalvik.system.DexClassLoader
import dalvik.system.DexFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream

data class Cs3Manifest(
    val id: String,
    val title: String,
    val description: String,
    val version: String,
    val pluginClassName: String?,
)

/**
 * Loads .cs3 (CloudStream 3 compiled DEX/ZIP) plugins independently of package name.
 */
object Cs3PluginLoader {
    private val cache = ConcurrentHashMap<String, Pair<Long, MediaProvider>>()

    fun inspect(bytes: ByteArray, fallbackFileName: String = "plugin.cs3"): Cs3Manifest {
        var hasDex = false
        var manifestJson: JSONObject? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                when {
                    entry.name.endsWith(".dex", ignoreCase = true) -> hasDex = true
                    entry.name.equals("manifest.json", ignoreCase = true) -> {
                        val text = zis.readBytes().toString(Charsets.UTF_8)
                        manifestJson = runCatching { JSONObject(text) }.getOrNull()
                    }
                }
                entry = zis.nextEntry
            }
        }
        require(hasDex) { "Invalid .cs3 archive: missing classes.dex" }

        val rawName = manifestJson?.optString("name")?.ifBlank { null }
            ?: fallbackFileName.substringBeforeLast('.').ifBlank { "cs3-plugin" }
        val rawId = manifestJson?.optString("internalName")?.ifBlank { null }
            ?: rawName.lowercase().replace(Regex("[^a-z0-9._-]"), "-").trim('-').ifBlank { "cs3-plugin" }
        val safeId = ("cs3-$rawId").take(96)
        val version = manifestJson?.opt("version")?.toString()?.ifBlank { null } ?: "1.0"
        val description = manifestJson?.optString("description")?.ifBlank { null }
            ?: manifestJson?.optJSONArray("authors")?.let { arr ->
                val authors = (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
                if (authors.isNotEmpty()) "CS3 Plugin by ${authors.joinToString(", ")}" else null
            }
            ?: "CloudStream3 (.cs3) plugin"
        val pluginClassName = manifestJson?.optString("pluginClassName")?.ifBlank { null }

        return Cs3Manifest(
            id = safeId,
            title = rawName,
            description = description,
            version = version,
            pluginClassName = pluginClassName,
        )
    }

    fun loadProvider(context: Context, ext: InstalledExtension): MediaProvider {
        val file = Store.cs3File(ext.id)
        require(file.isFile) { "CS3 file not found for ${ext.title}" }
        val stamp = file.lastModified()
        cache[ext.id]?.let { (cachedStamp, provider) ->
            if (cachedStamp == stamp) return provider
        }

        // Ensure read-only for Android 14+ DexClassLoader security policy.
        runCatching { if (file.canWrite()) file.setReadOnly() }
        val optDir = File(context.codeCacheDir, "cs3_opt/${ext.id}").apply { mkdirs() }
        val loader = DexClassLoader(file.absolutePath, optDir.absolutePath, null, context.classLoader)

        val apis = mutableListOf<MainAPI>()
        val targetClassName = ext.pluginClassName

        if (!targetClassName.isNullOrBlank()) {
            runCatching { instantiateClass(loader, targetClassName, context, apis) }
        }

        // Fallback: scan DEX entries so ANY package name works even without manifest.json
        if (apis.isEmpty()) {
            scanDexForEntry(file, loader, context, apis)
        }

        require(apis.isNotEmpty()) {
            "No Plugin or MainAPI entry class found in ${ext.title} (.cs3)"
        }

        val provider = Cs3MediaProvider(ext, apis)
        cache[ext.id] = stamp to provider
        return provider
    }

    private fun instantiateClass(
        loader: ClassLoader,
        className: String,
        context: Context,
        apis: MutableList<MainAPI>,
    ) {
        val clazz = loader.loadClass(className)
        when {
            Plugin::class.java.isAssignableFrom(clazz) -> {
                val plugin = clazz.getDeclaredConstructor().newInstance() as Plugin
                plugin.load(context)
                apis.addAll(plugin.registeredApis)
            }
            MainAPI::class.java.isAssignableFrom(clazz) -> {
                val api = clazz.getDeclaredConstructor().newInstance() as MainAPI
                apis.add(api)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun scanDexForEntry(
        cs3File: File,
        loader: ClassLoader,
        context: Context,
        apis: MutableList<MainAPI>,
    ) {
        val tempOut = File(context.codeCacheDir, "cs3_scan_${cs3File.name}.dex")
        runCatching {
            val dex = DexFile.loadDex(cs3File.absolutePath, tempOut.absolutePath, 0)
            val entries = dex.entries()
            while (entries.hasMoreElements()) {
                val clsName = entries.nextElement()
                if (clsName.startsWith("com.lagradost.cloudstream3.") || clsName.contains('$')) continue
                runCatching {
                    val clazz = loader.loadClass(clsName)
                    if (!java.lang.reflect.Modifier.isAbstract(clazz.modifiers)) {
                        if (Plugin::class.java.isAssignableFrom(clazz)) {
                            val plugin = clazz.getDeclaredConstructor().newInstance() as Plugin
                            plugin.load(context)
                            apis.addAll(plugin.registeredApis)
                        } else if (MainAPI::class.java.isAssignableFrom(clazz)) {
                            val api = clazz.getDeclaredConstructor().newInstance() as MainAPI
                            apis.add(api)
                        }
                    }
                }
                if (apis.isNotEmpty()) break
            }
            dex.close()
        }
        tempOut.delete()
    }
}

private class Cs3MediaProvider(
    private val ext: InstalledExtension,
    private val apis: List<MainAPI>,
) : MediaProvider {
    override val id: String = "ext:${ext.id}"
    override val name: String = ext.title
    override val description: String = ext.description

    private fun mapSearch(sr: SearchResponse, apiIndex: Int): MediaItem {
        val kind = when (sr.type) {
            TvType.TvSeries, TvType.Anime, TvType.AsianDrama, TvType.Cartoon, TvType.OVA -> MediaKind.SERIES
            TvType.Live -> MediaKind.LIVE
            else -> MediaKind.MOVIE
        }
        val payload = JSONObject().apply {
            put("id", sr.url)
            put("url", sr.url)
            put("apiIndex", apiIndex)
            put("title", sr.name)
        }
        return MediaItem(
            id = sr.url,
            providerId = id,
            providerName = name,
            title = sr.name,
            year = sr.year?.toString(),
            posterUrl = sr.posterUrl,
            backdropUrl = sr.posterUrl,
            kind = kind,
            extensionPayload = payload.toString(),
            liveUrl = if (kind == MediaKind.LIVE) sr.url else null,
        )
    }

    private fun apiIndexFor(item: MediaItem): Int {
        val payloadObj = item.extensionPayload?.let { runCatching { JSONObject(it) }.getOrNull() }
        return payloadObj?.optInt("apiIndex", 0)?.coerceIn(0, apis.lastIndex) ?: 0
    }

    override suspend fun homeRows(): List<ContentRow> = withContext(Dispatchers.IO) {
        val rows = mutableListOf<ContentRow>()
        apis.forEachIndexed { idx, api ->
            if (!api.hasMainPage || api.mainPage.isEmpty()) return@forEachIndexed
            api.mainPage.take(4).forEach { pageData ->
                runCatching {
                    val resp = api.getMainPage(1, MainPageRequest(pageData.name, pageData.data, pageData.isHorizontalImages))
                    resp?.items?.forEach { list ->
                        val items = list.list.map { mapSearch(it, idx) }.distinctBy { it.id }
                        if (items.isNotEmpty()) {
                            rows.add(ContentRow("${api.name} · ${list.name}", items))
                        }
                    }
                }
            }
        }
        rows
    }

    override suspend fun search(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        val out = mutableListOf<MediaItem>()
        apis.forEachIndexed { idx, api ->
            runCatching {
                api.search(query)?.map { mapSearch(it, idx) }?.let { out.addAll(it) }
            }
        }
        out.distinctBy { it.id }
    }

    override suspend fun details(item: MediaItem): MediaItem = withContext(Dispatchers.IO) {
        val idx = apiIndexFor(item)
        val api = apis[idx]
        val loadResp = api.load(item.id) ?: return@withContext item
        val detailsObj = JSONObject().apply {
            put("id", loadResp.url)
            put("url", loadResp.url)
            put("apiIndex", idx)
            put("title", loadResp.name)
            put("overview", loadResp.plot ?: "")
            when (loadResp) {
                is MovieLoadResponse -> put("dataUrl", loadResp.dataUrl)
                is TvSeriesLoadResponse -> {
                    val eps = JSONArray()
                    loadResp.episodes.forEach { ep ->
                        eps.put(JSONObject().apply {
                            put("id", ep.data)
                            put("url", ep.data)
                            put("title", ep.name ?: "Episode ${ep.episode ?: ""}".trim())
                            ep.season?.let { put("season", it) }
                            ep.episode?.let { put("episode", it) }
                            ep.posterUrl?.let { put("posterUrl", it) }
                        })
                    }
                    put("episodes", eps)
                }
            }
        }
        val kind = when (loadResp.type) {
            TvType.TvSeries, TvType.Anime, TvType.AsianDrama, TvType.Cartoon, TvType.OVA -> MediaKind.SERIES
            TvType.Live -> MediaKind.LIVE
            else -> MediaKind.MOVIE
        }
        item.copy(
            title = loadResp.name.ifBlank { item.title },
            year = loadResp.year?.toString() ?: item.year,
            overview = loadResp.plot ?: item.overview,
            posterUrl = loadResp.posterUrl ?: item.posterUrl,
            backdropUrl = loadResp.backgroundPosterUrl ?: loadResp.posterUrl ?: item.backdropUrl,
            genres = loadResp.tags ?: item.genres,
            kind = kind,
            detailsJson = detailsObj.toString(),
        )
    }

    override suspend fun streams(item: MediaItem): List<StreamOption> = withContext(Dispatchers.IO) {
        val idx = apiIndexFor(item)
        val api = apis[idx]
        val detailsObj = item.detailsJson?.let { runCatching { JSONObject(it) }.getOrNull() }
        val dataUrl = detailsObj?.optString("dataUrl")?.ifBlank { null } ?: item.id

        val links = mutableListOf<ExtractorLink>()
        val subs = mutableListOf<SubtitleFile>()
        runCatching {
            api.loadLinks(
                data = dataUrl,
                isCasting = false,
                subtitleCallback = { subs.add(it) },
                callback = { links.add(it) },
            )
        }

        val mappedSubs = subs.map { SubtitleOption(url = it.url, label = it.lang) }
        links.map { link ->
            val hdrs = link.headers.toMutableMap()
            if (link.referer.isNotBlank()) hdrs.putIfAbsent("Referer", link.referer)
            val streamType = when {
                link.type == ExtractorLinkType.M3U8 || link.isM3u8 || link.url.contains(".m3u8", true) -> "hls"
                link.type == ExtractorLinkType.DASH || link.url.contains(".mpd", true) -> "dash"
                link.url.contains(".mp4", true) -> "mp4"
                else -> null
            }
            val drm = if (link is DrmExtractorLink && link.licenseUrl.isNotBlank()) {
                DrmConfig(
                    scheme = "widevine",
                    licenseUrl = link.licenseUrl,
                    licenseHeaders = link.licenseHeaders,
                )
            } else null
            StreamOption(
                label = "${link.name} (${link.quality}p)".replace("(0p)", "").trim(),
                url = link.url,
                subtitleUrl = mappedSubs.firstOrNull()?.url,
                isLive = item.kind == MediaKind.LIVE,
                type = streamType,
                headers = hdrs,
                subtitles = mappedSubs,
                drm = drm,
            )
        }.distinctBy { it.url }
    }
}
