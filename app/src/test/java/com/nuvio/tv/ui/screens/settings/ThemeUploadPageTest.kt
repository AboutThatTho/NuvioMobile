package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.MyTheme
import com.nuvio.tv.ui.theme.NuvioSkins
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.UserTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Adding a theme: the code page and the list of Your Themes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-mdpi", application = android.app.Application::class)
class ThemeUploadPageTest {
    @get:Rule val compose = createComposeRule()

    private val mine = MyTheme("a", UserTheme("Midnight", "Sam", NuvioSkins.spec(AppSkin.GLASS)))

    @Before fun tv() { asTelevision() }

    @Test
    fun `the page says which theme arrived, and Done keeps the highlight`() {
        var state by mutableStateOf(ThemeUpload(address = "http://192.168.1.20:8114"))
        compose.setContent { NuvioTheme { ThemeUploadPage(state, onClose = {}) } }
        compose.onNodeWithText("Done").assertIsFocused()
        compose.runOnIdle { state = state.copy(added = mine) }
        compose.onNodeWithText("Midnight is added and in use").assertIsDisplayed()
        compose.onNodeWithText("Done").assertIsFocused()
        compose.assertNothingCutOff { compose.waitForIdle() }
    }

    @Test
    fun `a TV has no browser to open the page in`() {
        compose.setContent { NuvioTheme { ThemeUploadPage(ThemeUpload(address = "http://192.168.1.20:8114"), onClose = {}) } }
        compose.onNodeWithText("Open").assertDoesNotExist()
    }

    @Test
    fun `a theme is removed only after asking`() {
        val removed = mutableListOf<MyTheme>()
        compose.setContent { NuvioTheme { MyThemesMenu(listOf(mine), onAdd = {}, onRemove = { removed += it }, onDismiss = {}) } }
        compose.onNodeWithText("By Sam", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Midnight", useUnmergedTree = true).performClick()
        assertEquals(emptyList<MyTheme>(), removed)
        compose.onNodeWithText("Remove Midnight", useUnmergedTree = true).performClick()
        compose.runOnIdle { assertEquals(listOf(mine), removed) }
    }
}
