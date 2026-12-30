package com.nuvio.tv.music

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.nuvio.tv.music.spotifyweb.SpotifyTrack
import com.nuvio.tv.youtube.AccountScope
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Spotify's songs in the queue and the library: their YouTube Music ones are found one at a time, when they are needed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = MusicScreenTestApp::class)
class MusicSpotifyMatchedTest {
    private val app get() = ApplicationProvider.getApplicationContext<Context>()
    private val searched = java.util.Collections.synchronizedList(ArrayList<String>())
    private var refuses = false
    private val songs = (1..30).map { SpotifyTrack("t$it", "Song Number $it", "Artist $it").toPendingSong() }

    @Before fun openMusic() {
        mockkObject(MusicSecurePreferencesStore.Companion)
        every { MusicSecurePreferencesStore.create(any(), any()) } answers { app.getSharedPreferences(secondArg(), Context.MODE_PRIVATE) }
        mockkObject(YtMusicRepository)
        coEvery { YtMusicRepository.search(any(), any()) } answers {
            val words = firstArg<String>()
            searched += words
            val number = Regex("number (\\d+)", RegexOption.IGNORE_CASE).find(words)?.groupValues?.get(1)
            when {
                refuses -> Result.failure(IllegalStateException("HTTP 429"))
                number == "1" -> Result.success(listOf(SearchResult.Track(Song("other", "Another Song", "Somebody", null))))
                else -> Result.success(listOf(SearchResult.Track(Song("yt$number", "Song Number $number", "Artist $number", null))))
            }
        }
        val opening = CoroutineScope(Dispatchers.Main).launch { MusicRuntime.attach(1, AccountScope.MUSIC) { it.musicSpotify.app = app } }
        until { opening.isCompleted }
        MusicPlayer.init(app)
    }

    @After fun closeMusic() {
        MusicRuntime.current?.close(app)
        unmockkAll()
    }

    private fun until(what: () -> Boolean) {
        repeat(400) { if (!what()) { Thread.sleep(20); ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.MILLISECONDS) } }
        assertTrue("$searched ${MusicPlayer.state.value.let { listOf(it.song?.videoId, it.error, it.queue.take(5).map { s -> s.videoId }) }}", what())
    }

    @Test
    fun `playing looks for the song and the next few, and leaves out one that isn't there`() {
        MusicLibrary.changeLiked { songs.map { it.toStored() } }
        MusicPlayer.playQueue(songs, 0)
        until { MusicPlayer.state.value.queue.first().videoId == "yt2" }
        // There is nothing to stream here, so what the player does once a song plays is done by hand.
        MusicSpotify.lookAhead(MusicPlayer.state.value.queue.drop(1))
        until { MusicPlayer.state.value.queue.take(4).none { it.isUnmatchedSpotify } }
        repeat(100) { Thread.sleep(5); ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS) }
        val state = MusicPlayer.state.value
        assertEquals("yt2", state.song?.videoId)
        assertEquals(29, state.queue.size)
        assertEquals(listOf("sp:t1", "yt2", "yt3"), MusicLibrary.liked.value.take(3).map { it.videoId })
        assertTrue("Searched for $searched", searched.size == 7) // Three times for the one that isn't there.
        assertTrue("t1" in MusicSpotify.missing.value)
    }

    @Test
    fun `nothing changes when YouTube Music refuses, and Play tries again`() {
        refuses = true
        MusicPlayer.playQueue(songs, 4)
        until { MusicPlayer.state.value.error != null }
        assertEquals(30, MusicPlayer.state.value.queue.size)
        assertEquals("sp:t5", MusicPlayer.state.value.song?.videoId)
        refuses = false
        MusicPlayer.toggle()
        until { MusicPlayer.state.value.song?.videoId == "yt5" }
    }

    @Test
    fun `looking ahead stops when YouTube Music refuses`() {
        refuses = true
        MusicSpotify.lookAhead(songs)
        until { searched.size == 2 } // It asks twice about one song.
        MusicSpotify.lookAhead(songs.drop(5))
        repeat(100) { Thread.sleep(5); ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS) }
        assertEquals(2, searched.size)
    }

    @Test
    fun `a song is looked for only once`() {
        var found: Song? = null
        CoroutineScope(Dispatchers.Main).launch { MusicSpotify.matched(songs[6]); found = MusicSpotify.matched(songs[6]) }
        until { found != null }
        assertEquals("yt7", found?.videoId)
        assertEquals(1, searched.size)
        assertEquals("yt7", MusicSpotify.known(songs[6]).videoId)
    }

    @Test
    fun `songs guessed before are Spotify's own again, in the library, the queue and the likes`() {
        val runtime = MusicRuntime(2, AccountScope.MUSIC)
        val files = app.filesDir
        fun guess(id: String, video: String) = StoredSong(video, "Song Number $id", "Artist $id", durationText = "9:59", artistId = "wrong")
        File(files, "music_spotify_songs.json_p2").writeText(
            """{"t1":${json(guess("1", "bad"))},"t2":${json(guess("2", "bad"))},"t3":${json(guess("3", "good"))}}""")
        File(files, "music_spotify_likes.json_p2").writeText("""{"links":{"t1":"bad","t2":"bad","t3":"good","t4":"sp:t4","t5":"mine"}}""")
        val mine = StoredSong("mine", "Mine", "Me", durationText = "3:00")
        runtime.musicLibrary.apply { init(app); changeLiked { listOf(guess("1", "bad"), guess("3", "good"), mine) }
            recordPlayed(mine.toSong())
            recordPlayed(guess("7", "sent").copy(thumbnailUrl = "https://i.scdn.co/image/7").toSong())
            recordPlayed(guess("1", "bad").copy(thumbnailUrl = "https://i.scdn.co/image/1").toSong())
        }
        runtime.musicQueueStore.save(app, MusicPlayerStore.State(queue = listOf(mine.toSong(), guess("1", "bad").toSong()), index = 1, positionMs = 5))
        MusicSaver.finish()

        val next = MusicRuntime(2, AccountScope.MUSIC)
        next.musicSpotify.forgetGuesses(app)
        assertEquals(listOf("sp:t1", "sp:t3", "mine"), next.musicLibrary.liked.value.map { it.videoId })
        assertEquals(listOf(null, null, "3:00"), next.musicLibrary.liked.value.map { it.durationText })
        assertEquals(listOf("sp:t1", "mine"), next.musicLibrary.recents.value.map { it.videoId })
        val queue = checkNotNull(next.musicQueueStore.restore(app))
        assertEquals(listOf<Any>("mine", "sp:t1", 1, 5L), queue.songs.map { it.videoId } + listOf<Any>(queue.index, queue.positionMs))
        val record = Json.decodeFromString<SpotifyLikesRecord>(File(files, "music_spotify_likes.json_p2").readText())
        assertEquals(mapOf("t1" to "sp:t1", "t3" to "sp:t3", "t4" to "sp:t4", "t5" to "mine"), record.links)
        assertFalse(File(files, "music_spotify_songs.json_p2").exists())
    }

    private fun json(song: StoredSong) = Json.encodeToString(song)
}
