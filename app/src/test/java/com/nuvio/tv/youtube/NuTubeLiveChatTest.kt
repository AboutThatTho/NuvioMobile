package com.nuvio.tv.youtube

import android.app.Application
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.liskovsoft.youtubeapi.community.YouTubeCommunity
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.TextInputDialog
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.mobile.MobilePlayerButtons
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.screens.player.PlayerUiState
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.net.URLDecoder

/** A live stream's chat: the list, the phone's sheet and the TV's menu. Nothing is sent. MENU_SHOTS=<folder> saves pictures. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NuTubeLiveChatTest {
    @get:Rule val compose = createComposeRule()

    private fun line(n: Int) = YtChatLine("id$n", "@viewer$n", if (n % 5 == 0) "Message $n goes on for a good while, so that it needs more than the one line of the sheet" else "Message $n")
    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @After fun clear() { MobileMode.phoneDevice = false; MobileMode.touchscreen = null; MobileMode.heldView = null }

    @Test
    fun `messages that come again after a lost connection show once`() {
        val chat = NuTubeChatLines()
        (1..300).forEach { chat.add(line(it)) }
        (1..300).forEach { chat.add(line(it)) }
        chat.add(line(301))
        chat.add(YtChatLine("blank", "@a", " "))
        assertEquals((102..301).map { "id$it" }, chat.lines.value.map { it.id })
        repeat(2) { chat.add(YtChatLine("", "@a", "No id")) }
        assertEquals(chat.lines.value.size, chat.lines.value.map { it.id }.distinct().size)
        chat.clear()
        chat.add(line(1))
        assertEquals(1, chat.lines.value.size)
    }

    @Test
    fun `a message is addressed as YouTube's own page does it`() {
        val sent = YouTubeCommunity::class.java.declaredMethods.first { it.name.startsWith("chatParams") && it.parameterCount == 2 && it.returnType == String::class.java }.apply { isAccessible = true }
            .invoke(YouTubeCommunity, "00000000000", "UC" + "0".repeat(22)) as String
        // As youtubei.js 18.3 builds it for the same stream.
        assertEquals("Q2lrcUp3b1lWVU13TURBd01EQXdNREF3TURBd01EQXdNREF3TURBd0Vnc3dNREF3TURBd01EQXdNQkFCR0FRJTNE", sent)
        assertTrue(URLDecoder.decode(String(Base64.decode(sent, 0)), "UTF-8").endsWith("="))
    }

    @Test
    fun `the phone's sheet follows the chat, stays while you read back, and keeps your words until they are sent`() {
        MobileMode.phoneDevice = true
        var lines by mutableStateOf((1..60).map(::line))
        val sent = mutableListOf<String>()
        var finish: (() -> Unit)? = null
        compose.setContent {
            NuvioTheme { Box(Modifier.fillMaxSize().padding(top = 231.dp)) { NuTubeChatSheet(lines, false, { words, done -> sent += words; finish = done }, {}) } }
        }
        compose.waitForIdle()
        compose.picture("chat sheet")
        compose.assertTapsFit()
        compose.onNodeWithText("Message 59", substring = true).assertExists()
        lines = lines + line(61)
        compose.waitForIdle()
        compose.onNodeWithText("Message 61", substring = true).assertExists()

        compose.onNodeWithText("Message 61", substring = true).performTouchInput { swipeDown(startY = 0f, endY = 500f) }
        compose.waitForIdle()
        compose.onNodeWithText("Message 61", substring = true).assertDoesNotExist()
        lines = lines + line(62)
        compose.waitForIdle()
        compose.onNodeWithText("Message 62", substring = true).assertDoesNotExist()

        compose.onNode(hasSetTextAction()).performTextInput("x".repeat(250))
        compose.picture("chat sheet writing")
        compose.assertTapsFit()
        compose.onNodeWithContentDescription(text(R.string.nutube_comment_send)).performClick()
        assertEquals(listOf("x".repeat(200)), sent)
        compose.onNodeWithText("x".repeat(200)).assertExists()
        compose.runOnIdle { finish!!() }
        compose.onNodeWithText("x".repeat(200)).assertDoesNotExist()
    }

    @Test
    fun `an empty chat says it is waiting`() {
        MobileMode.phoneDevice = true
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().padding(top = 231.dp)) { NuTubeChatSheet(emptyList(), false, { _, _ -> }, {}) } } }
        compose.waitForIdle()
        compose.picture("chat sheet empty")
        compose.onNodeWithText(text(R.string.nutube_waiting_chat)).assertExists()
    }

    /** Beside the video, as the player lays it out, with the badge and Back in the video's corner. */
    private fun sideways(name: String) {
        MobileMode.phoneDevice = true
        MobileMode.touchscreen = true
        MobileMode.heldView = true // Opened upright: how it is held now counts
        val panel = PlayerUiState(showYouTubePanel = true, youTubePanelStartWithComments = true)
        var room = 0.dp
        compose.setContent {
            NuvioTheme {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    room = nuTubeSideRoom(panel)
                    Box(Modifier.fillMaxSize().padding(end = room).background(Color.DarkGray))
                    MobilePlayerButtons({}, upright = false, onFullScreen = null)
                    YouTubeLiveBadge(besideBack = true)
                    NuTubeChatSheet((1..60).map(::line), false, { _, _ -> }, {})
                }
            }
        }
        compose.waitForIdle()
        compose.picture(name)
        compose.assertTapsFit()
        val sheet = compose.onNodeWithText(text(R.string.nutube_live_chat)).getUnclippedBoundsInRoot()
        val back = compose.onNodeWithContentDescription(text(R.string.action_back)).getUnclippedBoundsInRoot()
        val badge = compose.onNodeWithText(text(R.string.nutube_live_badge)).getUnclippedBoundsInRoot()
        val whole = compose.onAllNodes(isRoot())[0].getUnclippedBoundsInRoot()
        assertTrue("the sheet starts where the video ends", room > 0.dp && sheet.left >= whole.right - room)
        assertTrue("the badge is clear of Back", badge.left >= back.right)
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-hdpi") fun `on a tablet held sideways the chat is beside the video`() = sideways("chat tablet sideways")

    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun `on a small phone held sideways the chat is beside the video`() = sideways("chat phone sideways")

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-hdpi")
    fun `on a tablet opened sideways and turned upright the chat fills the room under the video`() {
        MobileMode.phoneDevice = true
        MobileMode.heldView = false
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().padding(top = 450.dp)) { NuTubeChatSheet((1..60).map(::line), false, { _, _ -> }, {}) } } }
        compose.waitForIdle()
        compose.picture("chat tablet upright")
        compose.assertTapsFit()
        assertTrue(compose.onNodeWithText(text(R.string.nutube_live_chat)).getUnclippedBoundsInRoot().left < 40.dp)
    }

    private fun tvMenu(name: String) {
        val done = mutableListOf<String>()
        val viewModel = mockk<YouTubePlayerViewModel>(relaxed = true) { every { chat } returns MutableStateFlow((1..60).map(::line)) }
        var look by mutableStateOf(ChatAppearance())
        compose.setContent {
            NuvioTheme {
                Box(Modifier.fillMaxSize().background(Color.DarkGray)) {
                    YouTubeChatOverlay(viewModel, look)
                    YouTubeChatSettingsPanel(look, { look = it }, { done += "write" }, { done += "hide" }, {})
                }
            }
        }
        compose.waitForIdle()
        fun press(key: Key) {
            compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }
        compose.picture("$name first")
        press(Key.DirectionCenter)
        repeat(3) { press(Key.DirectionDown) }
        compose.picture("$name middle")
        repeat(3) { press(Key.DirectionDown) }
        compose.picture("$name last")
        press(Key.DirectionCenter)
        assertEquals(listOf("write", "hide"), done)
        compose.assertNothingCutOff { compose.waitForIdle() }
    }

    @Test @Config(qualifiers = TV) fun `the TV's menu writes, changes the look and hides`() = tvMenu("tv chat menu")

    /** The longest words. */
    @Test @Config(qualifiers = "de-$TV") fun `the TV's menu in German`() = tvMenu("tv chat menu de")

    @Test
    @Config(qualifiers = TV)
    fun `the TV's box to write in`() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false) // By touch, buttons take no highlight
        compose.setContent {
            NuvioTheme { TextInputDialog(text(R.string.nutube_chat_write), "", text(R.string.nutube_live_chat), text(R.string.nutube_comment_send), {}, {}, maxLength = CHAT_MESSAGE_LENGTH) }
        }
        compose.waitForIdle()
        compose.picture("tv chat write")
        // Not the box, which comes first: its hint lies inside it.
        var box = true
        compose.assertNothingCutOff(skip = { box.also { box = false } }) { compose.waitForIdle() }
        compose.onNode(hasSetTextAction()).performTextInput("Hello from the couch, this one is quite a long message to see how the box takes it when it is wider than the box is")
        compose.waitForIdle()
        compose.picture("tv chat write long")
        compose.onNodeWithText(text(R.string.nutube_comment_send)).requestFocus()
        compose.waitForIdle()
        compose.picture("tv chat write post")
    }
}

private const val PHONE = "w411dp-h891dp-port-xhdpi"
private const val TV = "w960dp-h540dp-land-television"
