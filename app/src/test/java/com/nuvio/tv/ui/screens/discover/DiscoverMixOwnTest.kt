package com.nuvio.tv.ui.screens.discover

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.request.allowHardware
import com.nuvio.tv.core.discover.DiscoverMixPreview
import com.nuvio.tv.core.discover.DiscoverMixRecipe
import com.nuvio.tv.core.discover.DiscoverWidened
import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.domain.model.DiscoverPick
import com.nuvio.tv.mobile.LocalPhoneNav
import com.nuvio.tv.mobile.mobilePage
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Create Your Own Channel on a TV: the choices sit next to their names and the posters fit whole below them. */
@OptIn(ExperimentalTestApi::class, DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class DiscoverMixOwnTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val tablet = TabletPill()

    /** A frame drawn right at the picture's edges, so a crop shows. */
    private val poster = File.createTempFile("own", ".png").let { file ->
        val bmp = Bitmap.createBitmap(342, 513, Bitmap.Config.ARGB_8888)
        bmp.setPixels(IntArray(342 * 513) { val x = it % 342; val y = it / 342; if (x < 20 || x > 321 || y < 20 || y > 492) 0xFFFFC040.toInt() else 0xFF35607A.toInt() }, 0, 342, 0, 0, 342, 513)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
        "file://${file.path}"
    }
    private val picks = List(15) { DiscoverPick(it, true, "Show $it", poster, poster, released = "1995-01-01", rating = 8f, votes = 500, overview = "") }
    private val state = MutableStateFlow(DiscoverMixOwnState(preview = DiscoverMixPreview(picks, DiscoverWidened.NONE, false), finding = false))
    private val model = mockk<DiscoverMixOwnViewModel>(relaxed = true).also { model ->
        every { model.state } returns state
        every { model.made } returns emptyFlow()
        every { model.change(any()) } answers { state.update { it.copy(recipe = firstArg<(DiscoverMixRecipe) -> DiscoverMixRecipe>()(it.recipe)) } }
    }

    private fun settle(times: Int = 6) = repeat(times) { compose.mainClock.advanceTimeBy(200); Thread.sleep(5); compose.waitForIdle() }
    private fun press(key: Key, times: Int = 1) = repeat(times) { compose.onNode(isRoot()).performKeyInput { pressKey(key) }; settle(3) }
    private fun bounds(text: String) = compose.onAllNodesWithText(text).onFirst().getUnclippedBoundsInRoot()

    private fun show(skin: AppSkin = AppSkin.CLASSIC, start: Dp = 0.dp) {
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext<android.content.Context>()).allowHardware(false).coroutineContext(Dispatchers.Main.immediate).build())
        compose.setContent { NuvioTheme(launcherSkin = skin) { Box(Modifier.padding(start = start)) { DiscoverMixOwnScreen(onBack = {}, onMade = {}, viewModel = model) } } }
        settle(10)
    }

    private fun checkPosters() {
        val first = compose.onNodeWithContentDescription("Show 0").getUnclippedBoundsInRoot()
        assertEquals("a poster keeps its shape", 1.5f, first.height / first.width, .02f)
        assertTrue("big enough to read: ${first.height}", first.height >= 130.dp)
        assertTrue("clear of the screen's bottom: ${first.bottom}", first.bottom <= 526.dp)
        assertTrue("clear of the buttons", first.top >= bounds("Create Channel").bottom + 12.dp)
    }

    @Test
    fun `the choices start next to their names and the posters are whole`() {
        show()
        checkPosters()
        val gap = bounds("Any").left - bounds("Decade").right
        assertTrue("gap $gap", gap in 20.dp..56.dp)
    }

    @Test
    @Config(qualifiers = "+sl")
    fun `a language with long names shows them whole beside the choices`() {
        show()
        val longest = bounds("Ujemanje z okusom")
        assertTrue("on one line: ${longest.height}", longest.height <= 26.dp)
    }

    @Test
    fun `the remote reaches the last choice of every row and the buttons`() {
        show()
        press(Key.DirectionRight, 6)
        press(Key.DirectionDown); press(Key.DirectionRight, 7)
        press(Key.DirectionDown); press(Key.DirectionRight, 8)
        press(Key.DirectionDown); press(Key.DirectionRight, 18)
        press(Key.DirectionDown); press(Key.DirectionLeft, 2); press(Key.DirectionRight, 2)
        press(Key.DirectionDown); compose.onNodeWithText("Create Channel").assertIsFocused()
        press(Key.DirectionRight); compose.onNodeWithText("Start over").assertIsFocused()
        checkPosters()
    }

    @Test
    fun `nothing is cut off or covered when it is highlighted`() {
        show()
        tablet.picture(compose, "tv-own")
        compose.assertNothingCutOff { settle() }
    }

    @Test
    fun `it still fits beside the side menu in Glass`() = besideTheMenu(AppSkin.GLASS)

    @Test
    fun `it still fits beside the side menu in Material`() = besideTheMenu(AppSkin.MATERIAL)

    /** Opened from another page by touch, where the Back button is. */
    private fun sideways(name: String) {
        tablet.touch()
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext<android.content.Context>()).allowHardware(false).coroutineContext(Dispatchers.Main.immediate).build())
        compose.setContent {
            NuvioTheme {
                val nav = rememberNavController()
                CompositionLocalProvider(LocalPhoneNav provides nav) {
                    NavHost(nav, "home") {
                        mobilePage("home") { Box(Modifier.fillMaxSize()) }
                        mobilePage("discover_mix_own") { DiscoverMixOwnScreen(onBack = {}, onMade = {}, viewModel = model) }
                    }
                }
                LaunchedEffect(Unit) { nav.navigate("discover_mix_own") }
            }
        }
        settle(10)
        tablet.picture(compose, name)
        val back = compose.onNodeWithContentDescription("Back", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val title = bounds("Create Your Own Channel")
        assertEquals("level with Back", (back.top + back.bottom).value / 2, (title.top + title.bottom).value / 2, 2f)
        assertTrue("after Back: $back $title", title.left >= back.right)
        compose.assertTapsFit()
    }

    @Test
    @Config(qualifiers = "sw670dp-w1071dp-h670dp-land-xhdpi")
    fun `on a tablet the title stands beside Back`() {
        sideways("own-tablet")
        assertEquals("in line with the choices' names", bounds("Decade").left.value, bounds("Create Your Own Channel").left.value, 1f)
        val poster = compose.onNodeWithContentDescription("Show 0").getUnclippedBoundsInRoot()
        assertTrue("$poster", poster.height > 200.dp && poster.bottom <= 660.dp)
    }

    @Test
    @Config(qualifiers = "w924dp-h411dp-land-xhdpi")
    fun `on a phone held sideways the title stands beside Back`() = sideways("own-phone-sideways")

    private fun besideTheMenu(skin: AppSkin) {
        show(skin, start = 96.dp)
        checkPosters()
        compose.assertNothingCutOff { settle() }
    }
}
