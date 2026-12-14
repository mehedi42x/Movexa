package com.movexa.app.data

import org.json.JSONArray
import org.json.JSONObject

enum class MediaKind { MOVIE, SERIES, LIVE }

data class MediaItem(
    val id: String,
    val providerId: String,
    val providerName: String,
    val title: String,
    val year: String? = null,
    val runtime: String? = null,
    val overview: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val genres: List<String> = emptyList(),
    val views: Long? = null,
    val kind: MediaKind = MediaKind.MOVIE,
    val type: String? = null,
    val metadata: Map<String, String> = emptyMap(),
    val extensionPayload: String? = null,
    val detailsJson: String? = null,
    val liveUrl: String? = null,
    val group: String? = null,
) {
    val key: String get() = "$providerId:$id"

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("providerId", providerId); put("providerName", providerName)
        put("title", title); put("year", year ?: JSONObject.NULL)
        put("runtime", runtime ?: JSONObject.NULL); put("overview", overview ?: JSONObject.NULL)
        put("posterUrl", posterUrl ?: JSONObject.NULL); put("backdropUrl", backdropUrl ?: JSONObject.NULL)
        put("genres", JSONArray(genres)); put("views", views ?: JSONObject.NULL)
        put("kind", kind.name); put("type", type ?: JSONObject.NULL)
        put("metadata", JSONObject(metadata)); put("extensionPayload", extensionPayload ?: JSONObject.NULL)
        put("detailsJson", detailsJson ?: JSONObject.NULL); put("liveUrl", liveUrl ?: JSONObject.NULL)
        put("group", group ?: JSONObject.NULL)
    }

    companion object {
        fun fromJson(o: JSONObject): MediaItem = MediaItem(
            id = o.optString("id"), providerId = o.optString("providerId"),
            providerName = o.optString("providerName"), title = o.optString("title"),
            year = o.optString("year").ifBlank { null }, runtime = o.optString("runtime").ifBlank { null },
            overview = o.optString("overview").ifBlank { null }, posterUrl = o.optString("posterUrl").ifBlank { null },
            backdropUrl = o.optString("backdropUrl").ifBlank { null },
            genres = o.optJSONArray("genres")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList(),
            views = if (o.has("views") && !o.isNull("views")) o.optLong("views") else null,
            kind = runCatching { MediaKind.valueOf(o.optString("kind", "MOVIE")) }.getOrDefault(MediaKind.MOVIE),
            type = o.optString("type").ifBlank { null },
            metadata = o.optJSONObject("metadata")?.let { m -> m.keys().asSequence().associateWith { m.optString(it) } } ?: emptyMap(),
            extensionPayload = o.optString("extensionPayload").ifBlank { null },
            detailsJson = o.optString("detailsJson").ifBlank { null },
            liveUrl = o.optString("liveUrl").ifBlank { null }, group = o.optString("group").ifBlank { null },
        )
    }
}

data class ContentRow(val title: String, val items: List<MediaItem>)

data class SubtitleOption(
    val url: String,
    val label: String = "Subtitle",
    val language: String? = null,
    val mimeType: String? = null,
)

data class DrmConfig(
    val scheme: String = "widevine",
    val licenseUrl: String,
    val licenseHeaders: Map<String, String> = emptyMap(),
)

data class StreamOption(
    val label: String,
    val url: String,
    val sizeBytes: Long? = null,
    val subtitleUrl: String? = null,
    val isLive: Boolean = false,
    val type: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<SubtitleOption> = emptyList(),
    val drm: DrmConfig? = null,
    val ignoreSsl: Boolean = false,
) {
    val sizeLabel: String? get() = sizeBytes?.let { formatBytes(it) }
}

enum class ExtensionSourceType { REMOTE, LOCAL_FILE }
enum class ExtensionKind { JS, CS3 }

data class AvailableExtension(
    val id: String,
    val title: String,
    val description: String,
    val version: String,
    val code: String? = null,
    val downloadUrl: String? = null,
    val updatedAt: String? = null,
    val kind: ExtensionKind = ExtensionKind.JS,
)

data class InstalledExtension(
    val id: String,
    val title: String,
    val description: String,
    val version: String,
    val code: String,
    val sourceType: ExtensionSourceType,
    val isEnabled: Boolean = true,
    val installedAt: Long = System.currentTimeMillis(),
    val kind: ExtensionKind = ExtensionKind.JS,
    val pluginClassName: String? = null,
) {
    val enabled: Boolean get() = isEnabled
}

data class GroupedSearchSection(
    val extensionId: String,
    val extensionTitle: String,
    val items: List<MediaItem> = emptyList(),
    val errorMessage: String? = null,
    val isLoading: Boolean = false,
)

fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> "%.2f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> "%.0f MB".format(bytes / 1_048_576.0)
    bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

fun formatViews(views: Long): String = when {
    views >= 1_000_000 -> "%.1fM views".format(views / 1_000_000.0)
    views >= 1_000 -> "%.1fK views".format(views / 1_000.0)
    else -> "$views views"
}

interface MediaProvider {
    val id: String
    val name: String
    val description: String
    suspend fun homeRows(): List<ContentRow>
    suspend fun search(query: String): List<MediaItem>
    suspend fun details(item: MediaItem): MediaItem = item
    suspend fun streams(item: MediaItem): List<StreamOption>
    suspend fun related(item: MediaItem): List<MediaItem> = emptyList()
}
