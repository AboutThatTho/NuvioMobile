package com.nuvio.tv.thor.ds

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the picture and the remote go on a foldable. */
class FoldLayoutTest {
    @Test fun noFoldChangesNothing() = assertEquals(FoldMode.None, foldLayout(1080, 2400, null).mode)

    @Test fun tabletopSplitsAcrossTheFold() {
        val l = foldLayout(2176, 1812, FoldInfo(0, 900, 2176, 912, vertical = false, halfOpened = true, separating = false))
        assertEquals(FoldMode.Split, l.mode)
        assertEquals(Box4(0, 0, 2176, 900), l.picture)
        assertEquals(Box4(0, 912, 2176, 1812), l.pane)
    }

    @Test fun bookPutsTheRemoteOnTheRight() {
        val l = foldLayout(1812, 2176, FoldInfo(900, 0, 912, 2176, vertical = true, halfOpened = true, separating = false))
        assertEquals(Box4(0, 0, 900, 2176), l.picture)
        assertEquals(Box4(912, 0, 1812, 2176), l.pane)
    }

    @Test fun duoHingeIsLeftEmpty() {
        val l = foldLayout(2784, 1800, FoldInfo(1350, 0, 1434, 1800, vertical = true, halfOpened = false, separating = true))
        assertEquals(FoldMode.Split, l.mode)
        assertEquals(1350, l.picture.right)
        assertEquals(1434, l.pane.left)
    }

    @Test fun flatIsFullScreenWithASheet() {
        val l = foldLayout(1812, 2176, FoldInfo(900, 0, 900, 2176, vertical = true, halfOpened = false, separating = false))
        assertEquals(FoldMode.Sheet, l.mode)
        assertEquals(Box4(0, 0, 1812, 2176), l.picture)
    }
}
