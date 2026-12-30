package com.nuvio.tv.livetv.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnBackupsTest {
    private fun ch(key: String) = LiveChannel(key, "p", "P", key, null, null, null, "p/g", "G", 1, "https://example.invalid/$key")
    private val all = listOf("a", "b", "c", "d").associateWith(::ch)
    private fun OwnBackups.keys(key: String, vararg automatic: String) = apply(key, automatic.map(all::getValue), all::get).map { it.key }

    @Test fun yourOwnComeFirstAndCountBothWays() {
        val own = OwnBackups().withAdded("a", "c")
        assertEquals(listOf("c", "b"), own.keys("a", "b", "c"))
        assertEquals(listOf("a", "d"), own.keys("c", "d"))
        assertEquals(own, own.withAdded("c", "a"))
        assertEquals(OwnBackups(), own.withAdded("a", "a").without("c", "a"))
    }

    @Test fun aWrongMatchIsLeftOutBothWaysUntilItIsPutBack() {
        val own = OwnBackups().withAdded("a", "b").withNotSame("a", "b")
        assertEquals(listOf("c"), own.keys("a", "b", "c"))
        assertEquals(listOf("c"), own.keys("b", "a", "c"))
        assertEquals(listOf("b", "c"), own.without("b", "a").keys("a", "b", "c"))
        assertEquals(listOf("b", "c"), own.withAdded("a", "b").keys("a", "c", "b"))
    }

    @Test fun copiesInGroupsCountAsTheirOriginalAndMissingChannelsAreSkipped() {
        val copy = ChannelPlacement.keyFor("a", "custom")
        val own = OwnBackups().withAdded(copy, "b").withAdded("a", "gone")
        assertEquals(listOf("b"), own.keys(copy))
        assertEquals(listOf("b"), own.keys("a", "a"))
    }

    @Test fun aStationSplitsOnlyWhereYouSaidSo() {
        val copies = all.values.toList()
        assertEquals(listOf(copies), OwnBackups().split(copies))
        val sets = OwnBackups().withNotSame("a", "c").split(copies)
        assertEquals(listOf(listOf("a", "b", "d"), listOf("c")), sets.map { set -> set.map { it.key } })
    }

    @Test fun renamedAndDeletedChannelsMoveInFrontAndInTheLists() {
        val map = mapOf("a" to listOf("b", "x"), "x" to listOf("c"), "b" to listOf("c"))
        val moved = OwnBackups.mapKeys(map) { k -> if (k == "x") null else if (k == "b") "n" else k }
        assertEquals(mapOf("a" to listOf("n"), "n" to listOf("c")), moved)
        assertTrue(OwnBackups.mapKeys(mapOf("a" to listOf("x"))) { it.takeUnless { k -> k == "x" } }.isEmpty())
    }
}
