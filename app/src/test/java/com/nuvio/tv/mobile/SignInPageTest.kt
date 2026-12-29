package com.nuvio.tv.mobile

import android.app.Activity
import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.MainActivity
import com.nuvio.tv.ui.components.googleCodeLink
import com.nuvio.tv.ui.components.openLink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A service's sign-in page on a phone: opened on top of the app, and closed by the app once it is approved. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port", application = Application::class)
class SignInPageTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val screen = Robolectric.buildActivity(Activity::class.java).setup()

    private fun started(): Intent? = shadowOf(app).nextStartedActivity ?: shadowOf(screen.get()).nextStartedActivity

    @After fun stop() {
        SignInPage.returned(app)
        MobileMode.touchscreen = null
    }

    @Test fun `a code's page opens in the app's own task and the approval brings the app back`() {
        MobileMode.touchscreen = true
        screen.get().openLink("trakt.tv/activate", "ABCD")
        val page = started()!!
        assertEquals("https://trakt.tv/activate", page.dataString)
        assertEquals(0, page.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertTrue(SignInPage.open)
        SignInPage.comeBack(app)
        assertEquals(MainActivity::class.java.name, started()?.component?.className)
        assertFalse(SignInPage.open)
    }

    @Test fun `someone who came back by hand isn't pulled anywhere later`() {
        MobileMode.touchscreen = true
        screen.get().openLink("trakt.tv/activate", "ABCD")
        started()
        screen.pause().stop().restart().resume()
        SignInPage.comeBack(app)
        assertNull(started())
    }

    @Test fun `Google's code page is opened itself, with the code in it`() {
        assertEquals("https://accounts.google.com/o/oauth2/device/usercode?user_code=ABC-DEF-GHI", googleCodeLink("ABC DEF GHI"))
    }
}
