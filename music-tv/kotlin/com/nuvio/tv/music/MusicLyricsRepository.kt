/*
 * Nuvio One by zoga2o3-ops and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicLyricsRepository.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import com.music.bitchord.data.lyrics.BetterLyrics
import com.music.bitchord.data.lyrics.BiniLyrics
import com.music.bitchord.data.lyrics.LrcLib
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.YouTubeMusicLyrics
import com.music.bitchord.data.lyrics.YouTubeTranscriptLyrics
import com.music.bitchord.data.lyrics.artistForLyricsSearch
import com.music.bitchord.data.lyrics.forLyricsSearch
import com.music.bitchord.data.lyrics.withSungEnds
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Lyrics for a track: BitChord's word-synced providers first, then line-synced LRCLIB and YouTube.
 *
 * BiniLyrics and BetterLyrics return Apple Music TTML with per-word timing; LRCLIB is
 * line-synced; YouTube Music's Lyrics tab and transcript are the last resort for tracks the
 * catalogues don't have. All providers are asked concurrently and ranked in that order, with
 * lyrics made for another version of the song (by its length) after those that fit.
 */
object MusicLyricsRepository {
    data class Lyrics(
        val source: String,
        val lines: List<LyricLine>,
        /** How long the recording is that these were timed to, where the source says so. */
        val durationMs: Long? = null
    ) {
        val hasTiming: Boolean get() = lines.any { it.timeMs > 0L }
        val wordSynced: Boolean get() = lines.any { it.isWordSynced }
    }

    /** What was found so far, best first. The first one stays first when [done] brings the others. */
    data class Search(val found: List<Lyrics>, val done: Boolean)

    const val CAPTIONS = "Captions"
    private const val PROVIDER_TIMEOUT_MS = 5_000L
    private const val YOUTUBE_TIMEOUT_MS = 4_000L

    private val cache = ConcurrentHashMap<String, List<Lyrics>>()

    /** The best lyrics as soon as they are certain, then every source that has some. */
    fun search(song: Song): Flow<Search> = channelFlow {
        cache[song.videoId]?.let {
            send(Search(it, done = true))
            return@channelFlow
        }
        val title = song.title.forLyricsSearch()
        val artist = song.artist.artistForLyricsSearch()
        val durationMs = song.durationMillis()
        val album = song.albumName

        fun ask(source: String, timeoutMs: Long, get: suspend () -> Lyrics?): Deferred<Lyrics?> = async {
            withTimeoutOrNull(timeoutMs) { runCatching { get() }.getOrNull() }
                ?.takeIf { found -> found.lines.any { it.text.isNotBlank() } }
                ?.let { found -> found.copy(source = source, lines = if (found.lines.any { it.timeMs > 0L }) found.lines.withSungEnds() else found.lines) }
        }
        fun plain(lines: List<LyricLine>?) = lines?.let { Lyrics("", it) }

        val asked = listOf(
            ask("Apple Music · BiniLyrics", PROVIDER_TIMEOUT_MS) {
                BiniLyrics.lyrics(title, artist, durationMs, album)?.let { Lyrics("", it.lines, it.durationSeconds?.times(1000L)) }
            },
            ask("BetterLyrics", PROVIDER_TIMEOUT_MS) { plain(BetterLyrics.lyrics(title, artist, durationMs, album)) },
            ask("LRCLIB", PROVIDER_TIMEOUT_MS) {
                LrcLib.lyrics(title, artist, durationMs)?.let { Lyrics("", it.lines, it.durationMs) }
            },
            ask(CAPTIONS, YOUTUBE_TIMEOUT_MS) { plain(YouTubeTranscriptLyrics.lyrics(song.videoId)) },
            ask("YouTube Music", YOUTUBE_TIMEOUT_MS) { plain(YouTubeMusicLyrics.lyrics(song.videoId)) }
        )
        val found = mutableListOf<Lyrics>()
        var shown = false
        asked.forEachIndexed { index, answer ->
            answer.await()?.let(found::add)
            if (shown) return@forEachIndexed
            // Nothing still to come can be better than this one.
            val best = rankLyrics(found, durationMs).firstOrNull() ?: return@forEachIndexed
            if (best.fits(durationMs) && (best.wordSynced || index >= 1)) {
                shown = true
                send(Search(listOf(best), done = false))
            }
        }
        val all = rankLyrics(found, durationMs)
        if (all.isNotEmpty()) cache[song.videoId] = all
        send(Search(all, done = true))
    }
}

/** How far a recording's length may be off before its lyrics are taken to be for another version. */
private const val SAME_VERSION_MS = 5_000L

/** Whether these lyrics can be for a song this long. True when there is nothing to tell by. */
internal fun MusicLyricsRepository.Lyrics.fits(songMs: Long): Boolean {
    if (songMs <= 0L) return true
    if (durationMs != null && durationMs > 0L && abs(durationMs - songMs) > SAME_VERSION_MS) return false
    return (lines.lastOrNull { !it.isGap }?.timeMs ?: 0L) <= songMs
}

/** Best first, each timing once: [found] is in the providers' order, which decides between equals. */
internal fun rankLyrics(found: List<MusicLyricsRepository.Lyrics>, songMs: Long): List<MusicLyricsRepository.Lyrics> =
    found.sortedWith(compareBy({ !it.fits(songMs) }, { !it.wordSynced }))
        .fold(emptyList()) { kept, next -> if (kept.any { it.sameTimingAs(next) }) kept else kept + next }

/** Two sources often pass on the same lyrics; switching between those would change nothing. */
private fun MusicLyricsRepository.Lyrics.sameTimingAs(other: MusicLyricsRepository.Lyrics): Boolean {
    if (hasTiming != other.hasTiming) return false
    if (!hasTiming) return true
    val mine = readLines(lines)
    val theirs = readLines(other.lines)
    return abs(mine.first().timeMs - theirs.first().timeMs) < 300L && abs(mine.last().timeMs - theirs.last().timeMs) < 300L
}
