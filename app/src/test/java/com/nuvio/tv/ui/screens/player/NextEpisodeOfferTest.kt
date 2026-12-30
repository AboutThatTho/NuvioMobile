package com.nuvio.tv.ui.screens.player

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.data.local.NextEpisodeThresholdMode
import com.nuvio.tv.data.repository.SkipInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A 45-minute episode with four minutes of credits, and Next Episode set to 99%. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NextEpisodeOfferTest {
    private val end = 2_700_000L
    private fun part(from: Int, to: Int, type: String = "outro") = SkipInterval(from.toDouble(), to.toDouble(), type, "introdb")

    private fun open(second: Int, vararg parts: SkipInterval, usual: Long? = null) =
        NextEpisodeOffer.isOpen(second * 1_000L, end, parts.toList(), usual, NextEpisodeThresholdMode.PERCENTAGE, 99f, 2f)

    @Test fun `the button comes with the marked credits, though a little video follows`() {
        assertFalse(open(2_419, part(2_420, 2_650)))
        assertTrue(open(2_420, part(2_420, 2_650)))
        assertTrue(open(2_420, part(2_420, 2_700)))
        val starts = PlayerNextEpisodeRules.shouldShowNextEpisodeCard(2_500_000L, end, listOf(part(2_420, 2_650)), NextEpisodeThresholdMode.PERCENTAGE, 99f, 2f)
        assertFalse("it doesn't start by itself yet", starts)
    }

    @Test fun `it waits for a scene after the credits, marked or likely`() {
        assertFalse(open(2_500, part(2_420, 2_600), part(2_620, 2_680, "post-credits")))
        assertTrue(open(2_680, part(2_420, 2_600), part(2_620, 2_680, "post-credits")))
        assertFalse("two minutes follow", open(2_500, part(2_420, 2_580)))
    }

    @Test fun `without marks it comes where the show's credits usually start`() {
        assertFalse(open(2_500))
        assertFalse(open(2_459, usual = 240_000L))
        assertTrue(open(2_460, usual = 240_000L))
        assertFalse("its own marks count first", open(2_500, part(2_600, 2_700), usual = 240_000L))
    }

    @Test fun `only credits that run to the end are remembered`() {
        assertEquals(280_000L, NextEpisodeOffer.creditsLengthMs(listOf(part(2_420, 2_650)), end))
        assertNull(NextEpisodeOffer.creditsLengthMs(listOf(part(2_420, 2_500)), end))
        assertNull(NextEpisodeOffer.creditsLengthMs(listOf(part(2_420, 2_600), part(2_620, 2_680, "post-credits")), end))
        assertNull(NextEpisodeOffer.creditsLengthMs(listOf(part(60, 150)), end))
        assertNull(NextEpisodeOffer.creditsLengthMs(emptyList(), end))
    }

    @Test fun `the shortest of a show's last three episodes counts`() {
        val credits = UsualCredits(ApplicationProvider.getApplicationContext())
        assertNull(credits.of("tt1"))
        listOf(100_000L, 240_000L, 200_000L, 260_000L).forEach { credits.add("tt1", it) }
        assertEquals(200_000L, credits.of("tt1"))
        assertNull(credits.of("tt2"))
    }
}
