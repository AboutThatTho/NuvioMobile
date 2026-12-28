package com.nuvio.tv.livetv.mui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.LegacySidebarScaffold
import com.nuvio.tv.LocalOpenSidebar
import com.nuvio.tv.LocalSidebarExpanded
import com.nuvio.tv.ModernSidebarScaffold
import com.nuvio.tv.livetv.model.CatchupInfo
import com.nuvio.tv.livetv.model.ChannelGroup
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.model.LiveUserState
import com.nuvio.tv.livetv.ui.GuidePresentation
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.mobile.LocalPhonePages
import com.nuvio.tv.ui.components.menuReturn
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The guide under the app's own side menus: closing the menu goes back to the show you were on. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GuideSideMenuTest(private val modern: Boolean, private val names: Boolean) {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "modern menu {0}, channel names {1}")
        fun menus() = listOf(true, false).flatMap { m -> listOf(true, false).map { arrayOf<Any>(m, it) } }
    }

    private val hour = 3_600_000L
    private val midnight = java.time.LocalDate.now().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    /** Now, but far enough from midnight that no test but the one about it crosses that. */
    private var start = System.currentTimeMillis().coerceAtMost(midnight - hour)
    private var now by mutableLongStateOf(start)
    private var on = ""
    private val group = MutableStateFlow<String?>("g0")
    private val groups = (0..12).map { ChannelGroup("g$it", "Group $it", 30) }
    private val channels = (1..30).map {
        LiveChannel(
            key = "c$it", sourceId = "s", sourceName = "TV", name = "Channel $it", tvgId = null, tvgName = null, logo = null,
            groupId = "g", group = "News", number = it, url = "http://localhost/$it",
            catchup = if (it % 2 == 0) CatchupInfo("default", null, 3) else null,
        )
    }
    private fun listings() = channels.associate { ch ->
        ch.key to (-6..6).map { EpgProgram(start - hour / 2 + it * hour, start + hour / 2 + it * hour, "Show $it on ${ch.key}") }
    }
    private var programs by mutableStateOf(listings())
    private val pages = listOf("Home", "Live TV", "Sports").map { DrawerItem(it, it, icon = Icons.Default.Settings) }
    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    private fun settle(ms: Int = 1_000) {
        compose.mainClock.autoAdvance = false
        repeat(ms / 50) { compose.mainClock.advanceTimeBy(50); ShadowLooper.idleMainLooper() }
    }

    @Composable
    private fun Guide(vm: LiveTvViewModel) = MuiTheme { MuiScale {
        val openMenu = LocalOpenSidebar.current
        BackHandler(enabled = !LocalSidebarExpanded.current) { openMenu() } // as MuiLiveTvScreen has it
        Column(Modifier.fillMaxSize().menuReturn()) {
            MuiPill("Guide", false, onClick = {})
            MuiGuide(
                vm = vm, channels = channels, programs = programs, loadingChannels = false, now = now, use24h = false,
                playingKey = null, groupTitle = "", groupId = group.collectAsState().value!!, onWatch = {}, onWatchArchive = {},
                onChannelMenu = {}, pickedDate = null, previewWidth = 300.dp,
                groups = groups, onChannelFocus = { on = it },
            )
        }
    } }

    private fun show() {
        val vm = mockk<LiveTvViewModel>(relaxed = true)
        every { vm.settings } returns MutableStateFlow(LiveTvSettings(groupsOnHoldLeft = true, showPosters = false, browseByChannelName = names))
        every { vm.userState } returns MutableStateFlow(LiveUserState())
        every { vm.programs } returns MutableStateFlow(programs)
        every { vm.guidePresentation } returns MutableStateFlow(GuidePresentation())
        every { vm.guideGeneration } returns MutableStateFlow(0)
        every { vm.collapsedPlaylists } returns MutableStateFlow(emptySet())
        every { vm.playlistNames } returns MutableStateFlow(emptyMap())
        every { vm.session.currentGroupId } returns group
        asTelevision()
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalInputModeManager provides remote, LocalPhonePages provides { Guide(vm) }) {
                    val back = remember { mutableStateOf(false) }
                    val controller = rememberNavController()
                    val routes = pages.map { it.route }.toSet()
                    if (modern) ModernSidebarScaffold(
                        longPressBackHeld = back, navController = controller, startDestination = "Live TV", currentRoute = "Live TV", rootRoutes = routes,
                        drawerItems = pages, selectedDrawerRoute = "Live TV", selectedDrawerItem = pages[1], sidebarCollapsed = false,
                        modernSidebarBlurEnabled = false, hideBuiltInHeaders = false, activeProfileName = "", activeProfileColorHex = "#FFFFFF",
                        activeProfileAvatarImageUrl = null, showProfileSelector = false, onNavigate = {}, onExitApp = {}, launcherMode = { true },
                    ) else LegacySidebarScaffold(
                        longPressBackHeld = back, navController = controller, startDestination = "Live TV", currentRoute = "Live TV", rootRoutes = routes,
                        drawerItems = pages, selectedDrawerRoute = "Live TV", sidebarCollapsed = false, hideBuiltInHeaders = false, onNavigate = {},
                        onExitApp = {}, launcherMode = { true },
                    )
                }
            }
        }
        settle(3_000)
    }

    private fun press(key: Key, ms: Long = 50) {
        compose.onRoot().performKeyInput { keyDown(key); advanceEventTime(ms); keyUp(key) }
        settle()
    }

    /** The words on what the highlight is on. */
    private fun highlight(): String = compose.onAllNodes(isFocused(), useUnmergedTree = false).fetchSemanticsNodes().joinToString("+") { n ->
        (n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()).joinToString(" ")
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun closeWith(back: Boolean) = if (back) back() else press(Key.DirectionRight)

    private fun checkReturn(downs: Int, back: Boolean, meanwhile: () -> Unit = {}) {
        show()
        repeat(downs) { press(Key.DirectionDown) }
        val was = highlight() to on
        assertEquals("c${downs + 1}", on)
        press(Key.DirectionLeft)
        assertEquals("Live TV", highlight().take(7))
        meanwhile()
        closeWith(back)
        assertEquals(was, highlight() to on)
        if (!names) {
            press(Key.DirectionLeft, 2_000)
            assertEquals("Group 0", highlight().take(7))
        }
    }

    @Test fun `Right goes back to a row further down`() = checkReturn(12, back = false)
    @Test fun `Back goes back to a row further down`() = checkReturn(12, back = true)
    @Test fun `Back goes back to the first row`() = checkReturn(0, back = true)
    @Test fun `a minute passing under the menu`() = checkReturn(12, back = true) { now += 60_000L; settle() }
    @Test fun `the clock passing the half hour under the menu`() = checkReturn(12, back = true) { now += hour / 2 - 60_000L; settle() }
    @Test fun `midnight passing under the menu`() {
        start = midnight - hour / 6
        now = start
        programs = listings()
        checkReturn(12, back = true) { now += hour / 4; settle() }
    }
    @Test fun `new listings under the menu`() = checkReturn(12, back = true) {
        programs = programs.mapValues { (_, list) -> list.map { it.copy() } }; settle()
    }

    @Test fun `from the group list, back to the group further down`() {
        show()
        back() // The group list...
        if (names && !highlight().startsWith("Group")) back()
        repeat(5) { press(Key.DirectionDown) }
        assertEquals("Group 5", highlight().take(7))
        assertEquals("g5", group.value)
        back() // ...and from there the side menu.
        assertEquals("Live TV", highlight().take(7))
        back()
        assertEquals("Group 5", highlight().take(7))
    }
}
