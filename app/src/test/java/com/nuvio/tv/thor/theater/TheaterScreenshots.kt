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
import com.nuvio.tv.thor.effects.Ambilight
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
@Config(sdk = [34], qualifiers = "w540dp-h620dp-port-xhdpi", application = Application::class)
class TheaterScreenshots {
    @get:Rule val compose = createComposeRule()
    private val out = "build/thor-screens"
    private val now = 100_000L

    private fun guests(reaction: Boolean = false, arrival: Boolean = false) = listOf(
        Guest("1", "Ron", TheaterLook(2, 1, 0, 5, 0), 7, me = false, me = true, reaction = if (reaction) "😂" else null, reactedAt = if (reaction) now - 250 else 0L),
        Guest("2", "Maya", TheaterLook(1, 2, 4, 7, 1), 6, me = false),
        Guest("3", "Dre", TheaterLook(4, 5, 0, 0, 2), 8, me = false),
        Guest("4", "Kenji", TheaterLook(0, 4, 1, 3, 3), 2, me = false, arrivedAt = if (arrival) now - 260 else 0L),
        Guest("5", "Sam", TheaterLook(3, 3, 3, 9, 0), 1, me = false, reaction = if (reaction) "🔥" else null, reactedAt = if (reaction) now - 900 else 0L),
    )

    private val sunset = Ambilight.Light(Color(0xFFE8741C).toArgb(), Color(0xFF7A2FB8).toArgb(), Color(0xFFC0582C).toArgb(), 0.62f, 0f)
    private val ocean = Ambilight.Light(Color(0xFF1E6FD9).toArgb(), Color(0xFF1FB5A8).toArgb(), Color(0xFF2A7EC0).toArgb(), 0.4f, 0f)
    private val flash = Ambilight.Light(Color(0xFFFFE9B0).toArgb(), Color(0xFFFFB347).toArgb(), Color(0xFFFFD27A).toArgb(), 0.95f, 0.9f)

    private fun shoot(name: String, front: Boolean, light: Ambilight.Light?, playing: Boolean = true, reaction: Boolean = false, arrival: Boolean = false) {
        compose.setContent {
            TheaterView(guests(reaction, arrival), playing, front, lighting = true, Modifier.fillMaxSize().background(Color.Black), still = light to now)
        }
        compose.mainClock.advanceTimeBy(5_000)
        compose.onRoot().captureRoboImage("$out/$name.png")
    }

    @Test fun behindSunset() = shoot("theater-behind-sunset", front = false, light = sunset)
    @Test fun frontSunset() = shoot("theater-front-sunset", front = true, light = sunset)
    @Test fun behindOcean() = shoot("theater-behind-ocean", front = false, light = ocean)
    @Test fun frontOcean() = shoot("theater-front-ocean", front = true, light = ocean)
    @Test fun frontFlashReaction() = shoot("theater-front-flash-reaction", front = true, light = flash, reaction = true)
    @Test fun behindArrival() = shoot("theater-behind-arrival-reaction", front = false, light = sunset, reaction = true, arrival = true)
    @Test fun pausedHouseLights() = shoot("theater-front-paused", front = true, light = sunset, playing = false)
}
