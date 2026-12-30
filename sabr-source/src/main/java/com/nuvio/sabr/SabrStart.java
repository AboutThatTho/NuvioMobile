package com.nuvio.sabr;

import androidx.media3.common.C;

/**
 * Where a video that goes on partway starts. The server sends whole segments of about five seconds, and the picture for the exact
 * place only shows once everything before it in its segment is decoded: up to 3.5 s for 4K at 60 frames on a TV box. So the video
 * starts at the segment's first picture instead, a few seconds earlier, and shows it at once.
 */
/* package */ final class SabrStart {
    /** The sound is asked for from this much before the place, so that it is there from the segment's start: longer than a segment. */
    private static final long SOUND_BEFORE_US = 6_000_000L;
    /** Decoding this little is quicker than starting over. */
    private static final long NEAR_ENOUGH_US = 300_000L;

    private final long askedUs;
    private boolean decided;

    /** @param askedUs the place to go on from, 0 for a video played from its beginning */
    SabrStart(long askedUs) {
        this.askedUs = askedUs;
        this.decided = askedUs <= 0;
    }

    /** Where the start is still open, nothing read is thrown away: the player may go back to the first picture. */
    boolean isOpen() {
        return !decided;
    }

    long soundFromUs() {
        return Math.max(0, askedUs - SOUND_BEFORE_US);
    }

    /**
     * The player picked its tracks again. From the same place, before the first picture, the start stays open: captions are picked
     * right after a video opens.
     */
    void selectAgain(boolean hasPicture, long positionUs) {
        if (!hasPicture || positionUs != askedUs) {
            cancel();
        }
    }

    /** The player asked for another place itself: that one is kept. */
    void cancel() {
        decided = true;
    }

    /**
     * Told once, when the first picture is there.
     *
     * @param firstPictureUs its time, C.TIME_UNSET when none came yet
     * @return where to start instead of the place asked for, C.TIME_UNSET to leave it
     */
    long decide(long firstPictureUs) {
        if (decided || firstPictureUs == C.TIME_UNSET) {
            return C.TIME_UNSET;
        }

        decided = true;
        boolean soundIsThere = firstPictureUs >= soundFromUs();
        return soundIsThere && firstPictureUs < askedUs - NEAR_ENOUGH_US ? firstPictureUs : C.TIME_UNSET;
    }
}
