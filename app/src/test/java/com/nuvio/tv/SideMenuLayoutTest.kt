package com.nuvio.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.launcher.LauncherMenuLogo
import com.nuvio.tv.livetv.ui.LiveTvFullscreen
import com.nuvio.tv.livetv.ui.LocalSideMenuFit
import com.nuvio.tv.mobile.LocalPhonePages
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The classic menu's glass copies the window, which Robolectric can't, so only the modern one is drawn in Glass. */
/** Both side menus, open and full of pages, with the launcher logo at their top and without it. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SideMenuLayoutTest(private val modern: Boolean, private val logo: Boolean, private val skin: AppSkin) {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "modern {0}, logo {1}, {2}")
        fun menus() = listOf(true, false).flatMap { modern ->
            listOf(true, false).flatMap { logo -> listOfNotNull(AppSkin.CLASSIC, AppSkin.GLASS.takeIf { modern }, AppSkin.MATERIAL).map { arrayOf<Any>(modern, logo, it) } }
        }
    }

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var pages = listOf("Home", "Search", "Discover", "Library", "Calendar", "Live TV", "Sports", "On Demand", "Recordings", "nuTube", "Music", "Radio")
        .mapIndexed { i, name -> DrawerItem(name, name, icon = Icons.Default.Settings, sectionStart = i == 5 || i == 9) } +
        DrawerItem("Settings", "Settings", icon = Icons.Default.Settings, pinnedBottom = true)
    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    /** The menu hides for full screen Live TV, which a test before this one may have left on. */
    @Before
    fun leaveFullScreen() {
        LiveTvFullscreen.active.value = false
        LiveTvFullscreen.pending = false
    }

    @After
    fun hideLogo() = LauncherMenuLogo.setShown(context, false)

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    @Composable
    private fun Menu() {
        val back = remember { mutableStateOf(false) }
        val controller = rememberNavController()
        val routes = pages.map { it.route }.toSet()
        if (modern) ModernSidebarScaffold(
            longPressBackHeld = back, navController = controller, startDestination = "Home", currentRoute = "Home", rootRoutes = routes,
            drawerItems = pages, selectedDrawerRoute = "Home", selectedDrawerItem = pages.first(), sidebarCollapsed = false,
            modernSidebarBlurEnabled = false, hideBuiltInHeaders = false, activeProfileName = "", activeProfileColorHex = "#FFFFFF",
            activeProfileAvatarImageUrl = null, showProfileSelector = false, onNavigate = {}, onExitApp = {}
        ) else LegacySidebarScaffold(
            longPressBackHeld = back, navController = controller, startDestination = "Home", currentRoute = "Home", rootRoutes = routes,
            drawerItems = pages, selectedDrawerRoute = "Home", sidebarCollapsed = false, hideBuiltInHeaders = false, onNavigate = {}, onExitApp = {}
        )
    }

    @Test
    fun `every page in the open menu is in full view`() {
        open()
        TabletPill().picture(compose, "tv-menu-$modern-$logo-$skin")
        compose.assertNothingCutOff { settle() }
    }

    /** On a tablet, where the pages fit without being drawn smaller. */
    @Test
    @Config(qualifiers = "sw800dp-w1280dp-h800dp-land-television-xhdpi")
    fun `the open menu has as much room after the longest name as before the icons`() {
        assumeTrue(modern)
        pages = pages.filter { it.label !in setOf("On Demand", "Recordings", "Radio") }
        open()
        TabletPill().picture(compose, "menu-$logo-$skin")
        val item = compose.onNodeWithContentDescription("Music").getUnclippedBoundsInRoot()
        val longest = pages.maxOf { compose.onNodeWithText(it.label, useUnmergedTree = true).getUnclippedBoundsInRoot().right }
        assertEquals("$item, $longest", 21f, (item.right - longest).value, 2f) // The room at the item's edge, and what an icon leaves of its own
    }

    private fun open() {
        LauncherMenuLogo.setShown(context, logo)
        asTelevision()
        compose.setContent {
            NuvioTheme(launcherSkin = skin) {
                CompositionLocalProvider(
                    LocalInputModeManager provides remote, LocalSideMenuFit provides true, LocalPhonePages provides { Box {} },
                    LocalContentFocusRequester provides remember { FocusRequester() }
                ) { Menu() }
            }
        }
        settle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() } // Back opens the menu
        settle()
    }
}
