package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.ui.screens.player.PlayerRuntimeController.RememberedTrackSelection
import org.junit.Assert.assertEquals
import org.junit.Test

/** A saved audio track is found again when only its format in the name is another. */
class SavedAudioTrackFormatTest {
    private fun track(index: Int, name: String, language: String? = "en") = TrackInfo(index = index, name = name, language = language, trackId = "${index + 1}")
    private fun find(saved: String, id: String?, vararg names: String) =
        sameNameOtherFormatIndex(names.mapIndexed { i, name -> track(i, name) }, RememberedTrackSelection("en", saved, id))

    @Test fun `a choice from before Atmos was shown`() =
        assertEquals(1, find("Main (E-AC-3 5.1)", null, "Commentary (E-AC-3 2.0)", "Main (E-AC-3 · Dolby Atmos 5.1)"))

    @Test fun `an episode without Atmos after one with it`() =
        assertEquals(1, find("Main (E-AC-3 · Dolby Atmos 5.1)", null, "Commentary (E-AC-3 2.0)", "Main (E-AC-3 5.1)"))

    @Test fun `a DTS type that is known now`() =
        assertEquals(0, find("Main (DTS-HD 7.1)", null, "Main (DTS-HD MA 7.1)", "Other (DTS 5.1)"))

    @Test fun `of two with one name, the one with the same id`() =
        assertEquals(1, find("English (E-AC-3 5.1)", "2", "English (E-AC-3 · Dolby Atmos 5.1)", "English (E-AC-3 · Dolby Atmos 5.1)"))

    @Test fun `another language or name is not it`() {
        assertEquals(-1, find("Main (E-AC-3 5.1)", "1", "Commentary (E-AC-3 5.1)"))
        val french = listOf(track(0, "Main (TrueHD · Dolby Atmos 7.1)", "fr"))
        assertEquals(-1, sameNameOtherFormatIndex(french, RememberedTrackSelection("en", "Main (TrueHD 7.1)")))
    }

    @Test fun `subtitles are left alone`() =
        assertEquals(-1, find("English (SDH)", null, "English", "English (Forced)"))
}
