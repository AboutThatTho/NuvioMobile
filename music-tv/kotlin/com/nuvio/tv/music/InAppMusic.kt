package com.nuvio.tv.music

import com.nuvio.tv.core.tvlink.OnTvPlaylist
import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.music.bitchord.data.model.Song
import com.nuvio.tv.radio.RadioStation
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.nuvio.tv.core.tvlink.OnTvParty
import com.nuvio.tv.core.tvlink.PartyChange
import com.nuvio.tv.core.tvlink.PartyRequest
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
    /** The link to a phone carries a limited amount: the rest follow as these are answered. */
    private const val MOST_REQUESTS = 20
    private const val MOST_PLAYLISTS = 100

    private val player: MusicPlayerStore? get() = MusicRuntime.current?.musicPlayer

    /** What Music is playing, whichever profile's Music is open. Empty while it is closed. */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<MusicPlayerStore.State> = MusicRuntime.open
        .flatMapLatest { it?.musicPlayer?.state ?: flowOf(MusicPlayerStore.State()) }
        .stateIn(scope, SharingStarted.Eagerly, MusicPlayerStore.State())

    /** The song is loaded where it stands: Play sounds at once. */
    val isReady: Boolean get() = player?.isReady == true

    val isPlayingNow: Boolean get() = player?.isPlayingNow == true

    /** The speed songs play at. */
    val speed: Float get() = MusicRuntime.current?.musicSettings?.playbackSpeed?.value ?: 1f

    fun setSpeed(speed: Float) { player?.setPlaybackSpeed(speed) }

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

    /** [song] is about to play ([playFrom]): it shows as loading, and Music's service starts, right away. */
    suspend fun expect(context: Context, song: Song) {
        val player = open(context).musicPlayer
        player.init(context)
        player.expect(song)
    }

    /** Has the stream of [videoId] ready ahead of [playFrom], which then starts at once. */
    suspend fun getReady(context: Context, videoId: String) {
        val runtime = open(context)
        runtime.musicPlayer.init(context)
        NuTubeStreamRefresh.lookup(videoId, plain = true)?.getOrNull()?.takeIf { it.isFresh }
            ?.let { runtime.musicStreamResolver.adopt(videoId, it.url, it.headers) }
    }

    suspend fun playQueue(context: Context, songs: List<Song>, start: Int) {
        val player = open(context).musicPlayer
        player.init(context)
        player.playQueue(songs, start)
    }

    /** Adds [song] to the queue, right after the one on when [next]; with nothing on, or only a station that was stopped, it plays. */
    suspend fun queue(context: Context, song: Song, next: Boolean) {
        val player = open(context).musicPlayer
        player.init(context)
        when {
            RadioStation.isRadio(player.state.value.song) && !player.isPlayingNow -> player.playQueue(listOf(song))
            next -> player.enqueueNext(song)
            else -> player.enqueue(song)
        }
    }

    /** [queue] from a menu, which is gone before Music has opened. */
    fun queueFromMenu(context: Context, song: Song, next: Boolean) {
        val app = context.applicationContext
        scope.launch { runCatching { queue(app, song, next) }.onFailure { Log.w("InAppMusic", "couldn't queue", it) } }
    }

    /** The song [id] at [at] in what comes next: plays it now, or with [remove] takes it off. */
    fun pick(id: String, at: Int, remove: Boolean) {
        val player = player ?: return
        if (remove) { if (player.removeUpcoming(id)) MusicRuntime.current?.musicPartyManager?.forgetAddition(id); return }
        val now = player.state.value
        val index = (now.index + 1 + at).takeIf { now.queue.getOrNull(it)?.videoId == id } ?: now.queue.indexOfFirst { it.videoId == id }
        if (index >= 0) player.jumpTo(index)
    }

    /** Whether the song [id] is in Liked Songs, here or on the YouTube account. */
    fun isLiked(id: String): Boolean = MusicRuntime.current?.let { music ->
        music.musicLibrary.isLiked(id) || music.musicAccountRepository.liked.value.any { it.videoId == id }
    } == true

    private fun queued(id: String) = player?.state?.value?.queue?.firstOrNull { it.videoId == id }

    /** Puts the song [id] of the queue into Liked Songs, or takes it out. */
    fun like(id: String, on: Boolean) { if (isLiked(id) != on) queued(id)?.let(MusicLikes::toggle) }

    /** The playlists made here, and whether the song [id] is in each. */
    fun playlistsWith(id: String): List<OnTvPlaylist> = MusicRuntime.current?.musicLibrary?.playlists?.value.orEmpty()
        .take(MOST_PLAYLISTS).map { list -> OnTvPlaylist(list.id, list.name, list.songs.any { it.videoId == id }) }

    /** Puts the song [id] of the queue into [playlist], a new one when it is empty, or takes it out. */
    fun inPlaylist(id: String, playlist: String, on: Boolean) {
        val library = MusicRuntime.current?.musicLibrary ?: return
        if (on) queued(id)?.let { library.addToPlaylist(playlist.ifEmpty { library.createPlaylist().id }, it) } else library.removeFromPlaylist(playlist, id)
    }

    /** The party guests add songs to, for a phone linked to this TV. */
    fun party(): OnTvParty = MusicRuntime.current?.musicPartyManager?.state?.value?.let { party ->
        OnTvParty(
            party.running, party.url, party.locked, party.requireApproval,
            party.pending.take(MOST_REQUESTS).map { PartyRequest(it.id, it.song.title, it.song.artist, it.guestName, it.song.thumbnailUrl) }, party.error
        )
    } ?: OnTvParty()

    /** The guest who added the song [id], while a party is on. */
    fun addedBy(id: String): String? = MusicRuntime.current?.musicPartyManager?.addedBy(id)

    suspend fun startParty(context: Context) = open(context).musicPartyManager.start(context)

    fun changeParty(change: PartyChange, id: String) {
        val party = MusicRuntime.current?.musicPartyManager ?: return
        when (change) {
            PartyChange.START -> Unit // [startParty]
            PartyChange.END -> party.stop()
            PartyChange.LOCK, PartyChange.UNLOCK -> party.setLocked(change == PartyChange.LOCK)
            PartyChange.ASK_FIRST, PartyChange.ASK_NOT -> party.setRequireApproval(change == PartyChange.ASK_FIRST)
            PartyChange.ACCEPT -> party.approvePending(id)
            PartyChange.DECLINE -> party.rejectPending(id)
        }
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
