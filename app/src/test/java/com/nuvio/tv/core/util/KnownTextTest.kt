package com.nuvio.tv.core.util

import com.nuvio.tv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KnownTextTest {
    @Test
    fun everyMessageMatchesItself() {
        for ((english, id) in KnownText.messages) {
            val parts = List(english.split("%s").size - 1) { "part$it" }
            var sample = english
            for (part in parts) sample = sample.replaceFirst("%s", part)
            assertEquals(english, id to parts, KnownText.match(sample))
        }
    }

    @Test
    fun aComposedRecordingProblemPeelsFromTheOutside() {
        val dropped = "The connection dropped (timeout)"
        val busy = "$dropped while this box was playing another channel from the same provider " +
            "(many accounts allow only one connection at a time)"
        val (outer, outerParts) = KnownText.match("$busy; it reconnected where it could")!!
        assertEquals(R.string.iptv_problem_reconnected, outer)
        val (middle, middleParts) = KnownText.match(outerParts.single())!!
        assertEquals(R.string.iptv_problem_other_channel, middle)
        assertEquals(R.string.iptv_problem_dropped to listOf("timeout"), KnownText.match(middleParts.single()))
    }

    @Test
    fun otherWordsAreLeftAlone() {
        assertNull(KnownText.match("Some provider's own message"))
    }
}
