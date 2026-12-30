package com.nuvio.tv.ui.pages

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasRequestFocusAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import com.nuvio.tv.livetv.mui.MuiReorderPanel
import com.nuvio.tv.livetv.mui.ReorderRow
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.MenuPage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Reorder Channels: several rows are ticked, picked up and carried together with the remote. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MuiReorderPanelTest {
    @get:Rule val compose = createComposeRule()

    private val names = (1..14).map { if (it == 14) "A Channel With a Really Long Name That Goes On in 4K HDR (Backup)" else "Channel $it" }
    private var saved: List<String>? = null
    private var open by mutableStateOf(true)
    private val page = MenuPage(compose)

    private fun show() = page.show {
        if (open) MuiReorderPanel(
            title = "Reorder Channels", subtitle = "Sports", rows = names.mapIndexed { i, n -> ReorderRow("$i", n, hint = "${i + 1}") },
            startKey = "0", logos = true, moveOneHint = "Up / Down: move the channel", onDone = { saved = it; open = false },
        )
    }

    private fun press(key: Key) {
        val menu = compose.onAllNodes(isRoot())
        menu[menu.fetchSemanticsNodes().lastIndex].performKeyInput { pressKey(key) }
        repeat(2) { page.settle() }
    }

    private fun back() {
        compose.runOnUiThread { org.robolectric.shadows.ShadowDialog.getLatestDialog().onBackPressed() }
        page.settle()
    }

    private fun hold(name: String) {
        compose.onNode(hasText(name) and hasRequestFocusAction()).performSemanticsAction(SemanticsActions.OnLongClick)
        page.settle()
    }

    @Test fun `ticked rows move together and back saves`() {
        show()
        compose.picture("reorder first")
        hold("Channel 1")
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        hold("Channel 3")
        compose.picture("reorder ticked")
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        compose.picture("reorder carried")
        press(Key.DirectionCenter)
        back()
        assertEquals(listOf("1", "3", "0", "2") + (4..13).map { "$it" }, saved)
    }

    @Test fun `right sends a channel to the bottom and every row fits`() {
        show()
        press(Key.DirectionRight)
        compose.picture("reorder last")
        compose.assertNothingCutOff { page.settle() }
        back()
        assertEquals((1..13).map { "$it" } + "0", saved)
    }
}
