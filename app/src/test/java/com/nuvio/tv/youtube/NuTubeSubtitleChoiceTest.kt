package com.nuvio.tv.youtube

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Subtitles turned on or off in the player stay that way for nuTube's next videos (Discord, Dec 30). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class NuTubeSubtitleChoiceTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun `off and on again in a nuTube video are kept, a movie changes nothing`() {
        val video = YouTubeProgress.ID_PREFIX + "abcdefghijk"
        assertTrue("on at first", YouTubeSettings.autoSubtitles(context))
        YouTubeSettings.rememberSubtitles(context, "tt0111161", on = false)
        YouTubeSettings.rememberSubtitles(context, null, on = false)
        assertTrue(YouTubeSettings.autoSubtitles(context))
        YouTubeSettings.rememberSubtitles(context, video, on = false)
        assertFalse(YouTubeSettings.autoSubtitles(context))
        YouTubeSettings.rememberSubtitles(context, video, on = true)
        assertTrue(YouTubeSettings.autoSubtitles(context))
    }
}
