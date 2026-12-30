package com.nuvio.tv.mobile

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Modern Sidebar and its blur: which devices have the blur, and that both are on until switched off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MenuBlursTest {
    @get:Rule val folder = TemporaryFolder()
    private val blurs get() = MobileMode.menuBlurs(ApplicationProvider.getApplicationContext<Context>())

    @After fun back() { MobileMode.touchscreen = null }

    @Test @Config(qualifiers = "sw540dp-w960dp-h540dp-land-television-xhdpi")
    fun `a TV has it`() = assertTrue(blurs)

    @Test @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-mdpi")
    fun `a tablet has it`() { MobileMode.touchscreen = true; assertTrue(blurs) }

    @Test @Config(qualifiers = "sw411dp-w891dp-h411dp-land-xhdpi")
    fun `a phone has not`() { MobileMode.touchscreen = true; assertFalse(blurs) }

    @Test
    fun `on until switched off`() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        val file = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "layout.preferences_pb") }
        val settings = LayoutPreferenceDataStore(
            mockk<ProfileDataStoreFactory>(relaxed = true) { every { get(any(), any()) } returns file },
            mockk<ProfileManager>(relaxed = true) { every { activeProfileId } returns MutableStateFlow(1) }
        )
        assertTrue(settings.modernSidebarBlurEnabled.first())
        settings.setModernSidebarBlurEnabled(false)
        assertFalse(settings.modernSidebarBlurEnabled.first())
        assertTrue(settings.modernSidebarEnabled.first())
        settings.setModernSidebarEnabled(false)
        assertFalse("the classic sidebar, chosen", settings.modernSidebarEnabled.first())
        scope.cancel()
    }
}
