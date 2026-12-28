package com.nuvio.tv.music

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.music.bitchord.data.model.Song
import com.nuvio.tv.youtube.AccountScope
import com.nuvio.tv.youtube.YouTubeAccountScopes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.nuvio.tv.youtube.NuTubeStreamRefresh
import kotlinx.coroutines.withContext

/**
 * Music as the rest of the app sees it. A [MusicRuntime] is open for one profile at a time and only once something
 * needs it, so code outside the Music page (the Now Playing card, nuTube's background play, Home's rows, the small
 * window) goes through here: every call is safe while Music is closed. Main thread, except where noted.
 */
@OptIn(UnstableApi::class)
internal object InAppMusic {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val opening = Mutex()

    private val player: MusicPlayerStore? get() = MusicRuntime.current?.musicPlayer

    /** What Music is playing, whichever profile's Music is open. Empty while it is closed. */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<MusicPlayerStore.State> = MusicRuntime.open
        .flatMapLatest { it?.musicPlayer?.state ?: flowOf(MusicPlayerStore.State()) }
        .stateIn(scope, SharingStarted.Eagerly, MusicPlayerStore.State())

    /** The song is loaded where it stands: Play sounds at once. */
    val isReady: Boolean get() = player?.isReady == true

    val isPlayingNow: Boolean get() = player?.isPlayingNow == true

    /** The open Music for the profile in use, opened first when it isn't. Its saved files are read off the main thread. */
    suspend fun open(context: Context, profile: Int = YouTubeAccountScopes.activeProfile): MusicRuntime =
        withContext(Dispatchers.Main.immediate) {
            opening.withLock {
                val app = context.applicationContext
                MusicRuntime.current?.takeIf { it.profile == profile } ?: run {
                    MusicRuntime.current?.close(app)
                    MusicRuntime.attach(profile, AccountScope.MUSIC) { runtime ->
                        withContext(Dispatchers.IO) { runtime.prepare(app) }
                    }
                }
            }
        }

    /** [song] from [positionMs], opening Music first when needed. Without [start] it loads and waits there ([isReady]). */
    suspend fun playFrom(context: Context, song: Song, positionMs: Long, start: Boolean = true) {
        val player = open(context).musicPlayer
        player.init(context)
        player.playFrom(song, positionMs, start)
    }

    /** Has the stream of [videoId] ready ahead of [playFrom], which then starts at once. */
    suspend fun getReady(context: Context, videoId: String) {
        val runtime = open(context)
        runtime.musicPlayer.init(context)
        NuTubeStreamRefresh.lookup(videoId)?.getOrNull()?.takeIf { it.isFresh }
            ?.let { runtime.musicStreamResolver.adopt(videoId, it.url, it.headers) }
    }

    suspend fun playQueue(context: Context, songs: List<Song>, start: Int) {
        val player = open(context).musicPlayer
        player.init(context)
        player.playQueue(songs, start)
    }

    /** Adds [song] to the queue, right after the one on when [next]; with nothing on it plays. */
    suspend fun queue(context: Context, song: Song, next: Boolean) {
        val player = open(context).musicPlayer
        player.init(context)
        if (next) player.enqueueNext(song) else player.enqueue(song)
    }

    /** The song [id] at [at] in what comes next: plays it now, or with [remove] takes it off. */
    fun pick(id: String, at: Int, remove: Boolean) {
        val player = player ?: return
        if (remove) { player.removeUpcoming(id); return }
        val now = player.state.value
        val index = (now.index + 1 + at).takeIf { now.queue.getOrNull(it)?.videoId == id } ?: now.queue.indexOfFirst { it.videoId == id }
        if (index >= 0) player.jumpTo(index)
    }

    fun toggle() { player?.toggle() }
    fun seekTo(positionMs: Long) { player?.seekTo(positionMs) }
    fun next() { player?.next() }
    fun previous() { player?.previous() }
    fun pause() { player?.pause() }
    fun playAlongside(on: Boolean) { player?.playAlongside(on) }
    fun pauseForVideo() { player?.pauseForVideo() }
    fun currentPositionMs(): Long = player?.currentPositionMs() ?: 0L
    fun stopAndClear(context: Context) = MusicPlaybackService.stopAndClear(context)
}
