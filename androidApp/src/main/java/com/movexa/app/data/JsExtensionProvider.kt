package com.movexa.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private class ExtensionPrivateStorage(private val ownerId: String) : JsExtensionStorage {
    private fun prefs(extensionId: String) = Store.extensionState(extensionId).also {
        require(extensionId == ownerId) { "Extension storage namespace violation" }
    }
    override fun get(extensionId: String, key: String): String? = prefs(extensionId).getString("kv:$key", null)
    override fun put(extensionId: String, key: String, value: String) { prefs(extensionId).edit().putString("kv:$key", value).apply() }
    override fun remove(extensionId: String, key: String) { prefs(extensionId).edit().remove("kv:$key").apply() }
}

/** Adapts one validated single-file extension to Movexa's provider contract. */
class JsExtensionProvider(
    private val installed: InstalledExtension,
    appContext: Context? = null,
    private val runtime: JsExtensionRuntime = JsExtensionRuntime(
        timeoutMs = 55_000L,
        storage = ExtensionPrivateStorage(installed.id),
        extensionId = installed.id,
        appContext = appContext,
    ),
) : MediaProvider {
    override val id: String = "ext:${installed.id}"
    override val name: String = installed.title
    override val description: String = installed.description

    private suspend fun call(fn: String, vararg args: Any?): Any? = withContext(Dispatchers.IO) {
        val raw = runtime.invoke(installed.code, fn, args.toList())
        JSONObject().put("value", org.json.JSONTokener(raw).nextValue()).opt("value").takeUnless { it == JSONObject.NULL }
    }

    private suspend fun callOptional(fn: String, vararg args: Any?): Any? = withContext(Dispatchers.IO) {
        val raw = runtime.invokeOptional(installed.code, fn, args.toList()) ?: return@withContext null
        JSONObject().put("value", org.json.JSONTokener(raw).nextValue()).opt("value").takeUnless { it == JSONObject.NULL }
    }

    private fun sourceList(value: Any?): List<JSONObject> = when (value) {
        is JSONArray -> (0 until value.length()).mapNotNull { value.optJSONObject(it) }
        is JSONObject -> {
            val arr = value.optJSONArray("items") ?: value.optJSONArray("results") ?: value.optJSONArray("data")
            if (arr != null) (0 until arr.length()).mapNotNull { arr.optJSONObject(it) } else listOf(value)
        }
        else -> emptyList()
    }

    private fun mapItem(obj: JSONObject): MediaItem? {
        val idValue = obj.optString("id").ifBlank { obj.optString("url") }
        val title = obj.optString("title").ifBlank { obj.optString("name") }
        if (idValue.isBlank() || title.isBlank()) return null
        val liveUrl = obj.optString("liveUrl").ifBlank { null }
        val isLive = obj.optString("type").equals("live", true) ||
            obj.optString("kind").equals("live", true) || liveUrl != null
        val mediaType = obj.optString("type").ifBlank { obj.optString("content") }
        val isSeries = mediaType.equals("series", true) || mediaType.equals("web series", true) ||
            mediaType.equals("tv", true) || mediaType.equals("show", true)
        val genres = when (val g = obj.opt("genres")) {
            is JSONArray -> (0 until g.length()).map { g.optString(it) }
            is String -> g.split(",").map(String::trim)
            else -> emptyList()
        }.filter(String::isNotBlank)
        return MediaItem(
            id = idValue, providerId = id, providerName = name, title = title,
            year = obj.optString("year").ifBlank { null },
            runtime = obj.optString("runtime").ifBlank { null },
            overview = obj.optString("overview").ifBlank { obj.optString("description").ifBlank { null } },
            posterUrl = obj.optString("posterUrl").ifBlank { obj.optString("poster").ifBlank { null } },
            backdropUrl = obj.optString("backdropUrl").ifBlank { obj.optString("backdrop").ifBlank { null } },
            genres = genres,
            kind = when { isLive -> MediaKind.LIVE; isSeries -> MediaKind.SERIES; else -> MediaKind.MOVIE },
            type = mediaType.ifBlank { null },
            extensionPayload = obj.toString(), detailsJson = obj.toString(),
            liveUrl = liveUrl,
            group = obj.optString("group").ifBlank { null },
        )
    }

    override suspend fun homeRows(): List<ContentRow> {
        val value = call("getHome", 1)
        val categoryArray = (value as? JSONObject)?.optJSONArray("categories")
            ?: (value as? JSONObject)?.optJSONArray("rows")
        if (categoryArray != null) {
            val rows = (0 until categoryArray.length()).mapNotNull { index ->
                val category = categoryArray.optJSONObject(index) ?: return@mapNotNull null
                val title = category.optString("title").ifBlank { category.optString("name") }
                val entries = category.opt("items") ?: category.opt("results") ?: category.opt("data")
                val items = sourceList(entries).mapNotNull(::mapItem).distinctBy { it.id }
                if (title.isBlank() || items.isEmpty()) null else ContentRow(title, items)
            }
            if (rows.isNotEmpty()) return rows
        }
        val items = sourceList(value).mapNotNull(::mapItem).distinctBy { it.id }
        return if (items.isEmpty()) emptyList() else listOf(ContentRow("$name · Home", items))
    }

    suspend fun liveChannels(): List<MediaItem> {
        val result = callOptional("getLive", 1)
            ?: return homeRows().flatMap { it.items }.filter { it.kind == MediaKind.LIVE }.distinctBy { it.id }
        return sourceList(result).mapNotNull(::mapItem)
            .filter { it.kind == MediaKind.LIVE }.distinctBy { it.id }
    }

    override suspend fun search(query: String): List<MediaItem> =
        sourceList(call("search", query, 1)).mapNotNull(::mapItem).distinctBy { it.id }

    override suspend fun details(item: MediaItem): MediaItem {
        val target: Any = item.extensionPayload?.let { runCatching { JSONObject(it) }.getOrNull() } ?: item.id
        val value = call("getDetails", target)
        val obj = when (value) { is JSONObject -> value; is JSONArray -> value.optJSONObject(0); else -> null } ?: return item
        val merged = JSONObject(item.extensionPayload ?: "{}")
        obj.keys().forEach { merged.put(it, obj.opt(it)) }
        if (!merged.has("id")) merged.put("id", item.id)
        if (!merged.has("title")) merged.put("title", item.title)
        return (mapItem(merged) ?: item).copy(detailsJson = merged.toString())
    }

    override suspend fun streams(item: MediaItem): List<StreamOption> {
        val payload: Any = item.detailsJson?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: item.extensionPayload?.let { runCatching { JSONObject(it) }.getOrNull() } ?: item.id
        val resolved = sourceList(call("getStreams", payload)).mapNotNull { obj ->
            val url = obj.optString("url").ifBlank { return@mapNotNull null }
            val h = obj.optJSONObject("headers") ?: JSONObject()
            val headers = h.keys().asSequence().associateWith { h.optString(it) }.toMutableMap()
            obj.optString("referer").ifBlank { null }?.let { headers.putIfAbsent("Referer", it) }
            obj.optString("userAgent").ifBlank { null }?.let { headers.putIfAbsent("User-Agent", it) }
            val subtitles = mutableListOf<SubtitleOption>()
            val subArray = obj.optJSONArray("subtitles")
            if (subArray != null) for (i in 0 until subArray.length()) {
                val s = subArray.optJSONObject(i) ?: continue
                val subUrl = s.optString("url")
                if (subUrl.isBlank()) continue
                subtitles += SubtitleOption(subUrl, s.optString("label", "Subtitle"), s.optString("language").ifBlank { null }, s.optString("mimeType").ifBlank { null })
            }
            obj.optString("subtitleUrl").ifBlank { null }?.let { subtitles += SubtitleOption(it) }
            val drmObj = obj.optJSONObject("drm")
            val drm = drmObj?.optString("licenseUrl")?.ifBlank { null }?.let { licenseUrl ->
                val lhObj = drmObj.optJSONObject("licenseHeaders") ?: JSONObject()
                val lh = lhObj.keys().asSequence().associateWith { lhObj.optString(it) }
                DrmConfig(
                    scheme = drmObj.optString("scheme", "widevine"),
                    licenseUrl = licenseUrl,
                    licenseHeaders = lh,
                )
            }
            val type = obj.optString("type").ifBlank { when {
                url.contains(".m3u8", true) -> "hls"
                url.contains(".mpd", true) -> "dash"
                url.contains(".mp4", true) -> "mp4"
                else -> null
            } }
            StreamOption(
                label = obj.optString("quality").ifBlank { obj.optString("label").ifBlank { type ?: "Auto" } },
                url = url,
                sizeBytes = if (obj.has("sizeBytes")) obj.optLong("sizeBytes") else null,
                subtitleUrl = subtitles.firstOrNull()?.url,
                isLive = obj.optBoolean("isLive", false) || item.kind == MediaKind.LIVE,
                type = type,
                headers = headers,
                subtitles = subtitles,
                drm = drm,
                ignoreSsl = obj.optBoolean("ignoreSsl", false),
            )
        }.distinctBy { it.url }
        if (resolved.isNotEmpty()) return resolved
        return if (item.kind == MediaKind.LIVE && !item.liveUrl.isNullOrBlank()) {
            val streamType = item.type?.takeUnless { it.equals("live", true) }
                ?: item.liveUrl.substringBefore('?').takeIf { it.endsWith(".m3u8", true) }?.let { "hls" }
            listOf(StreamOption(streamType ?: "Live", item.liveUrl, isLive = true, type = streamType))
        } else emptyList()
    }
}
