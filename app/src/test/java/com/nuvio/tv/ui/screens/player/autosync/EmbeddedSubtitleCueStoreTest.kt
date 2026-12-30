package com.nuvio.tv.ui.screens.player.autosync

import com.nuvio.tv.ui.screens.player.SubtitleSyncCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The subtitle lines of videos watched earlier are let go of; the launcher runs for days. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class EmbeddedSubtitleCueStoreTest {

    private fun play(source: String, lines: Int = 5) {
        EmbeddedSubtitleCueStore.reset(source)
        record(source, lines)
    }

    private fun record(source: String, lines: Int = 5) = repeat(lines) { i ->
        EmbeddedSubtitleCueStore.record(source, "1", "en", null, 0, 0, SubtitleSyncCue(i * 1_000L, i * 1_000L + 900, "Line $i"))
    }

    private fun kept(source: String) = EmbeddedSubtitleCueStore.candidateTracks(source, "en")

    @Test
    fun `keeps the video playing and the one before, and drops older ones`() {
        play("a"); play("b"); play("c")
        assertTrue(kept("a").isEmpty())
        assertEquals(5, kept("b").single().cues.size)
        assertEquals(5, kept("c").single().cues.size)
    }

    @Test
    fun `lines read before a jump stay while the same video plays`() {
        play("d")
        EmbeddedSubtitleCueStore.beginNewGeneration("d", 600_000L)
        record("d")
        assertEquals(2, kept("d").size)
        play("e"); play("f")
        assertTrue(kept("d").isEmpty())
    }

    @Test
    fun `a line arriving late for a dropped video does not bring it back for good`() {
        play("g"); play("h"); play("i")
        record("g")
        play("j"); play("k")
        assertTrue(kept("g").isEmpty())
    }
}
