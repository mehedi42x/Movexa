package com.movexa.app.data

import android.content.Context as AndroidContext
import kotlinx.coroutines.runBlocking
import okhttp3.Headers.Companion.toHeaders
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.ClassShutter
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.Function
import org.mozilla.javascript.NativeArray
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Undefined
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/** Public metadata extracted from a script's top-level `extension` object. */
data class JsExtensionMetadata(
    val id: String,
    val title: String,
    val description: String,
    val version: String,
)

/** Optional isolated, host-owned persistence for one extension namespace. */
interface JsExtensionStorage {
    fun get(extensionId: String, key: String): String?
    fun put(extensionId: String, key: String, value: String)
    fun remove(extensionId: String, key: String)
}

/**
 * Synchronous Rhino runner. Call from an IO dispatcher; all HTTP bridge calls
 * are synchronous as well. There is no Android Context, filesystem, Java
 * package importer, or arbitrary Java-object conversion in the JS scope.
 *
 * `validate` and `invoke` each evaluate the supplied source in a fresh scope.
 * The extension is responsible for any initialization side effects, so scripts
 * should keep top-level code lightweight and deterministic.
 */
class JsExtensionRuntime(
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val storage: JsExtensionStorage? = null,
    private val extensionId: String? = null,
    private val maxHttpResponseBytes: Int = DEFAULT_MAX_RESPONSE_BYTES,
    private val appContext: AndroidContext? = null,
) {
    init {
        require(timeoutMs in 50L..60_000L) { "timeoutMs must be between 50 and 60000" }
        require(maxHttpResponseBytes in 1_024..8_388_608) { "Invalid HTTP response size limit" }
    }

    /** Evaluate and validate the extension contract; throws IllegalArgumentException on failure. */
    fun validate(code: String): JsExtensionMetadata = guarded {
        val scope = newScope(this)
        evaluate(code, scope)
        val ext = ScriptableObject.getProperty(scope, "extension") as? Scriptable
            ?: throw IllegalArgumentException("Script must define a top-level extension object")
        val id = propertyString(ext, "id")
        val title = propertyString(ext, "title")
        val description = propertyString(ext, "description")
        val version = propertyString(ext, "version")
        require(id.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}"))) { "Invalid extension id" }
        require(title.isNotBlank() && title.length <= 200) { "Invalid extension title" }
        require(description.length <= 4_000) { "Extension description is too long" }
        require(version.isNotBlank() && version.length <= 100) { "Invalid extension version" }
        REQUIRED_FUNCTIONS.forEach { name ->
            require(ScriptableObject.getProperty(ext, name) is Function) {
                "Extension is missing required function '$name'"
            }
        }
        JsExtensionMetadata(id, title, description, version)
    }

    /**
     * Invoke one member on the extension and return JSON text. `args` must be
     * JSON-compatible Kotlin values: null, strings, booleans, numbers, maps,
     * iterables, arrays, JSONObject, or JSONArray. Errors are normalized to
     * IllegalStateException with a safe, concise message.
     */
    fun invoke(code: String, functionName: String, args: List<Any?>): String = guarded {
        require(functionName in SUPPORTED_FUNCTIONS) { "Unsupported extension function: $functionName" }
        val scope = newScope(this)
        evaluate(code, scope)
        val ext = ScriptableObject.getProperty(scope, "extension") as? Scriptable
            ?: throw IllegalArgumentException("Script must define a top-level extension object")
        val fn = ScriptableObject.getProperty(ext, functionName) as? Function
            ?: throw IllegalArgumentException("Extension has no function '$functionName'")
        val jsArgs = args.map { toJs(it, scope, 0) }.toTypedArray()
        val result = fn.call(Context.getCurrentContext(), scope, ext, jsArgs)
        toJson(result, 0).toString()
    }

    /** Invoke an optional extension hook; null means the installed script does not define it. */
    fun invokeOptional(code: String, functionName: String, args: List<Any?>): String? = guarded {
        require(functionName in OPTIONAL_FUNCTIONS) { "Unsupported optional extension function: $functionName" }
        val scope = newScope(this)
        evaluate(code, scope)
        val ext = ScriptableObject.getProperty(scope, "extension") as? Scriptable
            ?: throw IllegalArgumentException("Script must define a top-level extension object")
        val fn = ScriptableObject.getProperty(ext, functionName) as? Function ?: return@guarded null
        val jsArgs = args.map { toJs(it, scope, 0) }.toTypedArray()
        toJson(fn.call(Context.getCurrentContext(), scope, ext, jsArgs), 0).toString()
    }

    private fun <T> guarded(block: () -> T): T = try {
        factory.runWithDeadline(timeoutMs, block)
    } catch (e: ExtensionScriptException) {
        throw e
    } catch (e: Throwable) {
        val message = e.message?.take(500)?.ifBlank { null } ?: e.javaClass.simpleName
        throw ExtensionScriptException(message, e)
    }

    private fun evaluate(code: String, scope: Scriptable) {
        require(code.length <= MAX_SOURCE_CHARS) { "Extension source exceeds size limit" }
        Context.getCurrentContext().evaluateString(scope, code, "extension.js", 1, null)
    }

    private fun newScope(runtime: JsExtensionRuntime): Scriptable {
        val cx = Context.getCurrentContext()
        val scope = cx.initSafeStandardObjects(null, true)
        installFunction(scope, "httpRequest", 4) { args ->
            val url = argString(args, 0)
            val method = argString(args, 1).ifBlank { "GET" }
            val headersText = argString(args, 2).ifBlank { "{}" }
            val bodyText = argString(args, 3).ifBlank { "" }
            runtime.httpRequest(url, method, headersText, bodyText)
        }
        val fetchBridge: (Array<out Any?>) -> Any? = { args ->
            val url = argString(args, 0)
            val options = when (val value = toJson(args.getOrNull(1), 0)) {
                is JSONObject -> value
                else -> JSONObject()
            }
            val headers = options.optJSONObject("headers") ?: JSONObject()
            val bodyValue = options.opt("body")
            val body = when (bodyValue) {
                null, JSONObject.NULL -> ""
                is String -> bodyValue
                else -> {
                    if (!headers.has("Content-Type") && !headers.has("content-type")) {
                        headers.put("Content-Type", "application/json")
                    }
                    bodyValue.toString()
                }
            }
            JSONObject(runtime.httpRequest(
                url,
                options.optString("method", "GET"),
                headers.toString(),
                body,
                options.optLong("timeoutMs", HTTP_TIMEOUT_MS.toLong()),
                options.optInt("maxResponseBytes", runtime.maxHttpResponseBytes),
            ))
        }
        installFunction(scope, "fetch", 2, fetchBridge)
        installFunction(scope, "request", 2, fetchBridge)
        installFunction(scope, "fetchText", 2) { args ->
            (fetchBridge(args) as JSONObject).optString("body")
        }
        installFunction(scope, "fetchJson", 2) { args ->
            val response = fetchBridge(args) as JSONObject
            org.json.JSONTokener(response.optString("body")).nextValue()
        }
        installFunction(scope, "select", 2) { args ->
            val html = argString(args, 0)
            val selector = argString(args, 1)
            require(html.length <= MAX_DOM_INPUT_CHARS) { "DOM input is too large" }
            val doc = Jsoup.parse(html)
            JSONArray().apply {
                doc.select(selector).take(MAX_DOM_RESULTS).forEach { el ->
                    put(JSONObject().put("text", el.text()).put("html", el.outerHtml()))
                }
            }
        }
        installFunction(scope, "text", 2) { args ->
            val html = argString(args, 0); val selector = argString(args, 1)
            require(html.length <= MAX_DOM_INPUT_CHARS) { "DOM input is too large" }
            Jsoup.parse(html).selectFirst(selector)?.text().orEmpty()
        }
        installFunction(scope, "attr", 3) { args ->
            val html = argString(args, 0); val selector = argString(args, 1); val attribute = argString(args, 2)
            require(html.length <= MAX_DOM_INPUT_CHARS) { "DOM input is too large" }
            Jsoup.parse(html).selectFirst(selector)?.attr(attribute).orEmpty()
        }
        installFunction(scope, "attrs", 3) { args ->
            val html = argString(args, 0); val selector = argString(args, 1); val attribute = argString(args, 2)
            require(html.length <= MAX_DOM_INPUT_CHARS) { "DOM input is too large" }
            JSONArray().apply { Jsoup.parse(html).select(selector).take(MAX_DOM_RESULTS).forEach { put(it.attr(attribute)) } }
        }
        installFunction(scope, "html", 2) { args ->
            val source = argString(args, 0); val selector = argString(args, 1)
            require(source.length <= MAX_DOM_INPUT_CHARS) { "DOM input is too large" }
            Jsoup.parse(source).selectFirst(selector)?.html().orEmpty()
        }
        installFunction(scope, "jsonParse", 1) { args ->
            val source = argString(args, 0)
            require(source.length <= MAX_REQUEST_BODY_CHARS) { "JSON input is too large" }
            org.json.JSONTokener(source).nextValue()
        }
        installFunction(scope, "jsonStringify", 1) { args ->
            val jsonObject = ScriptableObject.getProperty(scope, "JSON") as? Scriptable
                ?: throw IllegalStateException("JSON helper unavailable")
            val stringify = ScriptableObject.getProperty(jsonObject, "stringify") as? Function
                ?: throw IllegalStateException("JSON.stringify unavailable")
            Context.toString(stringify.call(Context.getCurrentContext(), scope, jsonObject, arrayOf(args.firstOrNull())))
        }
        installFunction(scope, "regexMatch", 2) { args ->
            Pattern.compile(argString(args, 0)).matcher(argString(args, 1)).find()
        }
        installFunction(scope, "regexReplace", 3) { args ->
            Pattern.compile(argString(args, 0)).matcher(argString(args, 2)).replaceAll(argString(args, 1))
        }
        installFunction(scope, "base64Encode", 1) { args ->
            Base64.getEncoder().encodeToString(argString(args, 0).toByteArray(StandardCharsets.UTF_8))
        }
        installFunction(scope, "base64Decode", 1) { args ->
            String(Base64.getDecoder().decode(argString(args, 0)), StandardCharsets.UTF_8)
        }
        installFunction(scope, "urlEncode", 1) { args -> URLEncoder.encode(argString(args, 0), "UTF-8") }
        installFunction(scope, "urlDecode", 1) { args -> URLDecoder.decode(argString(args, 0), "UTF-8") }
        installFunction(scope, "unpackJs", 1) { args ->
            JsUnpacker.unpack(argString(args, 0)) ?: ""
        }
        installFunction(scope, "resolveWebView", 2) { args ->
            val ctx = runtime.appContext
                ?: throw IllegalStateException("WebViewResolver requires Android Context")
            val targetUrl = argString(args, 0)
            val opts = (toJson(args.getOrNull(1), 0) as? JSONObject) ?: JSONObject()
            val hdrObj = opts.optJSONObject("headers") ?: JSONObject()
            val hdrMap = hdrObj.keys().asSequence().associateWith { hdrObj.optString(it) }.toMutableMap()
            opts.optString("referer").ifBlank { null }?.let { hdrMap.putIfAbsent("Referer", it) }
            val regexPattern = opts.optString("interceptRegex").ifBlank { null }
            val regex = if (regexPattern != null) Regex(regexPattern, RegexOption.IGNORE_CASE)
            else Regex("""\.(m3u8|mpd|mp4|mkv|webm|ts)(\?.*)?$""", RegexOption.IGNORE_CASE)
            val wvTimeout = opts.optLong("timeoutMs", 15_000L).coerceIn(2_000L, 30_000L)
            val ignoreSsl = opts.optBoolean("ignoreSsl", false)
            val res = runBlocking {
                WebViewResolver.resolve(ctx, targetUrl, hdrMap, regex, wvTimeout, ignoreSsl)
            }
            JSONObject().apply {
                put("resolvedUrl", res.resolvedUrl ?: JSONObject.NULL)
                put("finalPageUrl", res.finalPageUrl)
                put("html", res.html)
                put("cookies", res.cookies)
                put("headers", JSONObject(res.headers))
            }
        }
        installFunction(scope, "urlResolve", 2) { args -> URL(URL(argString(args, 0)), argString(args, 1)).toString() }
        installFunction(scope, "storageGet", 2) { args ->
            val id = checkedStorageId(argString(args, 0)); val key = checkedStorageKey(argString(args, 1))
            require(id == runtime.extensionId) { "Extension storage namespace violation" }
            runtime.storage?.get(id, key)
        }
        installFunction(scope, "storageSet", 3) { args ->
            val id = checkedStorageId(argString(args, 0)); val key = checkedStorageKey(argString(args, 1))
            require(id == runtime.extensionId) { "Extension storage namespace violation" }
            val value = argString(args, 2)
            require(value.length <= MAX_STORAGE_VALUE_CHARS) { "Storage value exceeds size limit" }
            runtime.storage?.put(id, key, value)
            true
        }
        installFunction(scope, "storageRemove", 2) { args ->
            val id = checkedStorageId(argString(args, 0)); val key = checkedStorageKey(argString(args, 1))
            require(id == runtime.extensionId) { "Extension storage namespace violation" }
            runtime.storage?.remove(id, key)
            true
        }
        return scope
    }

    private fun httpRequest(
        urlText: String,
        methodText: String,
        headersJson: String,
        body: String,
        timeoutMs: Long = HTTP_TIMEOUT_MS.toLong(),
        responseLimit: Int = maxHttpResponseBytes,
    ): String {
        require(urlText.length <= 8_192) { "URL is too long" }
        require(timeoutMs in MIN_HTTP_TIMEOUT_MS..MAX_HTTP_TIMEOUT_MS) { "HTTP timeout must be between 500 and 20000 ms" }
        require(responseLimit in 1_024..maxHttpResponseBytes) { "HTTP response limit exceeds the extension limit" }
        val method = methodText.uppercase()
        require(method in setOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD")) { "Unsupported HTTP method" }
        val headers = JSONObject(headersJson)
        require(headers.length() <= 64) { "Too many request headers" }
        require(body.length <= MAX_REQUEST_BODY_CHARS) { "HTTP request body is too large" }
        var current = URL(urlText)
        require(current.protocol == "http" || current.protocol == "https") { "Only HTTP(S) URLs are supported" }
        if (appContext != null) {
            return okhttpRequest(urlText, method, headers, body, timeoutMs, responseLimit)
        }
        val originHost = current.host
        val requestDeadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        repeat(MAX_REDIRECTS + 1) { redirectIndex ->
            val remainingMs = TimeUnit.NANOSECONDS.toMillis(requestDeadline - System.nanoTime()).coerceAtLeast(1).toInt()
            val conn = (current.openConnection() as HttpURLConnection).apply {
                connectTimeout = remainingMs
                readTimeout = remainingMs
                instanceFollowRedirects = false
                requestMethod = method
                setRequestProperty("User-Agent", "Movexa-Extension/1.0")
                if (extensionId != null && !headers.has("Cookie") && !headers.has("cookie")) {
                    storage?.get(extensionId, cookieStorageKey(current.host))?.let { setRequestProperty("Cookie", it) }
                }
                for (key in headers.keys()) {
                    require(key.matches(Regex("[A-Za-z0-9!#$%&'*+.^_`|~-]{1,128}"))) { "Invalid HTTP header name" }
                    val value = headers.optString(key)
                    require(value.length <= 8_192 && !value.contains('\r') && !value.contains('\n')) { "Invalid HTTP header value" }
                    val crossHostRedirect = !current.host.equals(originHost, ignoreCase = true)
                    if (crossHostRedirect && (key.equals("Authorization", true) ||
                            key.equals("Cookie", true) || key.equals("Proxy-Authorization", true))) continue
                    setRequestProperty(key, value)
                }
                if (method in setOf("POST", "PUT", "PATCH") && body.isNotEmpty()) doOutput = true
            }
            try {
                if (conn.doOutput) conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
                val status = conn.responseCode
                if (status in 300..399) {
                    if (redirectIndex == MAX_REDIRECTS) throw IllegalStateException("Too many HTTP redirects")
                    val location = conn.getHeaderField("Location") ?: throw IllegalStateException("Redirect missing Location")
                    val next = URL(current, location)
                    require(next.protocol == "http" || next.protocol == "https") { "Unsafe redirect protocol" }
                    current = next
                    return@repeat
                }
                val stream = if (status >= 400) conn.errorStream else conn.inputStream
                val response = stream?.use { readBounded(it, responseLimit) } ?: ""
                if (extensionId != null) {
                    conn.headerFields.entries.firstOrNull { it.key.equals("Set-Cookie", true) }?.value
                        ?.map { it.substringBefore(';') }?.joinToString("; ")?.takeIf { it.isNotBlank() }
                        ?.let { storage?.put(extensionId, cookieStorageKey(current.host), it) }
                }
                return JSONObject().put("status", status).put("url", current.toString())
                    .put("headers", JSONObject().apply {
                        conn.headerFields.filterKeys { it != null }.forEach { (k, values) -> put(k, JSONArray(values)) }
                    }).put("body", response).toString()
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("HTTP redirect failure")
    }


    private fun okhttpRequest(
        urlText: String,
        method: String,
        headers: JSONObject,
        body: String,
        timeoutMs: Long,
        responseLimit: Int,
    ): String {
        val headerMap = mutableMapOf<String, String>()
        headerMap["User-Agent"] = NetworkClient.defaultUserAgent()
        val host = URL(urlText).host
        if (extensionId != null && !headers.has("Cookie") && !headers.has("cookie")) {
            storage?.get(extensionId, cookieStorageKey(host))?.let { headerMap["Cookie"] = it }
        }
        for (key in headers.keys()) {
            require(key.matches(Regex("[A-Za-z0-9!#$%&'*+.^_`|~-]{1,128}"))) { "Invalid HTTP header name" }
            val value = headers.optString(key)
            require(value.length <= 8_192 && !value.contains('\r') && !value.contains('\n')) { "Invalid HTTP header value" }
            headerMap[key] = value
        }
        val reqBody = if (method in setOf("POST", "PUT", "PATCH")) {
            val ct = headerMap.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
                ?: "application/x-www-form-urlencoded; charset=utf-8"
            body.toRequestBody(ct.toMediaTypeOrNull())
        } else null
        val req = Request.Builder()
            .url(urlText)
            .method(method, reqBody)
            .headers(headerMap.toHeaders())
            .build()
        val client = NetworkClient.client().newBuilder()
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()
        client.newCall(req).execute().use { resp ->
            val respBody = resp.body?.byteStream()?.use { readBounded(it, responseLimit) } ?: ""
            if (extensionId != null) {
                val setCookies = resp.headers("Set-Cookie")
                if (setCookies.isNotEmpty()) {
                    setCookies.map { it.substringBefore(';') }.joinToString("; ")
                        .takeIf { it.isNotBlank() }
                        ?.let { storage?.put(extensionId, cookieStorageKey(resp.request.url.host), it) }
                }
            }
            val respHeaders = JSONObject()
            for (name in resp.headers.names()) {
                respHeaders.put(name, JSONArray(resp.headers(name)))
            }
            return JSONObject()
                .put("status", resp.code)
                .put("url", resp.request.url.toString())
                .put("headers", respHeaders)
                .put("body", respBody)
                .toString()
        }
    }

    private fun cookieStorageKey(host: String): String = "__cookie:${host.lowercase().take(240)}"

    private fun installFunction(scope: Scriptable, name: String, arity: Int, body: (Array<out Any?>) -> Any?) {
        val fn = object : BaseFunction() {
            override fun getFunctionName(): String = name
            override fun getArity(): Int = arity
            override fun call(cx: Context, callScope: Scriptable, thisObj: Scriptable, args: Array<out Any?>): Any? =
                try { body(args).let { toJs(it, callScope, 0) } }
                catch (e: Throwable) { throw Context.throwAsScriptRuntimeEx(e) }
        }
        fn.parentScope = scope
        fn.prototype = ScriptableObject.getFunctionPrototype(scope)
        ScriptableObject.defineProperty(scope, name, fn, ScriptableObject.READONLY or ScriptableObject.PERMANENT)
    }

    private fun toJs(value: Any?, scope: Scriptable, depth: Int): Any? {
        require(depth <= MAX_JSON_DEPTH) { "JSON value is too deeply nested" }
        return when (value) {
            null, JSONObject.NULL -> null as Any?
            is String -> value
            is Boolean -> value
            is Number -> value
            is JSONObject -> {
                val obj: Scriptable = Context.getCurrentContext().newObject(scope)
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    ScriptableObject.putProperty(obj, key, toJs(value.opt(key), scope, depth + 1))
                }
                obj
            }
            is JSONArray -> {
                val arr = Context.getCurrentContext().newArray(scope, value.length())
                for (i in 0 until value.length()) ScriptableObject.putProperty(arr, i, toJs(value.opt(i), scope, depth + 1))
                arr
            }
            is Map<*, *> -> {
                require(value.size <= MAX_JSON_ITEMS) { "Object contains too many fields" }
                val obj: Scriptable = Context.getCurrentContext().newObject(scope)
                value.forEach { (k, v) ->
                    require(k is String) { "Object keys must be strings" }
                    ScriptableObject.putProperty(obj, k as String, toJs(v, scope, depth + 1))
                }
                obj
            }
            is Iterable<*> -> Context.getCurrentContext().newArray(scope, value.map { toJs(it, scope, depth + 1) }.toTypedArray())
            is Array<*> -> Context.getCurrentContext().newArray(scope, value.map { toJs(it, scope, depth + 1) }.toTypedArray())
            is IntArray -> Context.getCurrentContext().newArray(scope, value.map { it.toDouble() }.toTypedArray())
            is LongArray -> Context.getCurrentContext().newArray(scope, value.map { it.toDouble() }.toTypedArray())
            is DoubleArray -> Context.getCurrentContext().newArray(scope, value.map { it }.toTypedArray())
            else -> throw IllegalArgumentException("Unsupported JS argument type: ${value.javaClass.simpleName}")
        }
    }

    private fun toJson(value: Any?, depth: Int): Any? {
        require(depth <= MAX_JSON_DEPTH) { "Extension result is too deeply nested" }
        return when {
            value == null || value === Undefined.instance || value === Scriptable.NOT_FOUND -> JSONObject.NULL
            value is String -> value
            value is CharSequence -> value.toString()
            value is Boolean -> value
            value is Number -> value.toDouble().let { if (it.isFinite()) it else JSONObject.NULL }
            value is NativeArray -> {
                require(value.length <= MAX_JSON_ITEMS) { "Extension result array is too large" }
                JSONArray().apply { for (i in 0 until value.length.toInt()) put(toJson(ScriptableObject.getProperty(value, i), depth + 1)) }
            }
            value is Scriptable -> {
                val out = JSONObject()
                ScriptableObject.getPropertyIds(value).take(MAX_JSON_ITEMS).forEach { key ->
                    val name = key.toString()
                    if (name != "__proto__" && name != "constructor" && name != "prototype") {
                        out.put(name, toJson(ScriptableObject.getProperty(value, name), depth + 1))
                    }
                }
                out
            }
            else -> JSONObject.NULL
        }
    }

    private fun propertyString(obj: Scriptable, key: String): String {
        val value = ScriptableObject.getProperty(obj, key)
        require(value !is Undefined && value != Scriptable.NOT_FOUND && value != null) { "Extension metadata missing '$key'" }
        return Context.toString(value).trim()
    }

    private fun argString(args: Array<out Any?>, index: Int): String {
        val v = args.getOrNull(index)
        return if (v == null || v is Undefined) "" else Context.toString(v)
    }

    private fun checkedStorageId(value: String): String {
        require(value.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}"))) { "Invalid storage namespace" }
        return value
    }
    private fun checkedStorageKey(value: String): String {
        require(value.isNotBlank() && value.length <= 256) { "Invalid storage key" }
        return value
    }

    private fun readBounded(input: java.io.InputStream, limit: Int): String {
        val output = ByteArrayOutputStream(minOf(limit, 16_384))
        val buffer = ByteArray(8_192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(output.size() + n <= limit) { "HTTP response exceeds size limit" }
            output.write(buffer, 0, n)
        }
        return output.toString("UTF-8")
    }

    private class DeadlineFactory : ContextFactory() {
        @Volatile private var deadlineNanos: Long = 0
        fun <T> runWithDeadline(timeout: Long, block: () -> T): T = synchronized(this) {
            deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout)
            try { call { block() } } finally { deadlineNanos = 0 }
        }
        override fun makeContext(): Context = super.makeContext().apply {
            optimizationLevel = -1
            instructionObserverThreshold = INSTRUCTION_THRESHOLD
            // No Java package or class is visible to extension code.
            setClassShutter(ClassShutter { false })
        }
        override fun observeInstructionCount(cx: Context, instructionCount: Int) {
            if (deadlineNanos != 0L && System.nanoTime() > deadlineNanos) throw ScriptTimeoutException()
        }
    }

    companion object {
        private const val DEFAULT_TIMEOUT_MS = 4_000L
        private const val HTTP_TIMEOUT_MS = 8_000
        private const val MAX_REDIRECTS = 5
        private const val DEFAULT_MAX_RESPONSE_BYTES = 8 * 1024 * 1024
        private const val MIN_HTTP_TIMEOUT_MS = 500L
        private const val MAX_HTTP_TIMEOUT_MS = 20_000L
        private const val MAX_SOURCE_CHARS = 1_000_000
        private const val MAX_REQUEST_BODY_CHARS = 1_000_000
        private const val MAX_DOM_INPUT_CHARS = 2_000_000
        private const val MAX_DOM_RESULTS = 500
        private const val MAX_STORAGE_VALUE_CHARS = 64_000
        private const val MAX_JSON_ITEMS = 20_000
        private const val MAX_JSON_DEPTH = 64
        private const val INSTRUCTION_THRESHOLD = 10_000
        private val REQUIRED_FUNCTIONS = setOf("getHome", "search", "getDetails", "getStreams")
        private val OPTIONAL_FUNCTIONS = setOf("getLive")
        private val SUPPORTED_FUNCTIONS = REQUIRED_FUNCTIONS + OPTIONAL_FUNCTIONS
        private val factory = DeadlineFactory()
    }
}

class ExtensionScriptException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
private class ScriptTimeoutException : RuntimeException("Extension execution timed out")
