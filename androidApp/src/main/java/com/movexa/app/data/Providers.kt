package com.movexa.app.data

/**
 * Shared playlist parsing helpers for user-installed extensions.
 * No built-in media providers or bundled sources are included in this empty app.
 */
fun parseM3u(text: String, providerId: String, providerName: String): List<MediaItem> {
    val items = mutableListOf<MediaItem>()
    var pendingName: String? = null
    var pendingLogo: String? = null
    var pendingGroup: String? = null
    val attrRegex = Regex("""([\w-]+)="([^"]*)"""")

    for (rawLine in text.lineSequence()) {
        val line = rawLine.trim()
        when {
            line.startsWith("#EXTINF") -> {
                val attrs = attrRegex.findAll(line).associate { it.groupValues[1] to it.groupValues[2] }
                pendingName = line.substringAfterLast(",").trim().ifBlank { null }
                pendingLogo = attrs["tvg-logo"]?.ifBlank { null }
                pendingGroup = attrs["group-title"]?.ifBlank { null }
            }
            line.isNotBlank() && !line.startsWith("#") -> {
                val name = pendingName
                if (name != null) {
                    items.add(
                        MediaItem(
                            id = "${name.hashCode()}-${line.hashCode()}",
                            providerId = providerId,
                            providerName = providerName,
                            title = name,
                            posterUrl = pendingLogo,
                            backdropUrl = pendingLogo,
                            kind = MediaKind.LIVE,
                            liveUrl = line,
                            group = pendingGroup,
                        )
                    )
                }
                pendingName = null
                pendingLogo = null
                pendingGroup = null
            }
        }
    }
    return items.distinctBy { it.liveUrl }
}
