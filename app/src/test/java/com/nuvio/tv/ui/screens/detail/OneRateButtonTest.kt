package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasRequestFocusAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingRatingState
import com.nuvio.tv.core.tracking.TrackingRatings
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.DiscoverProfile
import com.nuvio.tv.domain.model.DiscoverRating
import com.nuvio.tv.domain.model.DiscoverRatingEntry
import com.nuvio.tv.domain.model.DiscoverTitle
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.discover.DiscoverRatingViewModel
import com.nuvio.tv.ui.screens.home.LayoutTestApp
import com.nuvio.tv.ui.testing.MenuPage
import com.nuvio.tv.ui.testing.assertNothingCutOff
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A title's page has one Rate button, the stars: on the tracker that keeps the ratings or else in Nuvio. The thumb follows the score. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OneRateButtonTest {
    @get:Rule val compose = createComposeRule()
    private val page = MenuPage(compose)

    private val meta = Meta(
        id = "tt1", type = ContentType.MOVIE, name = "Babylon", poster = null, posterShape = PosterShape.POSTER, background = null, logo = null,
        description = "A tale of outsized ambition and outrageous excess.", releaseInfo = "2022", imdbRating = 7f,
        genres = listOf("Drama"), runtime = "3h 9m", director = emptyList(), cast = emptyList(), videos = emptyList(), country = null, awards = null, language = "en", links = emptyList()
    )
    private val title = DiscoverTitle(meta.id, meta.apiType, meta.name, meta.poster)
    private val media: TrackingMediaReference = meta.ratingReference()
    private val profile = MutableStateFlow(DiscoverProfile())
    private val thumbs = mockk<DiscoverRatingViewModel>(relaxed = true).also { every { it.profile } returns profile }
    private val scores = mockk<TrackingRatings>(relaxed = true)
    private val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }.also { owner ->
        val provider = ViewModelProvider(owner, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
                (if (modelClass == RatingViewModel::class.java) RatingViewModel(scores) else thumbs) as T
        })
        provider[DiscoverRatingViewModel::class.java]
        provider[RatingViewModel::class.java]
    }

    private fun thumb(rating: DiscoverRating, score: Int? = null) { profile.value = DiscoverProfile(ratings = mapOf("tt1" to DiscoverRatingEntry(title, rating, 1L, score = score))) }

    @Composable
    private fun Hero(state: TrackingRatingState) = CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        HeroContentSection(
            meta = meta, nextEpisode = null, nextToWatch = null, onPlayClick = {}, isInLibrary = false, onToggleLibrary = {}, onLibraryLongPress = {},
            isMovieWatched = true, isMovieWatchedPending = false, onToggleMovieWatched = {}, trailerAvailable = true, ratingState = state
        )
    }

    private fun trakt(score: Double? = null) = TrackingRatingState(TrackingProviderId.TRAKT, score)

    private fun button(description: String): SemanticsNodeInteraction =
        compose.onAllNodes(hasContentDescription(description, substring = true) and hasRequestFocusAction()).assertCountEquals(1).onLast()

    private fun highlightEach(name: String, vararg descriptions: String) = descriptions.forEach {
        button(it).performSemanticsAction(SemanticsActions.RequestFocus)
        repeat(3) { page.settle() }
        compose.picture("$name - $it")
    }

    private fun hero(name: String, state: TrackingRatingState, rate: String, gone: String) {
        page.show { Hero(state) }
        compose.onAllNodes(hasContentDescription(gone)).assertCountEquals(0)
        highlightEach(name, "Mark as Unwatched", rate, "Play Trailer")
        compose.assertNothingCutOff { page.settle() }
    }

    @Test fun `with a tracker there is only the star`() = hero("star", trakt(), "Your Rating, Rate", "Rate")

    @Test fun `with a tracker and a score`() = hero("scored", trakt(10.0), "Your Rating, 10 out of 10", "Rate")

    @Test
    fun `a thumb given before shows on the one button`() {
        thumb(DiscoverRating.LOVE)
        hero("thumb kept", trakt(), "Your Rating, Love This", "Love This")
    }

    @Test fun `without a tracker it is the stars too`() = hero("kept", TrackingRatingState(), "Your Rating, Rate", "Rate")

    @Test
    fun `without a tracker the score kept in Nuvio shows`() {
        thumb(DiscoverRating.LOVE, 8)
        hero("kept scored", TrackingRatingState(), "Your Rating, 8 out of 10", "Rate")
    }

    @Test
    fun `without a tracker the score is kept in Nuvio alone`() {
        dialog(TrackingRatingState())
        compose.picture("dialog kept")
        compose.assertNothingCutOff { page.settle() }
        stars(8)
        press("Save")
        coVerify(exactly = 0) { scores.rate(any(), any()) }
        verify(exactly = 1) { thumbs.setRatingMerging(title, setOf("tmdb:9"), DiscoverRating.LOVE, null, 8) }
    }

    @Test
    fun `without a tracker Remove takes the score away`() {
        thumb(DiscoverRating.LOVE, 8)
        dialog(TrackingRatingState(null, 8.0))
        press("Remove")
        verify(exactly = 1) { thumbs.setRatingMerging(title, setOf("tmdb:9"), null, null, null) }
    }

    /** Every icon of a full row in turn, with the row's own names; the last one can stand at the screen's edge. */
    private fun names(name: String, play: String) {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        page.show {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                HeroContentSection(
                    meta = meta.copy(type = ContentType.SERIES, director = listOf("Damien Chazelle"), description = meta.description.orEmpty().repeat(6)), nextEpisode = null,
                    nextToWatch = com.nuvio.tv.domain.model.NextToWatch(null, true, null, 1, 3, play), onPlayClick = {}, onSourcesClick = {}, onDownloadMovie = {},
                    isInLibrary = true, onToggleLibrary = {}, onLibraryLongPress = {}, isMovieWatched = true, isMovieWatchedPending = false, onToggleMovieWatched = {},
                    trailerAvailable = true, ratingState = trakt(10.0), showRandomEpisodeButton = true, onRandomEpisodeClick = {}
                )
            }
        }
        listOf(R.string.cd_sources, R.string.home_action_download_movie, R.string.hero_remove_from_library, R.string.rating_your_rating, R.string.hero_play_trailer, R.string.random_episode_title).forEachIndexed { i, id ->
            button(context.getString(id)).performSemanticsAction(SemanticsActions.RequestFocus)
            repeat(3) { page.settle() }
            compose.picture("$name $i")
        }
        // A long Play scrolls out at the start of the row.
        compose.assertNothingCutOff(skip = { it == play }) { page.settle() }
    }

    @Test fun `the highlighted icon says its name`() = names("names", "Resume S1E3")

    @Test @Config(sdk = [34], qualifiers = "de-w960dp-h540dp-land-television-xhdpi", application = LayoutTestApp::class)
    fun `the names in German, with the last icon at the edge`() = names("names de", "Fortsetzen: Staffel 10, Folge 103, und noch ein langer Name")

    private fun dialog(score: Double?, saves: Boolean = true) = dialog(trakt(score), saves)

    private fun dialog(state: TrackingRatingState, saves: Boolean = true) {
        coEvery { scores.rate(any(), any()) } returns saves
        page.show {
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                RatingDialog(media, meta.name, state, {}, thumb = rememberDetailRate(title, "tmdb:9"))
            }
        }
        repeat(3) { page.settle() }
    }

    private fun press(label: String) {
        compose.onAllNodes(hasText(label) and hasRequestFocusAction()).onLast().performSemanticsAction(SemanticsActions.OnClick)
        repeat(3) { page.settle() }
    }

    private fun stars(value: Int) {
        compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).onLast()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(value.toFloat()) }
        repeat(3) { page.settle() }
    }

    private fun follows(score: Int, rating: DiscoverRating) {
        dialog(null)
        stars(score)
        press("Save")
        coVerify(exactly = 1) { scores.rate(media, score) }
        verify(exactly = 1) { thumbs.setRatingMerging(title, setOf("tmdb:9"), rating, TrackingProviderId.TRAKT, score) }
    }

    @Test fun `an 8 is also love`() = follows(8, DiscoverRating.LOVE)
    @Test fun `a 7 is also like`() = follows(7, DiscoverRating.LIKE)
    @Test fun `a 4 is also like`() = follows(4, DiscoverRating.LIKE)
    @Test fun `a 3 is also not for me`() = follows(3, DiscoverRating.NOT_FOR_ME)

    @Test
    fun `a score that did not save leaves the thumb alone`() {
        dialog(null, saves = false)
        stars(9)
        press("Save")
        verify(exactly = 0) { thumbs.setRatingMerging(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a thumb starts the stars, and can be taken away without a score`() {
        thumb(DiscoverRating.LIKE)
        dialog(null)
        compose.picture("dialog from a thumb")
        compose.assertNothingCutOff { page.settle() }
        press("Remove")
        coVerify(exactly = 0) { scores.rate(any(), any()) }
        verify(exactly = 1) { thumbs.setRatingMerging(title, setOf("tmdb:9"), null, null, null) }
    }

    @Test
    fun `removing a score removes both`() {
        thumb(DiscoverRating.LIKE)
        dialog(8.0)
        press("Remove")
        coVerify(exactly = 1) { scores.rate(media, null) }
        verify(exactly = 1) { thumbs.setRatingMerging(title, setOf("tmdb:9"), null, TrackingProviderId.TRAKT, null) }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h780dp-port-xhdpi", application = LayoutTestApp::class)
    fun `on a phone`() {
        MobileMode.phoneDevice = true
        MobileMode.touchscreen = true
        try {
            thumb(DiscoverRating.LOVE)
            page.show { Hero(trakt()) }
            compose.picture("phone page")
            compose.onAllNodes(hasText("More")).onLast().performSemanticsAction(SemanticsActions.OnClick)
            repeat(3) { page.settle() }
            compose.picture("phone more")
            compose.onAllNodes(hasText("Love This")).assertCountEquals(0)
        } finally {
            MobileMode.phoneDevice = false
            MobileMode.touchscreen = null
        }
    }
}
