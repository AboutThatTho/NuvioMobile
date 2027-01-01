package com.nuvio.tv.core.party

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The look exchange's rules, as two Thors in one party would meet them (no network: the events arrive as given). */
class PartyLooksTest {
    private var clock = 0L
    private val looks = PartyLooks { clock }

    @Test fun lookBeforeItsSenderIsOnTheRoster() {
        looks.roster(setOf("me"))
        looks.receive("maya", "6,2,3,2,0", 1)          // her look beats the roster refresh
        assertEquals(emptyMap<String, String>(), looks.visible())
        clock = 4_000L
        looks.roster(setOf("me", "maya"))               // the refresh lands
        assertEquals(mapOf("maya" to "6,2,3,2,0"), looks.visible())
        assertTrue(looks.missing("me").isEmpty())
    }

    @Test fun lostFirstLookIsAskedFor() {
        looks.roster(setOf("me", "dre"))
        assertEquals(setOf("dre"), looks.missing("me"))  // the first send was lost: dre is asked again
        looks.receive("dre", "7,4,0,4,2", 5)             // the retry's answer
        assertTrue(looks.missing("me").isEmpty())
    }

    @Test fun olderRevisionNeverReplacesNewer() {
        looks.roster(setOf("me", "sam"))
        looks.receive("sam", "4,0,4,0,2", 20)
        assertFalse(looks.receive("sam", "1,1,1,1,1", 19)) // a late, older outfit
        assertEquals("4,0,4,0,2", looks.visible()["sam"])
        looks.receive("sam", "4,0,4,3,2", 21)             // quick changes, in order
        assertEquals("4,0,4,3,2", looks.visible()["sam"])
    }

    @Test fun oldClientsWithoutRevisionsStillCount() {
        looks.roster(setOf("me", "kai"))
        assertTrue(looks.receive("kai", "5,6,7,6,4", 0))
        assertEquals("5,6,7,6,4", looks.visible()["kai"])
    }

    @Test fun leavingAndRejoiningUnderANewId() {
        looks.roster(setOf("me", "liv"))
        looks.receive("liv", "0,5,5,5,0", 3)
        looks.left("liv")
        assertEquals(emptyMap<String, String>(), looks.visible())
        looks.roster(setOf("me", "liv2"))                 // back, as someone new
        assertEquals(setOf("liv2"), looks.missing("me"))
        looks.receive("liv2", "0,5,5,5,0", 1)             // a fresh session's revisions start over
        assertEquals("0,5,5,5,0", looks.visible()["liv2"])
    }

    @Test fun unmatchedLooksExpireAndNewPartyStartsClean() {
        looks.roster(setOf("me"))
        looks.receive("ghost", "1,1,1,1,1", 1)
        clock = PartyLooks.PENDING_MS + 1
        looks.roster(setOf("me", "ivy"))
        looks.roster(setOf("me", "ivy", "ghost"))         // listed only after the look expired
        assertEquals(emptyMap<String, String>(), looks.visible())
        looks.receive("ivy", "2,7,6,7,2", 1)
        looks.clear()                                      // the party ended; a new one starts empty
        looks.roster(setOf("me", "ivy"))
        assertEquals(emptyMap<String, String>(), looks.visible())
    }

    @Test fun badFormatIsIgnored() {
        looks.roster(setOf("me", "x"))
        assertFalse(looks.receive("x", "1,2,3", 1))
        assertFalse(looks.receive("x", "a,b,c,d,e", 1))
        assertFalse(looks.receive("x", "100,1,1,1,1", 1))
    }
}
