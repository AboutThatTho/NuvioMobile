package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.components.ContentCard
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.StableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Expand Focused Poster to Backdrop: the highlighted poster opens after its delay, on Modern and on Classic. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExpandPosterTest {
    @get:Rule val compose = createComposeRule()

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    private val movies = (1..8).map {
        MetaPreview(
            id = "tt000000$it", type = ContentType.MOVIE, name = "Movie $it", poster = "https://example.invalid/p$it.jpg",
            posterShape = PosterShape.POSTER, background = "https://example.invalid/b$it.jpg", logo = null,
            description = "A film", releaseInfo = "2024", imdbRating = null, genres = emptyList()
        )
    }

    private fun advance(ms: Long) = repeat((ms / 50).toInt()) { compose.mainClock.advanceTimeBy(50); ShadowLooper.idleMainLooper() }

    private fun show(content: @Composable () -> Unit) {
        asTelevision()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalInputModeManager provides remote, LocalContentFocusRequester provides remember { FocusRequester() }, content = content)
            }
        }
        advance(500)
    }

    /** The highlighted card's width before and after the delay. */
    private fun widths(): Pair<Int, Int> {
        val cards = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.RequestFocus) and SemanticsMatcher("a poster") { it.size.height > it.size.width })
        cards.onFirst().performSemanticsAction(SemanticsActions.RequestFocus)
        advance(500)
        val before = compose.onNode(isFocused()).fetchSemanticsNode().size.width
        advance(4_000)
        return before to compose.onNode(isFocused()).fetchSemanticsNode().size.width
    }

    private fun modern(expand: Boolean) = show {
        val catalog = CatalogRow("addon", "Addon", "", "top", "Top", ContentType.MOVIE, items = movies, hasMore = false)
        val rows = StableList(listOf(HeroCarouselRow("top", "Top", 0, StableList(movies.map { buildCatalogItem(it, catalog, useLandscapePosters = false, occurrence = 0) }))))
        ModernHomeContent(
            uiState = HomeUiState(isLoading = false, focusedPosterBackdropExpandEnabled = expand, focusedPosterBackdropExpandDelaySeconds = 2),
            modernPresentation = remember { ModernHomePresentationState(rows, buildCarouselRowLookups(rows.list)) },
            focusState = HomeScreenFocusState(),
            enrichingItemId = remember { mutableStateOf(null) },
            enrichedPreviews = remember { mutableStateOf(emptyMap()) },
            failedEnrichmentIds = remember { mutableStateOf(emptySet()) },
            onNavigateToDetail = { _, _, _ -> },
            onContinueWatchingClick = {},
            onRequestTrailerPreview = { _, _, _, _ -> },
            onLoadMoreCatalog = { _, _, _ -> },
            onRemoveContinueWatching = { _, _, _, _ -> },
            onSaveFocusState = { _, _, _, _, _, _, _, _ -> }
        )
    }

    @Test
    fun `Modern opens the highlighted poster`() {
        modern(expand = true)
        val (before, after) = widths()
        assertTrue("$before to $after", after > before * 2)
    }

    @Test
    fun `Modern leaves it closed when off`() {
        modern(expand = false)
        val (before, after) = widths()
        assertEquals(before, after)
    }

    @Test
    fun `Classic opens the highlighted poster`() {
        show { Row { ContentCard(item = movies[0], focusedPosterBackdropExpandEnabled = true, focusedPosterBackdropExpandDelaySeconds = 2) } }
        val (before, after) = widths()
        assertTrue("$before to $after", after > before * 2)
    }
}
