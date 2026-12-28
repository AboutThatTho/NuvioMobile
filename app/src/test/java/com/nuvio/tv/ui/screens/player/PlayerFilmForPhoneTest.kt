package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.SubtitleStyleSettings
import com.nuvio.tv.domain.model.MetaCastMember
import com.nuvio.tv.domain.model.Subtitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What a phone is told about the film on the TV ([PlayerFilmForPhone]). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlayerFilmForPhoneTest {
    private val phone = PlayerFilmForPhone(RuntimeEnvironment.getApplication())
    private val ui = PlayerUiState(
        castMembers = listOf(MetaCastMember("Jane Doe", "Director"), MetaCastMember("Alex Roe", "Sam", "p", 7)),
        chapters = listOf(PlayerChapter(0, null), PlayerChapter(60_000, "The Heist")),
        audioTracks = listOf(TrackInfo(0, "Main", "en", codec = "AAC"), TrackInfo(1, "Dub", "de")), selectedAudioTrackIndex = 1,
        subtitleTracks = listOf(TrackInfo(0, "Full", "de"), TrackInfo(1, "SDH", "en")), selectedSubtitleTrackIndex = 1,
        addonSubtitles = listOf(Subtitle("s1", "http://x/s1.srt", "en", "Subs", null)),
        subtitleStyle = SubtitleStyleSettings(preferredLanguage = "en")
    )

    @Test fun `it has the cast, chapters, sound and subtitles, the chosen ones marked`() {
        val film = phone.of(ui)!!
        assertEquals(listOf("Alex Roe" to 7), film.cast.map { it.name to it.id })
        assertEquals(listOf("Chapter 1" to 0L, "The Heist" to 60_000L), film.chapters.map { it.title to it.startMs })
        assertEquals(listOf("Main" to false, "Dub" to true), film.audio.map { it.name to it.on })
        assertEquals(listOf("off", "internal:1", "addon:Subs:s1:http://x/s1.srt", "internal:0"), film.subtitles.map { it.id })
        assertEquals("internal:1", film.subtitles.single { it.on }.id)
        assertSame(film, phone.of(ui.copy(isPlaying = !ui.isPlaying))) // Nothing in it changed
        assertEquals("off", phone.of(ui.copy(selectedSubtitleTrackIndex = -1))!!.subtitles.single { it.on }.id)
    }

    @Test fun `one sound and nothing else is nothing to show`() = assertNull(phone.of(PlayerUiState(audioTracks = listOf(TrackInfo(0, "Main", "en")))))
}
