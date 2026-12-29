package com.nuvio.tv.livetv.ondemand

import com.nuvio.tv.core.runtime.BackgroundJobs
import com.nuvio.tv.core.runtime.JobNeed
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TmdbDetailsResponse
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** The background check of a catalog's languages stays small and lets other jobs in between. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class OnDemandLanguageSweepTest {
    private val now = AtomicInteger()
    private val most = AtomicInteger()
    private val asked = AtomicInteger()
    private val saved = ConcurrentHashMap<String, String>()

    @After fun tearDown() = unmockkAll()

    @Test fun `two at a time, every title once, other jobs in between`() = runBlocking {
        mockkStatic("com.nuvio.tv.livetv.ondemand.OnDemandDatabaseLearningKt")
        val titles = (1..45).map { VodItem("p", VodKind.MOVIE, "$it", "Film $it", null, "c", null, "$it", null, null, 0L) }
        val db = mockk<OnDemandDatabase>()
        every { db.needingLanguage(any(), any()) } answers { titles.filter { OnDemandDatabase.languageKey(it).let { k -> !saved.containsKey(k) } } }
        every { db.saveLanguages(any()) } answers { saved.putAll(secondArg<Map<String, String>>()); 0 }
        val tmdb = mockk<TmdbApi>()
        coEvery { tmdb.getMovieDetails(any(), any(), any()) } coAnswers {
            asked.incrementAndGet()
            most.accumulateAndGet(now.incrementAndGet(), ::maxOf)
            delay(20)
            now.decrementAndGet()
            Response.success(mockk<TmdbDetailsResponse>(relaxed = true) { every { originalLanguage } returns "en" })
        }
        val savedWhenOtherRan = AtomicInteger(-1)
        OnDemandLanguages(db, tmdb).startSweep(enabled = { true }, onMarked = {})
        withTimeout(30_000) {
            while (asked.get() == 0) delay(5)
            launch(Dispatchers.Default) { BackgroundJobs.run("Other", JobNeed.LATER) { savedWhenOtherRan.set(saved.size) } }
            while (saved.size < titles.size) delay(20)
        }
        assertEquals(OnDemandLanguages.SWEEP_AT_ONCE, most.get())
        assertEquals(titles.size, asked.get())
        assertTrue("the other job ran after ${savedWhenOtherRan.get()}", savedWhenOtherRan.get() in 0..30)
    }
}
