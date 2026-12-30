package com.nuvio.tv.mediaextras

import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.music.InAppMusic
import com.nuvio.tv.music.MusicPlayerStore
import com.nuvio.tv.youtube.NuTubeBackground
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What goes on sounding once Nuvio is off the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MusicPlaysOnTest {
    private val music = MutableStateFlow(MusicPlayerStore.State(isPlaying = true))

    @Before fun set() {
        mockkObject(InAppMusic, NuTubeBackground)
        every { InAppMusic.state } returns music
        MobileMode.phoneDevice = true
    }

    @After fun reset() { MobileMode.phoneDevice = false; unmockkAll() }

    @Test fun `a phone's music, also between two songs, but not a TV's or a paused one`() {
        assertTrue(musicPlaysOn())
        music.value = MusicPlayerStore.State(isBuffering = true)
        assertTrue(musicPlaysOn())
        MobileMode.phoneDevice = false
        assertFalse(musicPlaysOn())
        MobileMode.phoneDevice = true
        music.value = MusicPlayerStore.State()
        assertFalse(musicPlaysOn())
    }

    @Test fun `a nuTube video's background sound, but not one in the small window`() {
        every { NuTubeBackground.isCarrying } returns true
        every { NuTubeBackground.inWindow } returns false
        assertTrue(musicPlaysOn())
        every { NuTubeBackground.inWindow } returns true
        assertFalse(musicPlaysOn())
        assertTrue("only the screen went off", musicPlaysOn(screenOff = true))
    }
}
