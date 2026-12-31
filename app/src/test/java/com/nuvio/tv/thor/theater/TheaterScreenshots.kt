package com.nuvio.tv.thor.theater

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage

import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

/**
 * Pictures of the watch-party theater as the Thor's bottom screen shows it (about 1080 × 1240), under different film
 * light: from behind and from the screen, a warm scene and a cold one, paused with the house lights up, a reaction and
 * an arrival. Written to app/build/thor-screens/ with -Droborazzi.test.record=true (.github/workflows/launcher-ayn-screens.yml).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], qualifiers = "w400dp-h460dp-port-xxhdpi", application = Application::class)
class TheaterScreenshots {
    @get:Rule val compose = createComposeRule()
    private val out = "build/thor-screens"
    private val now = 100_000L

    private fun guests(reaction: Boolean = false, arrival: Boolean = false, all: Boolean = true) = listOf(
        Guest("1", "Ron", TheaterLook(2, 1, 0, 5, 0), 2, me = true, reaction = if (reaction) "🔥" else null, reactedAt = if (reaction) now - 600 else 0L),
        Guest("2", "Maya", TheaterLook(1, 2, 4, 7, 1), 1, me = false, host = true, bubble = if (reaction) "no way he just did that" else null, bubbleAt = if (reaction) now - 1_000 else 0L),
        Guest("3", "Dre", TheaterLook(4, 5, 0, 0, 2), 3, me = false, status = GuestStatus.Waiting, reaction = if (reaction) "😂" else null, reactedAt = if (reaction) now - 900 else 0L),
        Guest("4", "Kenji", TheaterLook(0, 4, 1, 3, 3), 0, me = false, arrivedAt = if (arrival) now - 260 else 0L, reaction = if (reaction) "😍" else null, reactedAt = if (reaction) now - 700 else 0L),
        Guest("5", "Sam", TheaterLook(3, 3, 3, 9, 0), 4, me = false, reaction = if (reaction) "👏" else null, reactedAt = if (reaction) now - 500 else 0L, throwAt = if (reaction) now - 200 else 0L),
        Guest("6", "Lena", TheaterLook(2, 0, 2, 1, 1), 7, me = false, status = GuestStatus.Away),
    ).let { if (all) it else it.take(3) }

    private val sunset = TheaterLight(Color(0xFFE8741C).toArgb(), Color(0xFF7A2FB8).toArgb(), Color(0xFFC0582C).toArgb(), 0.62f, 0f)
    private val ocean = TheaterLight(Color(0xFF1E6FD9).toArgb(), Color(0xFF1FB5A8).toArgb(), Color(0xFF2A7EC0).toArgb(), 0.4f, 0f)
    private val flash = TheaterLight(Color(0xFFFFE9B0).toArgb(), Color(0xFFFFB347).toArgb(), Color(0xFFFFD27A).toArgb(), 0.95f, 0.9f)

    private fun shoot(name: String, light: TheaterLight?, playing: Boolean = true, reaction: Boolean = false, arrival: Boolean = false, all: Boolean = true, front: Boolean = false) {
        compose.setContent {
            TheaterView(
                guests(reaction, arrival, all), playing, front, lighting = true, Modifier.fillMaxSize().background(Color.Black), still = light to now,
                throws = if (reaction) listOf(Throw(4, 2, now - 380)) else emptyList(),
            )
        }
        compose.mainClock.advanceTimeBy(5_000)
        compose.onRoot().captureRoboImage("$out/$name.png")
    }

    @Test fun sunset() = shoot("theater-sunset", sunset)
    @Test fun ocean() = shoot("theater-ocean-three", ocean, all = false)
    @Test fun flashReaction() = shoot("theater-flash-reaction", flash, reaction = true)
    @Test fun arrival() = shoot("theater-arrival", sunset, arrival = true)
    @Test fun paused() = shoot("theater-paused", sunset, playing = false)
    @Test fun lookPreview() = shoot("theater-look-preview", sunset, playing = false, all = false, front = true)
}
