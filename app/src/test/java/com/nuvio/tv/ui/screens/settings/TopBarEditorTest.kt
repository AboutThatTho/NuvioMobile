package com.nuvio.tv.ui.screens.settings

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.ui.screens.home.HomeTopBarItem
import com.nuvio.tv.ui.screens.home.HomeTopBarItem.CLOCK
import com.nuvio.tv.ui.screens.home.HomeTopBarItem.NOTIFICATIONS
import com.nuvio.tv.ui.screens.home.HomeTopBarItem.SETTINGS
import com.nuvio.tv.ui.screens.home.HomeTopBarOrder
import com.nuvio.tv.ui.screens.home.LauncherClockVisibility
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Arrange Your Info Bar: pieces of Home's top bar are moved and hidden with the remote. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TopBarEditorTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val stock = HomeTopBarItem.entries.toList()

    @Before @After fun reset() {
        context.getSharedPreferences("launcher_clock", Context.MODE_PRIVATE).edit().clear().commit()
        HomeTopBarOrder.reload(context)
        LauncherClockVisibility.reload(context)
    }

    private fun strip(name: String) = compose.onNode(hasContentDescription(name, substring = true))
    private fun press(name: String, key: Key) {
        strip(name).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test fun `OK carries a piece along the bar and drops it`() {
        HomeTopBarOrder.set(context, listOf(NOTIFICATIONS, SETTINGS, CLOCK) + (stock - setOf(NOTIFICATIONS, SETTINGS, CLOCK)))
        compose.setContent { NuvioTheme { TopBarEditor {} } }
        compose.waitForIdle()
        strip("Settings").assertIsFocused()
        press("Settings", Key.DirectionCenter)
        press("Settings", Key.DirectionRight)
        assertEquals(listOf(NOTIFICATIONS, CLOCK, SETTINGS), HomeTopBarOrder.get(context).take(3))
        press("Settings", Key.DirectionCenter)
        press("Settings", Key.DirectionLeft) // only chooses now
        strip("Clock").assertIsFocused()
        assertEquals(listOf(NOTIFICATIONS, CLOCK, SETTINGS), HomeTopBarOrder.get(context).take(3))
    }

    @Test fun `Down reaches Hide, which hides the chosen piece and brings it back`() {
        HomeTopBarOrder.set(context, listOf(CLOCK, SETTINGS) + (stock - setOf(SETTINGS, CLOCK)))
        compose.setContent { NuvioTheme { TopBarEditor {} } }
        compose.waitForIdle()
        press("Settings", Key.DirectionLeft)
        press("Clock", Key.DirectionDown)
        compose.onNode(hasText("Hide") and hasClickAction()).assertIsFocused().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(false, LauncherClockVisibility.isShown(context, LauncherClockVisibility.Spot.HOME_CLOCK))
        compose.onNode(hasText("Show") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(true, LauncherClockVisibility.isShown(context, LauncherClockVisibility.Spot.HOME_CLOCK))
    }
}
