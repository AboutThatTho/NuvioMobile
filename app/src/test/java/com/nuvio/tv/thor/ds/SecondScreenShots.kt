package com.nuvio.tv.thor.ds

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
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

    @Test fun episodes() {
        val names = listOf("Conspiracy", "Glorio", "Hatch", "Tamagami", "Arinsu", "Panzy", "Gomah", "Neva")
        val show = film.copy(
            title = "Dragon Ball Daima", episodeLabel = "S1 · E3", kind = "anime", hasEpisodes = true,
            seasonNumber = 1, episodeNumber = 3,
            episodes = names.mapIndexed { i, n -> DualScreenEpisode("ep$i", 1, i + 1, n, runtimeMin = 24) } +
                (1..4).map { DualScreenEpisode("s2ep$it", 2, it, "Episode $it") },
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ThorDsTheme {
                Box(Modifier.fillMaxSize().background(DualBackground).padding(12.dp)) {
                    EpisodesPanel(state = show, focusedIndex = 3, accent = Color(0xFFFFC94A), onOpenAll = {}, onPick = { _, _ -> })
                }
            }
        }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("$out/ds-episodes.png")
    }

    private val lastLight = film.copy(
        title = "Last Light", subtitlesOff = false, episodeLabel = "S1 · E3 The crossing", skipLabel = null, kind = "series", hasEpisodes = true,
        positionMs = 1_094_000L, durationMs = 2_880_000L, seasonNumber = 1, episodeNumber = 3,
        subtitleTracks = listOf(DualScreenTrack("0", "English", selected = true), DualScreenTrack("1", "Spanish")),
        markers = listOf(DualScreenMarker(380_000L, 400_000L, "intro"), DualScreenMarker(1_440_000L, 1_460_000L, "chapter"), DualScreenMarker(2_270_000L, 2_290_000L, "chapter")),
        episodes = listOf(DualScreenEpisode("e3", 1, 3, "The crossing", runtimeMin = 48), DualScreenEpisode("e4", 1, 4, "The return", runtimeMin = 46)),
    )

    private fun remoteOn(tab: RemoteTab, name: String) {
        val h = host()
        DualScreenGamepad.selectTab(tab)
        compose.mainClock.autoAdvance = false
        compose.setContent { ThorDsTheme { DualScreenRemote(state = lastLight, actions = null, host = h, onHide = {}) } }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("$out/$name.png")
    }

    @Test fun remoteSubtitles() = remoteOn(RemoteTab.Subtitles, "v2-12-remote-subtitles")
    @Test fun remoteEpisodes() = remoteOn(RemoteTab.Episodes, "v2-13-remote-episodes")

    @Test fun join() {
        compose.mainClock.autoAdvance = false
        compose.setContent { ThorDsTheme { JoinPartyPad(accent = Color(0xFFFFC94A), tap = { it() }, onClose = {}) } }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("$out/v2-11-join.png")
    }
}
