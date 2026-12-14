package com.movexa.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * HTTP client backed by NetworkClient (OkHttp + DNS-over-HTTPS + CookieJar)
 * with an on-disk text cache.
 */
object Http {
    private var cacheDir: File? = null

    fun init(context: Context) {
        cacheDir = File(context.cacheDir, "http").apply { mkdirs() }
    }

    fun cacheSizeBytes(): Long =
        cacheDir?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun clearCache() {
        cacheDir?.listFiles()?.forEach { it.delete() }
    }

    private fun cacheFile(url: String): File? {
        val dir = cacheDir ?: return null
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, hash)
    }

    suspend fun getText(url: String, cacheTtlMs: Long = 0): String = withContext(Dispatchers.IO) {
        val file = cacheFile(url)
        if (cacheTtlMs > 0 && file != null && file.exists() &&
            System.currentTimeMillis() - file.lastModified() < cacheTtlMs
        ) {
            return@withContext file.readText()
        }
        try {
            val text = fetch(url)
            if (file != null) runCatching { file.writeText(text) }
            text
        } catch (e: Exception) {
            if (file != null && file.exists()) file.readText() else throw e
        }
    }

    private fun fetch(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", NetworkClient.defaultUserAgent())
            .header("Accept", "application/json, text/plain, */*")
            .build()
        NetworkClient.client().newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Request failed (HTTP ${response.code})")
            }
            return response.body?.string().orEmpty()
        }
    }
}
