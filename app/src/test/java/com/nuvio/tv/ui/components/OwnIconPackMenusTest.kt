package com.nuvio.tv.ui.components

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.core.apps.AppIconChooser
import com.nuvio.tv.core.apps.IconPackInfo
import com.nuvio.tv.core.apps.IconPackManager
import com.nuvio.tv.core.apps.InstalledApp
import com.nuvio.tv.core.apps.OwnPackDownload.Status
import com.nuvio.tv.ui.screens.settings.IconPackPickerDialog
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Nuvio Launcher Icons at the top of "Change icon" and of the icon pack setting: downloaded first, then used. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class OwnIconPackMenusTest {
    @get:Rule val compose = createComposeRule()

    private val installed = MutableStateFlow(false)
    private val status = MutableStateFlow<Status>(Status.Idle)
    private var downloads = 0
    private val opened = mutableListOf<String>()
    private val selected = mutableListOf<String?>()

    private fun changeIcon(packs: List<IconPackInfo>, download: MutableStateFlow<Status>? = status) {
        asTelevision()
        val chooser = AppIconChooser(
            currentChoice = null, ownPackInstalled = installed, ownPackDownload = download, downloadOwnPack = { downloads++ },
            loadPacks = { packs }, iconNames = { opened += it; emptyList() }, loadIcon = { _, _ -> null }, choose = {}, chooseImage = { true }, setGlobalPack = {}
        )
        compose.setContent { NuvioTheme { AppIconChoiceDialog(InstalledApp("a.b", "Netflix", true), chooser, onDismiss = {}) } }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun `the first button downloads the pack, and opens it once it is installed`() {
        changeIcon(listOf(IconPackInfo("other", "Other Pack", null)))
        compose.onNode(hasText(NAME) and isFocused()).assertIsFocused()
        compose.onNodeWithText("Download", useUnmergedTree = true).assertExists()
        press(Key.DirectionCenter)
        assertEquals(1, downloads)
        status.value = Status.Downloading(45)
        compose.waitForIdle()
        compose.onNodeWithText("Downloading 45%", useUnmergedTree = true).assertExists()
        compose.assertNothingCutOff { compose.waitForIdle() }

        status.value = Status.Idle
        installed.value = true
        compose.waitForIdle()
        compose.onNodeWithText("Download", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Other Pack", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `installed, the first button opens the pack`() {
        installed.value = true
        changeIcon(listOf(IconPackInfo(IconPackManager.DEFAULT_PACK, NAME, null)))
        press(Key.DirectionCenter)
        assertEquals(listOf(IconPackManager.DEFAULT_PACK), opened)
        assertEquals(0, downloads)
    }

    @Test
    fun `where nothing can be downloaded the pack is only shown when installed`() {
        changeIcon(emptyList(), download = null)
        compose.onNodeWithText(NAME, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `the icon pack setting has it first, and downloads it`() {
        asTelevision()
        compose.setContent {
            NuvioTheme {
                IconPackPickerDialog(
                    installedPacks = listOf(IconPackInfo("other", "Other Pack", null)), selectedPackage = null, isLoading = false,
                    ownPackInstalled = false, ownPackStatus = Status.Failed, onDownloadOwnPack = { downloads++ },
                    onSelect = { selected += it }, onDismiss = {}
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Download failed", useUnmergedTree = true).assertExists()
        compose.assertNothingCutOff { compose.waitForIdle() }
        repeat(3) { press(Key.DirectionUp) }
        compose.onNode(hasText(NAME) and isFocused()).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, downloads)
        assertEquals(emptyList<String?>(), selected)
    }

    private companion object { const val NAME = "Nuvio Launcher Icons" }
}
