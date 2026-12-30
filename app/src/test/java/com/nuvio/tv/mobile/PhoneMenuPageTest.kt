package com.nuvio.tv.mobile

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.InstalledAppsRepository
import com.nuvio.tv.data.local.DiscoverStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.domain.model.DiscoverProfile
import com.nuvio.tv.domain.model.DiscoverSettings
import com.nuvio.tv.launcher.LauncherEntryPoint
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.livetv.calendar.CalendarRepository
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.ondemand.OnDemandRepository
import com.nuvio.tv.livetv.sports.SportsRepository
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.discover.DiscoverRatingViewModel
import com.nuvio.tv.ui.screens.discover.DiscoverStoreEntryPoint
import com.nuvio.tv.ui.screens.discover.ask.AskAccessViewModel
import com.nuvio.tv.ui.screens.settings.DiscoverSettingsContent
import com.nuvio.tv.ui.screens.settings.SideMenuSettingsContent
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val discoverPlace = MutableStateFlow(DiscoverLocation.IN_SEARCH)
private val discoverSettings = MutableStateFlow(DiscoverSettings())

/** What the menu page reads, made up. */
class MenuPageTestApp : Application(), GeneratedComponentManager<Any> {
    private val apps = mockk<InstalledAppsRepository>(relaxed = true) {
        every { pinned } returns MutableStateFlow(emptyList())
        every { labels } returns MutableStateFlow(emptyMap())
    }
    private val prefs = mockk<LiveTvPreferences>(relaxed = true) { every { settings } returns flowOf(LiveTvSettings()) }
    private val sports = mockk<SportsRepository>(relaxed = true) { every { settings } returns sportsSettings }
    private val calendar = mockk<CalendarRepository>(relaxed = true) { every { follows } returns MutableStateFlow(emptyList()) }
    private val layout = mockk<LayoutPreferenceDataStore>(relaxed = true) { every { discoverLocation } returns discoverPlace }
    private val onDemand = mockk<OnDemandRepository>(relaxed = true) { every { hasContent } returns MutableStateFlow(true) }
    private val discover = mockk<DiscoverStore>(relaxed = true) {
        every { profile } returns discoverSettings.map { DiscoverProfile(settings = it) }
        every { on } returns combine(discoverSettings, discoverPlace) { s, place -> s.personalized && place != DiscoverLocation.OFF }
        every { onNow } returns true
        coEvery { update(any<(DiscoverSettings) -> DiscoverSettings>()) } answers { discoverSettings.value = firstArg<(DiscoverSettings) -> DiscoverSettings>()(discoverSettings.value) }
    }
    private val component = mockk<GeneratedComponent>(moreInterfaces = arrayOf(CalendarEntryPoint::class, LauncherEntryPoint::class, DiscoverStoreEntryPoint::class)) {
        every { (this@mockk as DiscoverStoreEntryPoint).discoverStore() } returns discover
        every { (this@mockk as LauncherEntryPoint).installedAppsRepository() } returns apps
        every { (this@mockk as CalendarEntryPoint).liveTvPreferences() } returns prefs
        every { (this@mockk as CalendarEntryPoint).sportsRepository() } returns sports
        every { (this@mockk as CalendarEntryPoint).liveCalendarRepository() } returns calendar
        every { (this@mockk as CalendarEntryPoint).layoutPreferences() } returns layout
        every { (this@mockk as CalendarEntryPoint).onDemandRepository() } returns onDemand
    }

    override fun generatedComponent(): Any = component

    companion object { val sportsSettings = MutableStateFlow(SportsSettings()) }
}

/** Settings' Sidebar page on a phone, worded for touch, with room for the pages' names. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = MenuPageTestApp::class, qualifiers = "w411dp-h891dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneMenuPageTest {
    @get:Rule val compose = createComposeRule()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Before fun phone() {
        MobileMode.phoneDevice = true
        discoverPlace.value = DiscoverLocation.IN_SEARCH
        discoverSettings.value = DiscoverSettings()
    }

    @After fun clear() {
        MobileMode.phoneDevice = false
        MenuPageTestApp.sportsSettings.value = SportsSettings()
    }

    private fun show() {
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize()) { SideMenuSettingsContent(essentialMode = true) } } }
        compose.waitForIdle()
    }

    @Test
    fun `an upright phone gets the choice to follow the launcher`() {
        drawn { SideMenuSettingsContent(essentialMode = true) }
        compose.onNodeWithText(text(R.string.phone_menu_bar)).assertExists()
        compose.onNodeWithText(text(R.string.iptv_side_menu_menu_features)).assertDoesNotExist()
        val startup = compose.onNodeWithText(text(R.string.side_menu_startup_sync)).getUnclippedBoundsInRoot().top
        assertTrue(startup < compose.onNodeWithText(text(R.string.iptv_side_menu_pages)).getUnclippedBoundsInRoot().top)
        compose.onNodeWithText(text(R.string.phone_sync_menu_bar)).assertExists()
        compose.onNodeWithText(text(R.string.tv_link_bar)).assertExists()
        compose.picture("menu page phone")
        compose.onNodeWithText(text(R.string.apps_title)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.iptv_gear_settings)).assertDoesNotExist()
        var part = 0
        compose.assertTapsFit {
            if (++part > 1) return@assertTapsFit false // What the app starts on, then the pages
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(part)
            compose.waitForIdle()
            true
        }
    }

    @Test
    @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi")
    fun `it fits a small phone in German`() {
        drawn { SideMenuSettingsContent(essentialMode = true) }
        compose.picture("menu page small")
        compose.assertTapsFit()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    fun `it fits a phone held sideways`() {
        show()
        compose.onNodeWithText(text(R.string.iptv_side_menu_menu_features)).assertExists() // The sidebar is there
        var part = 0
        compose.assertTapsFit {
            if (++part > 2) return@assertTapsFit false // What the app starts on, the pages, the look
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(part)
            compose.waitForIdle()
            true
        }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun `on a TV nothing in the three groups is cut off`() {
        MobileMode.phoneDevice = false
        show()
        compose.onNodeWithText(text(R.string.iptv_side_menu_menu_features)).assertExists()
        assertEquals(0, compose.onAllNodesWithText(text(R.string.phone_same_menu)).fetchSemanticsNodes().size)
        for (group in 0..2) {
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(group)
            compose.assertNothingCutOff {
                compose.mainClock.advanceTimeBy(1_000)
                compose.waitForIdle()
            }
        }
    }

    private fun settle() { compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle() }

    private fun drawn(content: @Composable () -> Unit) {
        val remote = object : InputModeManager {
            override val inputMode = if (MobileMode.phoneDevice) InputMode.Touch else InputMode.Keyboard
            override fun requestInputMode(inputMode: InputMode) = true
        }
        compose.setContent { NuvioTheme { CompositionLocalProvider(LocalInputModeManager provides remote) {
            Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { content() }
        } } }
        settle()
    }

    /** The Discover pop-up: its three places, and the switch between ours and base Nuvio's page. */
    private fun discoverPopUp(screen: String) {
        drawn { SideMenuSettingsContent(essentialMode = true) }
        fun press(text: String) {
            compose.onAllNodes(hasText(text) and hasClickAction()).onLast().performSemanticsAction(SemanticsActions.OnClick)
            settle()
        }
        press(text(R.string.nav_discover))
        val switch = compose.onNode(hasText(text(R.string.discover_personalized)) and hasClickAction())
        if (!MobileMode.phoneDevice) switch.performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        compose.picture("popup $screen on")
        if (MobileMode.phoneDevice) compose.assertTapsFit() else compose.assertNothingCutOff { settle() }
        press(text(R.string.discover_personalized))
        assertEquals(false, discoverSettings.value.personalized)
        compose.onNodeWithText(text(R.string.discover_personalized_off)).assertExists()
        compose.picture("popup $screen off")
        discoverPlace.value = DiscoverLocation.OFF
        settle()
        switch.assertDoesNotExist()
    }

    @Test fun `the Discover pop-up switches to the classic page on a phone`() = discoverPopUp("phone")

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun `the Discover pop-up switches to the classic page on a TV`() {
        MobileMode.phoneDevice = false
        asTelevision()
        discoverPopUp("tv")
    }

    /** With it off, rating goes on, so its settings stay within reach. */
    private fun discoverSettingsPage(screen: String) {
        discoverSettings.value = DiscoverSettings(personalized = false)
        val ratings = mockk<DiscoverRatingViewModel>(relaxed = true) {
            every { loadedProfile } returns MutableStateFlow(DiscoverProfile(settings = discoverSettings.value))
            every { trackerSignedIn } returns MutableStateFlow(true)
            coEvery { genres() } returns emptyMap()
        }
        val ask = mockk<AskAccessViewModel>(relaxed = true) { every { hasKeyKnown } returns MutableStateFlow(true) }
        val first = FocusRequester()
        drawn { Box(Modifier.padding(24.dp)) { DiscoverSettingsContent(first, viewModel = ratings, askAccess = ask) } }
        compose.onNodeWithText(text(R.string.discover_row_picked)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.discover_ask_enabled)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.discover_send_ratings)).assertExists()
        if (!MobileMode.phoneDevice) compose.runOnIdle { first.requestFocus() }
        settle()
        compose.picture("settings $screen off")
        if (MobileMode.phoneDevice) compose.assertTapsFit() else compose.assertNothingCutOff { settle() }
    }

    @Test fun `with the classic page Discover's settings are its ratings on a phone`() = discoverSettingsPage("phone")

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun `with the classic page Discover's settings are its ratings on a TV`() {
        MobileMode.phoneDevice = false
        asTelevision()
        discoverSettingsPage("tv")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun `with Sports off its row says what stays on, whole`() {
        MobileMode.phoneDevice = false
        MenuPageTestApp.sportsSettings.value = SportsSettings(showInSidebar = false)
        show()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.onNodeWithText(text(R.string.sidebar_sports_stays_on)).assertExists()
        compose.assertNothingCutOff {
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
        }
    }
}
