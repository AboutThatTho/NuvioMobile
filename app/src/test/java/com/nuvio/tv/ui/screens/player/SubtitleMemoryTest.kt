package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.SubtitleStyleSettings
import com.nuvio.tv.data.local.TrackPreferenceDataStore
import com.nuvio.tv.youtube.YouTubeProgress
import com.nuvio.tv.youtube.YouTubeSettings
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Subtitles turned on or off in a movie or show start the same way in the next one (Discord, Dec 30). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SubtitleMemoryTest {
    private val store = mockk<TrackPreferenceDataStore>(relaxed = true)
    private var stored: String? = null

    private fun player(id: String = "tt0111161", audio: String = "en", preferred: String = "en", forced: Boolean = true): PlayerRuntimeController {
        val ui = MutableStateFlow(
            PlayerUiState(
                subtitleStyle = SubtitleStyleSettings(preferredLanguage = preferred, useForcedSubtitles = forced),
                audioTracks = listOf(TrackInfo(index = 0, name = audio, language = audio, isSelected = true)),
                selectedAudioTrackIndex = 0
            )
        )
        return mockk<PlayerRuntimeController>(relaxed = true).also {
            every { it.contentId } returns id
            every { it.context } returns RuntimeEnvironment.getApplication()
            every { it.scope } returns CoroutineScope(Dispatchers.Unconfined)
            every { it._uiState } returns ui
            every { it.trackPreferenceDataStore } returns store
            every { it.storedSubtitleMemory } answers { stored }
            every { it.storedSubtitleMemory = any() } answers { stored = firstArg() }
        }
    }

    @Test fun `off stays off for the next movie`() {
        player(audio = "ko").rememberSubtitlesOff()
        assertEquals(false, player(id = "tt2", audio = "ko").subtitleMemory()?.on)
        coVerify(exactly = 1) { store.saveLastSubtitles("off||en|true") }
    }

    @Test fun `on stays on for the next movie, in the language picked`() {
        player().rememberSubtitlesOn("en", forced = false)
        assertEquals(SubtitleMemory(true, "en"), player(id = "tt2").subtitleMemory())
        player().rememberSubtitlesOn("es", forced = false)
        assertEquals(listOf("es", "en"), player(id = "tt2").startSubtitleTargets())
        assertEquals("es", player(id = "tt2").startSubtitleLanguage("en"))
    }

    @Test fun `on works with subtitles off in the settings`() {
        player(preferred = "none").rememberSubtitlesOn("en", forced = false)
        assertEquals(listOf("en"), player(id = "tt2", preferred = "none").startSubtitleTargets())
        player(preferred = "none").rememberSubtitlesOff()
        assertNull("the settings say the same", stored)
    }

    @Test fun `subtitles the settings show anyway leave them deciding`() {
        player(audio = "ko").rememberSubtitlesOff()
        player(audio = "ko").rememberSubtitlesOn("en", forced = false)
        assertNull(stored)
    }

    @Test fun `changed settings start afresh`() {
        player().rememberSubtitlesOff()
        assertNull(player(preferred = "de").subtitleMemory())
        assertNull(player(forced = false).subtitleMemory())
    }

    @Test fun `nuTube and the movies keep their own`() {
        val video = YouTubeProgress.ID_PREFIX + "abcdefghijk"
        player(id = video).rememberSubtitlesOff()
        assertNull(stored)
        assertFalse(YouTubeSettings.autoSubtitles(RuntimeEnvironment.getApplication()))
        player(id = video).rememberSubtitlesOn("en", forced = false)
        player().rememberSubtitlesOff()
        assertTrue(YouTubeSettings.autoSubtitles(RuntimeEnvironment.getApplication()))
        assertNull(player(id = video).subtitleMemory())
    }
}
