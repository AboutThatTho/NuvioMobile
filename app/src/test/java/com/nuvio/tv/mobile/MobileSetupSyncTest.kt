package com.nuvio.tv.mobile

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.R
import com.nuvio.tv.livetv.sync.DriveAccount
import com.nuvio.tv.livetv.sync.DriveSyncState
import com.nuvio.tv.livetv.sync.LiveTvCloudSync
import com.nuvio.tv.livetv.sync.LiveTvDriveSync
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Setup Sync's page on a phone or tablet, by touch, and which devices still have to see it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-port", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MobileSetupSyncTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `every button answers a tap, and while it is busy only the last one shows`() {
        val calls = mutableListOf<String>()
        val status = mutableStateOf<String?>("Busy")
        val buttons = listOf(R.string.iptv_setup_sync_use_saved, R.string.iptv_setup_sync_combine, R.string.iptv_setup_sync_not_now)
            .map { id -> id to { calls += id.toString(); Unit } }
        compose.setContent { NuvioTheme { MobileSetupSync("Title", "Body", status.value, buttons) } }
        fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())
        button("Combine Both").assertDoesNotExist()
        status.value = null
        listOf("Use the Saved Setup", "Combine Both", "Not Now").forEach { button(it).performScrollTo().performClick() }
        assertEquals(buttons.map { it.first.toString() }, calls)
    }

    @Test fun `a device is asked once, while it isn't connected and never said no`() {
        val account = MutableStateFlow<DriveAccount?>(null)
        val drive = mockk<LiveTvDriveSync>(relaxed = true) {
            every { state } returns MutableStateFlow(DriveSyncState(available = true))
            every { this@mockk.account } returns account
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = context.getSharedPreferences("livetv_cloud_sync", Context.MODE_PRIVATE)
        val sync = LiveTvCloudSync(context, mockk(relaxed = true), drive)
        assertTrue(sync.needsAsking())
        account.value = DriveAccount("a", "a@example.com")
        assertFalse(sync.needsAsking())
        account.value = null
        store.edit().putBoolean("declined_b", true).commit()
        assertFalse(sync.needsAsking())
        store.edit().putBoolean("declined_b", false).commit()
        assertTrue(sync.needsAsking())
        sync.markAsked()
        assertFalse(sync.needsAsking())
    }
}
