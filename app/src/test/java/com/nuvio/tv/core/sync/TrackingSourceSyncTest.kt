package com.nuvio.tv.core.sync

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackingSourceSyncTest {
    private fun settings(vararg values: Pair<String, String>) = JsonObject(values.associate { (key, value) ->
        key to JsonObject(mapOf("type" to JsonPrimitive("string"), "value" to JsonPrimitive(value)))
    })

    @Test
    fun `a device's own fallback is not what the account gets`() {
        val fellBack = settings(
            "watch_progress_source" to "NUVIO_SYNC", "remembered_watch_progress_source" to "SIMKL",
            "library_source_mode" to "LOCAL", "remembered_library_source_mode" to "TRAKT", "rating_source" to "TRAKT"
        )
        val choice = settings("watch_progress_source" to "SIMKL", "library_source_mode" to "TRAKT", "rating_source" to "TRAKT")

        assertEquals(choice, TrackingSourceSync.chosen(fellBack))
        assertEquals(choice, TrackingSourceSync.chosen(TrackingSourceSync.toAccount(fellBack)))
    }

    @Test
    fun `Nuvio chosen by hand stays, and blanks a remembered source the account still has`() {
        val byHand = settings("watch_progress_source" to "NUVIO_SYNC", "library_source_mode" to "LOCAL")
        val account = settings("remembered_watch_progress_source" to "TRAKT", "remembered_library_source_mode" to "TRAKT")

        val merged = JsonObject(account + TrackingSourceSync.toAccount(byHand))

        assertEquals(byHand, TrackingSourceSync.chosen(merged))
    }

    @Test
    fun `a chosen service wins over an older remembered one`() {
        assertEquals(
            settings("watch_progress_source" to "SIMKL"),
            TrackingSourceSync.chosen(settings("watch_progress_source" to "SIMKL", "remembered_watch_progress_source" to "TRAKT"))
        )
    }

    @Test
    fun `an older version's fallback in the account never overrules a device's own value`() {
        val old = settings("watch_progress_source" to "NUVIO_SYNC", "remembered_watch_progress_source" to "TRAKT", "library_source_mode" to "SIMKL")

        assertTrue(TrackingSourceSync.unclear(old, "watch_progress_source"))
        assertTrue(TrackingSourceSync.unclear(old, "remembered_watch_progress_source"))
        assertFalse(TrackingSourceSync.unclear(old, "library_source_mode"))
        assertFalse(TrackingSourceSync.unclear(old, "rating_source"))
        assertFalse(TrackingSourceSync.unclear(TrackingSourceSync.toAccount(old), "watch_progress_source"))
    }

    @Test
    fun `nothing is made up for a device that never chose`() {
        assertEquals(settings(), TrackingSourceSync.toAccount(settings()))
    }

    @Test
    fun `a remembered source follows its source's sharing rule`() {
        assertEquals("library_source_mode", TrackingSourceSync.ruledBy("remembered_library_source_mode"))
        assertEquals("rating_source", TrackingSourceSync.ruledBy("rating_source"))
    }
}
