package com.nuvio.tv.music

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import com.nuvio.tv.music.spotifyweb.SpotifyTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** What the last sync left behind, so that the next one can tell what changed on which side. */
@Serializable
internal data class SpotifyLikesRecord(
    /** Liked on both sides: the Spotify track's id and the video id its song has here ([toPendingSong]'s until it was found). */
    val links: Map<String, String> = emptyMap(),
    /** Liked or unliked here, and Spotify wasn't told yet. */
    val waiting: List<Change> = emptyList(),
    /** When we liked a track on Spotify: its list may lag behind for a moment. */
    val likedAt: Map<String, Long> = emptyMap()
) {
    /** [tracks]: the song's Spotify tracks. None for a like whose track is still to be found. */
    @Serializable
    data class Change(val song: StoredSong, val liked: Boolean, val tracks: List<String> = emptyList())
}

/**
 * Keeps Liked Songs the same here and on Spotify. Songs liked on Spotify are added here, in Spotify's order and as Spotify
 * names them (their YouTube Music songs are found when they play), and one unliked there goes here too. From the sign-in
 * on, a like or unlike here is passed on to Spotify; songs liked here before that are not. Main thread.
 */
internal class MusicSpotifyLikes(
    private val spotify: Remote,
    private val finder: Finder,
    private val library: Library,
    record: SpotifyLikesRecord,
    private val now: () -> Long = System::currentTimeMillis,
    private val save: suspend (SpotifyLikesRecord) -> Unit
) {
    /** The Spotify account. */
    interface Remote {
        /** Every liked track, newest first; fails rather than leave some out. */
        suspend fun liked(): List<SpotifyTrack>
        /** The track that is [song], or null when Spotify doesn't have it. */
        suspend fun find(song: Song): String?
        suspend fun setLiked(tracks: List<String>, liked: Boolean)
    }

    /** The YouTube Music songs found before ([MusicSpotifyMatcher]), by Spotify id. */
    fun interface Finder {
        suspend fun remembered(tracks: List<SpotifyTrack>): Map<String, Song>
    }

    /** Liked Songs here. */
    fun interface Library {
        fun change(change: (List<StoredSong>) -> List<StoredSong>)
    }

    var record = record
        private set
    private val working = Mutex()
    /** Songs found while a change of theirs may be on its way: from the pending video id. */
    private val renamed = HashMap<String, Song>()

    /** Notes a like or unlike made here; [send] passes it on. */
    suspend fun changed(song: Song, liked: Boolean) {
        val (before, others) = record.waiting.partition { it.song.videoId == song.videoId }
        val undone = before.firstOrNull { liked && !it.liked } // Spotify never heard of the unlike.
        val tracks = if (liked) listOfNotNull(song.pendingSpotifyId) else tracksOf(song.videoId)
        val change = SpotifyLikesRecord.Change(song.toStored(), liked, tracks).takeIf { undone == null && (liked || tracks.isNotEmpty()) }
        record = record.copy(
            links = record.links - tracks.toSet() + undone?.tracks.orEmpty().associateWith { song.videoId },
            waiting = others + listOfNotNull(change)
        )
        save(record)
    }

    /** [track]'s YouTube Music song was found, and is in the library in its place now. */
    suspend fun found(track: String, song: Song) {
        val pending = pendingId(track)
        renamed[pending] = song
        val next = record.copy(
            links = if (record.links[track] == pending) record.links + (track to song.videoId) else record.links,
            waiting = record.waiting.map { it.now() }
        )
        if (next == record) return
        record = next
        save(record)
    }

    private fun SpotifyLikesRecord.Change.now() = renamed[song.videoId]?.let { copy(song = it.toStored()) } ?: this

    /** Tells Spotify what changed here. What fails is kept for the next time. */
    suspend fun send() = working.withLock { sendWaiting() }

    private suspend fun sendWaiting() {
        while (true) {
            val sent = record.waiting.firstOrNull() ?: return
            val tracks = when {
                sent.tracks.isNotEmpty() -> sent.tracks
                tracksOf(sent.song.videoId).isNotEmpty() -> emptyList()
                else -> listOfNotNull(spotify.find(sent.song.toSong()))
            }
            if (tracks.isNotEmpty()) spotify.setLiked(tracks, sent.liked)
            val change = sent.now()
            val id = change.song.videoId
            // The song may be here already as Spotify named it: once is enough.
            val twice = if (change.liked && change in record.waiting) tracks.mapNotNullTo(HashSet()) { record.links[it] } - id else emptySet()
            if (twice.isNotEmpty()) library.change { liked -> liked.filterNot { it.videoId in twice && it.toSong().isUnmatchedSpotify } }
            record = when {
                change in record.waiting -> record.copy(
                    waiting = record.waiting - change,
                    links = if (change.liked) record.links + tracks.associateWith { id } else record.links,
                    likedAt = if (change.liked) record.likedAt + tracks.associateWith { now() } else record.likedAt
                )
                // Changed back while Spotify was being told: tell it that too.
                tracks.isNotEmpty() -> record.copy(links = record.links - tracks.toSet(), waiting = record.waiting + change.copy(liked = !change.liked, tracks = tracks))
                else -> record
            }
            save(record)
        }
    }

    /** Brings both sides together; answers how many songs are liked on Spotify. */
    suspend fun sync(): Int = working.withLock {
        sendWaiting()
        val tracks = spotify.liked()
        relink(tracks)
        dropUnliked(tracks.mapTo(HashSet()) { it.id })
        addLengths(tracks)
        val unlinked = tracks.filter { it.id !in record.links }
        // Slow for thousands of songs, so not on the main thread; and before the rest, which nothing may come between.
        val keys = withContext(Dispatchers.Default) { unlinked.associate { it.id to MusicMatchKeys.song(it.title, it.artist) } }
        val known = finder.remembered(unlinked)
        val unliking = record.waiting.flatMapTo(HashSet()) { it.tracks }
        add(tracks, tracks.filter { it.id !in record.links && it.id !in unliking }.distinctBy { it.id }, known, keys)
        tracks.size
    }

    /** Another device of theirs found a song's YouTube Music one, and Setup Sync brought it in the place of the one linked here. */
    private suspend fun relink(tracks: List<SpotifyTrack>) {
        var here = emptyList<StoredSong>()
        library.change { it.also { here = it } }
        val ids = here.mapTo(HashSet()) { it.videoId }
        val lost = tracks.filter { record.links[it.id]?.let { id -> id !in ids } == true }
        if (lost.isEmpty()) return
        val linked = record.links.values.toHashSet()
        // Those keep Spotify's names, so they are the same to the letter.
        val free = here.filter { it.videoId !in linked && !it.toSong().isUnmatchedSpotify }.associateBy { it.title to it.artist }
        val again = lost.mapNotNull { track ->
            val id = pendingId(track.id).takeIf { it in ids } ?: free[track.title to track.artist]?.videoId
            id?.let { track.id to it }
        }
        if (again.isNotEmpty()) record = record.copy(links = record.links + again)
    }

    /** Songs that lost their length ([MusicSpotifyStore.forgetGuesses]) get Spotify's. */
    private fun addLengths(tracks: List<SpotifyTrack>) = library.change { liked ->
        if (liked.none { it.durationText == null }) return@change liked
        val named = tracks.associateBy { pendingId(it.id) }
        liked.map { song -> if (song.durationText != null) song else named[song.videoId]?.toPendingSong()?.toStored() ?: song }
    }

    /** Takes out what was liked on both sides and no longer is on Spotify, whose list is [ids]. */
    private suspend fun dropUnliked(ids: Set<String>) {
        val recent = record.likedAt.filterValues { now() - it in 0 until LAG_MS }
        // An empty list after a full one is more likely Spotify's mistake than a listener unliking everything.
        val gone = if (ids.isEmpty()) emptySet() else record.links.keys - ids - recent.keys
        val left = record.links - gone
        val songs = gone.mapNotNullTo(HashSet()) { record.links[it] } - left.values.toSet()
        if (songs.isNotEmpty()) library.change { liked -> liked.filterNot { it.videoId in songs } }
        record = record.copy(links = left, likedAt = recent)
        save(record)
    }

    /** Puts [new] in Liked Songs, each where Spotify has it among [tracks]: as the song found for it before, or as Spotify names it. [keys]: how each is compared with the songs here. */
    private suspend fun add(tracks: List<SpotifyTrack>, new: List<SpotifyTrack>, known: Map<String, Song>, keys: Map<String, String>) {
        if (new.isEmpty()) return
        val links = HashMap(record.links)
        library.change { liked ->
            // One liked here by hand is taken for Spotify's, not put beside it.
            val linked = record.links.values.toHashSet()
            val ids = liked.mapTo(HashSet()) { it.videoId }
            val own = liked.filter { it.videoId !in linked && !it.toSong().isUnmatchedSpotify }.associateByTo(HashMap()) { MusicMatchKeys.song(it.title, it.artist) }
            val songs = new.map { track ->
                val pending = track.toPendingSong()
                val mine = own[keys[track.id] ?: MusicMatchKeys.song(track.title, track.artist)]?.toSong()
                    ?.takeIf { it.title == track.title && it.artist == track.artist || sameLength(it, pending) }
                // Another device of theirs may have brought it here already, by way of Setup Sync.
                val song = (if (pending.videoId in ids) pending else known[track.id] ?: mine ?: pending).toStored()
                links[track.id] = song.videoId
                song
            }
            likedInOrder(liked, tracks.mapNotNull { links[it.id] }, songs)
        }
        record = record.copy(links = links)
        save(record)
    }

    private fun sameLength(a: Song, b: Song): Boolean {
        val lengths = listOf(a.durationMillis(), b.durationMillis())
        return 0L in lengths || abs(lengths[0] - lengths[1]) <= SAME_LENGTH_MS
    }

    private fun tracksOf(videoId: String) = record.links.filterValues { it == videoId }.keys.toList()

    private companion object {
        const val SAME_LENGTH_MS = 5_000L
        const val LAG_MS = 10 * 60_000L
    }
}

/** [liked] with [new] put in: each after the song before it in [order] (video ids, newest first), or first of all. */
internal fun likedInOrder(liked: List<StoredSong>, order: List<String>, new: List<StoredSong>): List<StoredSong> =
    inOrder(liked, order, new) { it.videoId }
