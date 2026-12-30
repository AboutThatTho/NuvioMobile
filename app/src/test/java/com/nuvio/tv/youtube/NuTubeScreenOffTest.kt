package com.nuvio.tv.youtube

import android.app.Application
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.music.bitchord.data.model.Song
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.music.InAppMusic
import com.nuvio.tv.music.MusicPlayerStore
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.ui.screens.player.PlayerUiState
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** A nuTube video on a phone whose screen turns off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NuTubeScreenOffTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val music = MutableStateFlow(MusicPlayerStore.State())
    private var soundAt = 0L
    private var ready = false
    private val opened = SystemClock.elapsedRealtime()
    private val played = mutableListOf<String>()
    private var atEnd = NuTubeRepeat.NEXT
    private val player = mockk<PlayerViewModel>(relaxed = true) {
        every { uiState } returns MutableStateFlow(PlayerUiState(isPlaying = true))
        every { exoPlayer } returns mockk(relaxed = true) {
            every { currentPosition } answers { 60_000L + SystemClock.elapsedRealtime() - opened }
            every { isPlaying } returns true
        }
        every { youtubeVideoId() } returns "v0"
    }

    private fun video(id: String) = YtItem(
        kind = YtKind.VIDEO, videoId = id, title = id, author = null, meta = null, thumbnail = null, badge = null, isLive = false,
        channelId = null, percentWatched = 0, source = mockk<MediaItem>(relaxed = true) { every { durationMs } returns 300_000 }
    )

    private val following = NuTubeBackground.Following(
        pick = { id -> video("v${id.drop(1).toInt() + 1}") }, onPlayed = { played += it.videoId!! }, atEnd = { atEnd }
    )

    private fun page(live: Boolean = false, at: Long = 60_000L) = NuTubeScreenOff.Page(player, musicVideo = false, following) {
        NuTubeBackground.Snapshot("v0", "Video", null, null, at, 300_000L, playing = true, live = live, speed = 1f)
    }

    @Before fun set() {
        MobileMode.phoneDevice = true
        mockkObject(InAppMusic, MobileMode)
        every { MobileMode.isPhoneDevice(any()) } returns true
        every { InAppMusic.state } returns music
        every { InAppMusic.currentPositionMs() } answers { soundAt }
        every { InAppMusic.isPlayingNow } answers { music.value.isPlaying }
        every { InAppMusic.isReady } answers { ready }
        every { InAppMusic.toggle() } answers { music.value = music.value.copy(isPlaying = true, isBuffering = false) }
        every { InAppMusic.playAlongside(any()) } answers { }
        every { InAppMusic.stopAndClear(any()) } answers { music.value = MusicPlayerStore.State() }
        every { InAppMusic.pause() } answers { music.value = music.value.copy(isPlaying = false, isBuffering = false) }
        coEvery { InAppMusic.expect(any(), any()) } answers { music.value = MusicPlayerStore.State(song = secondArg<Song>(), isBuffering = true) }
        coEvery { InAppMusic.getReady(any(), any()) } answers { }
        coEvery { InAppMusic.playFrom(any(), any(), any(), any()) } answers {
            soundAt = thirdArg()
            music.value = MusicPlayerStore.State(song = secondArg(), isPlaying = arg(3))
        }
        NuTubeScreenOff.page = page()
        screen(on = false)
    }

    @After fun reset() {
        NuTubeBackground.stop()
        NuTubeScreenOff.closed(player)
        settle() // NowPlaying, first used here, has work waiting that later tests need done
        MobileMode.phoneDevice = false
        unmockkAll()
    }

    private fun screen(on: Boolean) = shadowOf(context.getSystemService(PowerManager::class.java)).turnScreenOn(on)
    private fun settle(ms: Long = 3_000L) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun lock() {
        ready = true
        assertTrue(NuTubeScreenOff.goOn(context, player))
        settle()
    }

    @Test fun `its sound takes over, and the video stops only then`() {
        assertTrue(NuTubeScreenOff.goOn(context, player))
        assertEquals("v0", music.value.song?.videoId) // Shown at once, for the service to start
        settle(1_000L)
        lockedVideoStopped(times = 0)
        ready = true
        settle()
        lockedVideoStopped(times = 1)
        assertTrue(music.value.isPlaying)
        assertTrue(NuTubeScreenOff.waits(player))
    }

    private fun lockedVideoStopped(times: Int) = verify(exactly = times) { player.pauseForLifecycle() }

    @Test fun `only when the screen turned off, on a phone, and not for a live or ending video`() {
        screen(on = true)
        assertFalse(NuTubeScreenOff.goOn(context, player))
        screen(on = false)
        every { MobileMode.isPhoneDevice(any()) } returns false
        assertFalse(NuTubeScreenOff.goOn(context, player))
        every { MobileMode.isPhoneDevice(any()) } returns true
        NuTubeScreenOff.page = page(live = true)
        assertFalse(NuTubeScreenOff.goOn(context, player))
        assertFalse(NuTubeScreenOff.waits(player))
    }

    @Test fun `back on screen the video goes on where the sound is, paused if that was paused`() {
        lock()
        soundAt = 90_000L
        NuTubeScreenOff.back(context, player)
        verify { player.onEvent(PlayerEvent.OnSeekTo(90_000L)) }
        verify { player.onEvent(PlayerEvent.OnSetPlaybackPaused(paused = false)) }
        assertNull(NuTubeBackground.videoId.value)
        assertFalse(NuTubeScreenOff.waits(player))
    }

    @Test fun `paused on the lock screen it stays paused`() {
        lock()
        soundAt = 90_000L
        InAppMusic.pause()
        NuTubeScreenOff.back(context, player)
        verify { player.onEvent(PlayerEvent.OnSeekTo(90_000L)) }
        verify(exactly = 0) { player.onEvent(PlayerEvent.OnSetPlaybackPaused(paused = false)) }
    }

    @Test fun `on again before the sound took over, the video never stops`() {
        assertTrue(NuTubeScreenOff.goOn(context, player))
        NuTubeScreenOff.back(context, player)
        settle(16_000L)
        lockedVideoStopped(times = 0)
        verify(exactly = 0) { player.onEvent(any()) }
    }

    @Test fun `Next, Previous and the end of a video move on`() {
        lock()
        assertEquals("v1", NuTubeBackground.upcoming.value?.videoId)
        assertTrue(NuTubeBackground.next()); settle()
        assertEquals("v1", music.value.song?.videoId)
        assertTrue(NuTubeBackground.previous()); settle()
        assertEquals("v0", music.value.song?.videoId)
        assertFalse(NuTubeBackground.previous())
        NuTubeBackground.onAudioEnded(); settle()
        assertEquals("v1", NuTubeBackground.videoId.value)
        assertEquals(listOf("v1", "v1"), played)
    }

    @Test fun `with Autoplay off it ends with the video`() {
        lock()
        atEnd = NuTubeRepeat.STOP
        NuTubeBackground.onAudioEnded()
        assertNull(NuTubeBackground.videoId.value)
    }
}
