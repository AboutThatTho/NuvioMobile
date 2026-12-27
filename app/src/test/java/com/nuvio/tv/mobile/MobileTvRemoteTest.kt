package com.nuvio.tv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.screens.home.HeroPreview
import com.nuvio.tv.ui.screens.home.ModernPayload
import com.nuvio.tv.ui.screens.home.PhoneHeroTitle
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.asStable
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The phone's pages about the TV: picking one, the number to compare, the remote, and the bar above the bottom bar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h924dp-port-xhdpi", application = android.app.Application::class)
class MobileTvRemoteTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val touch = TabletPill(byFinger = true)

    @Before fun touchscreen() = touch.touch()

    private val living = NearbyTv("a", "Living Room TV", "", 1)
    private val film = TvState("The Lord of the Rings: The Fellowship of the Ring", kind = TvState.Kind.VIDEO, playing = true, positionMs = 4_000_000, durationMs = 10_000_000, canSkip = true)
    private fun text(id: Int, vararg with: Any) = RuntimeEnvironment.getApplication().getString(id, *with)

    private fun show(name: String, state: PhoneTvState, sheet: Boolean) {
        compose.mainClock.autoAdvance = false
        var slidUp by mutableStateOf(true)
        compose.setContent {
            NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                if (slidUp || !sheet) Column(Modifier.align(Alignment.BottomCenter)) {
                    if (state.connected) OnTvBar(state)
                    MobileBottomBar(listOf(DrawerItem("home", text(R.string.nav_home), icon = Icons.Default.Home)), "home", false, {}, {})
                }
                if (sheet && slidUp) MobileSheet(onDismiss = {}) { TvPages(state) {} }
                else if (sheet) Column(Modifier.background(NuvioTheme.colors.Background)) { TvPages(state) {} }
            } }
        }
        settle()
        touch.picture(compose, "tv-$name")
        if (sheet) { slidUp = false; settle() } // The sheet's own "tap beside it to close" covers everything
        if (state.code == null) compose.assertTapsFit() // Nothing to tap while waiting
        if (sheet) { slidUp = true; settle() }
    }

    private fun settle() = repeat(14) { compose.mainClock.advanceTimeBy(100); Thread.sleep(20); compose.waitForIdle() }

    private fun remote(name: String, now: TvState = film) {
        show("remote-$name", PhoneTvState(listOf(living), living, connected = true, now = now, heardAt = android.os.SystemClock.elapsedRealtime()), sheet = true)
        listOf(R.string.tv_link_up, R.string.tv_link_down, R.string.tv_link_left, R.string.tv_link_right, R.string.tv_setup_badge_ok, R.string.action_back)
            .forEach { compose.onNodeWithContentDescription(text(it)).assertIsDisplayed() }
        if (now.canSkip) compose.onNodeWithContentDescription(text(R.string.tv_link_forward)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.music_mx_disconnect)).assertIsDisplayed()
    }

    @Test fun `the remote`() = remote("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun `the remote on a small phone`() = remote("small")
    @Test @Config(qualifiers = "ru-w360dp-h640dp-port-xhdpi") fun `the remote in Russian`() = remote("russian", film.copy(inFront = false))
    @Test @Config(qualifiers = "sw800dp-w800dp-h1280dp-port-xhdpi") fun `the remote on a tablet`() = remote("tablet")
    @Test fun `the remote with nothing playing`() = remote("nothing", TvState())

    @Test fun `the bar`() = show("bar", PhoneTvState(listOf(living), living, connected = true, now = film), sheet = false)
    @Test @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi") fun `the bar with nothing playing`() = show("bar-nothing", PhoneTvState(listOf(living), living, connected = true), sheet = false)

    private fun found(name: String, tv: String = living.name) {
        compose.mainClock.autoAdvance = false
        val pressed = mutableListOf<String>()
        compose.setContent {
            NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                Column(Modifier.align(Alignment.BottomCenter)) {
                    TvFoundCard(tv, { pressed += "connect" }, { pressed += "not now" })
                    MobileBottomBar(listOf(DrawerItem("home", text(R.string.nav_home), icon = Icons.Default.Home)), "home", false, {}, {})
                }
            } }
        }
        settle()
        touch.picture(compose, "tv-found-$name")
        compose.assertTapsFit()
        listOf(R.string.home_problem_not_now, R.string.music_mx_connect).forEach { compose.onNodeWithText(text(it)).assertIsDisplayed().performClick() }
        assertEquals(listOf("not now", "connect"), pressed)
    }

    @Test fun `the card about a first TV`() = found("phone")
    @Test @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi") fun `the card in German with a long name`() = found("german", "Wohnzimmerfernseher von Johanna und Maximilian")
    @Test @Config(qualifiers = "ta-w360dp-h640dp-port-xhdpi") fun `the card in Tamil`() = found("tamil")
    @Test @Config(qualifiers = "iw-w360dp-h640dp-port-xhdpi") fun `the card in Hebrew`() = found("hebrew")

    @Test fun `the button on Home`() {
        val title = PhoneHeroTitle(
            HeroPreview("Heat", null, "A thief and a detective.", "Movie", yearText = "1995", imdbText = "8.3", genres = listOf("Crime").asStable(), poster = null, backdrop = null, imageUrl = null),
            null, loading = false, payload = ModernPayload.Catalog("k", "tt1", "movie", "", "Heat", null, "movie")
        )
        PhoneTvLink.pretend(PhoneTvState(listOf(living)))
        try {
            compose.setContent {
                NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                    MobileHomeHero(listOf(title), MobileHeroTurn().apply { count = 1 }, MobileHeroRatings(false, false, emptyList()), 560.dp, {})
                    MobileTvButton(Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 12.dp))
                } }
            }
            compose.waitForIdle()
            compose.onNodeWithContentDescription(text(R.string.tv_link_play_on_tv)).assertIsDisplayed()
            touch.picture(compose, "tv-home")
            compose.assertTapsFit()
            PhoneTvLink.pretend(PhoneTvState())
            compose.waitForIdle()
            compose.onNodeWithContentDescription(text(R.string.tv_link_play_on_tv)).assertDoesNotExist()
        } finally { PhoneTvLink.pretend(PhoneTvState()) }
    }

    @Test fun `picking a TV`() {
        show("pick", PhoneTvState(listOf(living, NearbyTv("b", "Bedroom", "", 1))), sheet = true)
        compose.onNodeWithText("Bedroom").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi") fun `the number to compare`() {
        show("code", PhoneTvState(listOf(living), living, code = "4821"), sheet = true)
        compose.onNodeWithText("4821").assertIsDisplayed()
    }

    @Test fun `turned down`() {
        show("denied", PhoneTvState(listOf(living), living, problem = PhoneTvState.Problem.DENIED), sheet = true)
        compose.onNodeWithText(text(R.string.tv_link_denied, "Living Room TV")).assertIsDisplayed()
    }
}
