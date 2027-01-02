package com.nuvio.tv.thor.theater

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.nuvio.tv.core.party.PartyChatMessage
import com.nuvio.tv.thor.theater.TheaterScene.drawAvatar
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

/**
 * The watch-party theater as the Thor's bottom screen shows it (1080 x 1240 at the size of the screen), the same
 * moments as the v2 design's pages 01-08, to compare side by side. Written to app/build/thor-screens/ with
 * -Droborazzi.test.record=true (.github/workflows/launcher-ayn-screens.yml).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], qualifiers = "w400dp-h460dp-port-xxhdpi", application = Application::class)
class TheaterScreenshots {
    @get:Rule val compose = createComposeRule()
    private val out = "build/thor-screens"
    private val now = 100_000L

    private val ron = TheaterLook(3, 3, 2, 3, 2)
    private val maya = TheaterLook(6, 2, 3, 2, 0)
    private val dre = TheaterLook(7, 4, 0, 4, 2)
    private val sam = TheaterLook(4, 0, 4, 0, 2)
    private val kenji = TheaterLook(1, 1, 1, 1, 4)

    private fun party(
        laugh: Boolean = false, fire: Boolean = false, popcorn: Boolean = false, bubble: Boolean = false, statuses: Boolean = false,
    ) = listOf(
        Guest("1", "Ron", ron, 2, me = true, reaction = if (laugh) "😂" else null, reactedAt = if (laugh) now - 300 else 0L),
        Guest("2", "Maya", maya, 1, me = false, throwAt = if (popcorn) now - 200 else 0L, status = if (statuses) GuestStatus.Away else GuestStatus.Watching),
        Guest("3", "Dre", dre, 3, me = false, host = true, reaction = if (fire) "🔥" else null, reactedAt = if (fire) now - 400 else 0L),
        Guest("4", "Sam", sam, 6, me = false, bubble = if (bubble) "NO WAY" else null, bubbleAt = if (bubble) now - 1_000 else 0L),
        Guest("5", "Kenji", kenji, 8, me = false, status = if (statuses) GuestStatus.Waiting else GuestStatus.Watching),
    )

    private val sunset = FilmLight(Color(0xFFFFB458), Color(0xFFC83E56), 1f)
    private val ocean = FilmLight(Color(0xFF74E6FF), Color(0xFF344EC7), 1f)

    private fun shoot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent(content)
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(500)
        compose.onRoot().captureRoboImage("$out/$name.png")
    }

    @Test fun sunset() = shoot("v2-01-sunset") { TheaterStill(party(), sunset, now) }
    @Test fun ocean() = shoot("v2-02-ocean") { TheaterStill(party(), ocean, now) }
    @Test fun reactions() = shoot("v2-03-reactions") {
        TheaterStill(party(laugh = true, fire = true, popcorn = true, bubble = true), sunset, now, throws = listOf(Throw(1, 3, now - 390)))
    }
    @Test fun paused() = shoot("v2-04-paused") { TheaterStill(party(statuses = true), sunset, now, banner = "Dre paused" to true, paused = true) }
    @Test fun cinema() = shoot("v2-05-cinema") { TheaterStill(party(), sunset, now, framing = Framing.Cinema) }
    @Test fun chat() = shoot("v2-06-chat") {
        val lines = listOf("Maya" to "That little boat…", "Dre" to "Wait for it", "Sam" to "NO WAY", "Ron" to "Rewind that!")
        TheaterStill(party(), sunset, now, chat = lines.mapIndexed { i, (who, body) ->
            PartyChatMessage("m$i", i.toLong(), who, who, body, now, mine = who == "Ron")
        })
    }
    @Test fun myLook() = shoot("v2-07-my-look") { LookEditor(ron) {} }
    @Test fun avatars() = shoot("v2-08-avatars") {
        val all = listOf(sam, kenji, maya, ron, dre, TheaterLook(0, 5, 5, 5, 0), TheaterLook(5, 6, 7, 6, 4), TheaterLook(2, 7, 6, 7, 2))
        Canvas(Modifier.fillMaxSize().background(Color(0xFF050607))) {
            val s = size.width / 1080f
            withTransform({ scale(s, s, Offset.Zero) }) {
                all.forEachIndexed { i, look ->
                    val cx = 36f + (i % 2) * 512f; val cy = 153f + (i / 2) * 268f
                    drawRoundRect(Color(0xFF15181B), Offset(cx, cy), androidx.compose.ui.geometry.Size(496f, 251f), androidx.compose.ui.geometry.CornerRadius(40f))
                    withTransform({ translate(cx + 131f, cy + 135f); scale(0.78f, 0.78f, Offset.Zero) }) { drawAvatar(look, front = true, light = null) }
                    withTransform({ translate(cx + 365f, cy + 135f); scale(0.78f, 0.78f, Offset.Zero) }) { drawAvatar(look, front = false, light = sunset) }
                }
            }
        }
    }
    @Test fun fullHouse() = shoot("v2-09-full-house") {
        val looks = listOf(ron, maya, dre, sam, kenji, TheaterLook(0, 5, 5, 5, 0), TheaterLook(5, 6, 7, 6, 4), TheaterLook(2, 7, 6, 7, 2), TheaterLook(3, 8, 0, 8, 1), TheaterLook(1, 2, 4, 9, 3), TheaterLook(6, 0, 2, 2, 0))
        TheaterStill(looks.mapIndexed { i, l -> Guest("$i", if (i == 0) "Ron" else "Guest$i", l, TheaterScene.seatFor(i), me = i == 0) }, ocean, now)
    }
    @Test fun dark() = shoot("v2-10-dark-scene") { TheaterStill(party().take(2), FilmLight(Color(0xFFFFB458), Color(0xFFC83E56), 0f), now) }

    // A pale, bright picture (sky blue to warm): the room takes its colours without washing out, lit from above.
    @Test fun brightSky() = shoot("v2-14-bright-sky") {
        val edge = listOf(0xFFBFDFFF, 0xFFD2E4FF, 0xFFE6DCF5, 0xFFF4D2DC, 0xFFFFD0B0, 0xFFFFC090).map { Color(it) }
        TheaterStill(party().take(1), FilmLight(Color(0xFFE8DDF2), Color(0xFFB6CCF0), 0.85f, edge), now, framing = Framing.Cinema)
    }

    // ---- The real colour path (filmLightOf), for the pictures Ron saw go wrong.
    private fun lit(edge: List<Long>, left: Long, right: Long) =
        filmLightOf(com.nuvio.tv.thor.ds.ScreenLit.of(List(16) { edge[it * edge.size / 16].toInt() }, left.toInt(), right.toInt()), 1f)
    @Test fun pathWhite() = shoot("v3-path-white") { TheaterStill(party(), lit(List(8) { 0xFFFFFFFF }, 0xFFFFFFFF, 0xFFFFFFFF), now, framing = Framing.Cinema) }
    @Test fun pathSky() = shoot("v3-path-pale-sky") { TheaterStill(party(), lit(List(8) { 0xFFD8E6F7 }, 0xFFE9D9EC, 0xFFD2E2F5), now, framing = Framing.Cinema) }
    @Test fun pathBlack() = shoot("v3-path-black") { TheaterStill(party(), lit(List(8) { 0xFF000000 }, 0xFF000000, 0xFF000000), now, framing = Framing.Cinema) }
    @Test fun pathBlackOrange() = shoot("v4-path-black-beside-orange") {
        TheaterStill(party(), lit(List(4) { 0xFF000000 } + List(4) { 0xFFFF8A20 }, 0xFF000000, 0xFFFF8A20), now, framing = Framing.Cinema)
    }
    @Test fun pathDim() = shoot("v4-path-dim-grey") { TheaterStill(party(), lit(List(8) { 0xFF202020 }, 0xFF202020, 0xFF202020), now, framing = Framing.Cinema) }
    @Test fun pathRedBlue() = shoot("v3-path-red-left-blue-right") {
        TheaterStill(party(), lit(List(4) { 0xFFE02020 } + List(4) { 0xFF2040E0 }, 0xFFE02020, 0xFF2040E0), now, framing = Framing.Cinema)
    }

    // ---- 1, 5 and 15 viewers.
    private fun crowd(n: Int): List<Guest> {
        val looks = listOf(ron, maya, dre, sam, kenji) + (0 until 10).map { TheaterLook(it % 8, it % 9, it % 10, (it + 3) % 10, it % 5) }
        return (0 until n).map { i -> Guest("$i", if (i == 0) "Ron" else listOf("Maya", "Dre", "Sam", "Kenji", "Liv", "Kai", "Ivy", "Alex", "Bo", "Cy", "Di", "Ed", "Flo", "Gus")[i - 1], looks[i], TheaterScene.seatFor(i), me = i == 0, host = i == 2) }
    }
    @Test fun viewers1() = shoot("v3-viewers-1") { TheaterStill(crowd(1), sunset, now) }
    @Test fun viewers5() = shoot("v3-viewers-5") { TheaterStill(crowd(5), sunset, now) }
    @Test fun viewers15() = shoot("v3-viewers-15") { TheaterStill(crowd(15), sunset, now) }
    @Test fun viewers15Cinema() = shoot("v3-viewers-15-cinema") { TheaterStill(crowd(15), sunset, now, framing = Framing.Cinema) }

    // ---- The screen less the system bar (1080 x 1118: 45 dp at Large).
    @Config(qualifiers = "w400dp-h414dp-port-xxhdpi")
    @Test fun shortTheater() = shoot("v3-short-theater-5") { TheaterStill(crowd(5), sunset, now) }
    @Config(qualifiers = "w400dp-h414dp-port-xxhdpi")
    @Test fun shortCinema() = shoot("v3-short-cinema-5") { TheaterStill(crowd(5), sunset, now, framing = Framing.Cinema) }
    @Config(qualifiers = "w400dp-h414dp-port-xxhdpi")
    @Test fun shortCinema1() = shoot("v3-short-cinema-1") { TheaterStill(crowd(1), sunset, now, framing = Framing.Cinema) }

    // ---- thor.20: audiences of 1, 3, 5, 8, 9 and 15 in both framings (the room's carpet, shadows and seat details).
    @Test fun audience3() = shoot("v4-audience-3-theater") { TheaterStill(crowd(3), sunset, now) }
    @Test fun audience8() = shoot("v4-audience-8-theater") { TheaterStill(crowd(8), sunset, now) }
    @Test fun audience9() = shoot("v4-audience-9-theater") { TheaterStill(crowd(9), sunset, now) }
    @Test fun audience1C() = shoot("v4-audience-1-cinema") { TheaterStill(crowd(1), sunset, now, framing = Framing.Cinema) }
    @Test fun audience3C() = shoot("v4-audience-3-cinema") { TheaterStill(crowd(3), sunset, now, framing = Framing.Cinema) }
    @Test fun audience5C() = shoot("v4-audience-5-cinema") { TheaterStill(crowd(5), sunset, now, framing = Framing.Cinema) }
    @Test fun audience8C() = shoot("v4-audience-8-cinema") { TheaterStill(crowd(8), sunset, now, framing = Framing.Cinema) }
    @Test fun audience9C() = shoot("v4-audience-9-cinema") { TheaterStill(crowd(9), sunset, now, framing = Framing.Cinema) }

    // ---- Idle motion, on a fixed clock with a fixed seed: each gesture caught at its height.
    private fun idleFor(guests: List<Guest>, vararg gestures: Triple<String, String, Long>, side: Int = 1): RoomIdle {
        val idle = RoomIdle(7L)
        idle.update(guests, now - 10_000L)
        gestures.forEach { (id, g, ago) -> idle.force(id, g, now - ago, side) }
        return idle
    }
    @Test fun soloEat() = shoot("v4-idle-solo-popcorn") {
        val g = crowd(1); TheaterStill(g, sunset, now, idle = idleFor(g, Triple("0", "eat", 900L), side = -1))
    }
    @Test fun soloSip() = shoot("v4-idle-solo-drink") {
        val g = crowd(1); TheaterStill(g, sunset, now, idle = idleFor(g, Triple("0", "sip", 1_100L)))
    }
    @Test fun soloStill() = shoot("v4-idle-solo-props") { val g = crowd(1); TheaterStill(g, sunset, now, idle = idleFor(g)) }
    @Test fun fiveIdle() = shoot("v4-idle-five") {
        val g = crowd(5)
        TheaterStill(g, sunset, now, idle = idleFor(g, Triple("1", "stretch", 1_200L), Triple("3", "head", 900L), Triple("4", "shift", 1_400L)))
    }
    @Test fun arrivalWave() = shoot("v4-idle-new-arrival-waves") {
        val g = crowd(5).mapIndexed { i, x -> if (i == 4) x.copy(arrivedAt = now - 700L) else x }
        TheaterStill(g, sunset, now, idle = idleFor(g))
    }
    @Test fun awayNodding() = shoot("v4-idle-away-nodding-off") {
        val g = crowd(5).mapIndexed { i, x -> if (i == 3) x.copy(status = GuestStatus.Away) else x }
        TheaterStill(g, sunset, now, idle = idleFor(g, Triple("3", "away", 95_000L)))
    }

    // ---- Popcorn both ways: the arm swings towards the target; the target ducks as the kernels land.
    private fun throwParty(from: Int, to: Int, age: Long): Pair<List<Guest>, List<Throw>> {
        val g = crowd(5)
        val thrower = g[from]
        return g.map { if (it.id == thrower.id) it.copy(throwAt = now - age) else it } to listOf(Throw(thrower.seat, g[to].seat, now - age))
    }
    @Test fun throwLeftSwing() = shoot("v4-throw-left-swing") { val (g, t) = throwParty(2, 1, 240L); TheaterStill(g, sunset, now, throws = t) }
    @Test fun throwRightSwing() = shoot("v4-throw-right-swing") { val (g, t) = throwParty(1, 2, 240L); TheaterStill(g, sunset, now, throws = t) }
    @Test fun throwDuck() = shoot("v4-throw-duck") { val (g, t) = throwParty(1, 2, 1_040L); TheaterStill(g, sunset, now, throws = t) }
    @Test fun throwAndReaction() = shoot("v4-throw-with-reaction") {
        val (g, t) = throwParty(1, 0, 700L)
        TheaterStill(g.mapIndexed { i, x -> if (i == 3) x.copy(reaction = "😂", reactedAt = now - 300L) else x }, sunset, now, throws = t)
    }
    @Config(qualifiers = "w400dp-h414dp-port-xxhdpi")
    @Test fun shortSolo() = shoot("v4-short-theater-1") { val g = crowd(1); TheaterStill(g, sunset, now, idle = idleFor(g)) }

    // ---- thor.21: light from the screen on the audience (rim light, shadowed backs, per-seat colour), cup holders.
    private val brick = lit(listOf(0xFF6B3A2C, 0xFF8A4A35, 0xFFB0644A, 0xFFC27A5A, 0xFFB86A50, 0xFF9A5240, 0xFF7A4030, 0xFF5E3024), 0xFF7A4030, 0xFF6B3A2C)
    @Test fun soloBrick() = shoot("v5-solo-brick-wall") { TheaterStill(crowd(1), brick, now) }
    @Test fun soloBrickCinema() = shoot("v5-solo-brick-wall-cinema") { TheaterStill(crowd(1), brick, now, framing = Framing.Cinema) }
    @Test fun fiveSplit() = shoot("v5-five-red-left-blue-right") {
        TheaterStill(crowd(5), lit(List(4) { 0xFFE02020 } + List(4) { 0xFF2040E0 }, 0xFFE02020, 0xFF2040E0), now)
    }
    @Test fun fiveBrightLeft() = shoot("v5-five-bright-left-dark-right") {
        TheaterStill(crowd(5), lit(List(3) { 0xFFFFE0B0 } + List(5) { 0xFF000000 }, 0xFFFFE0B0, 0xFF000000), now)
    }
    @Test fun fiveDim() = shoot("v5-five-dim-scene") { TheaterStill(crowd(5), lit(List(8) { 0xFF2A2030 }, 0xFF2A2030, 0xFF2A2030), now) }
    @Test fun fifteenSky() = shoot("v5-fifteen-sky") { TheaterStill(crowd(15), lit(List(8) { 0xFF8EC5FF }, 0xFF8EC5FF, 0xFF8EC5FF), now) }
    @Config(qualifiers = "w400dp-h414dp-port-xxhdpi")
    @Test fun shortSoloBrick() = shoot("v5-short-solo-brick") { TheaterStill(crowd(1), brick, now) }

    // ---- thor.22: OLED black, one blended light that falls off and moves with the picture, reactions to the film.
    @Test fun blackScene() = shoot("v6-black-scene") { TheaterStill(crowd(5), lit(List(8) { 0xFF000000 }, 0xFF000000, 0xFF000000), now) }
    @Test fun lightLeft() = shoot("v6-light-on-the-left") {
        TheaterStill(crowd(5), lit(List(2) { 0xFFFFE6C0 } + List(6) { 0xFF000000 }, 0xFFFFE6C0, 0xFF000000), now)
    }
    @Test fun lightRight() = shoot("v6-light-on-the-right") {
        TheaterStill(crowd(5), lit(List(6) { 0xFF000000 } + List(2) { 0xFFFFE6C0 }, 0xFF000000, 0xFFFFE6C0), now)
    }
    @Test fun blueScene() = shoot("v6-blue-scene") { TheaterStill(crowd(5), lit(List(8) { 0xFF4A90E0 }, 0xFF4A90E0, 0xFF4A90E0), now) }
    @Test fun soloBrick6() = shoot("v6-solo-brick-wall") { TheaterStill(crowd(1), brick, now) }
    @Test fun soloBrickCinema6() = shoot("v6-solo-brick-wall-cinema") { TheaterStill(crowd(1), brick, now, framing = Framing.Cinema) }
    @Test fun flashFlinch() = shoot("v6-reaction-flash") {
        val g = crowd(5); val idle = idleFor(g); idle.cues.flashAt = now - 250L
        TheaterStill(g, brick, now, idle = idle)
    }
    @Test fun leanIn() = shoot("v6-reaction-lean-in-dark") {
        val g = crowd(1); val idle = idleFor(g); idle.cues.leanIn = 1f
        TheaterStill(g, lit(List(8) { 0xFF2A2030 }, 0xFF2A2030, 0xFF2A2030), now, idle = idle)
    }
}
