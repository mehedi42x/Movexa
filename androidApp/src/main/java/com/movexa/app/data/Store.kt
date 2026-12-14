package com.movexa.app.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class QualityPref(val label: String) {
    AUTO("Auto (recommended)"),
    HIGHEST("Highest quality"),
    DATA_SAVER("Data saver (smallest file)"),
}

enum class DohProvider(val label: String, val url: String?) {
    NONE("System DNS", null),
    CLOUDFLARE("Cloudflare (1.1.1.1)", "https://1.1.1.1/dns-query"),
    GOOGLE("Google (8.8.8.8)", "https://dns.google/dns-query"),
    QUAD9("Quad9 (9.9.9.9)", "https://dns.quad9.net/dns-query"),
    CUSTOM("Custom DoH URL", null),
}

data class Settings(
    val accentIndex: Int = 0,
    val autoplay: Boolean = true,
    val quality: QualityPref = QualityPref.AUTO,
    val dohProvider: DohProvider = DohProvider.NONE,
    val customDohUrl: String = "",
    val ignoreSsl: Boolean = false,
    val preferSoftwareDecoder: Boolean = false,
)

data class ContinueEntry(
    val item: MediaItem,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
) {
    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** All on-device persistence (SharedPreferences + JSON). */
object Store {
    private lateinit var prefs: SharedPreferences
    private lateinit var extensionDir: File
    private lateinit var cs3Dir: File

    fun init(context: Context) {
        prefs = context.getSharedPreferences("novastream", Context.MODE_PRIVATE)
        extensionDir = File(context.filesDir, "extensions").apply { mkdirs() }
        cs3Dir = File(context.filesDir, "cs3_plugins").apply { mkdirs() }
        safeContext = context.applicationContext
    }

    // ---- Settings ----
    fun settings(): Settings = Settings(
        accentIndex = prefs.getInt("accent", 0),
        autoplay = prefs.getBoolean("autoplay", true),
        quality = runCatching {
            QualityPref.valueOf(prefs.getString("quality", "AUTO") ?: "AUTO")
        }.getOrDefault(QualityPref.AUTO),
        dohProvider = runCatching {
            DohProvider.valueOf(prefs.getString("dohProvider", "NONE") ?: "NONE")
        }.getOrDefault(DohProvider.NONE),
        customDohUrl = prefs.getString("customDohUrl", "") ?: "",
        ignoreSsl = prefs.getBoolean("ignoreSsl", false),
        preferSoftwareDecoder = prefs.getBoolean("preferSoftwareDecoder", false),
    )

    fun saveSettings(s: Settings) {
        prefs.edit()
            .putInt("accent", s.accentIndex)
            .putBoolean("autoplay", s.autoplay)
            .putString("quality", s.quality.name)
            .putString("dohProvider", s.dohProvider.name)
            .putString("customDohUrl", s.customDohUrl.trim())
            .putBoolean("ignoreSsl", s.ignoreSsl)
            .putBoolean("preferSoftwareDecoder", s.preferSoftwareDecoder)
            .apply()
        NetworkClient.rebuild()
    }

    // ---- Generic JSON list helpers ----
    private fun readArray(key: String): JSONArray =
        runCatching { JSONArray(prefs.getString(key, "[]") ?: "[]") }.getOrDefault(JSONArray())

    private fun writeArray(key: String, array: JSONArray) {
        prefs.edit().putString(key, array.toString()).apply()
    }

    private fun items(key: String): List<MediaItem> {
        val a = readArray(key)
        return List(a.length()) { MediaItem.fromJson(a.getJSONObject(it)) }
    }

    private fun saveItems(key: String, list: List<MediaItem>) {
        writeArray(key, JSONArray().apply { list.forEach { put(it.toJson()) } })
    }

    // ---- My List (bookmarks) ----
    fun bookmarks(): List<MediaItem> = items("bookmarks")
    fun isBookmarked(item: MediaItem): Boolean = bookmarks().any { it.key == item.key }
    fun toggleBookmark(item: MediaItem): Boolean {
        val current = bookmarks().toMutableList()
        val existing = current.indexOfFirst { it.key == item.key }
        return if (existing >= 0) {
            current.removeAt(existing); saveItems("bookmarks", current); false
        } else {
            current.add(0, item); saveItems("bookmarks", current); true
        }
    }
    fun removeBookmark(item: MediaItem) =
        saveItems("bookmarks", bookmarks().filterNot { it.key == item.key })

    // ---- Watch history ----
    fun history(): List<MediaItem> = items("history")
    fun addHistory(item: MediaItem) {
        val list = history().filterNot { it.key == item.key }.toMutableList()
        list.add(0, item)
        saveItems("history", list.take(100))
    }
    fun removeHistory(item: MediaItem) =
        saveItems("history", history().filterNot { it.key == item.key })
    fun clearHistory() {
        prefs.edit().remove("history").remove("continue").apply()
    }

    // ---- Continue watching ----
    fun continueWatching(): List<ContinueEntry> {
        val a = readArray("continue")
        return List(a.length()) {
            val o = a.getJSONObject(it)
            ContinueEntry(
                item = MediaItem.fromJson(o.getJSONObject("item")),
                positionMs = o.optLong("positionMs"),
                durationMs = o.optLong("durationMs"),
                updatedAt = o.optLong("updatedAt"),
            )
        }.sortedByDescending { it.updatedAt }
    }

    fun saveProgress(item: MediaItem, positionMs: Long, durationMs: Long) {
        if (item.kind == MediaKind.LIVE) return
        val entries = continueWatching().filterNot { it.item.key == item.key }.toMutableList()
        val finished = durationMs > 0 && positionMs > durationMs * 0.95
        if (!finished && positionMs > 10_000) {
            entries.add(0, ContinueEntry(item, positionMs, durationMs, System.currentTimeMillis()))
        }
        val array = JSONArray()
        entries.take(50).forEach { e ->
            array.put(JSONObject().apply {
                put("item", e.item.toJson())
                put("positionMs", e.positionMs)
                put("durationMs", e.durationMs)
                put("updatedAt", e.updatedAt)
            })
        }
        writeArray("continue", array)
    }

    fun progressFor(item: MediaItem): ContinueEntry? =
        continueWatching().firstOrNull { it.item.key == item.key }

    fun removeContinue(item: MediaItem) {
        val entries = continueWatching().filterNot { it.item.key == item.key }
        val array = JSONArray()
        entries.forEach { e ->
            array.put(JSONObject().apply {
                put("item", e.item.toJson()); put("positionMs", e.positionMs)
                put("durationMs", e.durationMs); put("updatedAt", e.updatedAt)
            })
        }
        writeArray("continue", array)
    }

    // ---- Recent searches ----
    fun recentSearches(): List<String> {
        val a = readArray("recentSearches")
        return List(a.length()) { a.optString(it) }
    }
    fun addRecentSearch(query: String) {
        val list = (listOf(query) + recentSearches().filterNot { it.equals(query, true) }).take(12)
        writeArray("recentSearches", JSONArray(list))
    }
    fun clearRecentSearches() = prefs.edit().remove("recentSearches").apply()

    // ---- JavaScript extensions ----
    private fun safeExtensionId(id: String): String {
        require(id.matches(Regex("[A-Za-z0-9._-]{1,100}"))) { "Invalid extension id" }
        return id
    }

    fun extensions(): List<InstalledExtension> {
        val a = readArray("jsExtensions")
        return (0 until a.length()).mapNotNull { i -> runCatching {
            val o = a.getJSONObject(i)
            val id = safeExtensionId(o.optString("id"))
            val kind = runCatching { ExtensionKind.valueOf(o.optString("kind", "JS")) }.getOrDefault(ExtensionKind.JS)
            val file = if (kind == ExtensionKind.CS3) File(cs3Dir, "$id.cs3") else File(extensionDir, "$id.js")
            val code = if (kind == ExtensionKind.CS3) {
                if (file.isFile) "CS3 Plugin (${file.length() / 1024} KB)" else ""
            } else {
                if (file.isFile) file.readText() else o.optString("code")
            }
            InstalledExtension(
                id = id,
                title = o.optString("title"),
                description = o.optString("description"),
                version = o.optString("version"),
                code = code,
                sourceType = runCatching { ExtensionSourceType.valueOf(o.optString("sourceType", "LOCAL_FILE")) }.getOrDefault(ExtensionSourceType.LOCAL_FILE),
                isEnabled = o.optBoolean("isEnabled", true),
                installedAt = o.optLong("installedAt", System.currentTimeMillis()),
                kind = kind,
                pluginClassName = o.optString("pluginClassName").ifBlank { null },
            )
        }.getOrNull() }.filter { it.kind == ExtensionKind.CS3 || it.code.isNotBlank() }
    }

    /** Atomically writes validated code first, then swaps metadata; old code survives write failures. */
    fun installExtension(extension: InstalledExtension) {
        val id = safeExtensionId(extension.id)
        val destination = File(extensionDir, "$id.js")
        val temp = File(extensionDir, "$id.js.tmp")
        temp.writeText(extension.code)
        if (!temp.renameTo(destination)) {
            temp.copyTo(destination, overwrite = true); temp.delete()
        }
        val all = extensions().filterNot { it.id == id } + extension
        writeArray("jsExtensions", JSONArray().apply { all.forEach { e -> put(JSONObject().apply {
            put("id", e.id); put("title", e.title); put("description", e.description); put("version", e.version)
            put("sourceType", e.sourceType.name); put("isEnabled", e.isEnabled); put("installedAt", e.installedAt); put("kind", e.kind.name); put("pluginClassName", e.pluginClassName ?: JSONObject.NULL)
        }) } })
    }

    fun saveExtensions(list: List<InstalledExtension>) {
        val old = extensions().associateBy { it.id }
        list.forEach { e -> if (old[e.id]?.code != e.code) installExtension(e) }
        val desired = list.map { it.id }.toSet()
        old.keys.filterNot { it in desired }.forEach { removeExtension(it) }
        list.forEach { e -> if (old[e.id]?.code == e.code) setExtensionEnabled(e.id, e.isEnabled) }
    }

    fun setExtensionEnabled(id: String, enabled: Boolean) {
        val list = extensions().map { if (it.id == id) it.copy(isEnabled = enabled) else it }
        writeExtensionMetadata(list)
        if (!enabled && defaultExtensionId() == id) setDefaultExtensionId(null)
    }

    private fun writeExtensionMetadata(list: List<InstalledExtension>) {
        writeArray("jsExtensions", JSONArray().apply { list.forEach { e -> put(JSONObject().apply {
            put("id", e.id); put("title", e.title); put("description", e.description); put("version", e.version)
            put("sourceType", e.sourceType.name); put("isEnabled", e.isEnabled); put("installedAt", e.installedAt); put("kind", e.kind.name); put("pluginClassName", e.pluginClassName ?: JSONObject.NULL)
        }) } })
    }

    fun removeExtension(id: String) {
        writeExtensionMetadata(extensions().filterNot { it.id == id })
        File(extensionDir, "$id.js").delete()
        File(extensionDir, "$id.js.tmp").delete()
        File(cs3Dir, "$id.cs3").delete()
        if (defaultExtensionId() == id) setDefaultExtensionId(null)
    }

    fun defaultExtensionId(): String? = prefs.getString("defaultExtensionId", null)?.takeIf { id ->
        extensions().any { it.id == id && it.isEnabled }
    }

    fun setDefaultExtensionId(id: String?) {
        val valid = id?.takeIf { candidate -> extensions().any { it.id == candidate && it.isEnabled } }
        prefs.edit().putString("defaultExtensionId", valid).apply()
    }

    fun workerBaseUrl(): String = prefs.getString("workerBaseUrl", "") ?: ""
    fun setWorkerBaseUrl(url: String) { prefs.edit().putString("workerBaseUrl", url.trim()).apply() }
    fun extensionsEndpointUrl(): String = prefs.getString("extensionsEndpointUrl", "") ?: ""
    fun setExtensionsEndpointUrl(url: String) { prefs.edit().putString("extensionsEndpointUrl", url.trim()).apply() }

    fun cs3File(id: String): File = File(cs3Dir, "${safeExtensionId(id)}.cs3")

    fun installCs3Extension(extension: InstalledExtension, bytes: ByteArray) {
        val id = safeExtensionId(extension.id)
        val destination = File(cs3Dir, "$id.cs3")
        if (destination.exists()) {
            destination.setWritable(true)
            destination.delete()
        }
        val temp = File(cs3Dir, "$id.cs3.tmp")
        temp.writeBytes(bytes)
        if (!temp.renameTo(destination)) {
            temp.copyTo(destination, overwrite = true)
            temp.delete()
        }
        // Android 14+ requires dynamically loaded DEX/APK files to be read-only.
        destination.setReadOnly()
        val all = extensions().filterNot { it.id == id } + extension.copy(kind = ExtensionKind.CS3)
        writeExtensionMetadata(all)
    }

    fun extensionFile(id: String): File = File(extensionDir, "${safeExtensionId(id)}.js")

    /** Namespace is derived from a validated id and cannot be selected by extension code. */
    fun extensionState(id: String): SharedPreferences {
        val safe = safeExtensionId(id)
        return prefsSafeContext().getSharedPreferences("extension_private_$safe", Context.MODE_PRIVATE)
    }
    private lateinit var safeContext: Context
    private fun prefsSafeContext(): Context = safeContext
    fun initExtensionStateContext(context: Context) { safeContext = context.applicationContext }
    fun extensionCookie(id: String): String? = extensionState(id).getString("cookies", null)
    fun setExtensionCookie(id: String, cookie: String?) { extensionState(id).edit().putString("cookies", cookie).apply() }

    // ---- Downloads metadata (DownloadManager holds the transfer itself) ----
    fun downloadRecords(): JSONArray = readArray("downloads")
    fun saveDownloadRecords(array: JSONArray) = writeArray("downloads", array)
}
