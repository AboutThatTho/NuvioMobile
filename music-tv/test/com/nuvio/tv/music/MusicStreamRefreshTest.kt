package com.nuvio.tv.music

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.liskovsoft.mediaserviceinterfaces.MediaItemService
import com.liskovsoft.mediaserviceinterfaces.ServiceManager
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.nuvio.tv.youtube.AccountScope
import com.nuvio.tv.youtube.NuTubeStreamRefresh
import com.nuvio.tv.youtube.YouTubeAccountScopes
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.reactivex.Observable
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** Which of the engine's clients a song's links come from, before and after YouTube refuses them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = Application::class)
class MusicStreamRefreshTest {
    private val clients = listOf("VISIONOS", "SABR_ONLY", "TV_OTHER")
    private var working = setOf("VISIONOS", "TV_OTHER")
    private var at = 0
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    private fun info(client: String): MediaItemFormatInfo = mockk(relaxed = true) {
        every { isUnplayable } returns false
        every { isLive } returns false
        every { hlsManifestUrl } returns null
        every { dashManifestUrl } returns null
        every { urlFormats } returns null
        every { containsDashFormats() } returns (client in working)
        every { createMpdStream() } answers { "<MPD type=\"static\"/>".byteInputStream() }
        every { clientInfo.clientName } returns client
        every { clientInfo.userAgent } returns "agent of $client"
    }

    private fun resolver(): MusicStreamResolverStore {
        val items = mockk<MediaItemService> {
            every { getFormatInfoObserve(any<String>()) } answers { Observable.just(info(clients[at % clients.size])) }
        }
        val engine = mockk<ServiceManager>(relaxed = true) {
            every { mediaItemService } returns items
            every { beginLookup(true, false) } answers { at = 0 }
            every { switchNextClientNow() } answers { at++ }
        }
        mockkObject(YouTubeAccountScopes)
        every { YouTubeAccountScopes.engine(any(), any()) } returns engine
        return runBlocking { MusicRuntime.attach(1, AccountScope.MUSIC) {} }.musicStreamResolver.apply { init(context) }
    }

    private fun ResolvedMusicStream.client() = headers.getValue("User-Agent").removePrefix("agent of ")

    @Before fun reset() = NuTubeStreamRefresh.resetForTest()
    @After fun cleanUp() {
        MusicRuntime.current?.close(context)
        unmockkAll()
        NuTubeStreamRefresh.resetForTest()
    }

    @Test fun `refused links are replaced with another client's, for later songs too`() {
        val resolver = resolver()
        val first = resolver.resolve("song")
        assertEquals("VISIONOS", first.client())

        ShadowSystemClock.advanceBy(Duration.ofSeconds(60))
        val fresh = checkNotNull(resolver.refreshPlayback(first, refused = true))
        assertEquals("TV_OTHER", fresh.client())
        assertNotEquals("the song cache would answer with the refused links", first.url, fresh.url)
        assertEquals("TV_OTHER", resolver.resolve("next song").client())
    }

    @Test fun `with no other client that works, the refused one is asked again`() {
        working = setOf("VISIONOS")
        val resolver = resolver()
        val fresh = checkNotNull(resolver.refreshPlayback(resolver.resolve("song"), refused = true))
        assertEquals("VISIONOS", fresh.client())
    }

    @Test fun `links that are only old do not count against their client`() {
        val resolver = resolver()
        val old = resolver.resolve("song").copy(lookedUpAt = -60 * 60 * 1000L)
        assertEquals("VISIONOS", checkNotNull(resolver.refreshPlayback(old, refused = true)).client())
    }
}
