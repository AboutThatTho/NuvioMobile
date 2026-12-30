package com.nuvio.tv.ui.screens.discover

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.request.allowHardware
import com.nuvio.tv.core.discover.DiscoverMixRecipe
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.DiscoverMix
import com.nuvio.tv.domain.model.DiscoverMixPick
import com.nuvio.tv.domain.model.DiscoverMixShow
import com.nuvio.tv.domain.model.DiscoverMixes
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.mobile.LocalMobileBarRoom
import com.nuvio.tv.mobile.LocalPhoneNav
import com.nuvio.tv.mobile.MobileBarRoom
import com.nuvio.tv.mobile.mobilePage
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** A channel's own page: what plays next, its buttons, and the shows in it. */
@OptIn(ExperimentalTestApi::class, DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class DiscoverMixScreenTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val tablet = TabletPill()

    private val picture = File.createTempFile("mix", ".png").let { file ->
        val bmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        bmp.setPixels(IntArray(1280 * 720) { if ((it % 1280 / 80 + it / 1280 / 80) % 2 == 0) 0xFF35607A.toInt() else 0xFF2A4C62.toInt() }, 0, 1280, 0, 0, 1280, 720)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
        "file://${file.path}"
    }
    private val names = listOf("The Good Life", "After Life", "My Mad Fat Diary", "Crashing", "Monarch of the Glen", "Outnumbered", "Phoenix Nights", "Only Fools and Horses")
    private val shows = names.mapIndexed { at, name -> DiscoverMixShow("tt$at", name, poster = picture, backdrop = picture) }
    private fun episode(at: Int) = DiscoverMixPick.Episode(
        shows[at],
        Meta(
            id = "tt$at", type = ContentType.SERIES, name = names[at], poster = picture, posterShape = PosterShape.POSTER, background = picture, logo = null,
            description = null, releaseInfo = "1975", imdbRating = null, genres = listOf("Comedy"), runtime = "25 min", director = emptyList(), cast = emptyList(),
            videos = emptyList(), country = null, awards = null, language = null, links = emptyList()
        ),
        Video("tt$at:2:4", "The Day Peace Broke Out", "1976-01-01", picture, season = 2, episode = 4, overview = "Leeks start to go missing from the front garden, and Tom decides to stay up all night with an air rifle to catch whoever is taking them.")
    )

    private val mix = MutableStateFlow<DiscoverMix?>(DiscoverMix(DiscoverMixes.READY_PREFIX + "feel", "Feel-good • UK and Ireland", shows, recipe = DiscoverMixRecipe().encode()))
    private val state = MutableStateFlow(DiscoverMixUiState(loading = false, pick = episode(0), coming = (1..6).map(::episode)))
    private val sources = MutableStateFlow(true)
    private val saved = MutableStateFlow<String?>(null)
    private val model = mockk<DiscoverMixViewModel>(relaxed = true).also { model ->
        every { model.mix } returns mix
        every { model.state } returns state
        every { model.gone } returns MutableStateFlow(false)
        every { model.pickSources } returns sources
        every { model.savedAs } returns saved
        every { model.start } returns emptyFlow()
        every { model.stop() } answers { state.update { it.copy(countdown = null) } }
        every { model.setKeepPlaying(any()) } answers { mix.update { it?.copy(keepPlaying = firstArg()) } }
    }
    private var adjusted: String? = null

    private fun settle(times: Int = 6) = repeat(times) { compose.mainClock.advanceTimeBy(200); Thread.sleep(5); compose.waitForIdle() }
    private fun press(key: Key, times: Int = 1) = repeat(times) { compose.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }; settle(3) }
    private fun button(name: String) = compose.onNodeWithContentDescription(name)

    private fun show(phone: Boolean = false, bar: Boolean = false) {
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext<android.content.Context>()).allowHardware(false).coroutineContext(Dispatchers.Main.immediate).build())
        if (phone) tablet.touch()
        compose.setContent {
            NuvioTheme {
                val nav = rememberNavController()
                CompositionLocalProvider(LocalPhoneNav provides nav.takeIf { phone }, LocalMobileBarRoom provides if (bar) MobileBarRoom(80.dp, top = 40.dp) else null) {
                    NavHost(nav, "home") {
                        mobilePage("home") { Box(Modifier.fillMaxSize()) }
                        mobilePage("discover_mix") { DiscoverMixScreen(onBack = {}, onPlay = { _, _ -> }, onOpenShow = {}, onFindShow = {}, onAdjust = { adjusted = it }, viewModel = model) }
                    }
                }
                LaunchedEffect(Unit) { nav.navigate("discover_mix") }
            }
        }
        settle(20)
    }

    private fun check(name: String) {
        tablet.picture(compose, name)
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `nothing is cut off or covered when it is highlighted`() {
        show()
        button("Play").assertIsFocused()
        val details = compose.onNodeWithText("Comedy • 25m • 1976").getUnclippedBoundsInRoot()
        assertTrue("the words stand above the buttons", details.bottom <= button("Play").getUnclippedBoundsInRoot().top)
        assertTrue("the tiles are whole", compose.onNodeWithText("Up Next").getUnclippedBoundsInRoot().top < 540.dp)
        check("mix-tv")
    }

    @Test
    fun `counting down and after a missed link it still fits`() {
        state.update { it.copy(countdown = 9, noLink = episode(1)) }
        show()
        check("mix-tv-counting")
    }

    @Test
    fun `a viewer's own channel with every episode seen still fits`() {
        mix.update { it?.copy(id = "own", recipe = null) }
        state.value = DiscoverMixUiState(loading = false, pick = DiscoverMixPick.AllSeen)
        show()
        check("mix-tv-seen")
    }

    @Test
    @Config(qualifiers = "+de")
    fun `long names fit under the buttons`() {
        saved.value = "x"
        show()
        check("mix-tv-de")
    }

    @Test
    fun `the remote walks the page and Options keeps its place`() {
        show()
        press(Key.DirectionDown); compose.onNodeWithText("Coming Up").assertIsFocused()
        press(Key.DirectionRight, 3); press(Key.DirectionDown); press(Key.DirectionUp); press(Key.DirectionUp); button("Play").assertIsFocused()
        press(Key.DirectionRight, 5); button("Options").assertIsFocused()
        tablet.picture(compose, "mix-tv-options-lit")
        press(Key.DirectionCenter); settle()
        tablet.picture(compose, "mix-tv-menu")
        compose.onNodeWithText("Unwatched Only").assertIsFocused()
        press(Key.DirectionDown); press(Key.DirectionCenter)
        verify { model.setKeepPlaying(false) }
        compose.onNodeWithText("Off").assertExists()
        compose.assertNothingCutOff { settle() }
        press(Key.DirectionDown, 4); compose.onNodeWithText("Adjust Channel").assertIsFocused()
        press(Key.DirectionCenter); settle()
        assertTrue("Adjust opens the channel's choices", adjusted != null)
    }

    @Test
    fun `opening Options stops the countdown and the highlight comes back to it`() {
        state.update { it.copy(countdown = 9) }
        show()
        press(Key.DirectionRight, 3); button("Options").assertIsFocused()
        press(Key.DirectionCenter); settle()
        verify { model.stop() }
        press(Key.Back); settle()
        button("Options").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-port-xhdpi")
    fun `it fits an upright phone`() {
        show(phone = true, bar = true)
        tablet.picture(compose, "mix-phone")
        compose.assertTapsFit()
        button("Options").performClick()
        settle()
        tablet.picture(compose, "mix-phone-menu")
        compose.onNodeWithText("Pick Sources for Me").assertExists()
    }

    @Test
    @Config(qualifiers = "w924dp-h411dp-land-xhdpi")
    fun `it fits a phone held sideways`() {
        show(phone = true)
        tablet.picture(compose, "mix-phone-sideways")
        val play = button("Play").getUnclippedBoundsInRoot()
        assertTrue("the buttons are on screen, beside the words: $play", play.bottom <= compose.onNodeWithText("Coming Up").getUnclippedBoundsInRoot().top)
        assertTrue(play.left >= compose.onNodeWithText("S2 E4 • The Day Peace", substring = true, useUnmergedTree = true).getUnclippedBoundsInRoot().right)
        compose.assertTapsFit()
    }

    @Test
    @Config(qualifiers = "sw670dp-w1071dp-h670dp-land-xhdpi")
    fun `it fits a tablet`() {
        show(phone = true)
        tablet.picture(compose, "mix-tablet")
        compose.assertTapsFit()
    }
}
