package com.nuvio.tv.music

import com.music.bitchord.data.lyrics.EnhancedLrc
import com.music.bitchord.data.lyrics.LrcLib
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.withSungEnds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricGapsTest {
    private val verse = "A line of about thirty letters"

    /** Lines of one length, starting at these seconds. */
    private fun song(vararg seconds: Int) = seconds.map { LyricLine(it * 1_000L, verse) }

    @Test
    fun `a line before a two minute break is done in seconds and the next one waits unsung`() {
        val lines = song(0, 5, 10, 15, 135, 140, 145).withSungEnds()
        val before = lines[3]
        assertEquals(15_000L, before.timeMs)
        assertEquals(1f, before.sungShare(22_000L))
        assertTrue(before.sungShare(17_000L) in 0.2f..0.6f)
        assertEquals(3, lyricInFocus(lines, 16_000L))
        assertEquals(4, lyricInFocus(lines, 60_000L))
        assertEquals(0f, readLines(lines)[4].sungShare(60_000L))
        assertEquals(1, lines.count { it.isGap })
    }

    @Test
    fun `lines sung one after another have no break and light up until the next`() {
        val lines = song(0, 5, 10, 16, 21).withSungEnds()
        assertTrue(lines.none { it.isGap })
        assertEquals(listOf(5_000L, 10_000L, 16_000L, 21_000L), lines.dropLast(1).map { it.sungUntilMs })
    }

    @Test
    fun `a slow song keeps its slow lines`() {
        assertTrue(song(0, 11, 22, 33, 45).withSungEnds().none { it.isGap })
    }

    @Test
    fun `ends and breaks that the source states are kept`() {
        val stated = listOf(LyricLine(0L, verse, sungUntilMs = 9_000L), LyricLine(60_000L, verse), LyricLine(63_000L, verse))
        assertEquals(listOf(0L, 9_000L, 60_000L, 63_000L), stated.withSungEnds().map { it.timeMs })
        val lrc = LrcLib.parseLrc("[00:01.00]$verse\n[00:13.00]\n[01:00.00]$verse\n[01:03.00]$verse").withSungEnds()
        assertEquals(listOf(1_000L, 13_000L, 60_000L, 63_000L), lrc.map { it.timeMs })
        assertEquals(13_000L, lrc.first().sungUntilMs)
        assertEquals(lrc, lrc.withSungEnds())
    }

    @Test
    fun `the last word of a line timed by word doesn't stretch over the break`() {
        val lines = EnhancedLrc.parse(
            "[00:01.00]<00:01.00>One <00:02.00>two <00:03.00>three\n[00:05.00]<00:05.00>Four <00:06.00>five <00:07.00>six\n" +
                "[02:00.00]<02:00.00>Seven <02:01.00>eight <02:02.00>nine\n[02:04.00]<02:04.00>Ten"
        ).withSungEnds()
        val before = lines[1]
        assertTrue("ends at ${before.endMs}", before.endMs in 8_000L..13_000L)
        assertEquals(1f, before.sungShare(14_000L))
        assertTrue(lines[2].isGap)
        assertEquals(2, lyricInFocus(lines, 60_000L))
    }
}
