package com.nuvio.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.compose.rememberNavController
import com.nuvio.tv.livetv.ui.LocalSideMenuFit
import com.nuvio.tv.mobile.LocalPhonePages
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Modern Sidebar Blur before Android 12 (Nvidia Shield): the open menu stands over one blurred copy of the page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StillBlurTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val live = MobileMode.blursLive

    @After fun back() { MobileMode.blursLive = live }

    private fun settle(times: Int = 25) {
        compose.mainClock.autoAdvance = false
        repeat(times) { Thread.sleep(10); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun picture(name: String): Bitmap {
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        System.getenv("TABLET_SHOTS")?.let { File(it, "$name.png").outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 90, out) } }
        return bitmap
    }

    /** The page is fine black and white stripes: sharp ones behind the menu jump in brightness, blurred ones don't. */
    private fun jump(blur: Boolean): Pair<Int, Int> {
        MobileMode.blursLive = false
        asTelevision()
        val pages = listOf("Home", "Search", "Settings").map { DrawerItem(it, it, icon = Icons.Default.Settings) }
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalSideMenuFit provides true, LocalContentFocusRequester provides remember { FocusRequester() }, LocalPhonePages provides {
                    Row(Modifier.fillMaxSize()) { repeat(96) { Box(Modifier.weight(1f).fillMaxHeight().background(if (it % 2 == 0) Color.White else Color.Black)) } }
                }) {
                    ModernSidebarScaffold(
                        longPressBackHeld = remember { mutableStateOf(false) }, navController = rememberNavController(), startDestination = "Home", currentRoute = "Home",
                        rootRoutes = pages.map { it.route }.toSet(), drawerItems = pages, selectedDrawerRoute = "Home", selectedDrawerItem = pages.first(), sidebarCollapsed = false,
                        modernSidebarBlurEnabled = blur, hideBuiltInHeaders = false, activeProfileName = "", activeProfileColorHex = "#FFFFFF", activeProfileAvatarImageUrl = null,
                        showProfileSelector = false, onNavigate = {}, onExitApp = {}
                    )
                }
            }
        }
        settle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        val shot = picture("still-blur-$blur")
        val line = (60..300).map { android.graphics.Color.green(shot.getPixel(it, 1000)) } // Under the last entry, inside the menu
        return line.zipWithNext { a, b -> kotlin.math.abs(a - b) }.max() to line.average().toInt()
    }

    @Test fun `the page shows through blurred`() {
        val (jump, light) = jump(blur = true)
        assertTrue("no sharp edge: $jump", jump <= 4)
        assertTrue("the page's light is seen: $light", light > 35)
    }

    @Test fun `switched off, it is nearly solid`() {
        val (_, light) = jump(blur = false)
        assertTrue("dark: $light", light < 35)
    }
}
