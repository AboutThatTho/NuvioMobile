package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasRequestFocusAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.TrackingRatingState
import com.nuvio.tv.core.tracking.TrackingRatings
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.DiscoverProfile
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.ui.components.ContinueWatchingOptionsDialog
import com.nuvio.tv.ui.discover.DiscoverRatingViewModel
import com.nuvio.tv.ui.screens.home.ContinueWatchingItem
import com.nuvio.tv.ui.screens.home.HomePosterOptionsDialog
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.screens.home.LocalHomeContinueWatchingDownload
import com.nuvio.tv.ui.testing.MenuPage
import com.nuvio.tv.ui.testing.assertNothingCutOff
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DownloadButtonsVisibilityTest {
    @get:Rule val compose = createComposeRule()
    private val page = MenuPage(compose)

    private val movie = Meta(
        id = "tt1",
        type = ContentType.MOVIE,
        name = "Babylon",
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = "A tale of outsized ambition.",
        releaseInfo = "2022",
        imdbRating = 7f,
        genres = listOf("Drama"),
        runtime = "3h 9m",
        director = emptyList(),
        cast = emptyList(),
        videos = emptyList(),
        country = null,
        awards = null,
        language = "en",
        links = emptyList()
    )

    private val episode = Video(
        id = "tt2:4:9",
        title = "Episode 9",
        released = "2026-12-01",
        thumbnail = null,
        season = 4,
        episode = 9,
        overview = "Colter joins a rescue mission."
    )

    private val cwEpisode = ContinueWatchingItem.InProgress(
        progress = WatchProgress(
            contentId = "tt2",
            contentType = "series",
            name = "Tracker",
            poster = null,
            backdrop = null,
            logo = null,
            videoId = "tt2:4:9",
            season = 4,
            episode = 9,
            episodeTitle = "Episode 9",
            position = 120_000L,
            duration = 2_400_000L,
            lastWatched = 1L
        )
    )

    private val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }.also { owner ->
        val thumbs = mockk<DiscoverRatingViewModel>(relaxed = true).also {
            every { it.profile } returns MutableStateFlow(DiscoverProfile())
        }
        val scores = mockk<TrackingRatings>(relaxed = true)
        val provider = ViewModelProvider(owner, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                (if (modelClass == RatingViewModel::class.java) RatingViewModel(scores) else thumbs) as T
        })
        provider[DiscoverRatingViewModel::class.java]
        provider[RatingViewModel::class.java]
    }

    @Test
    fun `movie hero shows download button when enabled and hides it when disabled`() {
        page.show {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                HeroContentSection(
                    meta = movie,
                    nextEpisode = null,
                    nextToWatch = null,
                    onDownloadMovie = {},
                    onPlayClick = {},
                    isInLibrary = false,
                    onToggleLibrary = {},
                    onLibraryLongPress = {},
                    isMovieWatched = false,
                    isMovieWatchedPending = false,
                    onToggleMovieWatched = {},
                    ratingState = TrackingRatingState()
                )
            }
        }
        compose.onAllNodes(hasContentDescription("Download Movie") and hasRequestFocusAction()).assertCountEquals(1)
        compose.assertNothingCutOff { page.settle() }
    }

    @Test
    fun `movie hero hides download button when callback is null`() {
        page.show {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                HeroContentSection(
                    meta = movie,
                    nextEpisode = null,
                    nextToWatch = null,
                    onDownloadMovie = null,
                    onPlayClick = {},
                    isInLibrary = false,
                    onToggleLibrary = {},
                    onLibraryLongPress = {},
                    isMovieWatched = false,
                    isMovieWatchedPending = false,
                    onToggleMovieWatched = {},
                    ratingState = TrackingRatingState()
                )
            }
        }
        compose.onAllNodes(hasContentDescription("Download Movie")).assertCountEquals(0)
    }

    @Test
    fun `episode options overlay shows and hides download episode action`() {
        page.show {
            EpisodeOptionsOverlay(
                episode = episode,
                isWatched = false,
                isPending = false,
                onDismiss = {},
                onPlay = {},
                onToggleWatched = {},
                extraActions = listOf("Download Episode" to {})
            )
        }
        compose.onAllNodes(hasText("Download Episode")).assertCountEquals(1)
    }

    @Test
    fun `episode options overlay hides download episode action when omitted`() {
        page.show {
            EpisodeOptionsOverlay(
                episode = episode,
                isWatched = false,
                isPending = false,
                onDismiss = {},
                onPlay = {},
                onToggleWatched = {},
                extraActions = emptyList()
            )
        }
        compose.onAllNodes(hasText("Download Episode")).assertCountEquals(0)
    }

    @Test
    fun `home poster options dialog shows and hides download option`() {
        page.show {
            HomePosterOptionsDialog(
                title = "Babylon",
                isInLibrary = false,
                isLibraryPending = false,
                isWatched = false,
                isWatchedPending = false,
                onDismiss = {},
                onDetails = {},
                downloadLabel = R.string.home_action_download_movie,
                onDownload = {},
                onToggleLibrary = {},
                onManageLists = {},
                onToggleWatched = {}
            )
        }
        compose.onAllNodes(hasText("Download Movie")).assertCountEquals(1)
    }

    @Test
    fun `home poster options dialog hides download option when null`() {
        page.show {
            HomePosterOptionsDialog(
                title = "Babylon",
                isInLibrary = false,
                isLibraryPending = false,
                isWatched = false,
                isWatchedPending = false,
                onDismiss = {},
                onDetails = {},
                downloadLabel = R.string.home_action_download_movie,
                onDownload = null,
                onToggleLibrary = {},
                onManageLists = {},
                onToggleWatched = {}
            )
        }
        compose.onAllNodes(hasText("Download Movie")).assertCountEquals(0)
    }

    @Test
    fun `continue watching options dialog shows download episode when enabled`() {
        page.show {
            CompositionLocalProvider(LocalHomeContinueWatchingDownload provides { {} }) {
                ContinueWatchingOptionsDialog(
                    item = cwEpisode,
                    onDismiss = {},
                    onRemove = {},
                    onDetails = {}
                )
            }
        }
        compose.onAllNodes(hasText("Download Episode")).assertCountEquals(1)
    }

    @Test
    fun `continue watching options dialog hides download episode when disabled`() {
        page.show {
            CompositionLocalProvider(LocalHomeContinueWatchingDownload provides { null }) {
                ContinueWatchingOptionsDialog(
                    item = cwEpisode,
                    onDismiss = {},
                    onRemove = {},
                    onDetails = {}
                )
            }
        }
        compose.onAllNodes(hasText("Download Episode")).assertCountEquals(0)
    }
}
