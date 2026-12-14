package com.movexa.app.data

import android.content.Context
import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Shared OkHttp client with DNS-over-HTTPS (DoH), WebView-synchronized CookieJar,
 * and opt-in insecure SSL support (defaulting to strict SSL verification).
 */
object NetworkClient {
    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private var appContext: Context? = null

    @Volatile
    private var standardClient: OkHttpClient? = null

    @Volatile
    private var insecureClient: OkHttpClient? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        rebuild()
    }

    fun rebuild() {
        standardClient = buildClient(ignoreSsl = false)
        insecureClient = buildClient(ignoreSsl = true)
    }

    fun client(ignoreSsl: Boolean = Store.settings().ignoreSsl): OkHttpClient {
        val existing = if (ignoreSsl) insecureClient else standardClient
        if (existing != null) return existing
        return buildClient(ignoreSsl).also {
            if (ignoreSsl) insecureClient = it else standardClient = it
        }
    }

    fun defaultUserAgent(): String = DEFAULT_USER_AGENT

    private fun buildClient(ignoreSsl: Boolean): OkHttpClient {
        val bootstrap = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .cookieJar(WebViewCookieJar())

        val settings = runCatching { Store.settings() }.getOrNull()
        val dohUrl = when (settings?.dohProvider) {
            DohProvider.CLOUDFLARE -> DohProvider.CLOUDFLARE.url
            DohProvider.GOOGLE -> DohProvider.GOOGLE.url
            DohProvider.QUAD9 -> DohProvider.QUAD9.url
            DohProvider.CUSTOM -> settings.customDohUrl.takeIf { it.startsWith("https://") }
            else -> null
        }

        if (dohUrl != null) {
            val parsedDoh = dohUrl.toHttpUrlOrNull()
            if (parsedDoh != null) {
                val bootstrapClient = bootstrap.build()
                val dns = DnsOverHttps.Builder()
                    .client(bootstrapClient)
                    .url(parsedDoh)
                    .bootstrapDnsHosts(
                        InetAddress.getByName("1.1.1.1"),
                        InetAddress.getByName("8.8.8.8"),
                        InetAddress.getByName("9.9.9.9"),
                    )
                    .build()
                bootstrap.dns(dns)
            }
        }

        if (ignoreSsl) {
            val trustAll = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
            }
            bootstrap.sslSocketFactory(sslContext.socketFactory, trustAll)
            bootstrap.hostnameVerifier { _, _ -> true }
        }

        return bootstrap.build()
    }

    private class WebViewCookieJar : CookieJar {
        private val memoryStore = mutableMapOf<String, MutableList<Cookie>>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val host = url.host
            val list = memoryStore.getOrPut(host) { mutableListOf() }
            cookies.forEach { incoming ->
                list.removeAll { it.name == incoming.name && it.path == incoming.path }
                list.add(incoming)
            }
            runCatching {
                val cm = CookieManager.getInstance()
                cookies.forEach { cm.setCookie(url.toString(), it.toString()) }
                cm.flush()
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            val merged = mutableListOf<Cookie>()
            memoryStore[url.host]?.let { list ->
                list.removeAll { it.expiresAt < now }
                merged.addAll(list)
            }
            val webCookies = runCatching { CookieManager.getInstance().getCookie(url.toString()) }.getOrNull()
            if (!webCookies.isNullOrBlank()) {
                webCookies.split(";").mapNotNull { part ->
                    Cookie.parse(url, part.trim())
                }.forEach { wc ->
                    if (merged.none { it.name == wc.name }) merged.add(wc)
                }
            }
            return merged
        }
    }
}
