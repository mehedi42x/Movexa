# Movexa

A Kotlin and Jetpack Compose media app for Android (`com.movexa.app`). Content discovery, search, metadata, live-channel lists and stream resolution are supplied by installed single-file JavaScript extensions; the app provides the extension runtime, library, downloads, details and Media3 player.

## App features

Home aggregates separate category rows from every enabled extension. The selected Home-priority extension is listed first; one failing source does not block the others. Movie and Web Series are represented as different media types, and genre rows are created only from genre metadata actually returned by a source. Browse searches all enabled extensions in separate groups. Live TV is loaded through the optional `getLive(page)` hook and appears in its dedicated Live TV screen, not in movie/series rows. Downloads, My List, History, player controls and settings remain available.

Fresh installs seed three separate extensions: `MovieBox Catalog` (upstream MovieBox homepage/search/details/stream flow, with Movies, Web Series and any supplied genre rows), `Dramachi` (search, title/episode metadata and file resolution), and `Movexa Live TV` (M3U country/category playlists). MovieBox is selected as Home priority by default. The referenced Dramachi provider exposes search rather than a verified general catalog/genre-list endpoint, so Dramachi appears in Search and does not invent Home genre rows. Live TV playlists are loaded only in the dedicated Live TV surface. The previous combined `movexa-core` bundle is disabled during upgrade only when its script exactly matches the untouched bundled asset; a customized copy is retained. These are unofficial third-party sources; availability, access, stream rights and regional restrictions are controlled externally and may change.

## JavaScript extensions

Every `.js` file must define one top-level `extension` object with metadata and all four functions. Functions return JSON-compatible values; list functions may return arrays or objects containing an `items`, `results` or `data` array.

```javascript
var extension = {
  id: "my-source",
  title: "My Source",
  description: "A short description of this source",
  version: "1.0.0",

  // Return [{id,title,posterUrl,year,type,overview,genres,...}]
  getHome: function(page) { return []; },

  // Return the same catalog-item shape as getHome.
  search: function(query, page) { return []; },

  // Return details for an id, URL or item payload.
  getDetails: function(idOrUrl) { return {}; }, // Preserve the original item id in the returned object.

  // Return [{url,quality,label,type,headers,subtitles}]
  getStreams: function(payload) { return []; }

  // Optional. Return live items using the same item shape as getHome.
  // getLive: function(page) { return []; }
};
```

Stream objects may include `url`, `quality` or `label`, `type` (`mp4`, `hls` or `m3u8`), `headers` (including `Referer`, `Cookie`, `User-Agent` and other request headers), and `subtitles: [{url,label,language,mimeType}]`. The player applies request headers to the stream and subtitle data sources.

Website-specific work belongs in extension JavaScript, not in the Android source code. Extensions own URL/API selection, request sequences, parsing, pagination decisions, calculations and stream selection; the app only calls the standard extension hooks and turns returned media/stream objects into UI and playback. The embedded Rhino runtime provides a restricted JavaScript scope and bounded host bridge. The new `fetch(url, options)` / `request(url, options)` helpers accept `method`, `headers`, `body`, `timeoutMs` (500–20,000 ms), and `maxResponseBytes` and return `{status, url, headers, body}` directly. `fetchText(url, options)` returns response text and `fetchJson(url, options)` parses JSON; non-2xx status is returned rather than hidden. The legacy `httpRequest(url, method, headersJson, bodyText)` remains supported and returns a JSON string. All requests are HTTP(S), have redirect, response, request-body and header limits, and are synchronous; invoke them from an extension hook and keep request chains concise.

Other helpers include `select(html, css)`, `text(html, css)`, `attr(html, css, attribute)`, `attrs(html, css, attribute)`, `html(html, css)`, `jsonParse`, `jsonStringify`, `regexMatch`, `regexReplace`, `base64Encode`, `base64Decode`, `urlEncode`, `urlDecode` and `urlResolve`. CSS operations use Jsoup. Per-extension KV state and host-scoped cookies are isolated by extension and hostname; authorization/cookie headers are not forwarded across cross-host redirects.

Validation checks the metadata and required functions before installation. JS evaluation runs away from the main thread with instruction deadlines; failures are isolated per extension. Extension source files are stored under the app's private `filesDir/extensions/{id}.js` directory.

## Installing and managing extensions

Open **Settings → Extensions**. Set a Cloudflare Worker base URL or a complete extensions endpoint URL, then load its catalog. The screen displays the available extension description, version and source code when provided by the catalog or downloadable from its `downloadUrl`. Install and update both validate the JavaScript before committing it. A failed validation/update leaves the previously installed file intact.

A Worker endpoint may return either a JSON array or an object with an `extensions` array. An entry can look like this:

```json
{
  "id": "my-source",
  "title": "My Source",
  "description": "Extension description",
  "version": "1.0.0",
  "code": "var extension = { /* contract */ };",
  "downloadUrl": "https://example.workers.dev/extensions/my-source.js",
  "updatedAt": "2026-12-13T00:00:00Z"
}
```

`code` may be omitted if `downloadUrl` returns the JavaScript. Use **Import .js** to select a JavaScript file through Android's native document picker. Both import methods update an existing install when its validated `id` matches. The Home priority / হোম অগ্রাধিকার selector controls which enabled extension's rows appear first; it does not exclude other enabled extensions from Home. Search and Browse include all enabled extensions. Disabling or removing an extension removes its rows and sources.

Only install scripts from sources you trust: an extension can make HTTP(S) requests to hosts reachable by the app and process their responses. Movexa blocks Java class access from the JS scope and caps script execution, network time, request/response size, redirects, headers and storage. It does not grant scripts direct Android, filesystem or other-app APIs. A compatible extension still needs to return the documented media/stream JSON shapes so the native player can render and play its result.

### Third-party source notes

The MovieBox and Dramachi endpoint flows are adapted from [MovieBox-Tui](https://github.com/mesamirh/MovieBox-Tui) (revision `b93f4fc25f1beff202f46aa26c5f7900a4cac756`), which is dual-licensed under MIT or Apache-2.0; corresponding license texts are included in `licenses/`. MovieBox is an unofficial, reverse-engineered service interface, not an official or guaranteed API. The MovieBox extension uses the upstream request-signing scheme and a persistent, randomly generated Movexa device ID required by visitor login; it does not impersonate another app or send a spoofed `X-Forwarded-For`. Its visitor login and Home request were verified against the live endpoint on 2026-12-14, but future API changes or regional restrictions may still prevent access. The Live TV extension parses public community playlists from iptv-org. A public URL or API response does not by itself establish permission to access, record, download or redistribute a title or channel; users are responsible for complying with local law and upstream terms.

The player enters sensor landscape automatically and restores the previous orientation when closed. In-player controls include switching between returned sources, selecting available audio/subtitle languages, playback speed, fit/fill/zoom aspect ratio, seeking and picture-in-picture where supported.

## Build and tests

Requirements: JDK 17 and Android SDK 35.

```bash
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:testDebugUnitTest
```

The debug APK is at `androidApp/build/outputs/apk/debug/androidApp-debug.apk` (minSdk 24, targetSdk 35).

## Project layout

```text
androidApp/src/main/java/com/movexa/app/
  data/Models.kt               media, extension, grouped-search and stream models
  data/Store.kt                settings, JS files, default and private extension state
  data/Http.kt                 existing app HTTP client
  data/JsExtensionRuntime.kt   restricted Rhino runtime and host bridge
  data/JsExtensionProvider.kt  JS-to-MediaProvider adapter
  data/Providers.kt            legacy provider/parsing utilities (not active content sources)
  assets/moviebox-catalog.js  MovieBox catalog, categories, metadata and stream resolution
  assets/dramachi.js          Dramachi search, series metadata and episode/file resolution
  assets/movexa-live-tv.js    dedicated M3U Live TV playlists
  assets/movexa-core.js       legacy combined Archive/IPTV asset retained for migration matching
  assets/example-extension.js  starter demonstrating fetch, JSON parsing and stream mapping
  ui/JsExtensionsScreen.kt     Worker catalog, JS import, code view and Home-priority selector
  ui/BrowseScreens.kt          Browse categories and grouped extension search
  ui/PlayerScreen.kt           landscape Media3 playback, source/audio/subtitle selection
```
