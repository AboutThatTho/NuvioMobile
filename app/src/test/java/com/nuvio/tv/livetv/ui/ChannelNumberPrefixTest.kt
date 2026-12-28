package com.nuvio.tv.livetv.ui

import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.OwnBackups
import com.nuvio.tv.livetv.player.BackupIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelNumberPrefixTest {
    private fun feed(provider: Int, name: String) = LiveChannel(
        "$provider/$name", "p$provider", "P$provider", name, null, null, null, "p$provider/s", "Sports", provider, "https://example.invalid/$provider/$name"
    )

    @Test fun theProvidersNumberIsLeftOut() {
        for (name in listOf("101 ESPN", "1001 ESPN", "7. ESPN", "12) ESPN HD", "205 | ESPN HD", "205|ESPN", "101 - ESPN", "101: ESPN (Backup)",
            "101 US: ESPN", "US: 101 ESPN", "UK | 205. ESPN 4K"))
            assertEquals(name, "espn", backupName(name))
        assertEquals("skysports1", backupName("402 Sky Sports 1"))
    }

    @Test fun numbersThatBelongToTheNameStay() {
        for ((name, expected) in mapOf("5 USA" to "5usa", "24 Kitchen" to "24kitchen", "7 - Perth" to "7perth", "360 Sports" to "360sports",
            "1990 Hits" to "1990hits", "102.5 Kiss" to "1025kiss", "3sat" to "3sat", "101" to "101", "101 202" to "101202",
            "101 FOX HD" to "101fox", "ESPN 2" to "espn2"))
            assertEquals(name, expected, backupName(name))
        assertNotEquals(backupName("Sky Sports 1"), backupName("Sky Sports 2"))
    }

    @Test fun theIndexAndGroupedStationsFindNumberedCopies() {
        val feeds = listOf(feed(1, "101 ESPN"), feed(2, "205 | ESPN HD"), feed(3, "ESPN"), feed(3, "ESPN 2"))
        val index = BackupIndex(feeds)
        val normalize = backupNameNormalizer()
        feeds.indices.reversed().forEach { index.add(it, normalize) }
        assertEquals(feeds.take(3), index.find("espn"))
        val options = LiveTvSettings(groupDuplicateChannels = true)
        val stations = GuideStations.build(feeds, options, listOf("p1", "p2", "p3"))
        assertEquals(feeds.take(3).toSet(), stations.backups(feeds[0].key)!!.toSet())
        // Marked as not the same: a row of its own, and its other copies still know it.
        val own = OwnBackups().withNotSame(feeds[0].key, feeds[1].key)
        val split = GuideStations.build(feeds, options, listOf("p1", "p2", "p3"), own = own)
        val rows = split.rows(feeds).channels
        assertEquals(3, rows.size)
        assertTrue(feeds[1] in rows)
        assertEquals(3, split.backups(feeds[1].key)!!.size)
    }

    @Test fun theClosestNamesComeFirstAndSearchLooksEverywhere() {
        val feeds = listOf(feed(1, "Cooking"), feed(2, "Sky Sport Main Event"), feed(3, "Sky Sports Main Event FHD"), feed(4, "Sky News"))
        fun rank(query: String) = rankBackupChoices("Sky Sports Main Event", query, feeds, { it.sourceName }).map { it.channel }
        assertEquals(listOf(feeds[2], feeds[1]), rank("").take(2))
        assertTrue(feeds[0] !in rank(""))
        assertEquals(listOf(feeds[0]), rank("cook p1"))
    }
}
