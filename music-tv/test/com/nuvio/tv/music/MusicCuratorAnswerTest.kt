package com.nuvio.tv.music

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.nuvio.tv.youtube.AccountScope
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Discover is made from what YouTube Music answers in time, however many of its answers never come. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = MusicScreenTestApp::class)
class MusicCuratorAnswerTest {
    private val app get() = ApplicationProvider.getApplicationContext<Context>()
    private val liked = (1..8).map { Song("v$it", "Song $it", "Artist $it", null).toStored() }

    @Before fun openMusic() {
        mockkObject(MusicSecurePreferencesStore.Companion)
        every { MusicSecurePreferencesStore.create(any(), any()) } answers { app.getSharedPreferences(secondArg(), Context.MODE_PRIVATE) }
        mockkObject(YtMusicRepository)
        coEvery { YtMusicRepository.searchPage(any(), any(), any()) } coAnswers { CompletableDeferred<Nothing>().await() }
        val opening = CoroutineScope(Dispatchers.Main).launch { MusicRuntime.attach(1, AccountScope.MUSIC) { it.musicSpotify.app = app } }
        until { opening.isCompleted }
    }

    @After fun closeMusic() {
        MusicRuntime.current?.close(app)
        unmockkAll()
    }

    private fun until(what: () -> Boolean) {
        repeat(400) { if (!what()) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        assertTrue("never finished", what())
    }

    private fun build(): MusicCuration {
        val building = CoroutineScope(Dispatchers.IO).async { MusicCurator.build(liked, emptyList(), emptyList(), answerMs = 1_500) }
        until { building.isCompleted }
        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        return building.getCompleted()
    }

    @Test
    fun `no answer at all ends, and is not taken for a finished Discover`() {
        coEvery { YtMusicRepository.radio(any(), any()) } coAnswers { CompletableDeferred<Nothing>().await() }
        assertTrue(build().unanswered)
    }

    @Test
    fun `one answer is enough for Discover Weekly, and the rest is asked for again soon`() {
        coEvery { YtMusicRepository.radio(any(), any()) } coAnswers {
            if (firstArg<String>() != "v1") CompletableDeferred<Nothing>().await()
            Result.success((1..60).map { Song("new$it", "Fresh${'a' + it % 26}${'a' + it / 26} Tune", "Stranger $it", null) })
        }
        val built = build()
        assertFalse(built.unanswered)
        assertNotNull(built.discoverWeekly)
        assertFalse(MusicCurator.isStale(built.copy(builtAtMs = System.currentTimeMillis())))
        assertTrue("asked again within the hour", MusicCurator.isStale(built.copy(builtAtMs = built.builtAtMs - 3_600_000L)))
    }
}
