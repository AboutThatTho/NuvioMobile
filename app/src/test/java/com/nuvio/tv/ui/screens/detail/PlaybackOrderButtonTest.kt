package com.nuvio.tv.ui.screens.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasRequestFocusAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.DiscoverProfile
import com.nuvio.tv.domain.model.EpisodeOrder
import com.nuvio.tv.domain.model.EpisodeShuffleSettings
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.NextToWatch
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.discover.DiscoverRatingViewModel
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.screens.settings.PlaybackUpNextSection
import com.nuvio.tv.ui.testing.MenuPage
import com.nuvio.tv.ui.testing.assertNothingCutOff
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Shuffle button of a show that can be watched in several orders: Playback Order, with its menu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaybackOrderButtonTest {
    @get:Rule val compose = createComposeRule()
    private val page = MenuPage(compose)

    private val orders = listOf(
        EpisodeOrder("dvd", "Blu-ray", emptyMap(), 3),
        EpisodeOrder("abs", "", emptyMap(), 2),
        EpisodeOrder("arc", "The Complete Chronological Story Order, With Every Special and Both Films in Their Places", emptyMap(), 5),
    )
    private val everyKind = orders + listOf(
        EpisodeOrder("arc2", "Chronological", emptyMap(), 5), EpisodeOrder("air", "Aired", emptyMap(), 1), EpisodeOrder("digital", "Netflix", emptyMap(), 4),
        EpisodeOrder("production", "", emptyMap(), 6), EpisodeOrder("tv", "", emptyMap(), 7)
    )
    private val meta = Meta(
        id = "tt1", type = ContentType.SERIES, name = "Firefly", poster = null, posterShape = PosterShape.POSTER, background = null, logo = null,
        description = "Five hundred years in the future, a renegade crew aboard a small spacecraft tries to survive.", releaseInfo = "2002", imdbRating = 9f,
        genres = listOf("Adventure", "Drama"), runtime = "44m", director = emptyList(), cast = emptyList(), videos = emptyList(), country = null, awards = null, language = "en", links = emptyList()
    )
    private val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }.also { owner ->
        val rate = mockk<DiscoverRatingViewModel>(relaxed = true).also { every { it.profile } returns MutableStateFlow(DiscoverProfile()) }
        ViewModelProvider(owner, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T = rate as T
        })[DiscoverRatingViewModel::class.java]
    }

    private var shuffles = 0
    private val picked = mutableListOf<String?>()
    private var chosen by mutableStateOf<String?>("dvd")
    private var shuffling by mutableStateOf(false)

    @Composable
    private fun Hero(offered: List<EpisodeOrder>) = CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        HeroContentSection(
            meta = meta, nextEpisode = null, nextToWatch = NextToWatch(null, false, null, 1, 3, "Next S1E3"), onPlayClick = {}, isInLibrary = false, onToggleLibrary = {}, onLibraryLongPress = {},
            isMovieWatched = false, isMovieWatchedPending = false, onToggleMovieWatched = {}, showRandomEpisodeButton = true, trailerAvailable = true,
            episodeShuffle = EpisodeShuffleSettings(shuffling, false), onRandomEpisodeClick = { shuffles++ },
            playbackOrders = PlaybackOrders(offered, chosen), onPlaybackOrder = { picked += it?.id }
        )
    }

    private fun pick(label: String) {
        compose.onNodeWithContentDescription("Playback Order").performSemanticsAction(SemanticsActions.OnClick)
        repeat(2) { page.settle() }
        compose.onAllNodes(hasText(label, substring = true) and hasRequestFocusAction()).onLast().performSemanticsAction(SemanticsActions.OnClick)
        repeat(2) { page.settle() }
    }

    @Test
    fun `the menu drops from the button with every row in view`() {
        page.show { Hero(orders) }
        page.check("Playback Order", "order")
    }

    @Test
    fun `every kind of order says what it is, and two of a kind show their own names`() {
        page.show { Hero(everyKind) }
        page.check("Playback Order", "every kind")
        listOf("One long list, without seasons", "As on the DVDs", "Story Order (2)", "Chronological").forEach { compose.onAllNodes(hasText(it, substring = true)).onLast().assertExists() }
        assertEquals(0, compose.onAllNodes(hasText("Netflix", substring = true)).fetchSemanticsNodes().size)
    }

    @Test
    fun `picking an order, the show's own and shuffle`() {
        page.show { Hero(orders) }
        pick("Absolute")
        pick("Original Order")
        assertEquals(listOf("abs", null), picked)
        pick("DVD Order") // In use already
        assertEquals(2, picked.size)
        pick("Shuffle")
        assertEquals(1, shuffles)
        shuffling = true
        page.settle()
        pick("Original Order")
        assertEquals(listOf("abs", null, null), picked)
    }

    @Test
    fun `a show with one order keeps its plain Shuffle button`() {
        chosen = null
        page.show { Hero(emptyList()) }
        compose.onNodeWithContentDescription("Shuffle").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, shuffles)
    }

    @Test
    fun `the setting is drawn whole, highlighted and not`() {
        page.show { Box(Modifier.fillMaxSize().padding(24.dp)) { Column(Modifier.verticalScroll(rememberScrollState())) { PlaybackUpNextSection(PlayerSettings(), {}, {}) } } }
        val row = compose.onAllNodes(hasText("Playback Order") and hasRequestFocusAction()).onLast()
        compose.onAllNodes(hasText("Preload", substring = true).or(hasText("Recommendations", substring = true)) and hasRequestFocusAction()).onLast().performSemanticsAction(SemanticsActions.RequestFocus)
        repeat(3) { page.settle() }
        compose.picture("setting plain")
        row.performSemanticsAction(SemanticsActions.RequestFocus)
        repeat(3) { page.settle() }
        compose.picture("setting highlighted")
        compose.assertNothingCutOff { page.settle() }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h780dp-port-xhdpi", application = LayoutTestApp::class)
    fun `on a phone`() {
        MobileMode.phoneDevice = true
        MobileMode.touchscreen = true
        try {
            page.show { Hero(orders) }
            compose.picture("phone page")
            compose.onNodeWithText("Order").performSemanticsAction(SemanticsActions.OnClick)
            repeat(3) { page.settle() }
            compose.picture("phone menu")
            listOf("Original Order", "DVD Order", "Shuffle").forEach { compose.onAllNodes(hasText(it)).onLast().assertIsDisplayed() }
            compose.onAllNodes(hasText("Absolute Order")).onLast().performSemanticsAction(SemanticsActions.OnClick)
            assertEquals(listOf<String?>("abs"), picked)
        } finally {
            MobileMode.phoneDevice = false
            MobileMode.touchscreen = null
        }
    }
}
