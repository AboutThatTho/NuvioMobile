package com.nuvio.tv.core.player

import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.data.local.StreamListSort
import com.nuvio.tv.domain.model.DebridStreamAudioTag
import com.nuvio.tv.domain.model.DebridStreamEncode
import com.nuvio.tv.domain.model.DebridStreamQuality
import com.nuvio.tv.domain.model.DebridStreamResolution
import com.nuvio.tv.domain.model.DebridStreamVisualTag
import com.nuvio.tv.domain.model.Stream
import java.util.concurrent.ConcurrentHashMap

/** The parts of the Filter & Sort menu. */
enum class StreamTagGroup { RESOLUTION, SOURCE, HDR, AUDIO, CODEC }

/** What a source can be filtered by, read from its name. */
enum class StreamTag(val group: StreamTagGroup, val label: String) {
    UHD(StreamTagGroup.RESOLUTION, "4K"),
    FHD(StreamTagGroup.RESOLUTION, "1080p"),
    HD(StreamTagGroup.RESOLUTION, "720p"),
    REMUX(StreamTagGroup.SOURCE, "Remux"),
    BLURAY(StreamTagGroup.SOURCE, "Blu-ray"),
    WEB(StreamTagGroup.SOURCE, "WEB"),
    DOLBY_VISION(StreamTagGroup.HDR, "Dolby Vision"),
    HDR(StreamTagGroup.HDR, "HDR"),

    /** Marked SDR, or not marked as HDR: most sources don't say so. */
    SDR(StreamTagGroup.HDR, "SDR"),
    ATMOS(StreamTagGroup.AUDIO, "Atmos"),
    TRUEHD(StreamTagGroup.AUDIO, "TrueHD"),
    DTS(StreamTagGroup.AUDIO, "DTS"),
    HEVC(StreamTagGroup.CODEC, "HEVC"),
    AV1(StreamTagGroup.CODEC, "AV1"),
    AVC(StreamTagGroup.CODEC, "H.264")
}

/** How the source list is shown: its order (a saved setting) and the filters that are on (for this title only). */
data class StreamListChoice(
    val sort: StreamListSort = StreamListSort.SOURCE_ORDER,
    val tags: Set<StreamTag> = emptySet(),
    val words: Set<String> = emptySet()
) {
    val filters: Int get() = tags.size + words.size
    val filtering: Boolean get() = filters > 0
    fun cleared() = copy(tags = emptySet(), words = emptySet())
    fun toggled(tag: StreamTag) = copy(tags = if (tag in tags) tags - tag else tags + tag)
    fun toggled(word: String) = copy(words = if (word in words) words - word else words + word)
}

/** How many sources there are, and how many each filter would list beside the ones that are on. */
data class StreamListTally(val all: Int, val shown: Int, val tags: Map<StreamTag, Int>, val words: Map<String, Int>)

/**
 * Filters the source list, and sorts it by size. Two filters of one kind (4K, 1080p) list either; filters of
 * different kinds (4K, Remux) list what has both. Only what is on screen changes: auto-play looks at every source.
 */
class StreamListFilter {
    private class Key(stream: Stream) {
        private val parts = listOf(
            stream.name, stream.title, stream.description, stream.quality, stream.url, stream.infoHash, stream.fileIdx,
            stream.behaviorHints?.filename, stream.behaviorHints?.videoSize, stream.clientResolve
        )
        private val hash = parts.hashCode()
        override fun hashCode() = hash
        override fun equals(other: Any?) = other is Key && other.hash == hash && other.parts == parts
    }

    /** What is known of one source, worked out when first asked for. */
    private class Traits(stream: Stream) {
        private val facts by lazy { DirectDebridStreamFilter.factsFor(stream, QualityRules.DEFAULT) }
        val size: Long? by lazy { com.nuvio.tv.core.debrid.StreamTextSizeParser.effectiveSizeBytes(stream)?.takeIf { it > 0 } }
        val tags: Set<StreamTag> by lazy { tagsOf(facts) }
        val text: String by lazy {
            simple(DirectDebridStreamFilter.textOf(stream) + " " + stream.behaviorHints?.filename.orEmpty())
        }
    }

    private val known = ConcurrentHashMap<Key, Traits>()
    private fun traits(stream: Stream): Traits = known.getOrPut(Key(stream)) { Traits(stream) }

    fun apply(streams: List<Stream>, choice: StreamListChoice): List<Stream> {
        val kept = if (!choice.filtering) streams else {
            val test = Test(choice)
            streams.filter { test.passes(traits(it)) }
        }
        return when (choice.sort) {
            StreamListSort.LARGEST_FIRST -> kept.sortedByDescending { traits(it).size ?: -1L }
            StreamListSort.SMALLEST_FIRST -> kept.sortedBy { traits(it).size ?: Long.MAX_VALUE }
            else -> kept
        }
    }

    /** Only filters that some source has are listed; [words] always are. */
    fun tally(streams: List<Stream>, choice: StreamListChoice, words: Collection<String>): StreamListTally {
        val all = streams.map(::traits)
        val test = Test(choice)
        val tags = StreamTag.entries.filter { tag -> tag in choice.tags || all.any { tag in it.tags } }
            .associateWith { tag -> all.count { tag in it.tags && test.passes(it, except = tag.group) } }
        val byWord = words.associateWith { word ->
            val wanted = terms(word)
            all.count { hasTerms(it.text, wanted) && test.passes(it, exceptWords = true) }
        }
        return StreamListTally(all.size, all.count { test.passes(it) }, tags, byWord)
    }

    private class Test(choice: StreamListChoice) {
        private val groups = choice.tags.groupBy { it.group }
        private val words = choice.words.map(::terms)

        fun passes(traits: Traits, except: StreamTagGroup? = null, exceptWords: Boolean = false): Boolean =
            groups.all { (group, tags) -> group == except || tags.any { it in traits.tags } } &&
                (exceptWords || words.isEmpty() || words.any { hasTerms(traits.text, it) })
    }

    companion object {
        const val MOST_WORDS = 20
        const val LONGEST_WORD = 40

        private fun tagsOf(facts: DirectDebridStreamFilter.StreamFacts): Set<StreamTag> = buildSet {
            when (facts.resolution) {
                DebridStreamResolution.P2160 -> add(StreamTag.UHD)
                DebridStreamResolution.P1080 -> add(StreamTag.FHD)
                DebridStreamResolution.P720 -> add(StreamTag.HD)
                else -> Unit
            }
            when (facts.quality) {
                DebridStreamQuality.BLURAY_REMUX -> add(StreamTag.REMUX)
                DebridStreamQuality.BLURAY -> add(StreamTag.BLURAY)
                DebridStreamQuality.WEB_DL, DebridStreamQuality.WEBRIP -> add(StreamTag.WEB)
                else -> Unit
            }
            val visual = facts.visualTags
            if (DebridStreamVisualTag.DV in visual) add(StreamTag.DOLBY_VISION)
            val hdr = visual.any {
                it == DebridStreamVisualTag.HDR || it == DebridStreamVisualTag.HDR10 ||
                    it == DebridStreamVisualTag.HDR10_PLUS || it == DebridStreamVisualTag.HLG
            }
            if (hdr) add(StreamTag.HDR)
            if (!hdr && DebridStreamVisualTag.DV !in visual) add(StreamTag.SDR)
            val audio = facts.audioTags
            if (DebridStreamAudioTag.ATMOS in audio) add(StreamTag.ATMOS)
            if (DebridStreamAudioTag.TRUEHD in audio) add(StreamTag.TRUEHD)
            if (audio.any { it.name.startsWith("DTS") }) add(StreamTag.DTS)
            when (facts.encode) {
                DebridStreamEncode.HEVC -> add(StreamTag.HEVC)
                DebridStreamEncode.AV1 -> add(StreamTag.AV1)
                DebridStreamEncode.AVC -> add(StreamTag.AVC)
                else -> Unit
            }
        }

        /** "Director's.Cut" and "directors cut" are the same. A space in front, so a word is found by its beginning. */
        private fun simple(text: String): String = buildString {
            append(' ')
            for (c in text) when {
                c.isLetterOrDigit() || Character.getType(c) == Character.NON_SPACING_MARK.toInt() ||
                    Character.getType(c) == Character.COMBINING_SPACING_MARK.toInt() -> append(c.lowercaseChar())
                c == '\'' || c == '’' -> Unit
                last() != ' ' -> append(' ')
            }
        }

        private fun terms(word: String): List<String> = simple(word).split(' ').filter { it.isNotEmpty() }

        private fun hasTerms(text: String, terms: List<String>): Boolean = terms.isNotEmpty() && terms.all { " $it" in text }

        /** A keyword as it is kept, or null when there is nothing to look for in it. */
        fun wordOf(typed: String): String? =
            typed.replace(Regex("\\s+"), " ").trim().take(LONGEST_WORD).trim().takeIf { terms(it).isNotEmpty() }
    }
}
