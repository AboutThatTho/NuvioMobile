package com.nuvio.tv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Home
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.R
import com.nuvio.tv.core.player.QueuedTitle
import com.nuvio.tv.core.player.WatchQueue
import com.nuvio.tv.core.tvlink.OnTvField
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MDBListRatings
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.launcher.AreaLinks
import com.nuvio.tv.ui.components.rememberQueueAction
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.screens.home.HeroPreview
import com.nuvio.tv.ui.screens.home.ModernPayload
import com.nuvio.tv.ui.screens.home.PhoneHeroTitle
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.asStable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
                    if (state.connected) OnTvBar(state) {}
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

    private val searchBox = OnTvField(5, suggestions = listOf("The Lord of the Rings: The Fellowship of the Ring Extended Edition", "breaking bad", "Heat", "severance", "The Bear", "Dune", "Andor", "Shogun"))

    private fun typing(name: String, first: OnTvField = searchBox) {
        val said = mutableListOf<PhoneSays>()
        var closed = 0
        var box by mutableStateOf(first)
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).padding(top = 32.dp)) { TvTypingPage(living.name, box, { said += it }) { closed++ } } } }
        settle()
        touch.picture(compose, "tv-typing-$name")
        compose.assertTapsFit()
        compose.onNode(hasSetTextAction()).performTextInput("bRe")
        settle()
        assertEquals(listOf<PhoneSays>(PhoneSays.Type("bRe", 5)), said)
        box = box.copy(words = if (box.kind == OnTvField.Kind.PASSWORD) "" else "bRe", suggestions = box.suggestions?.let { listOf("breaking bad", "bread making for people who have never made bread at home before") })
        settle(); settle()
        touch.picture(compose, "tv-typing-$name-typed")
        if (box.suggestions == null) compose.onNode(hasSetTextAction()).performImeAction()
        else {
            compose.onNodeWithText("Heat").assertDoesNotExist()
            compose.onNodeWithText("breaking bad").performClick()
        }
        assertEquals(PhoneSays.Type(if (box.suggestions == null) "bRe" else "breaking bad", 5, done = true), said.last())
        assertEquals(1, closed)
    }

    @Test fun `typing a search on the TV`() = typing("phone")
    @Test @Config(qualifiers = "ta-w360dp-h640dp-port-xhdpi") fun `typing a search in Tamil`() = typing("tamil")
    @Test @Config(qualifiers = "iw-w360dp-h640dp-port-xhdpi") fun `typing a search in Hebrew`() = typing("hebrew")
    @Test @Config(qualifiers = "w924dp-h411dp-land-xhdpi") fun `typing a search sideways`() = typing("sideways")
    @Test fun `typing a password`() = typing("password", OnTvField(5, kind = OnTvField.Kind.PASSWORD))

    @Test fun `what the TV has in the box is what the phone has`() {
        var box by mutableStateOf(OnTvField(5, "old"))
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Column { TvTypingPage(living.name, box, {}) {} } } }
        settle()
        box = OnTvField(5, "picked on the TV")
        settle(); settle()
        compose.onNodeWithText("picked on the TV").assertIsDisplayed()
    }

    @Test fun `a text box on the TV opens the page once and takes it away again`() {
        val box = OnTvField(System.nanoTime())
        val now = TvState(typing = box)
        PhoneTvPages.boxChanged(box)
        assertTrue(PhoneTvPages.isOpen)
        assertEquals(box, PhoneTvPages.typing(now))
        PhoneTvPages.boxChanged(null)
        assertFalse(PhoneTvPages.isOpen)
        PhoneTvPages.boxChanged(box)
        PhoneTvPages.typingDone(box)
        assertNull(PhoneTvPages.typing(now))
        PhoneTvPages.boxChanged(null) // Typed: the remote stays, to choose a result
        assertTrue(PhoneTvPages.isOpen)
        PhoneTvPages.close()
    }

    private val queue = listOf(
        QueuedTitle("tt1", "movie", "The Lord of the Rings: The Return of the King"),
        QueuedTitle("tt2", "series", "Breaking Bad", videoId = "tt2:1:2", season = 1, episode = 2),
        QueuedTitle("tt3", "movie", "Heat")
    )

    private fun queue(name: String) {
        remote("queue-$name", film.copy(queue = queue))
        compose.onNodeWithText(queue[0].name).performClick()
        settle()
        touch.picture(compose, "tv-remote-queue-$name-open")
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5_000f) }
        settle()
        compose.onNodeWithText("Heat").assertIsDisplayed()
        touch.picture(compose, "tv-remote-queue-$name-end")
        assertEquals(3, compose.onAllNodesWithContentDescription(text(R.string.nutube_queue_remove)).fetchSemanticsNodes().size)
    }

    private fun more(name: String) {
        WatchQueue.forget(RuntimeEnvironment.getApplication(), 1)
        compose.mainClock.autoAdvance = false
        val title = QueuedTitle("tt1", "movie", "Heat")
        compose.setContent {
            NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                val (label, act) = rememberQueueAction(title)
                val others = listOf(R.string.hero_add_to_library, R.string.hero_mark_watched, R.string.hero_play_trailer, R.string.home_action_download_movie)
                    .map { MobileAction(rememberVectorPainter(Icons.Default.Home), text(it)) {} }
                MobileDetailHero(
                    Meta(
                        "tt1", ContentType.MOVIE, name = "Heat", poster = null, posterShape = PosterShape.POSTER, background = null, logo = null, description = null, releaseInfo = null,
                        imdbRating = null, genres = emptyList(), runtime = null, director = emptyList(), cast = emptyList(), videos = emptyList(), country = null, awards = null,
                        language = null, links = emptyList()
                    ),
                    listOf("1995"), MDBListRatings(), emptyList(), others + MobileAction(rememberVectorPainter(Icons.AutoMirrored.Filled.PlaylistAdd), label, onClick = act), null, {}, {}
                ) {}
            } }
        }
        settle()
        listOf(R.string.nutube_queue_add to 1, R.string.nutube_queue_remove to 0).forEach { (label, waiting) ->
            compose.onNodeWithText(text(R.string.mobile_more), useUnmergedTree = true).performClick()
            settle()
            touch.picture(compose, "tv-queue-more-$name-$waiting")
            compose.onNodeWithText(text(label)).assertIsDisplayed().performClick()
            settle()
            assertEquals(waiting, WatchQueue.items.value.size)
        }
    }

    @Test fun `a title page's More with the queue`() = more("phone")
    @Test @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi") fun `a title page's More with the queue in German`() = more("german")

    @Test fun `the remote with a queue`() = queue("phone")
    @Test @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi") fun `the remote with a queue on a small phone`() = queue("small")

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

    private val bedroom = NearbyTv("b", "Bedroom", "", 1)

    private fun connectBar(name: String, state: PhoneTvState, says: String) {
        compose.mainClock.autoAdvance = false
        val title = PhoneHeroTitle(
            HeroPreview("Heat", null, "A thief and a detective.", "Movie", yearText = "1995", imdbText = "8.3", genres = listOf("Crime").asStable(), poster = null, backdrop = null, imageUrl = null),
            null, loading = false, payload = ModernPayload.Catalog("k", "tt1", "movie", "", "Heat", null, "movie")
        )
        PhoneTvLink.pretend(state)
        var introduced by mutableStateOf(false)
        try {
            compose.setContent {
                NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                    MobileHomeHero(listOf(title), MobileHeroTurn().apply { count = 1 }, MobileHeroRatings(false, false, emptyList()), 480.dp, {}) // Pages end above the bar (mobilePage)
                    Column(Modifier.align(Alignment.BottomCenter)) {
                        MobileOnTvBar("youtube", introduced)
                        MobileBottomBar(
                            listOf(R.string.nav_home, R.string.nav_search, R.string.nav_library, R.string.button_mapper_page_nutube).map { DrawerItem("$it", text(it), icon = Icons.Default.Home) }, "${R.string.nav_home}", false, {}, {}
                        )
                    }
                } }
            }
            settle()
            compose.onNodeWithText(says).assertIsDisplayed()
            touch.picture(compose, "tv-connect-$name")
            compose.assertTapsFit()
            introduced = true
            settle()
            compose.onNodeWithText(says).assertDoesNotExist()
            introduced = false
            PhoneTvLink.pretend(PhoneTvState())
            settle()
            compose.onNodeWithText(says).assertDoesNotExist()
        } finally { PhoneTvLink.pretend(PhoneTvState()) }
    }

    private fun connectTo(name: String, tv: String = living.name) = connectBar(name, PhoneTvState(listOf(living.copy(name = tv))), text(R.string.tv_link_connect_to, tv))

    @Test fun `the bar offers to connect`() = connectTo("phone")
    @Test @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi") fun `connecting in German with a long name`() = connectTo("german", "Wohnzimmerfernseher von Johanna und Maximilian")
    @Test @Config(qualifiers = "ta-w360dp-h640dp-port-xhdpi") fun `connecting in Tamil`() = connectTo("tamil")
    @Test @Config(qualifiers = "iw-w360dp-h640dp-port-xhdpi") fun `connecting in Hebrew`() = connectTo("hebrew", "Nvidia Shield")
    @Test fun `the bar with two TVs`() = connectBar("two", PhoneTvState(listOf(bedroom, living)), text(R.string.tv_link_play_on_tv))
    @Test fun `the bar while it connects`() = connectBar("connecting", PhoneTvState(listOf(living), living), text(R.string.music_mx_connecting))

    @Test fun `the TV opens the phone's page, but not over a video`() {
        lateinit var nav: NavHostController
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, Screen.Home.route) { listOf(Screen.Home, Screen.YouTube, Screen.Music, Screen.Player, Screen.Settings).forEach { page -> composable(page.route) {} } }
        }
        fun opened(route: String): String? { compose.runOnUiThread { AreaLinks.openPage(nav, route) }; compose.waitForIdle(); return nav.currentDestination?.route }
        assertEquals(Screen.Home.route, opened(Screen.Settings.route))
        assertEquals(Screen.YouTube.route, opened(Screen.YouTube.route))
        assertEquals(Screen.Music.route, opened(Screen.Music.route))
        compose.runOnUiThread { nav.navigate(Screen.Player.route.replace(Regex("\\{[^}]*\\}"), "x")) }
        compose.waitForIdle()
        assertEquals(Screen.Player.route, opened(Screen.YouTube.route))
    }

    @Test fun `picking a TV`() {
        show("pick", PhoneTvState(listOf(living, NearbyTv("b", "Bedroom", "", 1))), sheet = true)
        compose.onNodeWithText("Bedroom").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi") fun `the number to compare`() {
        show("code", PhoneTvState(listOf(living), living, code = "4821"), sheet = true)
        compose.onNodeWithText("4821").assertIsDisplayed()
    }

    private val shield = NearbyTv("c", "Nvidia Shield", "", 1, awake = false)

    private fun switch(name: String) {
        try {
            show("switch-$name", PhoneTvState(listOf(bedroom, living, shield), living, connected = true), sheet = true)
            compose.onNodeWithText(text(R.string.tv_link_switch)).assertIsDisplayed().performClick()
            settle()
            touch.picture(compose, "tv-switch-$name-list")
            listOf("Bedroom", "Nvidia Shield", text(R.string.tv_link_not_listed)).forEach { compose.onNodeWithText(it).assertIsDisplayed() }
            compose.onNodeWithText(living.name).performClick() // The one it is on: nothing changes
            settle()
            compose.onNodeWithText(text(R.string.tv_link_switch)).assertIsDisplayed()
        } finally { PhoneTvPages.close() }
    }

    @Test fun `switching to another TV`() = switch("phone")
    @Test @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi") fun `switching in German on a small phone`() = switch("german")
    @Test @Config(qualifiers = "ta-w360dp-h640dp-port-xhdpi") fun `switching in Tamil on a small phone`() = switch("tamil")

    @Test fun `with one TV there is nothing to switch to`() {
        show("one", PhoneTvState(listOf(living), living, connected = true), sheet = true)
        compose.onNodeWithText(text(R.string.tv_link_switch)).assertDoesNotExist()
    }

    @Test @Config(qualifiers = "bg-w360dp-h640dp-port-xhdpi") fun `a TV in standby says how to wake it`() {
        show("asleep", PhoneTvState(listOf(shield), shield, connected = true, now = TvState(awake = false, inFront = false)), sheet = true)
        compose.onNodeWithText(text(R.string.tv_link_asleep, "Nvidia Shield")).assertIsDisplayed()
    }

    private fun otherApp(name: String, control: BoxControl, says: Int) {
        PhoneBoxLink.pretend(control)
        try {
            show("box-$name", PhoneTvState(listOf(living), living, connected = true, now = TvState(inFront = false)), sheet = true)
            compose.onNodeWithText(text(says)).assertIsDisplayed()
        } finally { PhoneBoxLink.pretend(BoxControl.NONE) }
    }

    @Test fun `another app is open and can be controlled`() = otherApp("offered", BoxControl.OFFERED, R.string.tv_link_box_start)
    @Test @Config(qualifiers = "ru-w360dp-h640dp-port-xhdpi") fun `the offer in Russian on a small phone`() = otherApp("offered-russian", BoxControl.OFFERED, R.string.tv_link_box_start)
    @Test fun `another app on a TV without a remote of its own`() = otherApp("none", BoxControl.NONE, R.string.tv_link_other_app)
    @Test fun `typing the TV's code`() = otherApp("code", BoxControl.CODE, R.string.tv_link_box_code)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-port-xhdpi") fun `a wrong code in Tamil`() = otherApp("wrong", BoxControl.WRONG_CODE, R.string.tv_link_box_wrong)

    @Test fun `controlling another app looks like the remote always does`() {
        PhoneBoxLink.pretend(BoxControl.READY)
        try {
            remote("box-ready", TvState(inFront = false))
            compose.onNodeWithText(text(R.string.tv_link_other_app)).assertDoesNotExist()
        } finally { PhoneBoxLink.pretend(BoxControl.NONE) }
    }

    @Test fun `a TV in standby takes no room, and waits in More`() {
        PhoneTvLink.pretend(PhoneTvState(listOf(shield)))
        try {
            compose.mainClock.autoAdvance = false
            compose.setContent {
                NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                    Column(Modifier.align(Alignment.BottomCenter)) { MobileOnTvBar("home", introduced = false) }
                    MobileMoreSheet(listOf(DrawerItem("discover", text(R.string.nav_discover), icon = Icons.Default.Home)), DrawerItem("settings", text(R.string.nav_settings), icon = Icons.Default.Home), null, null, {}, {})
                } }
            }
            settle()
            compose.onNodeWithText(text(R.string.tv_link_connect_to, shield.name)).assertDoesNotExist()
            compose.onNodeWithText(text(R.string.tv_link_play_on_tv)).assertIsDisplayed()
            touch.picture(compose, "tv-asleep-more")
            PhoneTvLink.pretend(PhoneTvState(listOf(shield.copy(awake = true))))
            settle()
            compose.onNodeWithText(text(R.string.tv_link_play_on_tv)).assertDoesNotExist()
            compose.onNodeWithText(text(R.string.tv_link_connect_to, shield.name)).assertExists()
            // Connected, it went to standby; music may play on.
            PhoneTvLink.pretend(PhoneTvState(listOf(shield), shield, connected = true, now = TvState(awake = false)))
            settle()
            compose.onNodeWithText(text(R.string.tv_link_connected_to, shield.name)).assertDoesNotExist()
            PhoneTvLink.pretend(PhoneTvState(listOf(shield), shield, connected = true, now = TvState("Song", kind = TvState.Kind.MUSIC, playing = true, awake = false)))
            settle()
            compose.onNodeWithText("Song").assertExists()
        } finally { PhoneTvLink.pretend(PhoneTvState()) }
    }

    @Test @Config(qualifiers = "de-w360dp-h640dp-port-xhdpi") fun `nobody answered, and the TV is there to try again`() {
        show("not-now", PhoneTvState(listOf(living), living, problem = PhoneTvState.Problem.NOT_NOW), sheet = true)
        compose.onNodeWithText(text(R.string.tv_link_not_now, "Living Room TV")).assertIsDisplayed()
        compose.onNodeWithText("Living Room TV").assertIsDisplayed()
    }

    @Test fun `turned down`() {
        show("denied", PhoneTvState(listOf(living), living, problem = PhoneTvState.Problem.DENIED), sheet = true)
        compose.onNodeWithText(text(R.string.tv_link_denied, "Living Room TV")).assertIsDisplayed()
    }
}
