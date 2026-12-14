package com.movexa.app

import com.movexa.app.data.JsExtensionRuntime
import com.movexa.app.data.JsExtensionProvider
import com.movexa.app.data.InstalledExtension
import com.movexa.app.data.ExtensionSourceType
import com.movexa.app.data.MediaKind
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking

class JsExtensionRuntimeTest {
    private val validScript = """
        var extension = {
          id: "fixture-source",
          title: "Fixture Source",
          description: "Local test fixture",
          version: "1.0.0",
          getHome: function(page) { return [{id:"one", title:"Home title"}]; },
          search: function(query, page) { return [{id:"q", title:query, page:page}]; },
          getDetails: function(idOrUrl) { return {id:idOrUrl, overview:"details"}; },
          getStreams: function(payload) { return [{url:"https://media.example/video.m3u8", quality:"1080p", type:"hls", headers:{Referer:"https://example/"}, subtitles:[{url:"https://media.example/en.vtt", language:"en"}]}]; }
        };
    """.trimIndent()

    @Test fun validatesMetadataAndRequiredFunctions() {
        val metadata = JsExtensionRuntime().validate(validScript)
        assertEquals("fixture-source", metadata.id)
        assertEquals("Fixture Source", metadata.title)
        assertEquals("1.0.0", metadata.version)
    }



    @Test fun invokesExtensionFunctionAndReturnsJson() {
        val result = JSONArray(JsExtensionRuntime().invoke(validScript, "getHome", listOf(3)))
        assertEquals("Home title", result.getJSONObject(0).getString("title"))
        val search = JSONArray(JsExtensionRuntime().invoke(validScript, "search", listOf("query value", 2)))
        assertEquals("query value", search.getJSONObject(0).optString("title"))
        val streams = JSONArray(JsExtensionRuntime().invoke(validScript, "getStreams", listOf(JSONObject().put("id", "x"))))
        val source = streams.getJSONObject(0)
        assertEquals("hls", source.getString("type"))
        assertEquals("https://example/", source.getJSONObject("headers").getString("Referer"))
        assertEquals("en", source.getJSONArray("subtitles").getJSONObject(0).getString("language"))
    }

    @Test fun bridgeProvidesJsoupAndEncodingHelpers() {
        val script = """
            var extension = {
              id:"bridge", title:"Bridge", description:"", version:"1",
              getHome:function(page) {
                var html = '<div class="x"><a href="/watch"> Movie </a></div>';
                return [{id:attr(html, '.x a', 'href'), title:text(html, '.x a'), encoded:urlEncode('a b')}];
              }, search:function(q,p){return [];}, getDetails:function(x){return {};}, getStreams:function(x){return [];}
            };
        """.trimIndent()
        JsExtensionRuntime().validate(script)
        val item = JSONArray(JsExtensionRuntime().invoke(script, "getHome", listOf(1))).getJSONObject(0)
        assertEquals("/watch", item.getString("id"))
        assertEquals("Movie", item.getString("title"))
        assertEquals("a+b", item.getString("encoded"))
    }

    @Test fun typedFetchReturnsResponseObjectAndFetchJsonParsesBody() {
        val server = ServerSocket(0)
        val responseBody = """{"title":"from api"}"""
        val serverThread = thread {
            repeat(2) {
                server.accept().use { socket ->
                val input = socket.getInputStream().bufferedReader(StandardCharsets.UTF_8)
                while (input.readLine()?.isNotEmpty() == true) { /* consume request headers */ }
                val bytes = responseBody.toByteArray(StandardCharsets.UTF_8)
                socket.getOutputStream().apply {
                    write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.UTF_8))
                    write(bytes)
                    flush()
                }
                }
            }
            server.close()
        }
        val script = """
            var extension = {
              id:"fetch-test", title:"Fetch test", description:"", version:"1",
              getHome:function(page) {
                var response = fetch("http://127.0.0.1:${server.localPort}/api", {headers:{"X-Fixture":"yes"}});
                var body = jsonParse(response.body);
                var json = fetchJson("http://127.0.0.1:${server.localPort}/api", {});
                return [{id:"result", title:body.title, jsonTitle:json.title, status:response.status}];
              }, search:function(q,p){return [];}, getDetails:function(x){return {};}, getStreams:function(x){return [];}
            };
        """.trimIndent()
        try {
            val item = JSONArray(JsExtensionRuntime().invoke(script, "getHome", listOf(1))).getJSONObject(0)
            assertEquals("from api", item.getString("title"))
            assertEquals("from api", item.getString("jsonTitle"))
            assertEquals(200, item.getInt("status"))
        } finally {
            server.close()
            serverThread.join(2_000)
        }
    }

    @Test fun liveHookIsOptionalAndDoesNotBreakLegacyExtensions() {
        assertNull(JsExtensionRuntime().invokeOptional(validScript, "getLive", listOf(1)))
    }

    @Test fun providerKeepsCategoriesAndPreservesIdForVideoResolution() = runBlocking {
        val script = """
            var extension = {
              id:"category-fixture", title:"Category fixture", description:"", version:"1",
              getHome:function(page) { return {categories:[
                {title:"Classic Feature Films", items:[{id:"film-1", title:"Film One"}]},
                {title:"Film Noir", items:[{id:"film-2", title:"Film Two"}]}
              ]}; },
              search:function(q,p){return [];},
              getDetails:function(item){return {overview:"Details text"};},
              getStreams:function(item){return [{url:"https://media.example/" + item.id + ".mp4", type:"mp4"}];},
              getLive:function(page){return [{id:"live-1", title:"Test Channel", type:"live", liveUrl:"https://live.example/channel.m3u8", group:"Bangladesh"}];}
            };
        """.trimIndent()
        val provider = JsExtensionProvider(
            InstalledExtension("category-fixture", "Category fixture", "", "1", script, ExtensionSourceType.LOCAL_FILE)
        )
        val directStreams = JSONArray(JsExtensionRuntime().invoke(script, "getStreams", listOf(JSONObject().put("id", "film-1"))))
        assertEquals(1, directStreams.length())
        assertEquals("https://media.example/film-1.mp4", directStreams.getJSONObject(0).getString("url"))
        val rows = provider.homeRows()
        assertEquals(listOf("Classic Feature Films", "Film Noir"), rows.map { it.title })
        val details = provider.details(rows.first().items.first())
        assertTrue(details.detailsJson.orEmpty().contains("film-1"))
        val resolvedWithDetails = JSONArray(
            JsExtensionRuntime().invoke(script, "getStreams", listOf(JSONObject(details.detailsJson!!)))
        )
        assertEquals(1, resolvedWithDetails.length())
        val streams = provider.streams(details)
        assertEquals("https://media.example/film-1.mp4", streams.single().url)
        assertEquals("Bangladesh", provider.liveChannels().single().group)
    }

    @Test fun providerMapsMovieSeriesAndLiveItemsToSeparateKinds() = runBlocking {
        val script = """
            var extension = {
              id:"media-kinds", title:"Media kinds", description:"", version:"1",
              getHome:function(page) { return {categories:[
                {title:"Movies", items:[{id:"m1", title:"Film", type:"movie", genres:["Drama"]}]},
                {title:"Web Series", items:[{id:"s1", title:"Show", type:"series", genres:["Comedy"]}]}
              ]}; },
              search:function(q,p){return [];}, getDetails:function(x){return x;},
              getStreams:function(x){return [{url:"https://media.example/movie.m3u8",type:"hls"}];},
              getLive:function(p){return [{id:"l1", title:"Channel", type:"live", liveUrl:"https://tv.example/live.m3u8", group:"News"}];}
            };
        """.trimIndent()
        val provider = JsExtensionProvider(
            InstalledExtension("media-kinds", "Media kinds", "", "1", script, ExtensionSourceType.LOCAL_FILE)
        )
        val rows = provider.homeRows()
        assertEquals(listOf("Movies", "Web Series"), rows.map { it.title })
        assertEquals(MediaKind.MOVIE, rows[0].items.single().kind)
        assertEquals(listOf("Drama"), rows[0].items.single().genres)
        assertEquals(MediaKind.SERIES, rows[1].items.single().kind)
        assertEquals(listOf("Comedy"), rows[1].items.single().genres)
        assertEquals(MediaKind.LIVE, provider.liveChannels().single().kind)
        assertFalse("VOD HLS must remain seekable and downloadable", provider.streams(rows[0].items.single()).single().isLive)
    }


    @Test fun rejectsMissingContractAndTimesOutInfiniteScripts() {
        val runtime = JsExtensionRuntime(timeoutMs = 100)
        val missing = "var extension={id:'x',title:'x',description:'',version:'1'};"
        assertTrue(runCatching { runtime.validate(missing) }.isFailure)
        val looping = "var extension={id:'x',title:'x',description:'',version:'1',getHome:function(){while(true){}},search:function(){return []},getDetails:function(){return {}},getStreams:function(){return []}};"
        assertTrue(runCatching { runtime.invoke(looping, "getHome", emptyList()) }.isFailure)
    }
}
