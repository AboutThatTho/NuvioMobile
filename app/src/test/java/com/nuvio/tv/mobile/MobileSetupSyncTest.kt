package com.nuvio.tv.mobile

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.domain.model.ServerConfiguration
import com.nuvio.tv.livetv.sync.LiveTvCloudSync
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

/** Setup Sync's page on a phone or tablet, by touch, and which accounts still have to see it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-port", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MobileSetupSyncTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `each outcome has its buttons, and they answer a tap`() {
        val calls = mutableListOf<String>()
        val working = mutableStateOf(true)
        val synced = mutableStateOf(false)
        compose.setContent { NuvioTheme { MobileSetupSync(working.value, synced.value, null, { calls += "retry" }, { calls += "done" }) } }
        fun tap(text: String) = compose.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()
        tap("Carry On While It Syncs")
        working.value = false
        tap("Try Again")
        tap("Do It Later")
        synced.value = true
        tap("Continue")
        assertEquals(listOf("done", "retry", "done", "done"), calls)
    }

    @Test fun `an account is asked about once, signed in and unsynced`() {
        val auth = MutableStateFlow<AuthState>(AuthState.SignedOut)
        val server = mockk<ServerConfiguration>(relaxed = true) {
            every { isCustom } returns false
            every { backendUrl } returns "https://api.nuvio.tv"
        }
        val manager = mockk<AuthManager>(relaxed = true) { every { authState } returns auth }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sync = LiveTvCloudSync(context, mockk(relaxed = true), mockk(relaxed = true), manager, mockk(relaxed = true), server)
        assertFalse(sync.needsAsking())
        auth.value = AuthState.FullAccount("a", "a@example.com")
        assertTrue(sync.needsAsking())
        sync.markAsked()
        assertFalse(sync.needsAsking())
        auth.value = AuthState.FullAccount("b", "b@example.com")
        assertTrue(sync.needsAsking())
        context.getSharedPreferences("livetv_cloud_sync", Context.MODE_PRIVATE).edit().putBoolean("declined_b", true).commit()
        assertFalse(sync.needsAsking())
    }
}
