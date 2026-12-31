package com.nuvio.tv.thor.ds

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

/**
 * Pictures of the second screen ported from the old Nuvio Thor app, at the bottom screen's size: the home and the
 * player remote with a sample film. Written to app/build/thor-screens/ (.github/workflows/launcher-ayn-screens.yml).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], qualifiers = "w400dp-h460dp-port-xxhdpi", application = Application::class)
class SecondScreenShots {
    @get:Rule val compose = createComposeRule()
    private val out = "build/thor-screens"

    private fun host(): DualScreenHost {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        return object : DualScreenHost {
            override val cursor = TouchpadCursor(activity)
            override fun goBack() = Unit
            override fun setBottomDimmed(dimmed: Boolean) = Unit
            override fun topBrightness() = 0.6f
            override fun setTopBrightness(fraction: Float) = Unit
            override fun volumeFraction() = 0.5f
            override fun setVolumeFraction(fraction: Float) = Unit
        }
    }

    private val film = DualScreenPlayerState(
        title = "Who Framed Roger Rabbit",
        episodeLabel = "1988",
        positionMs = 74_000L,
        durationMs = 6_227_000L,
        isPlaying = true,
        isLoading = false,
        audioTracks = listOf(DualScreenTrack("0", "English", "AC3 · 6ch", selected = true)),
        subtitleTracks = listOf(DualScreenTrack("0", "English"), DualScreenTrack("1", "Spanish")),
        hasSources = true,
        skipLabel = "Skip intro",
        overview = "A toon-hating detective is a cartoon rabbit's only hope to prove his innocence.",
        facts = listOf("1988", "PG"),
    )

    @Test fun home() {
        val h = host()
        compose.mainClock.autoAdvance = false
        compose.setContent { ThorDsTheme { DualScreenHome(host = h, onHide = {}) } }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("$out/ds-home.png")
    }

    @Test fun remote() {
        val h = host()
        compose.mainClock.autoAdvance = false
        compose.setContent { ThorDsTheme { DualScreenRemote(state = film, actions = null, host = h, onHide = {}) } }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("$out/ds-remote.png")
    }
}
