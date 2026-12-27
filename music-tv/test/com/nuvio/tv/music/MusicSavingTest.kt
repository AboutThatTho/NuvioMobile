package com.nuvio.tv.music

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.data.model.Song
import com.nuvio.tv.youtube.AccountScope
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Liked Songs and a queue of thousands of songs, saved off the main thread and read back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = MusicScreenTestApp::class)
class MusicSavingTest {
    private val app get() = ApplicationProvider.getApplicationContext<Context>()
    private val songs = (1..5_000).map { Song("sp:t$it", "Song $it", "Artist $it", null, "3:20") }
    private val runtime get() = MusicRuntime(1, AccountScope.MUSIC)
    private fun file(name: String) = app.getSharedPreferences("${name}_p1", Context.MODE_PRIVATE)

    @Before fun plainFiles() {
        mockkObject(MusicSecurePreferencesStore.Companion)
        every { MusicSecurePreferencesStore.create(any(), any()) } answers { app.getSharedPreferences(secondArg(), Context.MODE_PRIVATE) }
    }

    @After fun end() = unmockkAll()

    @Test
    fun `thousands of liked songs are there the next time`() {
        runtime.musicLibrary.apply {
            init(app)
            changeLiked { songs.map { it.toStored() } }
            toggleLike(songs[1])
        }
        val next = runtime.musicLibrary.apply { init(app) }
        assertEquals(songs.map { it.videoId } - "sp:t2", next.liked.value.map { it.videoId })
    }

    @Test
    fun `while a queue plays only the place in it is saved again`() {
        val store = runtime.musicQueueStore
        val state = MusicPlayerStore.State(queue = songs, index = 3, positionMs = 1_000)
        store.save(app, state)
        MusicSaver.finish()
        assertNotNull(file("nuvio_music_queue").getString("snapshot", null))
        file("nuvio_music_queue").edit().putString("mark", "untouched").remove("snapshot").commit()
        store.save(app, state.copy(positionMs = 6_000))
        MusicSaver.finish()
        assertNull(file("nuvio_music_queue").getString("snapshot", null))
        // Another list is written whole.
        store.save(app, state.copy(queue = songs.drop(1), positionMs = 9_000))
        val restored = checkNotNull(runtime.musicQueueStore.restore(app))
        assertEquals(listOf<Any>(4_999, 3, 9_000L), listOf<Any>(restored.songs.size, restored.index, restored.positionMs))
        assertEquals(songs[1], restored.songs[0])
        runtime.musicQueueStore.clear(app)
        assertNull(runtime.musicQueueStore.restore(app))
    }

    @Test
    fun `a queue saved before the update is still there`() {
        val old = JSONObject().put("index", 1).put("positionMs", 5_000).put("repeat", "ALL")
            .put("songs", JSONArray(listOf("a", "b").map { JSONObject().put("videoId", it).put("title", it).put("artist", it) }))
        file("nuvio_music_queue").edit().putString("snapshot", old.toString()).commit()
        val restored = checkNotNull(runtime.musicQueueStore.restore(app))
        assertEquals(listOf(1, 5_000L, RepeatMode.ALL), listOf(restored.index, restored.positionMs, restored.repeatMode))
    }
}
