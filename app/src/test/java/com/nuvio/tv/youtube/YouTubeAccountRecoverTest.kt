package com.nuvio.tv.youtube

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import com.liskovsoft.youtubeapi.service.YouTubeSignInService
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Loading the saved accounts counts as an account change in the engine, which throws away the TV client's token. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class YouTubeAccountRecoverTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val signIn = mockk<YouTubeSignInService>(relaxed = true)

    @Before fun setUp() {
        context.getSharedPreferences("youtube_account_scopes_v3", Context.MODE_PRIVATE).edit()
            .putBoolean("initialised", true).putBoolean("profile_keys", true).putString("blob_nutube.$PROFILE", SAVED).commit()
        mockkStatic(YouTubeServiceManager::class)
        every { YouTubeServiceManager.instance() } returns mockk(relaxed = true) { every { signInService } returns signIn }
        every { signIn.accounts } returns emptyList()
        every { signIn.printDebugInfo() } returns "header=none"
        YouTubeAccountScopes.setProfile(PROFILE)
        YouTubeAccountScopes.ensure(context, AccountScope.NUTUBE)
        clearMocks(signIn, answers = false)
    }

    @After fun cleanUp() {
        YouTubeAccountScopes.setProfile(1)
        unmockkStatic(YouTubeServiceManager::class)
    }

    @Test fun `signed out and saved as signed out, nothing is loaded again`() {
        every { signIn.exportAccounts() } returns SAVED
        assertFalse(YouTubeAccountScopes.recover(context, AccountScope.NUTUBE))
        verify(exactly = 0) { signIn.importAccounts(any()) }
    }

    @Test fun `accounts the engine lost are loaded from the saved copy`() {
        every { signIn.exportAccounts() } returns ""
        YouTubeAccountScopes.recover(context, AccountScope.NUTUBE)
        verify(exactly = 1) { signIn.importAccounts(SAVED) }
    }

    private companion object {
        const val PROFILE = 77
        const val SAVED = "saved"
    }
}
