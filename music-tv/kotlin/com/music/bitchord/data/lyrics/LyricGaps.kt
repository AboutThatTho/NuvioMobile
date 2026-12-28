/*
 * BitChord by Kushagra Singh and contributors, via Nuvio One. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/music/bitchord/data/lyrics/LyricGaps.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.bitchord.data.lyrics

/** Shorter instrumental breaks aren't worth interrupting the line for. */
internal const val MIN_GAP_MS = 4_000L

/**
 * Marks the instrumental stretches with blank lines, the way an LRC file
 * marks them with a bare timestamp.
 *
 * A break is only drawn where the line before it says when its singing
 * stopped — see [LyricLine.hasKnownEnd]. Given that, the note appears the
 * moment the vocal ends rather than several seconds later once the next line
 * was due, which is the whole advantage over [LrcLib.parseLrc]'s stamp-to-stamp
 * guess. Without it there is nothing to measure silence against: the distance
 * to the next stamp is the line's own slot, and treating that as a break puts a
 * note after every single line of a line-synced source.
 */
internal fun List<LyricLine>.withInstrumentalGaps(): List<LyricLine> {
    if (isEmpty()) return this
    val out = ArrayList<LyricLine>(size + 4)
    // Nothing stands for the intro, so give the run-up its own break.
    if (first().timeMs >= MIN_GAP_MS) out += LyricLine(0L, "")
    forEachIndexed { index, line ->
        out += line
        val next = getOrNull(index + 1) ?: return@forEachIndexed
        if (!line.hasKnownEnd) return@forEachIndexed
        val silence = next.timeMs - line.endMs
        // A marker sharing its line's stamp could never be reached: the cursor
        // takes the last line whose stamp has passed, so the note would sit on
        // top of the line it belongs to and the words would never light up.
        if (silence >= MIN_GAP_MS && line.endMs > line.timeMs) out += LyricLine(line.endMs, "")
    }
    return out
}

/**
 * Gives every timed line an end, then marks the instrumental breaks after them. A source that only says when a line
 * starts leaves the next line's start as its end, so one short line would light up for as long as the break lasts.
 * Those lines get the time their length takes at this song's own pace; ends a source does state are kept.
 */
internal fun List<LyricLine>.withSungEnds(): List<LyricLine> {
    val paces = mapIndexedNotNull { index, line ->
        val next = getOrNull(index + 1)
        if (line.isGap || next == null) return@mapIndexedNotNull null
        val sungMs = (if (line.endsBefore(next)) line.endMs else next.timeMs) - line.timeMs
        if (sungMs > 0) sungMs.toDouble() / line.text.length else null
    }.sorted()
    // The middle one, so that a few lines with a break after them don't count.
    val pace = (paces.getOrNull((paces.size - 1) / 2) ?: MAX_MS_PER_CHAR).coerceAtMost(MAX_MS_PER_CHAR)

    return mapIndexed { index, line ->
        val next = getOrNull(index + 1)
        when {
            line.isGap || (line.hasKnownEnd && (next == null || line.endsBefore(next))) -> line
            // A blank stamp says where the singing stops.
            next?.isGap == true && !line.isWordSynced -> line.copy(sungUntilMs = next.timeMs)
            else -> {
                val lengthMs = (line.text.length * pace * SLOWER_THAN_USUAL).toLong().coerceAtLeast(MIN_SUNG_MS)
                line.endingBy(line.timeMs + lengthMs, next?.timeMs ?: Long.MAX_VALUE)
            }
        }
    }.withInstrumentalGaps()
}

private fun LyricLine.endsBefore(next: LyricLine) = hasKnownEnd && endMs < next.timeMs

/** This line, sung until [guessMs] at the latest and never past [nextMs]; its last word keeps at least [MIN_SUNG_MS]. */
private fun LyricLine.endingBy(guessMs: Long, nextMs: Long): LyricLine {
    val last = words.lastOrNull() ?: return copy(sungUntilMs = minOf(guessMs, nextMs))
    val end = minOf(last.endMs, maxOf(guessMs, last.startMs + MIN_SUNG_MS))
    val syllables = last.syllables.map { it.copy(endMs = maxOf(it.startMs, minOf(it.endMs, end))) }
    return copy(words = words.dropLast(1) + last.copy(endMs = end, syllables = syllables))
}

/** The slowest pace a line without an end is given: a slow ballad's. */
private const val MAX_MS_PER_CHAR = 400.0

/** How much longer than the song's usual pace a line may take before the rest counts as music. */
private const val SLOWER_THAN_USUAL = 1.3

/** Even a line of one word may be held this long. */
private const val MIN_SUNG_MS = 3_000L
