package com.nuvio.tv.livetv.lists

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.core.debrid.DirectDebridResolver
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.SourceHealth
import com.nuvio.tv.core.torrent.TorrentSettings
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.DebridSettings
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.domain.repository.StreamRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28], application = android.app.Application::class)
class ListChannelLinksTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = ListChannelStore(context, 9)
    private val slot = ListSlot("tt1", "series", "tt1:1:2", 1, 2, "Show · S1E2 Two", null, null, 0L, 40 * 60_000L)
    private val streams = mockk<StreamRepository>()
    private val resolver = mockk<DirectDebridResolver>()
    private val deps = mockk<ListChannelsEntryPoint>()
    private val links = ListChannelLinks(scope, { context }, { deps }, { store }, { _, _ -> })

    init {
        SourceHealth.clear()
        every { deps.streamRepository() } returns streams
        every { deps.directDebridResolver() } returns resolver
        every { deps.playerSettings() } returns mockk { every { playerSettings } returns flowOf(PlayerSettings(streamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM, preferredAudioLanguage = "en")) }
        every { deps.addonRepository() } returns mockk { every { getInstalledAddons() } returns flowOf(emptyList()) }
        every { deps.debridSettings() } returns mockk { every { settings } returns flowOf(DebridSettings()) }
        every { deps.torrentSettings() } returns mockk<TorrentSettings> { every { settings } returns flowOf(mockk { every { p2pEnabled } returns false }) }
        coEvery { resolver.shouldResolveToPlayableStream(any()) } returns false
        coEvery { resolver.resolveToPlayableStream(any(), any(), any()) } answers { DirectDebridPlayableResult.Success(firstArg()) }
    }

    @After
    fun stop() = scope.cancel()

    private fun source(name: String, group: String? = null) = Stream(
        name, null, null, "https://cdn.example/${name.hashCode()}.mkv", null, null, null, null,
        StreamBehaviorHints(null, group, null, null), "Add-on", null,
    )

    /** The first answer comes at once, a later one never, or after [later]. */
    private fun answer(vararg first: Stream, later: Pair<Long, List<Stream>>? = null, ends: Boolean = false) {
        every { streams.getStreamsFromAllAddons(any(), any(), any(), any(), any()) } returns flow {
            emit(NetworkResult.Success(listOf(AddonStreams("Add-on", null, first.toList()))))
            if (later != null) {
                delay(later.first)
                emit(NetworkResult.Success(listOf(AddonStreams("Add-on", null, first.toList() + later.second))))
            }
            if (!ends) awaitCancellation()
        }
    }

    @Test
    fun `it starts on a good link while an add-on is still searching, and remembers it`() = runBlocking {
        answer(source("Show 1080p"))
        val link = withTimeout(4_000) { links.find(slot) }
        assertEquals("Show 1080p", link?.source?.name)
        assertEquals(link, links.find(slot))
        assertEquals(link, links.known(slot))
        verify(exactly = 1) { streams.getStreamsFromAllAddons(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a failed link makes way for the next, until none is left`() = runBlocking {
        answer(source("Show 1080p A"), source("Show 1080p B"), source("Show 2160p C"), ends = true)
        assertEquals("Show 1080p A", links.find(slot)?.source?.name)
        assertEquals("Show 1080p B", links.next(slot, dead = false)?.source?.name)
        // Heavy ones only when nothing else is left.
        assertEquals("Show 2160p C", links.next(slot, dead = true)?.source?.name)
        assertNull(links.next(slot, dead = false))
    }

    @Test
    fun `the dub is taken before a subtitled one`() = runBlocking {
        answer(source("[SubsPlease] Show 02 1080p"), source("Show S01E02 1080p"), source("Show S01E02 Dual Audio 720p"), ends = true)
        assertEquals("Show S01E02 Dual Audio 720p", links.find(slot)?.source?.name)
        assertEquals("Show S01E02 1080p", links.next(slot, dead = false)?.source?.name)
    }

    @Test
    fun `a show's next episode comes from the same release, and waits a little for it`() = runBlocking {
        answer(source("Show 1080p A", "a"), source("Show 1080p B", "b"), ends = true)
        links.find(slot)
        links.next(slot, dead = false)
        links.started(slot)
        val second = slot.copy(videoId = "tt1:1:3", episode = 3)
        answer(source("Show 1080p A3", "a"), later = 2_000L to listOf(source("Show 1080p B3", "b")))
        assertEquals("Show 1080p B3", withTimeout(5_000) { links.find(second) }?.source?.name)
        // Gone: the usual pick, without waiting for every add-on.
        val third = slot.copy(videoId = "tt1:1:4", episode = 4)
        answer(source("Show 1080p A4", "a"))
        assertEquals("Show 1080p A4", withTimeout(9_000) { links.find(third) }?.source?.name)
    }

    @Test
    fun `leaving the channel while it searches stops the search`() = runBlocking {
        var stopped = false
        every { streams.getStreamsFromAllAddons(any(), any(), any(), any(), any()) } returns flow { try { awaitCancellation() } finally { stopped = true } }
        val finding = launch(Dispatchers.Default) { links.find(slot) }
        delay(300)
        finding.cancel()
        withTimeout(2_000) { while (!stopped) delay(20) }
        assertTrue(stopped)
        assertNull(links.known(slot))
    }
}
