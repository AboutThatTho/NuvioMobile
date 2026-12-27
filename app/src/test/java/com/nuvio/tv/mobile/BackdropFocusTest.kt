package com.nuvio.tv.mobile

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import kotlin.math.roundToInt

class BackdropFocusTest {

    private fun flatImageWithSubjectAt(subjectStartX: Int, subjectWidth: Int): SampledPixels {
        val w = 96
        val h = 54
        val pixels = IntArray(w * h) { 0xFF202830.toInt() }
        for (y in 10 until 40) {
            for (x in subjectStartX until subjectStartX + subjectWidth) {
                // Checkered, saturated block = lots of edges and colour.
                val on = (x + y) % 2 == 0
                pixels[y * w + x] = if (on) 0xFFE0A080.toInt() else 0xFF802010.toInt()
            }
        }
        return SampledPixels(pixels, w, h)
    }

    @Test
    fun subjectOnRightPullsFramingRight() {
        val profile = analyzeBackdropFocus(flatImageWithSubjectAt(subjectStartX = 70, subjectWidth = 20))
        assertTrue(profile.horizontalBias(visibleFraction = 0.5f) > 0.5f)
    }

    @Test
    fun subjectOnLeftPullsFramingLeft() {
        val profile = analyzeBackdropFocus(flatImageWithSubjectAt(subjectStartX = 4, subjectWidth = 20))
        assertTrue(profile.horizontalBias(visibleFraction = 0.5f) < -0.5f)
    }

    @Test
    fun centeredSubjectKeepsCenter() {
        val profile = analyzeBackdropFocus(flatImageWithSubjectAt(subjectStartX = 38, subjectWidth = 20))
        assertEquals(0f, profile.horizontalBias(visibleFraction = 0.5f), 0f)
    }

    @Test
    fun denseTextureOnSidesDoesNotPullAwayFromCenteredSubject() {
        val w = 96
        val h = 54
        val pixels = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            // Fine, low-saturation "city" texture everywhere.
            if ((x + y) % 2 == 0) 0xFFB0A898.toInt() else 0xFF605850.toInt()
        }
        // Smooth teal column with a dark figure in the middle.
        for (y in 0 until h) {
            for (x in 34 until 62) {
                pixels[y * w + x] = if (x in 44 until 52 && y in 14 until 40) {
                    0xFF181820.toInt()
                } else {
                    0xFF3A8A80.toInt()
                }
            }
        }
        val profile = analyzeBackdropFocus(SampledPixels(pixels, w, h))
        assertEquals(0f, profile.horizontalBias(visibleFraction = 0.42f), 0f)
    }

    @Test
    fun smallSkinAreaPullsTowardsFacesDespiteSaturatedBackground() {
        val w = 96
        val h = 54
        val pixels = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            when {
                // Saturated blue stands on the left.
                x < 40 && y in 10 until 34 -> 0xFF2838C0.toInt()
                else -> 0xFF505860.toInt()
            }
        }
        // Two faces on the right.
        for (y in 10 until 18) {
            for (x in 66 until 72) pixels[y * w + x] = 0xFFE0A88C.toInt()
            for (x in 74 until 80) pixels[y * w + x] = 0xFFD89C80.toInt()
        }
        val profile = analyzeBackdropFocus(SampledPixels(pixels, w, h))
        assertTrue(profile.horizontalBias(visibleFraction = 0.42f) > 0.5f)
    }

    @Test
    fun figureInFrontOfPatternedWallBeatsTheWall() {
        val w = 96
        val h = 54
        // Patterned wallpaper touching every border, busiest on the left.
        val pixels = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val period = if (x < 48) 3 else 6
            if ((x / period + y / period) % 2 == 0) 0xFFB89880.toInt() else 0xFF9C7C68.toInt()
        }
        // A dark figure on the right, standing on the bottom edge.
        for (y in 12 until h) {
            for (x in 66 until 80) pixels[y * w + x] = 0xFF202430.toInt()
        }
        val profile = analyzeBackdropFocus(SampledPixels(pixels, w, h))
        assertTrue(profile.horizontalBias(visibleFraction = 0.42f) > 0.5f)
    }

    @Test
    fun noCropMeansNoShift() {
        val profile = analyzeBackdropFocus(flatImageWithSubjectAt(subjectStartX = 70, subjectWidth = 20))
        assertEquals(0f, profile.horizontalBias(visibleFraction = 1f), 0f)
    }

    /** The left edge of the frame, as a column, for a picture with this much detail in each of its columns. */
    private fun frameStart(columns: FloatArray, visible: Float = 0.43f): Int {
        val window = (visible * columns.size).roundToInt()
        return ((columns.size - window) * (1f + BackdropFocusProfile(columns).horizontalBias(visible)) / 2f).roundToInt()
    }

    @Test
    fun aNearlyAsGoodFrameThatCutsThroughLessIsTaken() {
        // A dark figure from 48 to 60 before a brighter background, which alone would put the edge through it at 52.
        val columns = FloatArray(96) { x -> if (x in 48 until 60) 1.7f else if (x in 60 until 92) 2f else 0.2f }
        columns[88] = 1.5f
        columns[89] = 1.5f
        assertEquals(47, frameStart(columns)) // Just before the figure
    }

    @Test
    fun aNarrowFrameStaysWhereItIsForASmallGain() {
        val columns = FloatArray(96) { x -> if (x in 48 until 60) 1.7f else if (x in 60 until 92) 2f else 0.2f }
        columns[84] = 1.6f
        columns[88] = 1.5f
        columns[89] = 1.5f
        assertEquals(56, frameStart(columns, visible = 0.38f)) // 48 cuts through 2.75 instead of 2.8
    }

    @Test
    fun aSubjectAtTheBorderIsNotCutToGetNearerTheMiddle() {
        val columns = FloatArray(96) { x -> if (x >= 60) 2f else 0.5f }
        assertEquals(96 - 41, frameStart(columns))
    }
}
