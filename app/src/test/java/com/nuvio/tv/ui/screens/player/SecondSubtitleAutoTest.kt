package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.TrackPreferenceDataStore
import com.nuvio.tv.domain.model.Subtitle
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Show Automatically turns the second subtitle on, and never again once the viewer turned it off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class SecondSubtitleAutoTest {
    private val ui = MutableStateFlow(PlayerUiState())
    private val saved = mutableSetOf<String>()

    @Before
    fun noDownloads() {
        mockkStatic("com.nuvio.tv.ui.screens.player.PlayerRuntimeControllerSubtitleTimingKt")
        coEvery { any<PlayerRuntimeController>().downloadSubtitleBody(any(), any(), any()) } coAnswers { awaitCancellation() }
    }

    @After
    fun restore() = unmockkStatic("com.nuvio.tv.ui.screens.player.PlayerRuntimeControllerSubtitleTimingKt")

    private fun subtitles(source: String) = listOf("en", "es").map {
        Subtitle(id = "$source-$it", url = "https://subs/$source/$it.srt", lang = it, addonName = "Subs", addonLogo = null)
    }

    private fun TestScope.player(): PlayerRuntimeController {
        val store = mockk<TrackPreferenceDataStore> {
            coEvery { saveSecondSubtitleOff(any(), any()) } answers {
                if (secondArg()) saved += firstArg<String>() else saved -= firstArg<String>()
            }
            coEvery { loadSecondSubtitleOff(any()) } answers { firstArg<String>() in saved }
        }
        val settings = mockk<PlayerSettingsDataStore> {
            every { playerSettings } returns flowOf(PlayerSettings(secondSubtitleAutoLanguage = "es"))
        }
        val player = mockk<PlayerRuntimeController>(relaxed = true)
        var off: Boolean? = null
        var tried: Int? = null
        every { player.scope } returns backgroundScope
        every { player._uiState } returns ui
        every { player.contentId } returns "tt1"
        every { player.trackPreferenceDataStore } returns store
        every { player.playerSettingsDataStore } returns settings
        every { player.currentInternalPlayerEngine } returns InternalPlayerEngine.EXOPLAYER
        every { player.secondSubtitleOff } answers { off }
        every { player.secondSubtitleOff = any() } answers { off = firstArg() }
        every { player.secondAutoTriedFor } answers { tried }
        every { player.secondAutoTriedFor = any() } answers { tried = firstArg() }
        every { player.secondSubtitleViewRef } returns null
        return player.apply { watchSecondSubtitleAuto() }
    }

    /** A video's subtitles arriving, as on opening it, on the next episode and after changing the source. */
    private fun TestScope.load(source: String) {
        ui.update { it.copy(addonSubtitles = subtitles(source), secondAddonSubtitle = null) }
        settle()
    }

    private fun TestScope.settle() {
        runCurrent()
        advanceTimeBy(2_000)
        runCurrent()
    }

    private val second get() = ui.value.secondAddonSubtitle?.id

    @Test
    fun `it turns on by itself for each video`() = runTest {
        player()
        load("one")
        assertEquals("one-es", second)
        load("two")
        assertEquals("two-es", second)
    }

    @Test
    fun `turned off it stays off for the next episode or source`() = runTest {
        val player = player()
        load("one")
        player.onSecondSubtitleEvent(SecondSubtitleEvent.Select(null))
        settle()
        assertNull(second)
        load("two")
        assertNull(second)
    }

    @Test
    fun `turned off it stays off when the main subtitle changes`() = runTest {
        val player = player()
        ui.update { it.copy(addonSubtitles = subtitles("one")) }
        player.onSecondSubtitleEvent(SecondSubtitleEvent.Select(subtitles("one").last())) // before Show Automatically did
        settle()
        assertEquals("one-es", second)
        player.onSecondSubtitleEvent(SecondSubtitleEvent.Select(null))
        ui.update { it.copy(selectedAddonSubtitle = subtitles("one").first()) }
        settle()
        assertNull(second)
    }

    @Test
    fun `turned off it stays off when the title is opened again`() = runTest {
        val first = player()
        load("one")
        first.onSecondSubtitleEvent(SecondSubtitleEvent.Select(null))
        settle()
        ui.value = PlayerUiState()
        player()
        load("two")
        assertNull(second)
    }

    @Test
    fun `picking one again lets it turn on again`() = runTest {
        val player = player()
        load("one")
        player.onSecondSubtitleEvent(SecondSubtitleEvent.Select(null))
        player.onSecondSubtitleEvent(SecondSubtitleEvent.Select(subtitles("one").last()))
        settle()
        val store = player.trackPreferenceDataStore // read outside coVerify, or MockK expects this call too
        coVerify { store.saveSecondSubtitleOff("tt1", false) }
        load("two")
        assertEquals("two-es", second)
    }
}
