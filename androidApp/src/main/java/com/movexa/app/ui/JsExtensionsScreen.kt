package com.movexa.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.provider.OpenableColumns
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.movexa.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun ExtensionsScreen(state: AppState, onBack: () -> Unit, showMessage: (String) -> Unit) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    var installed by remember { mutableStateOf(Store.extensions()) }
    var catalog by remember { mutableStateOf<List<AvailableExtension>>(emptyList()) }
    var workerUrl by remember { mutableStateOf(Store.workerBaseUrl()) }
    var endpointUrl by remember { mutableStateOf(Store.extensionsEndpointUrl()) }
    var loading by remember { mutableStateOf(false) }
    var expandedCode by remember { mutableStateOf<String?>(null) }
    var selectorOpen by remember { mutableStateOf(false) }
    var selectedDefault by remember { mutableStateOf(Store.defaultExtensionId()) }
    var pendingCode by remember { mutableStateOf<String?>(null) }

    fun reload() {
        installed = Store.extensions()
        selectedDefault = Store.defaultExtensionId()
        state.reloadExtensions()
    }
    fun install(code: String, type: ExtensionSourceType) {
        loading = true
        state.scope.launch {
            try {
                val metadata = withContext(Dispatchers.IO) { JsExtensionRuntime().validate(code) }
                val old = Store.extensions().firstOrNull { it.id == metadata.id }
                Store.installExtension(InstalledExtension(metadata.id, metadata.title, metadata.description,
                    metadata.version, code, type, old?.isEnabled ?: true, old?.installedAt ?: System.currentTimeMillis()))
                reload()
                showMessage("${metadata.title} ${if (old == null) "installed" else "updated"}.")
            } catch (e: Exception) {
                showMessage("Extension was not installed: ${e.message ?: "validation failed"}. Existing version was kept.")
            } finally { loading = false }
        }
    }
    fun installCs3(bytes: ByteArray, fileName: String, type: ExtensionSourceType) {
        loading = true
        state.scope.launch {
            try {
                val manifest = withContext(Dispatchers.IO) { Cs3PluginLoader.inspect(bytes, fileName) }
                val old = Store.extensions().firstOrNull { it.id == manifest.id }
                val ext = InstalledExtension(
                    id = manifest.id,
                    title = manifest.title,
                    description = manifest.description,
                    version = manifest.version,
                    code = "CS3 Plugin (${bytes.size / 1024} KB)",
                    sourceType = type,
                    isEnabled = old?.isEnabled ?: true,
                    installedAt = old?.installedAt ?: System.currentTimeMillis(),
                    kind = ExtensionKind.CS3,
                    pluginClassName = manifest.pluginClassName,
                )
                withContext(Dispatchers.IO) { Store.installCs3Extension(ext, bytes) }
                reload()
                showMessage("${manifest.title} (.cs3) ${if (old == null) "installed" else "updated"}.")
            } catch (e: Exception) {
                showMessage("CS3 plugin was not installed: ${e.message ?: "invalid .cs3 archive"}.")
            } finally { loading = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) state.scope.launch {
            try {
                val (fileName, bytes) = withContext(Dispatchers.IO) {
                    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                        ?: "extension"
                    val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Could not read selected file")
                    name to rawBytes
                }
                val isZipMagic = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
                when {
                    fileName.endsWith(".cs3", ignoreCase = true) || isZipMagic ->
                        installCs3(bytes, fileName, ExtensionSourceType.LOCAL_FILE)
                    fileName.endsWith(".js", ignoreCase = true) ->
                        install(bytes.toString(Charsets.UTF_8), ExtensionSourceType.LOCAL_FILE)
                    else -> {
                        // Fallback: try JS text validation if not a ZIP/.cs3
                        install(bytes.toString(Charsets.UTF_8), ExtensionSourceType.LOCAL_FILE)
                    }
                }
            } catch (e: Exception) { showMessage("Import failed: ${e.message}") }
        }
    }
    fun fetchCatalog() {
        loading = true
        state.scope.launch {
            try {
                Store.setWorkerBaseUrl(workerUrl)
                Store.setExtensionsEndpointUrl(endpointUrl)
                val url = endpointUrl.ifBlank { workerUrl.trimEnd('/') + "/extensions" }
                require(url.startsWith("https://") || url.startsWith("http://")) { "Set a valid Worker base or extensions endpoint URL" }
                val raw = withContext(Dispatchers.IO) { Http.getText(url) }
                val root = org.json.JSONTokener(raw).nextValue()
                val arr = when (root) {
                    is JSONArray -> root
                    is JSONObject -> root.optJSONArray("extensions") ?: root.optJSONArray("data") ?: JSONArray()
                    else -> JSONArray()
                }
                val parsed = (0 until arr.length()).mapNotNull { i -> runCatching {
                    val o = arr.getJSONObject(i)
                    val download = o.optString("downloadUrl").ifBlank { o.optString("download_url") }
                        .ifBlank { o.optString("codeUrl") }.ifBlank { o.optString("code_url") }.ifBlank { null }
                    AvailableExtension(o.optString("id"), o.optString("title", o.optString("name")),
                        o.optString("description"), o.optString("version"),
                        o.optString("code").ifBlank { null }, download,
                        o.optString("updatedAt").ifBlank { null })
                }.getOrNull() }.filter { it.id.isNotBlank() }
                catalog = withContext(Dispatchers.IO) {
                    parsed.map { ext ->
                        if (ext.code != null || ext.downloadUrl == null) ext
                        else ext.copy(code = runCatching { Http.getText(ext.downloadUrl) }.getOrNull())
                    }
                }
                showMessage("Loaded ${catalog.size} catalog extensions.")
            } catch (e: Exception) { showMessage("Catalog load failed: ${e.message}") }
            finally { loading = false }
        }
    }

    Column(Modifier.fillMaxSize()) {
        SubScreenHeader("Extensions", "Supports .js & .cs3 plugins independently", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            Text("Home priority / হোম অগ্রাধিকার", style = MaterialTheme.typography.titleMedium, color = NovaColors.TextPrimary)
            Spacer(Modifier.height(8.dp))
            Box {
                OutlinedButton(onClick = { selectorOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(installed.firstOrNull { it.id == selectedDefault }?.title ?: "No default source selected", modifier = Modifier.weight(1f))
                    Text("⌄")
                }
                DropdownMenu(expanded = selectorOpen, onDismissRequest = { selectorOpen = false }) {
                    DropdownMenuItem(text = { Text("Clear default") }, onClick = {
                        Store.setDefaultExtensionId(null); selectedDefault = null; selectorOpen = false; state.reloadExtensions()
                    })
                    installed.filter { it.isEnabled }.forEach { ext ->
                        DropdownMenuItem(text = { Text(ext.title) }, onClick = {
                            Store.setDefaultExtensionId(ext.id); selectedDefault = ext.id; selectorOpen = false; state.reloadExtensions()
                        })
                    }
                }
            }
            Text("All enabled extensions supply separate Home rows; this source appears first. Search includes every enabled source.", style = MaterialTheme.typography.bodySmall, color = NovaColors.TextSecondary)
            Spacer(Modifier.height(18.dp))

            Text("Cloudflare Worker catalog", style = MaterialTheme.typography.titleLarge, color = NovaColors.TextPrimary)
            OutlinedTextField(workerUrl, { workerUrl = it }, label = { Text("Worker base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(endpointUrl, { endpointUrl = it }, label = { Text("Extensions endpoint (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = ::fetchCatalog, enabled = !loading) { Icon(Icons.Filled.Refresh, null); Spacer(Modifier.width(5.dp)); Text("Load catalog") }
                OutlinedButton(onClick = { picker.launch(arrayOf("text/*", "application/javascript", "application/x-javascript", "*/*")) }) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(5.dp)); Text("Import .js / .cs3") }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = accent.primary)
            catalog.forEach { ext ->
                val current = installed.firstOrNull { it.id == ext.id }
                ExtensionCard(ext.title, ext.description, ext.version, ext.code, current != null,
                    codeExpanded = expandedCode == "remote:${ext.id}",
                    onCode = { expandedCode = if (expandedCode == "remote:${ext.id}") null else "remote:${ext.id}" },
                    onAction = {
                        state.scope.launch {
                            loading = true
                            try {
                                val code = ext.code ?: ext.downloadUrl?.let { withContext(Dispatchers.IO) { Http.getText(it) } }
                                    ?: error("Catalog item has no code or download URL")
                                val metadata = withContext(Dispatchers.IO) { JsExtensionRuntime().validate(code) }
                                require(metadata.id == ext.id) { "Catalog ID does not match script ID" }
                                install(code, ExtensionSourceType.REMOTE)
                            } catch (e: Exception) { showMessage("Install/update failed; previous copy was retained: ${e.message}") }
                            finally { loading = false }
                        }
                    })
            }
            Spacer(Modifier.height(18.dp))
            Text("Installed", style = MaterialTheme.typography.titleLarge, color = NovaColors.TextPrimary)
            if (installed.isEmpty()) Text("No JS extensions installed yet.", modifier = Modifier.padding(vertical = 10.dp), color = NovaColors.TextSecondary)
            installed.forEach { ext ->
                Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).background(NovaColors.Surface, RoundedCornerShape(15.dp)).border(1.dp, NovaColors.CardBorder, RoundedCornerShape(15.dp)).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Extension, null, tint = accent.primary)
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) { Text(ext.title, color = NovaColors.TextPrimary, fontWeight = FontWeight.SemiBold); Text("[${ext.kind.name}] ${ext.id} · v${ext.version} · ${ext.sourceType.name.lowercase()}", color = NovaColors.TextSecondary, style = MaterialTheme.typography.bodySmall) }
                        Switch(checked = ext.isEnabled, onCheckedChange = { Store.setExtensionEnabled(ext.id, it); reload() })
                    }
                    if (ext.description.isNotBlank()) Text(ext.description, color = NovaColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { expandedCode = if (expandedCode == ext.id) null else ext.id }) { Icon(Icons.Filled.Code, null); Text("View code") }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { Store.removeExtension(ext.id); reload(); showMessage("${ext.title} removed") }) { Icon(Icons.Filled.Delete, "Remove", tint = Color(0xFFE57373)) }
                    }
                    if (expandedCode == ext.id) CodeView(ext.code)
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun ExtensionCard(title: String, description: String, version: String, code: String?, installed: Boolean, codeExpanded: Boolean, onCode: () -> Unit, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).background(NovaColors.Surface, RoundedCornerShape(15.dp)).border(1.dp, NovaColors.CardBorder, RoundedCornerShape(15.dp)).padding(14.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = NovaColors.TextPrimary)
        Text("Version $version", style = MaterialTheme.typography.bodySmall, color = NovaColors.TextSecondary)
        Text(description, style = MaterialTheme.typography.bodyMedium, color = NovaColors.TextSecondary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCode, enabled = code != null) { Icon(Icons.Filled.Code, null); Text("View code") }
            Spacer(Modifier.weight(1f))
            Button(onClick = onAction) { Text(if (installed) "Update" else "Install") }
        }
        if (codeExpanded && code != null) CodeView(code)
    }
}

@Composable
private fun CodeView(code: String) {
    Box(Modifier.fillMaxWidth().heightIn(max = 320.dp).background(NovaColors.Background, RoundedCornerShape(10.dp)).padding(10.dp).verticalScroll(rememberScrollState())) {
        Text(code, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = NovaColors.TextSecondary)
    }
}
