package com.nuvio.tv.core.deeplink

import java.net.URLDecoder

/** YouTube's own addresses, opened from another app: they open in nuTube. The manifest lists the same ones. */
internal object YouTubeWebLink {
    private val HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com")
    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    private val LIST_ID = Regex("[A-Za-z0-9_-]{2,}")

    /** The `nuvio://nutube` link for [url], or null when it isn't a YouTube address that nuTube can open. */
    fun toAreaLink(url: String): String? {
        val link = url.trim().substringBefore('#')
        val scheme = link.substringBefore(':').lowercase()
        val rest = link.substringAfter(':', "").removePrefix("//")
        if (scheme == "vnd.youtube") return video(rest.substringBefore('?').substringBefore('&').substringAfterLast('/'))
        if (scheme != "https" && scheme != "http") return null
        val address = rest.substringBefore('?')
        val parts = address.split('/').filter { it.isNotEmpty() }
        val query = rest.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        val host = parts.firstOrNull()?.lowercase()
        if (host == "youtu.be") return video(parts.getOrNull(1))
        if (host !in HOSTS) return null
        return when (parts.getOrNull(1)?.lowercase()) {
            "watch" -> video(query["v"]) ?: list(query["list"])
            "shorts", "live", "embed" -> video(parts.getOrNull(2))
            "playlist" -> list(query["list"])
            "channel" -> parts.getOrNull(2)?.takeIf { it.startsWith("UC") && LIST_ID.matches(it) }?.let { "nuvio://nutube/channel/$it" }
            // Still encoded, as our own link wants it
            "results" -> query["search_query"]?.takeIf { decoded(it).isNotBlank() }?.let { "nuvio://nutube/search?q=$it" }
            else -> null
        }
    }

    private fun video(id: String?) = id?.takeIf(VIDEO_ID::matches)?.let { "nuvio://nutube/video/$it" }
    private fun list(id: String?) = id?.takeIf(LIST_ID::matches)?.let { "nuvio://nutube/playlist/$it" }
    private fun decoded(value: String) = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault("")
}
