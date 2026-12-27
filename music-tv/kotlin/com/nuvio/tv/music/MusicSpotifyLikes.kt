package com.nuvio.tv.music

import com.music.bitchord.data.model.Song
import com.nuvio.tv.music.spotifyweb.SpotifyTrack
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** YouTube Music couldn't be asked, which is not the same as having no such song. */
internal class SearchFailed : IllegalStateException()

/** What the last sync left behind, so that the next one can tell what changed on which side. */
@Serializable
internal data class SpotifyLikesRecord(
    /** Liked on both sides: the Spotify track's id and the song's video id. */
    val links: Map<String, String> = emptyMap(),
    /** Tracks YouTube Music has no song for. */
    val missing: Set<String> = emptySet(),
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
 * Keeps Liked Songs the same here and on Spotify. Songs liked on Spotify are added here, in Spotify's order, and one unliked
 * there goes here too. From the sign-in on, a like or unlike here is passed on to Spotify; songs liked here before that are
 * not. Main thread.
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

    /** Finds YouTube Music songs ([MusicSpotifyMatcher]). */
    interface Finder {
        val pauseMs: Long
        suspend fun remembered(tracks: List<SpotifyTrack>): Map<String, Song>
        /** Null when there is none; [SearchFailed] when it couldn't be looked for. */
        suspend fun look(track: SpotifyTrack): Song?
        suspend fun save()
    }

    /** Liked Songs here. */
    fun interface Library {
        fun change(change: (List<StoredSong>) -> List<StoredSong>)
    }

    var record = record
        private set
    private val working = Mutex()

    /** Notes a like or unlike made here; [send] passes it on. */
    suspend fun changed(song: Song, liked: Boolean) {
        val (before, others) = record.waiting.partition { it.song.videoId == song.videoId }
        val undone = before.firstOrNull { liked && !it.liked } // Spotify never heard of the unlike.
        val tracks = if (liked) emptyList() else tracksOf(song.videoId)
        val change = SpotifyLikesRecord.Change(song.toStored(), liked, tracks).takeIf { undone == null && (liked || tracks.isNotEmpty()) }
        record = record.copy(
            links = record.links - tracks.toSet() + undone?.tracks.orEmpty().associateWith { song.videoId },
            waiting = others + listOfNotNull(change)
        )
        save(record)
    }

    /** Tells Spotify what changed here. What fails is kept for the next time. */
    suspend fun send() = working.withLock { sendWaiting() }

    private suspend fun sendWaiting() {
        while (true) {
            val change = record.waiting.firstOrNull() ?: return
            val id = change.song.videoId
            val tracks = when {
                change.tracks.isNotEmpty() -> change.tracks
                tracksOf(id).isNotEmpty() -> emptyList()
                else -> listOfNotNull(spotify.find(change.song.toSong()))
            }
            if (tracks.isNotEmpty()) spotify.setLiked(tracks, change.liked)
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

    /** Brings both sides together. [again]: also looks for the songs that weren't found before. [onProgress]: how many of how many are done. */
    suspend fun sync(again: Boolean, onProgress: (Int, Int) -> Unit) = working.withLock {
        sendWaiting()
        if (again) record = record.copy(missing = emptySet())
        val tracks = spotify.liked()
        val ids = tracks.mapTo(LinkedHashSet()) { it.id }
        dropUnliked(ids)
        val unliking = record.waiting.flatMapTo(HashSet()) { it.tracks }
        val new = tracks.filter { it.id !in record.links && it.id !in record.missing && it.id !in unliking }.distinctBy { it.id }
        val known = finder.remembered(new)
        add(tracks, known)
        val wanted = new.filter { it.id !in known }
        var done = tracks.size - wanted.size
        onProgress(done, tracks.size)

        val found = LinkedHashMap<String, Song>()
        var step = FIRST_STEP
        var failures = 0
        try {
            for (group in wanted.chunked(MusicSpotifyMatcher.AT_ONCE)) {
                val answers = coroutineScope { group.map { async { it to runCatchingSearch { finder.look(it) } } }.awaitAll() }
                val answered = answers.mapNotNull { (track, answer) -> answer?.let { track to it.song } }
                answered.forEach { (track, song) -> if (song != null) found[track.id] = song }
                record = record.copy(missing = record.missing + answered.filter { it.second == null }.map { it.first.id })
                done += group.size
                onProgress(done, tracks.size)
                // Nothing got an answer, time after time: YouTube wants a rest.
                failures = if (answered.isEmpty()) failures + 1 else 0
                if (failures >= GIVE_UP_AFTER) throw SearchFailed()
                // Ever larger portions: every change to Liked Songs has Home and Discover work out their rows again.
                if (found.size >= step) {
                    add(tracks, found)
                    found.clear()
                    step *= 2
                }
                delay(finder.pauseMs)
            }
        } finally {
            add(tracks, found)
        }
    }

    private class Answer(val song: Song?)

    private suspend fun runCatchingSearch(look: suspend () -> Song?): Answer? = try { Answer(look()) } catch (_: SearchFailed) { null }

    /** Takes out what was liked on both sides and no longer is on Spotify, whose list is [ids]. */
    private suspend fun dropUnliked(ids: Set<String>) {
        val recent = record.likedAt.filterValues { now() - it in 0 until LAG_MS }
        // An empty list after a full one is more likely Spotify's mistake than a listener unliking everything.
        val gone = if (ids.isEmpty()) emptySet() else record.links.keys - ids - recent.keys
        val left = record.links - gone
        val songs = gone.mapNotNullTo(HashSet()) { record.links[it] } - left.values.toSet()
        if (songs.isNotEmpty()) library.change { liked -> liked.filterNot { it.videoId in songs } }
        record = record.copy(links = left, missing = record.missing intersect ids, likedAt = recent)
        save(record)
    }

    /** Puts [found] (by track) in Liked Songs, each where Spotify has it among [tracks]. Not cancelled halfway. */
    private suspend fun add(tracks: List<SpotifyTrack>, found: Map<String, Song>) {
        if (found.isNotEmpty()) {
            val links = record.links + found.mapValues { it.value.videoId }
            library.change { liked -> likedInOrder(liked, tracks.mapNotNull { links[it.id] }, found.values.map { it.toStored() }) }
            record = record.copy(links = links)
        }
        withContext(NonCancellable) {
            save(record)
            finder.save()
        }
    }

    private fun tracksOf(videoId: String) = record.links.filterValues { it == videoId }.keys.toList()

    private companion object {
        const val FIRST_STEP = 20
        const val GIVE_UP_AFTER = 3
        const val LAG_MS = 10 * 60_000L
    }
}

/** [liked] with [new] put in: each after the song before it in [order] (video ids, newest first), or first of all. */
internal fun likedInOrder(liked: List<StoredSong>, order: List<String>, new: List<StoredSong>): List<StoredSong> {
    val present = liked.mapTo(HashSet()) { it.videoId }
    val adding = new.filter { it.videoId !in present }.associateBy { it.videoId }
    if (adding.isEmpty()) return liked
    // The new songs that follow each song here, and those before all of them ("").
    val following = HashMap<String, MutableList<StoredSong>>()
    var after = ""
    for (id in order.distinct()) {
        if (id in present) after = id else adding[id]?.let { following.getOrPut(after) { ArrayList() } += it }
    }
    return following[""].orEmpty() + liked.flatMap { listOf(it) + following[it.videoId].orEmpty() }
}
