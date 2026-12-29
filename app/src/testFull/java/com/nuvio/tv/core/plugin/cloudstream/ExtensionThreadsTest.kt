package com.nuvio.tv.core.plugin.cloudstream

import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.amap
import com.lagradost.cloudstream3.metaproviders.TmdbProvider
import com.nuvio.tv.core.tmdb.TmdbMetadataService
import com.nuvio.tv.core.tmdb.TmdbService
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Scraper add-ons that hang: only their own threads get stuck, never the ones the app loads everything else on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ExtensionThreadsTest {
    private val siteAnswers = CountDownLatch(1)
    private val asking = AtomicInteger()

    /** Asks 100 sites at once, as the big add-ons do, and none of them answers. */
    private inner class HangingAddon : TmdbProvider() {
        override var name = "Hanging"
        override suspend fun load(url: String): LoadResponse? {
            (1..100).toList().amap { asking.incrementAndGet(); siteAnswers.await(30, TimeUnit.SECONDS) }
            return null
        }
    }

    private fun runner(addon: MainAPI) = ExternalExtensionRunner(
        extensionLoader = mockk(relaxed = true) { every { getApi(any()) } returns addon },
        extractorRegistry = mockk(relaxed = true),
        tmdbMetadataService = mockk<TmdbMetadataService>(relaxed = true),
        tmdbService = mockk<TmdbService>(relaxed = true),
    )

    @After fun letGo() = siteAnswers.countDown()

    @Test fun `the app's shared threads stay free while an add-on hangs`() = runBlocking {
        val search: Job = CoroutineScope(Dispatchers.Default).launch { runner(HangingAddon()).execute("a", "603", "movie", null, null) }
        val until = System.currentTimeMillis() + 5_000
        while (asking.get() < 20 && System.currentTimeMillis() < until) Thread.sleep(20)
        Thread.sleep(300)
        assertTrue("the add-on never started", asking.get() >= 20)
        val free = withTimeoutOrNull(2_000) { withContext(Dispatchers.IO) { true } }
        assertEquals("every shared thread is stuck behind the add-on", true, free)
        search.cancel()
    }

    @Test fun `giving up on an add-on doesn't wait for it`() = runBlocking {
        val runner = runner(HangingAddon())
        val started = System.currentTimeMillis()
        assertNull(withTimeoutOrNull(3_000) { runner.execute("a", "603", "movie", null, null) })
        assertTrue("the add-on never started", asking.get() > 0)
        assertTrue(System.currentTimeMillis() - started < 10_000)
    }
}
