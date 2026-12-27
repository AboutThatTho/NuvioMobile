package com.nuvio.tv.livetv.startup

import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.livetv.ondemand.OnDemandRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** The first-run setup doesn't keep Live TV or the movies and series waiting for Home. */
class LiveTvPreloadInSetupTest {
    private val live = mockk<LiveTvRepository>(relaxed = true)
    private val onDemand = mockk<OnDemandRepository>(relaxed = true)

    private fun prefs(vararg saved: PlaylistSource) = mockk<LiveTvPreferences> { every { playlists } returns flowOf(saved.toList()) }

    @Test fun `a new TV watches for movies and series, and leaves the channels to the restore`() = runTest {
        LiveTvPreload.startInSetup(prefs(), live, onDemand)
        verify { onDemand.start() }
        verify(exactly = 0) { live.ensureLoaded(any()) }
    }

    @Test fun `playlists saved before a restart go on loading at once`() = runTest {
        LiveTvPreload.startInSetup(prefs(PlaylistSource(id = "a", name = "Mine", url = "http://example.com/a.m3u")), live, onDemand)
        verify { onDemand.start() }
        verify { live.ensureLoaded(0L) }
    }
}
