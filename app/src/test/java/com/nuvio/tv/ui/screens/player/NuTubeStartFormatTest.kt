package com.nuvio.tv.ui.screens.player

import android.content.Context
import androidx.media3.common.TrackSelectionParameters
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.youtube.YouTubeDeviceProfile
import com.nuvio.tv.youtube.YouTubeSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** nuTube's videos start as Settings › nuTube says: size, codec and compatibility. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class NuTubeStartFormatTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val vp9 = "video/x-vnd.on2.vp9"

    @Before fun fresh() {
        YouTubeSettings.setCompatibilityMode(app, YouTubeSettings.COMPATIBILITY_OFF)
        YouTubeSettings.setPreferredHeight(app, 0)
        YouTubeSettings.setCodecPreference(app, "auto")
    }

    private fun start() = TrackSelectionParameters.Builder(app).also { NuTubeQualityChoice.startWith(app, it) }.build()

    @Test fun `Starting Quality is the size of the first picture, on a smaller screen too`() {
        YouTubeSettings.setPreferredHeight(app, 2160)
        val params = start()
        assertEquals(2160, params.maxVideoHeight)
        assertEquals("the screen's size doesn't hold it back", Int.MAX_VALUE, params.viewportWidth)
        assertTrue(params.forceHighestSupportedBitrate)
    }

    @Test fun `Auto follows the line, with AV1 last`() {
        val params = start()
        assertEquals(Int.MAX_VALUE, params.maxVideoHeight)
        assertFalse(params.forceHighestSupportedBitrate)
        assertEquals(listOf(vp9, "video/avc", "video/av01"), params.preferredVideoMimeTypes.toList())
    }

    @Test fun `the codec picked in Settings comes first`() {
        YouTubeSettings.setCodecPreference(app, "avc")
        assertEquals("video/avc", start().preferredVideoMimeTypes.first())
    }

    @Test fun `compatibility caps Auto and asks for H264`() {
        YouTubeSettings.setCompatibilityMode(app, YouTubeSettings.COMPATIBILITY_ON)
        val params = start()
        assertEquals(YouTubeSettings.compatibilityMaxHeight(app), params.maxVideoHeight)
        assertEquals("video/avc", params.preferredVideoMimeTypes.first())
    }

    @Test fun `the player's menu and Starting Quality are one choice, and an older one is kept`() {
        NuTubeQualityChoice.save(app, 1440)
        assertEquals(1440, YouTubeSettings.preferredHeight(app))
        val old = app.getSharedPreferences("nutube_quality", Context.MODE_PRIVATE)
        old.edit().putInt("height", 2160).commit()
        assertEquals(2160, NuTubeQualityChoice.height(app))
        assertEquals(2160, YouTubeSettings.preferredHeight(app))
        YouTubeSettings.setPreferredHeight(app, 720)
        assertEquals("only once", 720, NuTubeQualityChoice.height(app))
    }

    @Test fun `every size can be reached from the settings row on a box with compatibility on`() {
        YouTubeSettings.setCompatibilityMode(app, YouTubeSettings.COMPATIBILITY_ON)
        val seen = mutableSetOf<Int>()
        repeat(12) {
            val choices = YouTubeSettings.qualityCycle(app)
            val next = choices[(choices.indexOf(YouTubeSettings.preferredHeight(app)).coerceAtLeast(0) + 1) % choices.size]
            YouTubeSettings.setPreferredHeight(app, next)
            YouTubeSettings.onUserSelectedQuality(app, next)
            seen += next
        }
        assertEquals(YouTubeSettings.qualityChoices.toSet(), seen)
    }

    @Test fun `a box with 3 GB and good decoders needs no compatibility`() {
        fun box(ram: Long) = YouTubeDeviceProfile(
            lowRamDevice = false, totalRamBytes = ram, hasHardwareAvc = true, hasHardwareVp9 = true, hasHardwareAv1 = true,
            maxAvcHeight = 2160, maxVp9Height = 2160, maxAv1Height = 2160,
        )
        assertFalse(box(3L shl 30).needsCompatibility)
        assertTrue(box(1L shl 30).needsCompatibility)
    }
}
