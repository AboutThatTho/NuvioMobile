package com.nuvio.tv.livetv.sync

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Setup Sync's pop-ups for its own server, with the remote: every step fits, highlighted and not, in a language with long words. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "de-w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupVaultDialogsTest {
    @get:Rule val compose = createComposeRule()

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    private fun vault(join: SetupJoin? = null, approval: SetupApproval? = null, others: Int = 2, removes: Boolean = true) = mockk<SetupVault>(relaxed = true) {
        every { this@mockk.join } returns MutableStateFlow(join)
        every { this@mockk.approval } returns MutableStateFlow(approval)
        coEvery { devices() } returns listOf(SetupDevice("a", "Fernseher im Wohnzimmer", 0, here = true)) +
            List(others) { SetupDevice("b$it", "Fernseher im Schlafzimmer oben links $it", 1_766_000_000_000L) }
        coEvery { remove(any()) } returns removes
    }

    private fun sync(vault: SetupVault, start: DriveStart = DriveStart(), drive: DriveSyncState = DriveSyncState(available = true)) = mockk<LiveTvCloudSync>(relaxed = true) {
        every { this@mockk.vault } returns vault
        every { driveStart } returns MutableStateFlow(start)
        every { driveConnection } returns MutableStateFlow(drive)
    }

    private fun fits(content: @Composable () -> Unit) {
        asTelevision()
        compose.setContent { NuvioTheme { CompositionLocalProvider(LocalInputModeManager provides remote, content = content) } }
        settle()
        compose.assertNothingCutOff { settle() }
    }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    @Test fun `waiting to be let in`() = fits { SetupJoinDialog(sync(vault(SetupJoin()))) }
    @Test fun `waiting to be let in, in the setup`() = fits { SetupJoinDialog(sync(vault(SetupJoin())), inSetup = true) }
    @Test fun `waiting without Google Drive in this build`() = fits { SetupJoinDialog(sync(vault(SetupJoin()), drive = DriveSyncState())) }
    @Test fun `reading the backup`() = fits { SetupJoinDialog(sync(vault(SetupJoin()), DriveStart(busy = true))) }
    @Test fun `no backup there`() = fits { SetupJoinDialog(sync(vault(SetupJoin()), DriveStart(message = "In diesem Google Drive ist keine Nuvio-Sicherung."))) }
    @Test fun `comparing numbers`() = fits { SetupJoinDialog(sync(vault(SetupJoin(digits = "123456")))) }
    @Test fun `confirmed here`() = fits { SetupJoinDialog(sync(vault(SetupJoin(digits = "123456", confirmed = true)))) }
    @Test fun `letting a device in`() = fits { SetupApproveDialog(vault(approval = SetupApproval())) {} }
    @Test fun `letting a device in compares numbers`() = fits { SetupApproveDialog(vault(approval = SetupApproval(digits = "123456"))) {} }
    @Test fun `letting a device in failed`() = fits { SetupApproveDialog(vault(approval = SetupApproval(message = "Nicht erreichbar"))) {} }
    @Test fun `the questions after an update`() {
        val state = MutableStateFlow(CloudSyncState(prompt = CloudPrompt.Choose))
        val sync = mockk<LiveTvCloudSync>(relaxed = true) { every { vault } returns null; every { this@mockk.state } returns state }
        fits { CloudSyncQuestion(sync) }
        state.value = CloudSyncState(prompt = CloudPrompt.BackUp)
        settle()
        compose.assertNothingCutOff { settle() }
    }
    @Test fun `the note after moving`() = fits { SetupMovedDialog {} }

    @Test fun `the backup can be used once, and leaving keeps waiting`() {
        val vault = vault(SetupJoin())
        val sync = sync(vault)
        fits { SetupJoinDialog(sync) }
        choose("Google-Drive-Sicherung")
        verify { sync.startFromDrive() }
        choose("Dieses Ger\u00e4t pr\u00fcft weiter")
        verify { vault.cancelSignIn() }
    }

    private fun choose(text: String) {
        compose.onNode(hasText(text, substring = true) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.assertNothingCutOff { settle() }
    }

    @Test fun `no other device yet`() = fits { SetupDevicesDialog(vault(others = 0)) {} }

    @Test fun `removing a lost device`() {
        fits { SetupDevicesDialog(vault()) {} }
        choose("oben links 1")
        choose("Ger\u00e4t entfernen")
        compose.onNode(hasText("nicht mehr \u00f6ffnen", substring = true)).assertExists()
    }

    @Test fun `a device that couldn't be removed`() {
        fits { SetupDevicesDialog(vault(removes = false)) {} }
        choose("oben links 0")
        choose("Ger\u00e4t entfernen")
        compose.onNode(hasText("Ger\u00e4t entfernen") and hasClickAction()).assertExists()
    }
}
