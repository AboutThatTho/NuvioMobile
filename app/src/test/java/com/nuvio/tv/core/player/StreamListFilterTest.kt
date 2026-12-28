package com.nuvio.tv.core.player

import com.nuvio.tv.data.local.StreamListSort
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Filter & Sort of the source list. */
class StreamListFilterTest {
    private val filter = StreamListFilter()

    private fun source(name: String, gb: Double? = null) = Stream(
        name = name, title = null, description = null, url = "http://x/${name.hashCode()}", ytId = null, infoHash = null, fileIdx = null,
        externalUrl = null, addonName = "All", addonLogo = null,
        behaviorHints = gb?.let {
            StreamBehaviorHints(notWebReady = null, bingeGroup = null, countryWhitelist = null, proxyHeaders = null, videoSize = (it * 1_000_000_000).toLong())
        }
    )

    private val remux = source("Movie.2020.2160p.BluRay.REMUX.HEVC.DV.HDR.TrueHD.Atmos-GRP", 60.0)
    private val web4k = source("Movie.2020.Extended.2160p.WEB-DL.HDR.HEVC-GRP", 18.0)
    private val web1080 = source("Movie.2020.Director's.Cut.1080p.WEB-DL.x264-GRP", 6.0)
    private val unsized = source("Movie 2020 1080p BluRay x265 Upscaled")
    private val all = listOf(web1080, unsized, remux, web4k)

    private fun shown(choice: StreamListChoice) = filter.apply(all, choice)
    private fun tags(vararg tags: StreamTag) = StreamListChoice(tags = tags.toSet())
    private fun words(vararg words: String) = StreamListChoice(words = words.toSet())

    @Test fun `no choice leaves the list as it came`() = assertEquals(all, shown(StreamListChoice()))

    @Test fun `by size, sources without one last both ways`() {
        assertEquals(listOf(remux, web4k, web1080, unsized), shown(StreamListChoice(StreamListSort.LARGEST_FIRST)))
        assertEquals(listOf(web1080, web4k, remux, unsized), shown(StreamListChoice(StreamListSort.SMALLEST_FIRST)))
    }

    @Test fun `filters of one kind add up, of different kinds narrow down`() {
        assertEquals(listOf(remux, web4k), shown(tags(StreamTag.UHD)))
        assertEquals(all, shown(tags(StreamTag.UHD, StreamTag.FHD)))
        assertEquals(listOf(remux), shown(tags(StreamTag.UHD, StreamTag.REMUX)))
        assertEquals(listOf(remux), shown(tags(StreamTag.DOLBY_VISION)))
    }

    @Test fun `not marked as HDR counts as SDR`() = assertEquals(listOf(web1080, unsized), shown(tags(StreamTag.SDR)))

    @Test fun `keywords ignore dots, case and apostrophes, and match from a word's start`() {
        assertEquals(listOf(web1080), shown(words("directors cut")))
        assertEquals(listOf(web1080), shown(words("Director’s Cut")))
        assertEquals(listOf(web4k), shown(words("EXTEND")))
        assertEquals(emptyList<Stream>(), shown(words("tended")))
        assertEquals(listOf(unsized, web4k), shown(words("extended", "upscaled")))
        assertEquals(listOf(web4k), shown(StreamListChoice(tags = setOf(StreamTag.UHD), words = setOf("extended", "upscaled"))))
    }

    @Test fun `counts say what each filter would list beside the others`() {
        val tally = filter.tally(all, tags(StreamTag.UHD), listOf("extended", "nothing"))
        assertEquals(4, tally.all)
        assertEquals(2, tally.shown)
        assertEquals(2, tally.tags[StreamTag.FHD]) // The same kind: what picking it as well would add
        assertEquals(1, tally.tags[StreamTag.REMUX])
        assertEquals(0, tally.tags[StreamTag.SDR])
        assertNull("No source has it", tally.tags[StreamTag.AV1])
        assertEquals(mapOf("extended" to 1, "nothing" to 0), tally.words)
    }

    @Test fun `a filter that is on stays listed when its sources are gone`() =
        assertTrue(StreamTag.AV1 in filter.tally(all, tags(StreamTag.AV1), emptyList()).tags)

    @Test fun `what is kept as a keyword`() {
        assertEquals("Extended Cut", StreamListFilter.wordOf("  Extended \n Cut "))
        assertNull(StreamListFilter.wordOf(" - "))
        assertEquals(StreamListFilter.LONGEST_WORD, StreamListFilter.wordOf("a".repeat(90))?.length)
    }
}
