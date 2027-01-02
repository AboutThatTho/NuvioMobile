package com.nuvio.tv.thor.ds

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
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

    private val sunsetEdge = listOf(0xFF8EC5FF, 0xFFA9D0FF, 0xFFD7C6F0, 0xFFF2B8C6, 0xFFFFB07A, 0xFFFF8A4C, 0xFFE0603A, 0xFF9A3A2E).map { it.toInt() }
    /** The shared screen light, settled: each colour over two of the 16 zones. */
    private fun litOf(edge: List<Int>, left: Int, right: Int) = ScreenLit.of(List(16) { edge[it * edge.size / 16] }, left, right)

    private fun glowShot(name: String, lit: ScreenLit, swatches: ScreenSample? = null) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxSize().background(Color.Black).drawBehind {
                    drawCast(lit.edge(), lit.leftColor(), lit.rightColor(), 1f)
                    drawLightSwatches(swatches)
                },
            )
        }
        compose.mainClock.advanceTimeBy(300)
        compose.onRoot().captureRoboImage("$out/$name.png")
    }

    // Glow: light cast down from a sky-blue-to-sunset picture's bottom edge (no copy of the picture).
    @Test fun castGlow() = glowShot("v2-glow-cast", litOf(sunsetEdge, 0xFF6FA8FF.toInt(), 0xFFB0442E.toInt()))

    // The same light over the remote (the 16 zones averaged in pairs: 8).
    @Test fun remoteLit() {
        val lit = litOf(sunsetEdge, 0xFF6FA8FF.toInt(), 0xFFB0442E.toInt())
        val h = host()
        DualScreenGamepad.selectTab(RemoteTab.Subtitles)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ThorDsTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().ambilightGlow(null) { lit }) {
                    DualScreenRemote(state = lastLight, actions = null, host = h, onHide = {})
                }
            }
        }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("$out/v2-remote-lit.png")
    }

    /** A 64 x 36 picture through the real sample (ScreenLight.zones), as Ambilight reads it. */
    private fun sampleOf(color: (Int, Int) -> Int, mask: (Int, Int) -> Float = { _, _ -> 1f }): ScreenSample {
        val w = 64; val h = 36; val n = w * h
        val r = FloatArray(n); val g = FloatArray(n); val b = FloatArray(n); val m = FloatArray(n)
        for (y in 0 until h) for (x in 0 until w) {
            val c = color(x, y); val i = y * w + x
            r[i] = LinearColor.toLinear[(c shr 16) and 0xFF]; g[i] = LinearColor.toLinear[(c shr 8) and 0xFF]; b[i] = LinearColor.toLinear[c and 0xFF]
            m[i] = mask(x, y)
        }
        val cov = FloatArray(16)
        val z = ScreenLight.zones(r, g, b, m, w, h, coverage = cov)
        return ScreenSample(z, cov, floatArrayOf(z[0], z[1], z[2]), floatArrayOf(z[45], z[46], z[47]), 0L, false, "test")
    }
    private fun litOf(s: ScreenSample) = ScreenLit(s.zones, s.left, s.right)

    // ---- Glow from a real picture: red on the left of the bottom edge, blue on the right.
    @Test fun castGlowStrip() = glowShot("v3-glow-red-left-blue-right", litOf(sampleOf({ x, _ -> if (x < 32) 0xE02020 else 0x2040E0 })))

    // ---- With the Light test strip on: the raw zones along the top, then the light they cast.
    @Test fun castGlowSwatches() {
        val s = sampleOf({ x, _ -> if (x < 20) 0x000000 else if (x < 44) 0xFF8A20 else 0x1C4FD0 })
        ScreenLightDebug.on = true
        try { glowShot("v4-glow-test-strip", litOf(s), s) } finally { ScreenLightDebug.on = false }
    }

    // ---- White subtitles over navy: the light stays navy.
    @Test fun castGlowSubtitles() {
        val sub = { x: Int, y: Int -> y >= 33 && x in 12 until 52 && (x + y) % 3 != 0 }
        glowShot("v4-glow-subtitles-on-navy", litOf(sampleOf({ x, y -> if (sub(x, y)) 0xFFFFFF else 0x101C5A }, { x, y -> if (sub(x, y)) 0.08f else 1f })))
    }

    // ---- The remote at each size, and with the system bar showing, with Skip intro and Next episode up.
    private val busy = lastLight.copy(skipLabel = "Skip intro", nextEpisodeLabel = "Next: The return")
    private fun remoteAt(name: String, tab: RemoteTab, state: DualScreenPlayerState = busy, ms: Long = 800L) {
        val h = host()
        DualScreenGamepad.selectTab(tab)
        compose.mainClock.autoAdvance = false
        compose.setContent { ThorDsTheme { DualScreenRemote(state = state, actions = null, host = h, onHide = {}) } }
        compose.mainClock.advanceTimeBy(ms)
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

    // ---- thor.20: the hint goes after 3 s without the controller; a long next title becomes "Next episode"; too
    // short for two rows, the slim bar takes the big controls' place.
    @Test fun remoteHintGone() = remoteAt("v4-remote-large-after-3s", RemoteTab.Subtitles, ms = 3_800L)
    @Config(qualifiers = "w460dp-h528dp-port-xxhdpi")
    @Test fun remoteNormalHintGone() = remoteAt("v4-remote-normal-after-3s", RemoteTab.Subtitles, ms = 3_800L)
    @Config(qualifiers = "w350dp-h403dp-port-xxhdpi")
    @Test fun remoteExtraLargeLongNext() = remoteAt("v4-remote-extra-large-next-episode", RemoteTab.Subtitles, busy.copy(nextEpisodeLabel = "Next: The return of the long title"), ms = 3_800L)
    @Config(qualifiers = "w400dp-h414dp-port-xxhdpi")
    @Test fun remoteShortAudioLater() = remoteAt("v4-remote-short-audio-after-3s", RemoteTab.Audio, ms = 3_800L)
    @Config(qualifiers = "w350dp-h360dp-port-xxhdpi")
    @Test fun remoteTinyCompact() = remoteAt("v4-remote-extra-large-short-compact", RemoteTab.Subtitles, ms = 3_800L)

    // ---- Foldables: the second screen in the other half of a Galaxy Z Fold or Surface Duo, or as a sheet when flat.
    private val noActions = java.lang.reflect.Proxy.newProxyInstance(
        DualScreenPlayerActions::class.java.classLoader, arrayOf(DualScreenPlayerActions::class.java),
    ) { _, m, _ ->
        when (m.returnType) {
            java.lang.Boolean.TYPE -> false; Integer.TYPE -> 0; java.lang.Long.TYPE -> 0L; java.lang.Float.TYPE -> 0f; else -> null
        }
    } as DualScreenPlayerActions

    private fun foldShot(name: String, mode: FoldMode, open: Boolean = true, playing: Boolean = true) {
        val h = host()
        val owner = Any()
        if (playing) DualScreenBridge.publish(owner, busy, noActions)
        compose.mainClock.autoAdvance = false
        compose.setContent { FoldPaneContent(mode, open, h, onOpen = {}, onClose = {}) }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("$out/$name.png")
        DualScreenBridge.clear(owner)
    }
    // Galaxy Z Fold in tabletop (fold across): the lower half, wide and short.
    @Config(qualifiers = "w829dp-h345dp-land-xxhdpi")
    @Test fun foldTabletop() = foldShot("fold-z-fold-tabletop-lower-half", FoldMode.Split)
    // Galaxy Z Fold in book posture (fold down the middle): the right half, tall and narrow.
    @Config(qualifiers = "w345dp-h829dp-port-xxhdpi")
    @Test fun foldBook() = foldShot("fold-z-fold-book-right-half", FoldMode.Split)
    // Surface Duo, hinge across: the lower screen.
    @Config(qualifiers = "w720dp-h540dp-land-xhdpi")
    @Test fun duoLower() = foldShot("fold-surface-duo-lower-screen", FoldMode.Split)
    // Galaxy Z Fold open flat: the remote as a sheet over the lower 60%.
    @Config(qualifiers = "w690dp-h497dp-land-xxhdpi")
    @Test fun foldSheet() = foldShot("fold-z-fold-flat-sheet", FoldMode.Sheet)
    // Nothing playing, half open: Home in the lower half, as on the Thor.
    @Config(qualifiers = "w829dp-h345dp-land-xxhdpi")
    @Test fun foldHome() = foldShot("fold-z-fold-tabletop-home", FoldMode.Split, playing = false)
}
