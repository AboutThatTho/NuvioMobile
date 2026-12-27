package com.nuvio.tv.livetv.lists

import com.nuvio.tv.domain.model.Stream
import org.junit.Assert.assertEquals
import org.junit.Test

class ListChannelAudioTest {
    private fun places(title: String, wanted: List<String>, vararg names: String) =
        ListChannelAudio.places(names.map(::source), title, wanted).toList()

    private fun source(name: String) = Stream(name, null, null, "https://x/$name", null, null, null, null, null, "Add-on", null)

    @Test
    fun `an anime's dub comes first, then what says nothing, then subtitled only`() {
        assertEquals(
            listOf(2, 0, 0, 1, 2, 2),
            places(
                "Show · S1E1 Pilot", listOf("eng"),
                "[SubsPlease] Show - 01 (1080p)", "Show S01E01 1080p Dual-Audio", "Show S01E01 English Dub", "Show S01E01 1080p WEB",
                "Show S01E01 [JPN] [Eng Subs]", "Show.S01E01.Subbed",
            ),
        )
    }

    @Test
    fun `an ordinary English film needn't say it is English`() {
        assertEquals(
            listOf(0, 0, 2, 0, 2),
            places("Film", listOf("eng"), "Film.2020.1080p.WEB-DL", "Film 2020 English 480p", "Film.2020.TRUEFRENCH", "Film 2020 MULTi 1080p", "Film 2020 VOSTFR"),
        )
    }

    @Test
    fun `a Hindi dual audio release doesn't push the plain ones down`() {
        assertEquals(listOf(0, 2), places("Film", listOf("en"), "Film.2020.1080p", "Film 2020 Dual Audio Hindi"))
    }

    @Test
    fun `a language in the title is not the sound`() {
        assertEquals(listOf(0, 2), places("The French Dispatch", listOf("en"), "The.French.Dispatch.2021.1080p", "The French Dispatch 2021 French"))
    }

    @Test
    fun `another language wants to be named, by word or flag`() {
        assertEquals(listOf(1, 0, 0, 2), places("Film", listOf("fra"), "Film 1080p", "Film French", "Film 🇫🇷", "Film English"))
    }

    @Test
    fun `without a preference, and for the original with subtitles, nothing is held back`() {
        assertEquals(listOf(0, 0), places("Show", emptyList(), "Show Subbed", "Show Dub"))
        assertEquals(listOf(0, 2), places("Show", listOf("jpn"), "Show Subbed", "Show English Dub"))
    }
}
