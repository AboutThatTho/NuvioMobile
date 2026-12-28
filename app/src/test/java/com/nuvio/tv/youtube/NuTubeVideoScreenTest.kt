package com.nuvio.tv.youtube

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** What opens over a nuTube video on a TV: its description and the page of related videos, in every theme. */
@OptIn(ExperimentalTestApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-mdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NuTubeVideoScreenTest(private val skin: AppSkin) {
    @get:Rule val compose = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun skins() = AppSkin.entries.map { arrayOf<Any>(it) }
    }

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun show(page: @Composable () -> Unit) {
        asTelevision()
        compose.setContent {
            NuvioTheme(launcherSkin = skin) {
                CompositionLocalProvider(LocalInputModeManager provides remote) {
                    Box(Modifier.fillMaxSize().background(Color.LightGray)) { page() }
                }
            }
        }
        settle()
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }
        settle()
    }

    private val sought = mutableListOf<Long>()
    private var closed = 0

    private fun showDescription(description: String?) = show {
        NuTubeDescriptionSheet(YtPlayerState(info = info(description)), onClose = { closed++ }, onSeekTo = { sought += it })
    }

    private fun info(description: String?) = YtVideoInfo(
        videoId = "v", title = "This Christmas movie is a 90 minute Disney commercial", author = "Drew Gooden", authorImage = null, channelId = "c",
        subscribers = "4.89M subscribers", likeCount = "107K", dislikeCount = null, viewCount = "3.4M views", publishedDate = "Published on Dec 22, 2026",
        liked = false, disliked = false, subscribed = false, commentsKey = null, newestCommentsKey = null, liveChatKey = null,
        chapters = emptyList(), description = description
    )

    private val paragraphs = "Try Rocket Money's premium features for free for 7 days with my link: https://RocketMoney.com/DrewGooden.\n" +
        "Cancel anytime in the app, automatically renews after 7 days.\n\ncome see my band on tour:\nhttps://linktr.ee/arythmia\n\n" +
        "merch:\nhttps://www.drewgoodenshop.com/\n\nfollow me:\nhttps://www.instagram.com/drewisgooden\n\n"
    private val times = "0:00 Intro\n2:15 The plot, such as it is\n14:40 Every single product in the background\n1:02:33 Outro"

    @Test
    fun `the description reads on with Down, stops on its times, and OK jumps there`() {
        showDescription(paragraphs + times + "\n\n" + "Thanks for watching. ".repeat(20))
        compose.onNodeWithText("Try Rocket Money", substring = true).assertExists()
        press(Key.DirectionCenter)
        assertEquals("Nothing to press on plain text", 0, closed)
        press(Key.DirectionDown, 2)
        press(Key.DirectionCenter)
        assertEquals(1, sought.size)
        assertEquals(1, closed)
    }

    @Test
    fun `Down gets to the end of a long description and Up back to its start`() {
        showDescription((1..30).joinToString("\n\n") { "Paragraph $it. " + "Words to fill a line or two. ".repeat(6) } + "\n\nThe very end")
        press(Key.DirectionDown, 40)
        compose.onNodeWithText("The very end").assertExists()
        press(Key.DirectionUp, 40)
        compose.onNodeWithText("Paragraph 1.", substring = true).assertExists()
    }

    @Test
    fun `a video without a description says so, and Back closes it once`() {
        showDescription(null)
        compose.onNodeWithText("No description available.").assertExists()
        press(Key.Back)
        assertEquals(1, closed)
    }

    private fun item(n: Int) = YtItem(
        kind = YtKind.VIDEO, videoId = "v$n", title = "Video $n with a title that is long enough to need both of its lines on the card", author = "A Channel",
        thumbnail = null, badge = "12:34", isLive = false, channelId = null, percentWatched = 0, source = mockk<MediaItem>(relaxed = true)
    )

    @Test
    fun `related videos stand three across from the first line on`() {
        // The first list YouTube sends is short.
        val rows = listOf(YtRow("Related", listOf(item(1), item(2))), YtRow("", (3..5).map(::item)), YtRow("", (6..10).map(::item)))
        show { RelatedGrid(NuTubePlayerRowSource(emptyList(), {}, rows) {}, onClose = { closed++ }) }
        fun card(n: Int) = compose.onAllNodesWithText("Video $n with", substring = true).onFirst().fetchSemanticsNode().boundsInRoot
        fun lit() = compose.onNode(isFocused()).fetchSemanticsNode().boundsInRoot
        // Not the first card: it has the highlight, and has grown.
        assertEquals(card(2).top, card(3).top)
        assertTrue(card(4).top > card(3).top)
        assertEquals(card(2).left, card(5).left)
        assertTrue("Video 1 has the highlight", lit().contains(card(1).center))
        press(Key.DirectionRight, 2)
        press(Key.DirectionDown)
        assertTrue("Video 6 has the highlight", lit().contains(card(6).center))
        press(Key.DirectionDown, 2)
        assertTrue("Video 10 has the highlight", lit().contains(card(10).center))
        compose.assertNothingCutOff { settle() }
        press(Key.DirectionUp, 6)
        assertTrue("Up from the first line goes back to the video", closed > 0)
    }
}
