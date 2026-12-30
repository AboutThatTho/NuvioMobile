package com.nuvio.sabr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;

import org.junit.Test;

public class SabrStartTest {
    private static final long PLACE = 67_000_000;

    @Test
    public void aVideoGoesOnFromTheFirstPictureOfItsSegment() {
        SabrStart start = new SabrStart(PLACE);

        assertEquals(C.TIME_UNSET, start.decide(C.TIME_UNSET));
        assertTrue(start.isOpen());
        assertEquals(65_065_000, start.decide(65_065_000));
        assertFalse(start.isOpen());
        assertEquals("told once", C.TIME_UNSET, start.decide(65_065_000));
    }

    @Test
    public void theSoundIsAskedForFromBeforeASegment() {
        assertEquals(61_000_000, new SabrStart(PLACE).soundFromUs());
        assertEquals(0, new SabrStart(2_000_000).soundFromUs());
    }

    @Test
    public void thePlaceStaysWhereStartingEarlierGainsNothing() {
        assertEquals("a picture just before it", C.TIME_UNSET, new SabrStart(PLACE).decide(PLACE - 200_000));
        assertEquals("on a picture", C.TIME_UNSET, new SabrStart(PLACE).decide(PLACE));
        assertEquals("no sound that early", C.TIME_UNSET, new SabrStart(PLACE).decide(PLACE - 7_000_000));
    }

    @Test
    public void captionsPickedBeforeTheFirstPictureChangeNothing() {
        SabrStart start = new SabrStart(PLACE);
        start.selectAgain(true, PLACE);
        assertEquals(65_065_000, start.decide(65_065_000));

        SabrStart elsewhere = new SabrStart(PLACE);
        elsewhere.selectAgain(true, PLACE + 1_000_000);
        assertFalse(elsewhere.isOpen());

        SabrStart soundOnly = new SabrStart(PLACE);
        soundOnly.selectAgain(false, PLACE);
        assertFalse(soundOnly.isOpen());
    }

    @Test
    public void aVideoFromItsBeginningAndOneThePlayerMovedStay() {
        assertFalse(new SabrStart(0).isOpen());
        SabrStart moved = new SabrStart(PLACE);
        moved.cancel();
        assertEquals(C.TIME_UNSET, moved.decide(65_000_000));
    }
}
