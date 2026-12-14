package com.movexa.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class WebViewResult(
    val resolvedUrl: String?,
    val finalPageUrl: String,
    val html: String,
    val cookies: String,
    val headers: Map<String, String>,
)

/**
 * Headless WebView resolver modelled after CloudStream's WebViewResolver.
 * Loads JS-rendered pages off-screen, intercepts matching stream URLs
 * (.m3u8, .mpd, .mp4, etc.), and captures cookies & request headers.
 */
object WebViewResolver {
    private val DEFAULT_MEDIA_REGEX = Regex(
        """\.(m3u8|mpd|mp4|mkv|webm|ts)(\?.*)?$""",
        RegexOption.IGNORE_CASE,
    )

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun resolve(
        context: Context,
        url: String,
        headers: Map<String, String> = emptyMap(),
        interceptRegex: Regex = DEFAULT_MEDIA_REGEX,
        timeoutMs: Long = 15_000L,
        ignoreSsl: Boolean = Store.settings().ignoreSsl,
    ): WebViewResult = suspendCancellableCoroutine { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            var finished = false
            var webView: WebView? = null
            var capturedStreamUrl: String? = null
            var capturedHeaders: Map<String, String> = emptyMap()

            fun finish(html: String = "", pageUrl: String = url) {
                if (finished) return
                finished = true
                val cookies = runCatching {
                    CookieManager.getInstance().getCookie(pageUrl).orEmpty()
                }.getOrDefault("")
                val wv = webView
                webView = null
                wv?.stopLoading()
                wv?.destroy()
                if (cont.isActive) {
                    cont.resume(
                        WebViewResult(
                            resolvedUrl = capturedStreamUrl,
                            finalPageUrl = pageUrl,
                            html = html,
                            cookies = cookies,
                            headers = capturedHeaders,
                        )
                    )
                }
            }

            val timeoutRunnable = Runnable { finish() }
            mainHandler.postDelayed(timeoutRunnable, timeoutMs)

            try {
                val wv = WebView(context.applicationContext)
                webView = wv
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)

                wv.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    userAgentString = headers["User-Agent"]
                        ?: headers["user-agent"]
                        ?: NetworkClient.defaultUserAgent()
                }

                wv.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val reqUrl = request?.url?.toString() ?: return null
                        if (!finished && interceptRegex.containsMatchIn(reqUrl)) {
                            capturedStreamUrl = reqUrl
                            capturedHeaders = request.requestHeaders?.toMap().orEmpty()
                            mainHandler.post {
                                mainHandler.removeCallbacks(timeoutRunnable)
                                finish(pageUrl = reqUrl)
                            }
                        }
                        return super.shouldInterceptRequest(view, request)
                    }

                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                        if (finished) return
                        view?.evaluateJavascript(
                            "(function(){return document.documentElement.outerHTML;})();"
                        ) { rawHtml ->
                            if (!finished && capturedStreamUrl == null) {
                                val cleaned = rawHtml
                                    ?.removePrefix("\"")
                                    ?.removeSuffix("\"")
                                    ?.replace("\\u003C", "<")
                                    ?.replace("\\n", "\n")
                                    ?.replace("\\\"", "\"")
                                    .orEmpty()
                                mainHandler.removeCallbacks(timeoutRunnable)
                                finish(html = cleaned, pageUrl = loadedUrl ?: url)
                            }
                        }
                    }

                    override fun onReceivedSslError(
                        view: WebView?,
                        handler: SslErrorHandler?,
                        error: SslError?,
                    ) {
                        if (ignoreSsl) {
                            handler?.proceed()
                        } else {
                            // Cancel on SSL errors for security unless explicitly opted out.
                            handler?.cancel()
                            mainHandler.removeCallbacks(timeoutRunnable)
                            finish()
                        }
                    }
                }

                wv.loadUrl(url, headers)

                cont.invokeOnCancellation {
                    mainHandler.post {
                        mainHandler.removeCallbacks(timeoutRunnable)
                        finish()
                    }
                }
            } catch (_: Throwable) {
                mainHandler.removeCallbacks(timeoutRunnable)
                finish()
            }
        }
    }
}
