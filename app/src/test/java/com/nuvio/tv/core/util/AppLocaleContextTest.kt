package com.nuvio.tv.core.util

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import com.nuvio.tv.LocaleCache
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/** An app language of its own changes the language, and holds on to nothing else: a phone turns for a video. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w411dp-h914dp-port-xhdpi", application = android.app.Application::class)
class AppLocaleContextTest {
    private val before = LocaleCache.localeTag
    private val formats = Locale.getDefault()
    @After fun restore() { LocaleCache.localeTag = before; Locale.setDefault(formats) }

    @Test fun `only the language is set`() {
        val set = languageOnly(Locale.GERMAN)
        assertEquals("de", set.locales[0].language)
        assertEquals(Configuration.ORIENTATION_UNDEFINED, set.orientation)
        assertEquals(Configuration.SCREEN_WIDTH_DP_UNDEFINED, set.screenWidthDp)
        val phone = RuntimeEnvironment.getApplication().resources.configuration
        val changed = Configuration(phone).updateFrom(set)
        assertEquals(0, changed and (ActivityInfo.CONFIG_LOCALE or ActivityInfo.CONFIG_LAYOUT_DIRECTION).inv())
    }

    @Test fun `the rest is the phone's own`() {
        RuntimeEnvironment.setFontScale(1.3f)
        LocaleCache.localeTag = "de"
        val seen = RuntimeEnvironment.getApplication().withAppLocale().resources.configuration
        assertEquals("de", seen.locales[0].language)
        assertEquals(1.3f, seen.fontScale)
        assertEquals(411, seen.screenWidthDp)
    }

    @Test fun `the system's language needs nothing`() {
        LocaleCache.localeTag = ""
        val app = RuntimeEnvironment.getApplication()
        assertSame(app, app.withAppLocale())
    }

    @Test fun `dates and numbers are in the language too, again after a turn`() {
        Locale.setDefault(Locale.US) // What Android leaves behind when the screen turned
        LocaleCache.localeTag = "fr"
        useAppLocaleForFormats()
        assertEquals("fr", Locale.getDefault().language)
        Locale.setDefault(Locale.US)
        LocaleCache.localeTag = ""
        useAppLocaleForFormats()
        assertEquals(Locale.US, Locale.getDefault())
    }
}
