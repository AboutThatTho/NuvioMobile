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

    // The Watch Party card, signed in, from made-up parties (nothing is fetched).
    private val media = com.nuvio.tv.core.party.PartyMedia(type = "series", metaId = "tt0", metaType = "series", title = "Last Light")
    private fun member(id: String, name: String) = com.nuvio.tv.core.party.PartyMember(id, name)
    private fun presence(id: String, status: com.nuvio.tv.core.party.PartyMemberStatus, here: Boolean = true) =
        com.nuvio.tv.core.party.PartyPresence(id, status, if (here) media.key else null)
    private fun party(me: String, host: String, count: Int = 5, max: Int = 8): com.nuvio.tv.core.party.ActiveParty {
        val names = listOf("Ron", "Dre", "Maya", "Sam", "Kenji", "Liv", "Kai", "Ivy")
        val members = names.take(count).mapIndexed { i, n -> member("m$i", n) }
        val W = com.nuvio.tv.core.party.PartyMemberStatus.Ready
        val presence = members.associate { m ->
            m.id to when (m.displayName) {
                "Kenji" -> presence(m.id, com.nuvio.tv.core.party.PartyMemberStatus.Buffering)
                "Maya" -> presence(m.id, com.nuvio.tv.core.party.PartyMemberStatus.Browsing, here = false)
                else -> presence(m.id, W)
            }
        }
        return com.nuvio.tv.core.party.ActiveParty("p", "K7M4QD", me, host, members, presence, media, max, connected = true)
    }

    private fun card(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ThorDsTheme {
                androidx.compose.foundation.layout.Box(
                    Modifier.fillMaxSize().background(Color(0xFF050607)).padding(horizontal = px(36f), vertical = px(36f)),
                ) { content() }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onRoot().captureRoboImage("$out/$name.png")
    }

    private fun shoot(name: String, party: com.nuvio.tv.core.party.ActiveParty?, canUse: Boolean = true, last: String? = "K7M4QD") = card(name) {
        WatchPartyCardContent(party, canUse, last, null, { it() }, {}, {}, {}, {})
    }

    @Test fun cardNoParty() = shoot("v2-party-none", null)
    @Test fun cardSignedOut() = shoot("v2-party-signed-out", null, canUse = false)
    @Test fun cardHost() = shoot("v2-party-host", party(me = "m0", host = "m0"))
    @Test fun cardGuest() = shoot("v2-party-guest", party(me = "m0", host = "m1"))
    @Test fun cardFull() = shoot("v2-party-full", party(me = "m2", host = "m1", count = 8, max = 8))

    // Glow: light cast down from a sky-blue-to-sunset picture's bottom edge (no copy of the picture).
    @Test fun castGlow() {
        val edge = listOf(0xFF8EC5FF, 0xFFA9D0FF, 0xFFD7C6F0, 0xFFF2B8C6, 0xFFFFB07A, 0xFFFF8A4C, 0xFFE0603A, 0xFF9A3A2E).map { it.toInt() }
        val colors = AmbiColors(edge, 0xFF6FA8FF.toInt(), 0xFFB0442E.toInt())
        compose.mainClock.autoAdvance = false
        compose.setContent { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Color.Black).castLight(colors, null)) }
        compose.mainClock.advanceTimeBy(300)
        compose.onRoot().captureRoboImage("$out/v2-glow-cast.png")
    }

    // The same light over the remote.
    @Test fun remoteLit() {
        val edge = listOf(0xFF8EC5FF, 0xFFA9D0FF, 0xFFD7C6F0, 0xFFF2B8C6, 0xFFFFB07A, 0xFFFF8A4C, 0xFFE0603A, 0xFF9A3A2E).map { it.toInt() }
        val h = host()
        DualScreenGamepad.selectTab(RemoteTab.Subtitles)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ThorDsTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().ambilightGlow(AmbiColors(edge, 0xFF6FA8FF.toInt(), 0xFFB0442E.toInt()))) {
                    DualScreenRemote(state = lastLight, actions = null, host = h, onHide = {})
                }
            }
        }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("$out/v2-remote-lit.png")
    }

    // ---- Glow from a real strip: red on the left of the picture's bottom edge, blue on the right.
    @Test fun castGlowStrip() {
        val strip = android.graphics.Bitmap.createBitmap(64, 8, android.graphics.Bitmap.Config.ARGB_8888)
        for (x in 0 until 64) for (y in 0 until 8) strip.setPixel(x, y, if (x < 32) 0xFFE02020.toInt() else 0xFF2040E0.toInt())
        val colors = AmbiColors(List(4) { 0xFFE02020.toInt() } + List(4) { 0xFF2040E0.toInt() }, 0xFFE02020.toInt(), 0xFF2040E0.toInt())
        compose.mainClock.autoAdvance = false
        compose.setContent { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Color.Black).castLight(colors, strip)) }
        compose.mainClock.advanceTimeBy(300)
        compose.onRoot().captureRoboImage("$out/v3-glow-red-left-blue-right.png")
    }

    // ---- The remote at each size, and with the system bar showing, with Skip intro and Next episode up.
    private val busy = lastLight.copy(skipLabel = "Skip intro", nextEpisodeLabel = "Next: The return")
    private fun remoteAt(name: String, tab: RemoteTab, state: DualScreenPlayerState = busy) {
        val h = host()
        DualScreenGamepad.selectTab(tab)
        compose.mainClock.autoAdvance = false
        compose.setContent { ThorDsTheme { DualScreenRemote(state = state, actions = null, host = h, onHide = {}) } }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("$out/$name.png")
    }
    @Config(qualifiers = "w460dp-h528dp-port-xxhdpi")
    @Test fun remoteNormal() = remoteAt("v3-remote-normal", RemoteTab.Subtitles)
    @Test fun remoteLarge() = remoteAt("v3-remote-large", RemoteTab.Subtitles)
    @Config(qualifiers = "w350dp-h403dp-port-xxhdpi")
    @Test fun remoteExtraLarge() = remoteAt("v3-remote-extra-large", RemoteTab.Subtitles)
    @Config(qualifiers = "w400dp-h414dp-port-xxhdpi")
    @Test fun remoteShortAudio() = remoteAt("v3-remote-short-audio", RemoteTab.Audio)
    @Config(qualifiers = "w400dp-h414dp-port-xxhdpi")
    @Test fun remoteShortMore() = remoteAt("v3-remote-short-more", RemoteTab.More)
}
