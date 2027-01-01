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
}
