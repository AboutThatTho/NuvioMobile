package com.nuvio.tv.ui.screens.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.media.ImageReader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.request.allowHardware
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.core.player.BackgroundTrailerController
import com.nuvio.tv.core.player.LocalBackgroundTrailerController
import com.nuvio.tv.domain.model.FocusedPosterTrailerPlaybackTarget
import com.nuvio.tv.ui.screens.ambient.AmbientSlide
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.StableList
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** Modern Home's own hero under the Full Hero Carousel: its trailer, and how its picture comes in over the carousel. */
@OptIn(ExperimentalTestApi::class, DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television", application = android.app.Application::class)
class HeroLandingPictureTest {
    @get:Rule val compose = createComposeRule()

    private val controller = BackgroundTrailerController()

    private fun art(name: String, color: Int): String {
        val file = File.createTempFile(name, ".png")
        file.outputStream().use { out -> Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(Bitmap.CompressFormat.PNG, 90, out) }
        return "file://${file.toURI().path}" // A Windows path needs its slashes turned
    }

    private fun settle(times: Int = 15) = repeat(times) { compose.mainClock.advanceTimeBy(200); Thread.sleep(10); compose.waitForIdle() }

    private fun press(key: Key) = compose.onRoot().performKeyInput { pressKey(key) }

    /** The page drawn as a TV draws it, layers and all: a view drawn on a plain bitmap blends its layers in another way. */
    private fun picture(name: String): Bitmap {
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val shot = compose.runOnIdle {
            ImageReader.newInstance(view.width, view.height, PixelFormat.RGBA_8888, 1).use { reader ->
                val page = RenderNode("page").apply { setPosition(0, 0, view.width, view.height) }
                view.draw(page.beginRecording())
                page.endRecording()
                val renderer = HardwareRenderer()
                renderer.setSurface(reader.surface)
                renderer.setContentRoot(page)
                renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
                val bitmap = reader.acquireNextImage().use { image ->
                    val plane = image.planes[0]
                    Bitmap.createBitmap(plane.rowStride / plane.pixelStride, view.height, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(plane.buffer) }
                }
                renderer.destroy()
                bitmap
            }
        }
        System.getenv("NUVIO_TEST_PICTURES")?.let { File(it, "hero-$name.png").outputStream().use { out -> shot.compress(Bitmap.CompressFormat.PNG, 90, out) } }
        return shot
    }

    private fun show(carouselArt: Int, fullScreen: Boolean) {
        val viewModel = mockk<HeroLandingViewModel>(relaxed = true)
        every { viewModel.enabled } returns MutableStateFlow(true)
        every { viewModel.settled } returns MutableStateFlow(true)
        val slideArt = art("slide", carouselArt)
        every { viewModel.slides } returns MutableStateFlow(List(2) { AmbientSlide("$it", "Title $it", slideArt, null, emptyList(), itemId = "$it", apiType = "movie", catalogName = "", year = "2019") })
        every { viewModel.landing } returns true
        every { viewModel.slideIndex } returns 0
        every { viewModel.peek } returns HeroPeek()
        val white = art("card", 0xFFFFFFFF.toInt())
        val rows = StableList(List(3) { row ->
            HeroCarouselRow("row$row", "Row $row", row, StableList(List(4) {
                val id = "r$row-$it"
                val hero = HeroPreview("Film $it", null, null, null, yearText = null, imdbText = null, genres = StableList(), poster = null, backdrop = white, imageUrl = null)
                ModernCarouselItem(id, "Film $it", null, null, hero, ModernPayload.Catalog(id, id, "movie", "", "Film $it", null, "movie"))
            }))
        })
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext<Context>()).allowHardware(false).build())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalContentFocusRequester provides remember { FocusRequester() }, LocalBackgroundTrailerController provides controller) {
                    // Red stands in for the trailer, which plays behind the whole page (NuvioNavHost).
                    Box(Modifier.fillMaxSize().background(Color.Red)) {
                        HeroLandingHost(onOpen = { _, _ -> }, scrollToTopTrigger = 0, viewModel = viewModel) {
                            ModernHomeContent(
                                uiState = HomeUiState(
                                    isLoading = false,
                                    heroEnrichmentEnabled = false,
                                    modernHeroFullScreenBackdropEnabled = fullScreen,
                                    focusedPosterBackdropExpandEnabled = true,
                                    focusedPosterBackdropExpandDelaySeconds = 1,
                                    focusedPosterBackdropTrailerEnabled = true,
                                    focusedPosterBackdropTrailerPlaybackTarget = FocusedPosterTrailerPlaybackTarget.HERO_MEDIA
                                ),
                                modernPresentation = ModernHomePresentationState(rows, buildCarouselRowLookups(rows.list)),
                                focusState = HomeScreenFocusState(),
                                enrichingItemId = mutableStateOf(null),
                                enrichedPreviews = mutableStateOf(emptyMap()),
                                failedEnrichmentIds = mutableStateOf(emptySet()),
                                trailerPreviewUrls = mapOf("r0-0" to "https://example.com/trailer.mp4"),
                                onNavigateToDetail = { _, _, _ -> },
                                onContinueWatchingClick = {},
                                onRequestTrailerPreview = { _, _, _, _ -> },
                                onLoadMoreCatalog = { _, _, _ -> },
                                onRemoveContinueWatching = { _, _, _, _ -> },
                                onSaveFocusState = { _, _, _, _, _, _, _, _ -> }
                            )
                        }
                    }
                }
            }
        }
        settle()
    }

    private fun trailerShows(fullScreen: Boolean) {
        show(0xFF204020.toInt(), fullScreen)
        assertNull("nothing plays behind the carousel", controller.activeRequest)
        press(Key.DirectionDown)
        settle()
        val request = controller.activeRequest
        assertNotNull("the highlighted card's trailer is asked for", request)
        compose.runOnIdle { controller.markRendered(request!!.videoUrl); request.onFirstFrameRendered() }
        settle()
        val shot = picture("trailer-$fullScreen")
        val seen = shot.getPixel(840, 100)
        assertTrue("the trailer is seen through the page: ${Integer.toHexString(seen)}", android.graphics.Color.red(seen) > 150 && android.graphics.Color.green(seen) < 60)
        press(Key.DirectionUp)
        settle()
        assertNull("and it stops under the carousel", controller.activeRequest)
        val back = picture("carousel-$fullScreen").getPixel(840, 100)
        assertTrue("the carousel covers it: ${Integer.toHexString(back)}", android.graphics.Color.red(back) < 60)
    }

    @Test fun `a trailer plays in the hero under the carousel`() = trailerShows(fullScreen = false)

    @Test fun `a trailer plays in the full-screen hero under the carousel`() = trailerShows(fullScreen = true)

    @Test
    fun `the picture's edge never shows as it comes in or goes out`() {
        show(0xFF000000.toInt(), fullScreen = false) // a black carousel: anything lit is the card's white picture
        fun check(way: String, key: Key) {
            press(key)
            var partly = 0
            repeat(16) { step ->
                compose.mainClock.advanceTimeBy(32)
                compose.waitForIdle()
                val shot = picture("$way-$step")
                fun light(x: Int, y: Int) = android.graphics.Color.green(shot.getPixel(x, y))
                if (light(900, 60) in 30..220) partly++
                // The steepest step from one pixel to the next, right of the text.
                for (y in intArrayOf(60, 120)) {
                    val step1 = (240 until 958).maxOf { abs(light(it, y) - light(it - 1, y)) }
                    assertTrue("$way, frame $step, line $y: a hard edge of $step1", step1 <= 6)
                }
            }
            assertTrue("caught on its way $way", partly >= 2)
            settle()
        }
        check("in", Key.DirectionDown)
        check("out", Key.DirectionUp)
    }
}
