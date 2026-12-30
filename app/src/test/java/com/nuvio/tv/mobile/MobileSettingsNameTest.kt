package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** On a phone a settings page's name is only in the bar with the back arrow, and stays there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w412dp-h915dp-420dpi")
class MobileSettingsNameTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `the bar follows the page inside and keeps its name when it scrolls away`() {
        var page by mutableStateOf("Layout")
        var drawn by mutableStateOf(true)
        compose.setContent {
            NuvioTheme {
                Column {
                    MobileSettingsHeader("Layout") {}
                    if (drawn) MobileSettingsBackTitle(page) { Text(page) }
                }
            }
        }
        compose.onAllNodesWithText("Layout").assertCountEquals(1)
        compose.runOnIdle { page = "Home Content" }
        compose.onAllNodesWithText("Home Content").assertCountEquals(1)
        compose.onAllNodesWithText("Layout").assertCountEquals(0)
        compose.runOnIdle { drawn = false }
        compose.onAllNodesWithText("Home Content").assertCountEquals(1)
    }
}
