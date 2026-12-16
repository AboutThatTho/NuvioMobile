package com.nuvio.app.features.thor

import com.nuvio.app.features.streams.StreamItem

/**
 * Remembers which source you picked for each show (add-on, quality, release group), so the next episode's
 * links can point it out ("Your usual") and float it to the top. Works whether or not auto-play is on.
 */
object ShowSources {
    data class Pick(val addon: String, val quality: String?, val group: String?, val bingeGroup: String?)

    private const val PREFIX = "show_source_"
    private val QUALITY = Regex("""\b(2160p|4k|uhd|1440p|1080p|720p|576p|480p)\b""", RegexOption.IGNORE_CASE)
    private val GROUP = Regex("""-([A-Za-z0-9]{2,12})(?:\.[a-z0-9]{2,4})?$""")

    private fun key(showId: String) = PREFIX + showId.fold(0L) { acc, c -> acc * 31 + c.code }.toULong()

    private fun text(s: StreamItem) = listOfNotNull(s.name, s.title, s.description, s.behaviorHints.filename).joinToString(" ")

    fun qualityOf(s: StreamItem): String? = QUALITY.find(text(s))?.value?.lowercase()?.let { if (it == "4k" || it == "uhd") "2160p" else it }

    private fun groupOf(s: StreamItem): String? =
        (s.behaviorHints.filename ?: s.title?.lineSequence()?.firstOrNull())?.trim()?.let { GROUP.find(it)?.groupValues?.get(1)?.lowercase() }

    fun remember(showId: String?, stream: StreamItem) {
        if (showId.isNullOrBlank()) return
        val value = listOf(stream.addonName, qualityOf(stream).orEmpty(), groupOf(stream).orEmpty(), stream.behaviorHints.bingeGroup.orEmpty())
            .joinToString("\u001f")
        ThorStore.put(key(showId), value)
    }

    fun pick(showId: String?): Pick? {
        if (showId.isNullOrBlank()) return null
        val parts = ThorStore.get(key(showId))?.split("\u001f") ?: return null
        if (parts.isEmpty() || parts[0].isBlank()) return null
        return Pick(parts[0], parts.getOrNull(1)?.ifBlank { null }, parts.getOrNull(2)?.ifBlank { null }, parts.getOrNull(3)?.ifBlank { null })
    }

    /** How well [stream] matches your usual: 0 none, higher is closer. */
    fun score(pick: Pick?, stream: StreamItem): Int {
        if (pick == null || stream.addonName != pick.addon) return 0
        if (pick.bingeGroup != null && stream.behaviorHints.bingeGroup == pick.bingeGroup) return 4
        var score = 1
        if (pick.quality != null && qualityOf(stream) == pick.quality) score++
        if (pick.group != null && groupOf(stream) == pick.group) score++
        return if (pick.quality == null || qualityOf(stream) == pick.quality) score else 0
    }

    /** Your usual first (best match on top), everything else in its own order. */
    fun <T> floatToTop(pick: Pick?, items: List<T>, stream: (T) -> StreamItem): List<T> {
        if (pick == null) return items
        val best = items.maxOfOrNull { score(pick, stream(it)) } ?: 0
        if (best < 2) return items
        val (usual, rest) = items.partition { score(pick, stream(it)) == best }
        return usual + rest
    }
}
