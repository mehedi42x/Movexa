# Third-party notices

## MovieBox-Tui

The MovieBox catalog and Dramachi extensions adapt provider endpoint flows, response mapping, and the MovieBox request-signing scheme from **MovieBox-Tui** by MovieBox Contributors. Source repository: <https://github.com/mesamirh/MovieBox-Tui>. Revision reviewed: `b93f4fc25f1beff202f46aa26c5f7900a4cac756` (2026-11-27).

The upstream project is dual-licensed under **MIT OR Apache-2.0**. Full license texts are provided in `licenses/MovieBox-Tui-LICENSE-MIT.txt` and `licenses/MovieBox-Tui-LICENSE-APACHE.txt`. Movexa's JavaScript files are ports/adaptations, not byte-for-byte copies; modifications include a single-file Rhino-compatible implementation, integration with Movexa's request bridge and return contract, independent Movie/Series/genre row mapping, and extension-scoped session storage. For visitor login, Movexa uses a persistent app-generated device ID in `X-Client-Info`; it omits the upstream scraper's `X-Forwarded-For` IP spoofing and does not impersonate the upstream app/build. Visitor login and the Home request succeeded against the live endpoint on 2026-12-14 after correcting the signing secret to match the upstream source.

These notices do not imply endorsement by MovieBox-Tui contributors, MovieBox, Dramachi, or their operators. The MovieBox interface is unofficial and reverse-engineered; its availability, terms, and authorization status are determined by the upstream service. The user must independently ensure lawful and permitted use.

## iptv-org playlists

The Live TV extension retrieves community-maintained M3U playlist data from <https://github.com/iptv-org/iptv> at runtime. Movexa does not bundle or curate the channel streams. Channel availability, regional restrictions, and permissions are controlled by the playlist maintainers and stream operators. A public playlist entry is not a grant of rights to access, record, download, or redistribute a channel.
