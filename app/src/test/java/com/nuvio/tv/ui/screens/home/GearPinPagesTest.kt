package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.model.LiveTvSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GearPinPagesTest {
    @Test
    fun `every page can be pinned until it is switched off`() {
        assertEquals(GearPage.entries, GearPage.available(LiveTvSettings(), sportsOn = true, DiscoverLocation.IN_SEARCH))

        val off = GearPage.available(
            LiveTvSettings(showInSidebar = false, sideMenuHidden = SideMenuPages.withHidden("", SideMenuPages.MUSIC, off = true)),
            sportsOn = false,
            DiscoverLocation.OFF
        )
        val gone = setOf(GearPage.MUSIC, GearPage.RADIO, GearPage.RECORDINGS, GearPage.SPORTS, GearPage.DISCOVER)
        assertEquals(GearPage.entries - gone, off)
    }

    @Test
    fun `a pin is found again as its page, an app is not a page`() {
        GearPage.entries.forEach { assertEquals(it, GearPage.of(it.pinId)) }
        assertNull(GearPage.of("com.netflix.ninja"))
    }

    @Test
    fun `the Live TV guide is not a pin, one from before is no page`() {
        assertNull(GearPage.of("nuvio:" + SideMenuPages.LIVE_TV))
    }
}
