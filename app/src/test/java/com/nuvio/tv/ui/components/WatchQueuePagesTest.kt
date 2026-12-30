package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.nuvio.tv.R
import com.nuvio.tv.core.player.QueuedTitle
import com.nuvio.tv.core.player.WatchQueue
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.DiscoverProfile
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.ui.discover.DiscoverRatingViewModel
import com.nuvio.tv.ui.screens.detail.EpisodeOptionsOverlay
import com.nuvio.tv.ui.screens.home.ContinueWatchingItem
import com.nuvio.tv.ui.screens.home.HomePosterOptionsDialog
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.screens.home.watchQueueRow
import com.nuvio.tv.ui.screens.player.NextEpisodeInfo
import com.nuvio.tv.ui.screens.player.PostPlayMode
import com.nuvio.tv.ui.screens.player.PostPlayOverlay
import com.nuvio.tv.ui.testing.MenuPage
import com.nuvio.tv.ui.testing.assertNothingCutOff
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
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

/** The queue of films and shows where the TV draws it: a card's menu, Home's row and the card at a film's end. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WatchQueuePagesTest {
    @get:Rule val compose = createComposeRule()
    private val page by lazy { MenuPage(compose) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val long = "The Lord of the Rings: The Fellowship of the Ring"
    private val film = MetaPreview("tt0120737", ContentType.MOVIE, "movie", long, null, PosterShape.POSTER, null, null, null, "2001", 8.9f, emptyList())
    private val episode = QueuedTitle("tt0903747", "series", "Breaking Bad", videoId = "tt0903747:1:2", season = 1, episode = 2, episodeName = "Cat's in the Bag...")

    @Before fun empty() { WatchQueue.forget(app, 1); WatchQueue.use(app, 1) }

    /** The menu's own view models, without Hilt. */
    private val models = object : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
        fun <T : ViewModel> hold(type: Class<T>, model: T) = apply { viewModelStore.put("androidx.lifecycle.ViewModelProvider.DefaultKey:${type.canonicalName}", model) }
    }.hold(DiscoverRatingViewModel::class.java, mockk(relaxed = true) { every { profile } returns MutableStateFlow(DiscoverProfile()) })

    @Composable
    private fun Menu() = CompositionLocalProvider(LocalViewModelStoreOwner provides models) {
        HomePosterOptionsDialog(
            title = long, isInLibrary = false, isLibraryPending = false, isWatched = false, isWatchedPending = false, onDismiss = {}, onDetails = {},
            downloadLabel = R.string.home_action_download_movie, onDownload = {}, onToggleLibrary = {}, onManageLists = {}, onToggleWatched = {}, discoverItem = film
        )
    }

    private fun menu(name: String, held: @Composable () -> Unit = { Menu() }, id: String = film.id) {
        page.show(held)
        listOf(R.string.nutube_queue_add to "add", R.string.nutube_queue_remove to "remove").forEach { (label, shot) ->
            val row = compose.onNode(hasText(app.getString(label)) and hasClickAction())
            row.performSemanticsAction(SemanticsActions.RequestFocus)
            page.settle()
            compose.picture("queue-menu-$name-$shot")
            compose.assertNothingCutOff { page.settle() }
            row.performSemanticsAction(SemanticsActions.OnClick)
            page.settle()
            assertEquals(if (shot == "add") listOf(id) else emptyList(), WatchQueue.items.value.map { it.id })
        }
    }

    @Test fun `a card's menu`() = menu("english")
    @Test @Config(qualifiers = "de-w960dp-h540dp-land-television-xhdpi") fun `a card's menu in German`() = menu("german")

    @Test fun `a Continue Watching card's menu`() = menu("continue", {
        val progress = WatchProgress("tt0903747", "series", "Breaking Bad", null, null, null, "tt0903747:1:2", 1, 2, "Cat's in the Bag...", 5, 100, 1)
        ContinueWatchingOptionsDialog(ContinueWatchingItem.InProgress(progress), onDismiss = {}, onRemove = {}, onDetails = {})
    }, episode.id)

    @Test fun `an episode's menu`() = menu("episode", {
        val (label, act) = rememberQueueAction(episode)
        EpisodeOptionsOverlay(
            Video(episode.videoId!!, episode.episodeName!!, null, null, season = 1, episode = 2, overview = null), isWatched = false, isPending = false,
            onDismiss = {}, onPlay = {}, onToggleWatched = {}, extraActions = listOf(app.getString(R.string.home_action_download_episode) to {}, label to act)
        )
    }, episode.id)

    @Test fun `Home's row`() {
        val row = checkNotNull(watchQueueRow(app, listOf(QueuedTitle.of(film)!!, episode, episode.copy(videoId = "tt0903747:1:3", episode = 3))))
        page.show { Column(Modifier.padding(vertical = 24.dp)) { CatalogRowSection(row, onItemClick = { _, _, _ -> }) } }
        assertEquals("One card for a show", 2, row.items.size)
        compose.onNodeWithText("Queue").assertExists()
        compose.onNodeWithText("from", substring = true).assertDoesNotExist()
        for (name in listOf(long, "Breaking Bad")) {
            compose.onAllNodes(hasClickAction()).onFirst().let { if (name == long) it.performSemanticsAction(SemanticsActions.RequestFocus) }
            page.settle()
            compose.picture("queue-home-$name")
        }
        compose.assertNothingCutOff { page.settle() }
        assertEquals(null, watchQueueRow(app, emptyList()))
    }

    private fun card(name: String, next: NextEpisodeInfo) {
        page.show {
            Box(Modifier.fillMaxSize()) {
                PostPlayOverlay(
                    PostPlayMode.AutoPlay(next, countdownSec = 8), controlsVisible = false, blurUnwatchedEpisodes = false, nextEpisodeFocusRequester = remember { FocusRequester() },
                    progressBarFocusRequester = null, leftFocusRequester = null, onPlayNext = {}, onContinueStillWatching = {}, onDismissStillWatching = {},
                    modifier = Modifier.align(Alignment.BottomEnd).padding(32.dp)
                )
            }
        }
        compose.picture("queue-card-$name")
        assertTrue(compose.onAllNodes(hasText("Queue", substring = true)).fetchSemanticsNodes().isNotEmpty())
        compose.assertNothingCutOff { page.settle() }
    }

    private fun info(title: String, show: String, episode: Int) =
        NextEpisodeInfo("v", if (episode > 0) 1 else 0, episode, title, null, null, null, hasAired = true, unairedMessage = null, isOtherType = episode == 0, mixName = "Queue", showName = show)

    @Test fun `the card for a film`() = card("film", info(long, long, 0))
    @Test fun `the card for an episode`() = card("episode", info("Cat's in the Bag...", "Breaking Bad", 2))
}
