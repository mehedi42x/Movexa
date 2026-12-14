package com.lagradost.cloudstream3

import com.movexa.app.data.NetworkClient
import okhttp3.FormBody
import okhttp3.Headers.Companion.toHeaders
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

enum class TvType {
    Movie, AnimeMovie, TvSeries, Cartoon, Anime, OVA, Torrent, Documentary, AsianDrama, Live, NSFW, Others
}

enum class ExtractorLinkType {
    VIDEO, M3U8, DASH, TORRENT, MAGNET
}

enum class Qualities(val value: Int) {
    Unknown(400), P144(144), P240(240), P360(360), P480(480),
    P720(720), P1080(1080), P1440(1440), P2160(2160);
    companion object {
        fun getStringByName(q: Int): String = "${q}p"
    }
}

data class SubtitleFile(
    val lang: String,
    val url: String,
)

open class ExtractorLink(
    open val source: String,
    open val name: String,
    open val url: String,
    open val referer: String = "",
    open val quality: Int = Qualities.Unknown.value,
    open val isM3u8: Boolean = false,
    open val headers: Map<String, String> = emptyMap(),
    open val extractorData: String? = null,
    open val type: ExtractorLinkType = if (isM3u8) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO,
)

class DrmExtractorLink(
    override val source: String,
    override val name: String,
    override val url: String,
    override val referer: String = "",
    override val quality: Int = Qualities.Unknown.value,
    override val type: ExtractorLinkType = ExtractorLinkType.DASH,
    override val headers: Map<String, String> = emptyMap(),
    val kid: String? = null,
    val key: String? = null,
    val licenseUrl: String = "",
    val licenseHeaders: Map<String, String> = emptyMap(),
) : ExtractorLink(source, name, url, referer, quality, type == ExtractorLinkType.M3U8, headers, null, type)

interface SearchResponse {
    val name: String
    val url: String
    val apiName: String
    var type: TvType?
    var posterUrl: String?
    var year: Int?
}

data class MovieSearchResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.Movie,
    override var posterUrl: String? = null,
    override var year: Int? = null,
    var quality: String? = null,
) : SearchResponse

data class TvSeriesSearchResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.TvSeries,
    override var posterUrl: String? = null,
    override var year: Int? = null,
    var episodes: Int? = null,
) : SearchResponse

data class AnimeSearchResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.Anime,
    override var posterUrl: String? = null,
    override var year: Int? = null,
) : SearchResponse

data class LiveSearchResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.Live,
    override var posterUrl: String? = null,
    override var year: Int? = null,
) : SearchResponse

data class Episode(
    val data: String,
    var name: String? = null,
    var season: Int? = null,
    var episode: Int? = null,
    var posterUrl: String? = null,
    var description: String? = null,
)

interface LoadResponse {
    var name: String
    var url: String
    var apiName: String
    var type: TvType
    var posterUrl: String?
    var backgroundPosterUrl: String?
    var year: Int?
    var plot: String?
    var tags: List<String>?
}

data class MovieLoadResponse(
    override var name: String,
    override var url: String,
    override var apiName: String,
    override var type: TvType = TvType.Movie,
    var dataUrl: String = url,
    override var posterUrl: String? = null,
    override var backgroundPosterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var tags: List<String>? = null,
) : LoadResponse

data class TvSeriesLoadResponse(
    override var name: String,
    override var url: String,
    override var apiName: String,
    override var type: TvType = TvType.TvSeries,
    var episodes: List<Episode> = emptyList(),
    override var posterUrl: String? = null,
    override var backgroundPosterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var tags: List<String>? = null,
) : LoadResponse

data class MainPageData(val name: String, val data: String, val isHorizontalImages: Boolean = false)

data class MainPageRequest(val name: String, val data: String, val horizontalImages: Boolean = false)

data class HomePageList(
    val name: String,
    val list: List<SearchResponse>,
    val isHorizontalImages: Boolean = false,
)

data class HomePageResponse(
    val items: List<HomePageList>,
    val hasNext: Boolean = false,
)

fun mainPageOf(vararg pairs: Pair<String, String>): List<MainPageData> =
    pairs.map { (data, name) -> MainPageData(name, data) }

fun newHomePageResponse(list: HomePageList, hasNext: Boolean = false): HomePageResponse =
    HomePageResponse(listOf(list), hasNext)

fun newHomePageResponse(list: List<HomePageList>, hasNext: Boolean = false): HomePageResponse =
    HomePageResponse(list, hasNext)

class NiceResponse(
    val code: Int,
    val text: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
) {
    val document: Document by lazy { Jsoup.parse(text, url) }
    val isSuccessful: Boolean get() = code in 200..299
}

object app {
    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        referer: String? = null,
        params: Map<String, String> = emptyMap(),
        cookies: Map<String, String> = emptyMap(),
        interceptor: Interceptor? = null,
    ): NiceResponse {
        val hdrs = headers.toMutableMap()
        if (!referer.isNullOrBlank()) hdrs.putIfAbsent("Referer", referer)
        if (cookies.isNotEmpty()) {
            hdrs.putIfAbsent("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
        }
        hdrs.putIfAbsent("User-Agent", NetworkClient.defaultUserAgent())
        val finalUrl = if (params.isEmpty()) url else {
            val sep = if ("?" in url) "&" else "?"
            url + sep + params.entries.joinToString("&") {
                "${java.net.URLEncoder.encode(it.key, "UTF-8")}=${java.net.URLEncoder.encode(it.value, "UTF-8")}"
            }
        }
        val req = Request.Builder().url(finalUrl).headers(hdrs.toHeaders()).get().build()
        val client = if (interceptor != null) {
            NetworkClient.client().newBuilder().addInterceptor(interceptor).build()
        } else {
            NetworkClient.client()
        }
        return client.newCall(req).execute().use { resp ->
            NiceResponse(
                code = resp.code,
                text = resp.body?.string().orEmpty(),
                url = resp.request.url.toString(),
                headers = resp.headers.toMap(),
            )
        }
    }

    suspend fun post(
        url: String,
        headers: Map<String, String> = emptyMap(),
        referer: String? = null,
        data: Map<String, String> = emptyMap(),
        json: Any? = null,
        interceptor: Interceptor? = null,
    ): NiceResponse {
        val hdrs = headers.toMutableMap()
        if (!referer.isNullOrBlank()) hdrs.putIfAbsent("Referer", referer)
        hdrs.putIfAbsent("User-Agent", NetworkClient.defaultUserAgent())
        val body = if (json != null) {
            json.toString().toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
        } else {
            FormBody.Builder().apply { data.forEach { (k, v) -> add(k, v) } }.build()
        }
        val req = Request.Builder().url(url).headers(hdrs.toHeaders()).post(body).build()
        val client = if (interceptor != null) {
            NetworkClient.client().newBuilder().addInterceptor(interceptor).build()
        } else {
            NetworkClient.client()
        }
        return client.newCall(req).execute().use { resp ->
            NiceResponse(
                code = resp.code,
                text = resp.body?.string().orEmpty(),
                url = resp.request.url.toString(),
                headers = resp.headers.toMap(),
            )
        }
    }
}

abstract class MainAPI {
    open var name: String = "Plugin"
    open var mainUrl: String = "https://example.com"
    open var lang: String = "en"
    open var hasMainPage: Boolean = false
    open var supportedTypes: Set<TvType> = setOf(TvType.Movie, TvType.TvSeries)
    open val mainPage: List<MainPageData> = emptyList()

    open suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null
    open suspend fun search(query: String): List<SearchResponse>? = emptyList()
    open suspend fun load(url: String): LoadResponse? = null
    open suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean = false

    open fun getVideoInterceptor(extractorLink: ExtractorLink): Interceptor? = null

    fun fixUrl(url: String): String {
        if (url.startsWith("http")) return url
        if (url.startsWith("//")) return "https:$url"
        return mainUrl.trimEnd('/') + "/" + url.trimStart('/')
    }

    fun fixUrlNull(url: String?): String? = url?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }

    fun newMovieSearchResponse(
        name: String,
        url: String,
        type: TvType = TvType.Movie,
        initializer: MovieSearchResponse.() -> Unit = {},
    ): MovieSearchResponse = MovieSearchResponse(name, fixUrl(url), this.name, type).apply(initializer)

    fun newTvSeriesSearchResponse(
        name: String,
        url: String,
        type: TvType = TvType.TvSeries,
        initializer: TvSeriesSearchResponse.() -> Unit = {},
    ): TvSeriesSearchResponse = TvSeriesSearchResponse(name, fixUrl(url), this.name, type).apply(initializer)

    fun newAnimeSearchResponse(
        name: String,
        url: String,
        type: TvType = TvType.Anime,
        initializer: AnimeSearchResponse.() -> Unit = {},
    ): AnimeSearchResponse = AnimeSearchResponse(name, fixUrl(url), this.name, type).apply(initializer)

    fun newLiveSearchResponse(
        name: String,
        url: String,
        type: TvType = TvType.Live,
        initializer: LiveSearchResponse.() -> Unit = {},
    ): LiveSearchResponse = LiveSearchResponse(name, fixUrl(url), this.name, type).apply(initializer)

    suspend fun newMovieLoadResponse(
        name: String,
        url: String,
        type: TvType,
        dataUrl: Any?,
        initializer: suspend MovieLoadResponse.() -> Unit = {},
    ): MovieLoadResponse = MovieLoadResponse(name, fixUrl(url), this.name, type, dataUrl?.toString() ?: fixUrl(url)).apply {
        initializer()
    }

    suspend fun newTvSeriesLoadResponse(
        name: String,
        url: String,
        type: TvType,
        episodes: List<Episode>,
        initializer: suspend TvSeriesLoadResponse.() -> Unit = {},
    ): TvSeriesLoadResponse = TvSeriesLoadResponse(name, fixUrl(url), this.name, type, episodes).apply {
        initializer()
    }

    fun newEpisode(data: Any?, initializer: Episode.() -> Unit = {}): Episode =
        Episode(data?.toString().orEmpty()).apply(initializer)
}
