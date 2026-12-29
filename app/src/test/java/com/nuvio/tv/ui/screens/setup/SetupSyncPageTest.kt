package com.nuvio.tv.ui.screens.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.hasRequestFocusAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.requestFocus
import com.nuvio.tv.livetv.sync.*
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.testing.assertNothingCutOff
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import io.mockk.verify
import org.junit.Assert.assertEquals
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupSyncPageTest {
    @get:Rule val compose = createComposeRule()
    private val done = mutableListOf<Boolean>()
    private val vault = mockk<SetupVault>(relaxed = true) { every { join } returns MutableStateFlow(SetupJoin()) }
    private val sync = mockk<LiveTvCloudSync>(relaxed = true) {
        every { vault } returns this@SetupSyncPageTest.vault
        every { saved } returns MutableStateFlow(SavedSetup.CANT_OPEN)
        every { state } returns MutableStateFlow(CloudSyncState(available = true))
        every { connection } returns MutableStateFlow(DriveSyncState(available = true, busy = true))
        every { driveConnection } returns MutableStateFlow(DriveSyncState(available = true))
        every { driveStart } returns MutableStateFlow(DriveStart())
    }
    private val remote = object : InputModeManager { override val inputMode = InputMode.Keyboard; override fun requestInputMode(inputMode: InputMode) = true }

    private fun show(tv: Boolean) {
        if (tv) asTelevision()
        compose.setContent { NuvioTheme { val c = @androidx.compose.runtime.Composable { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { SetupSyncPage(sync, {}) { done += it } } }
            if (tv) CompositionLocalProvider(LocalInputModeManager provides remote, content = c) else c() } }
        settle()
        if (tv) compose.assertNothingCutOff { settle() }
    }
    private fun settle() { compose.mainClock.autoAdvance = false; repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() } }

    @Config(qualifiers = "w960dp-h540dp-land-television-mdpi") @Test fun `a saved setup that can't open yet - the page says so, not a pop-up, and never offers to turn sync on`() {
        show(true)
        compose.onNode(hasText("Turn On", substring = true)).assertDoesNotExist()
        compose.onNode(hasText("Use Google Drive Backup") and hasRequestFocusAction()).performSemanticsAction(SemanticsActions.OnClick)
        verify { sync.startFromDrive() }
        compose.onNode(hasText("Do It Later") and hasRequestFocusAction()).also { it.requestFocus(); settle() }.performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(listOf(false), done)
    }
    @Config(qualifiers = "de-w960dp-h540dp-land-television-mdpi") @Test fun `it fits a TV in German`() = show(true)
    @Config(qualifiers = "w400dp-h800dp-port-mdpi") @Test fun `it fits a phone`() = show(false)
    @Config(qualifiers = "el-w400dp-h800dp-port-mdpi") @Test fun `it fits a phone in Greek`() = show(false)

    @Test fun `it shows only with a Nuvio account`() {
        val asking = mockk<LiveTvCloudSync>(relaxed = true) { every { needsAsking() } returns true }
        var gate: Boolean? = null
        compose.setContent { gate = SetupSyncGate({ false }, asking) }
        compose.waitForIdle()
        assertEquals(false, gate)
        verify(exactly = 0) { asking.start(any()) }
    }
}
