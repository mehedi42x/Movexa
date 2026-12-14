package com.movexa.app

import com.movexa.app.data.JsUnpacker
import com.movexa.app.data.MediaItem
import com.movexa.app.data.parseM3u
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionEngineTest {
    @Test fun jsUnpackerDecodesPackedEmbedScript() {
        val packed = "eval(function(p,a,c,k,e,d){e=function(c){return c};if(!''.replace(/^/,String)){while(c--){d[c]=k[c]||c}k=[function(e){return d[e]}];e=function(){return'\\\\w+'};c=1};while(c--){if(k[c]){p=p.replace(new RegExp('\\\\b'+e(c)+'\\\\b','g'),k[c])}}return p}('0 1=\"2\";',3,3,'var|url|https://example.com/stream.m3u8'.split('|'),0,{}))"
        assertTrue(JsUnpacker.detect(packed))
        assertEquals("var url=\"https://example.com/stream.m3u8\";", JsUnpacker.unpack(packed))
    }

    @Test fun m3uPlaylistParsesChannelsWithLogosAndGroups() {
        val m3u = """
            #EXTM3U
            #EXTINF:-1 tvg-id="AnandaTV.bd@SD" tvg-logo="https://i.imgur.com/jkbo7Qe.png" group-title="Entertainment",Ananda TV (720p)
            https://example.com/ananda/playlist.m3u8
            #EXTINF:-1 tvg-id="ATNBangla.bd@SD" group-title="General",ATN Bangla (720p)
            http://example.com/atn/index.m3u8
        """.trimIndent()
        val channels = parseM3u(m3u, "livetv", "Live TV")
        assertEquals(2, channels.size)
        assertEquals("Ananda TV (720p)", channels[0].title)
        assertEquals("Entertainment", channels[0].group)
        assertEquals("https://i.imgur.com/jkbo7Qe.png", channels[0].posterUrl)
        assertEquals("https://example.com/ananda/playlist.m3u8", channels[0].liveUrl)
    }

    @Test fun mediaItemJsonRoundTripPreservesExtensionPayloadAndStreamMetadata() {
        val item = MediaItem("id", "ext:test", "Test", "Title", extensionPayload = "{\"id\":\"id\"}", detailsJson = "{\"description\":\"more\"}")
        val restored = MediaItem.fromJson(item.toJson())
        assertEquals(item.extensionPayload, restored.extensionPayload)
        assertEquals(item.detailsJson, restored.detailsJson)
        assertTrue(restored.key.contains("ext:test"))
    }
}
