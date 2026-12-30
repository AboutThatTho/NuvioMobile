package com.nuvio.tv.music

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.legacy.MediaSessionCompat
import androidx.media3.session.legacy.PlaybackStateCompat
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.data.model.Song
import com.nuvio.tv.livetv.ondemand.vodDownloads
import com.nuvio.tv.mediaextras.livePlayback
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.youtube.AccountScope
import com.nuvio.tv.youtube.NuTubeBackground
import com.nuvio.tv.youtube.YtItem
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** What Android's own player is given, on the lock screen and in the notification shade. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LockScreenButtonsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val song = Song(videoId = "one", title = "One", artist = "Someone", thumbnailUrl = null, localUri = "file:///one.mp3", fromAutoplay = false)
    private val songs = listOf(song) + (2..5).map { song.copy(videoId = "song$it", title = "Song $it") }
    private val videoId = MutableStateFlow<String?>(null)
    private val upcoming = MutableStateFlow<YtItem?>(null)
    private val player get() = MusicRuntime.current!!.musicPlayer

    @Before fun set() {
        MobileMode.phoneDevice = true
        mockkObject(NuTubeBackground, MusicSecurePreferencesStore.Companion)
        every { MusicSecurePreferencesStore.create(any(), any()) } answers { context.getSharedPreferences(secondArg(), Context.MODE_PRIVATE) }
        mockkStatic("com.nuvio.tv.mediaextras.MediaAccessKt")
        every { any<Context>().livePlayback() } returns mockk(relaxed = true)
        // The player asks for the app's downloads in the background: with none here, that failed inside whichever test ran next.
        mockkStatic("com.nuvio.tv.livetv.ondemand.VodDownloadsKt")
        every { vodDownloads(any()) } returns mockk(relaxed = true) { every { entries(any()) } returns MutableStateFlow(emptyList()) }
        every { NuTubeBackground.videoId } returns videoId
        every { NuTubeBackground.upcoming } returns upcoming
        every { NuTubeBackground.owns(any()) } answers { firstArg<Song?>()?.videoId.let { it != null && it == videoId.value } }
        every { NuTubeBackground.next() } returns true
    }

    @After fun reset() {
        MusicRuntime.current?.close(context)
        settle()
        MobileMode.phoneDevice = false
        unmockkAll()
    }

    private fun open() {
        runBlocking { MusicRuntime.attach(1, AccountScope.MUSIC) {} }
        player.init(context)
        settle()
    }

    private fun settle() = repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }

    /** What the session tells Android, which draws the player from it. */
    private fun shown(): PlaybackStateCompat {
        settle()
        val impl = MediaSession::class.java.getDeclaredField("impl").apply { isAccessible = true }.get(player.mediaSession)!!
        val stub = Class.forName("androidx.media3.session.MediaSessionImpl").getDeclaredField("sessionLegacyStub").apply { isAccessible = true }.get(impl)!!
        val compat = stub.javaClass.getDeclaredMethod("getSessionCompat").apply { isAccessible = true }.invoke(stub) as MediaSessionCompat
        return compat.controller.playbackState!!
    }

    private fun PlaybackStateCompat.offers(action: Long) = actions and action != 0L
    private fun PlaybackStateCompat.names() = customActions.map { it.name.toString() }

    @Test fun `a song has Previous, Next, Shuffle and Like, and each shows how it stands`() {
        open()
        player.playQueue(songs)
        var now = shown()
        assertTrue(now.offers(PlaybackStateCompat.ACTION_SKIP_TO_NEXT))
        assertTrue(now.offers(PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS))
        assertEquals(listOf("Shuffle", "Like"), now.names())
        assertTrue(now.customActions.all { it.icon != 0 })

        player.setShuffle(true)
        player.toggleLike()
        now = shown()
        assertEquals(listOf("Shuffle on", "Liked"), now.names())
    }

    @Test fun `a nuTube video's sound has Next once something follows it`() {
        open()
        videoId.value = "one"
        player.expect(song)
        assertFalse(shown().offers(PlaybackStateCompat.ACTION_SKIP_TO_NEXT))
        assertTrue(shown().offers(PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS))
        assertEquals(emptyList<String>(), shown().names())

        upcoming.value = mockk(relaxed = true) { every { videoId } returns "two" }
        assertTrue(shown().offers(PlaybackStateCompat.ACTION_SKIP_TO_NEXT))
        player.next()
        verify { NuTubeBackground.next() }
    }

    @Test fun `a TV's stays as it was`() {
        MobileMode.phoneDevice = false
        open()
        player.playQueue(songs)
        assertTrue(shown().offers(PlaybackStateCompat.ACTION_SKIP_TO_NEXT))
        assertEquals(emptyList<String>(), shown().names())
        videoId.value = "one"
        assertEquals(LockScreenButtons(previous = false, next = false), LockScreenButtons.of(player.state.value, MusicRuntime.current!!))
    }

    @Test fun `with one song in the player both are offered, and move through the queue`() {
        val one = mockk<Player>(relaxed = true) {
            every { availableCommands } returns Player.Commands.Builder().addAll(Player.COMMAND_PLAY_PAUSE, Player.COMMAND_SEEK_TO_PREVIOUS).build()
        }
        val asked = mutableListOf<String>()
        val shown = MusicSessionPlayer(one, { LockScreenButtons() }, { asked += "next" }, { asked += "previous" })
        assertTrue(shown.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(shown.availableCommands.contains(Player.COMMAND_PLAY_PAUSE))
        shown.seekToNext()
        shown.seekToPrevious()
        assertEquals(listOf("next", "previous"), asked)
        verify(exactly = 0) { one.seekToPrevious() }
    }
}
