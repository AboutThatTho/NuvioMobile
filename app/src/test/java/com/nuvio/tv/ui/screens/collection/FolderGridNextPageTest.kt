package com.nuvio.tv.ui.screens.collection

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.FolderViewMode
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A collection's grid near its end, where it asks for more by itself. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television", application = android.app.Application::class)
class FolderGridNextPageTest {
    @get:Rule val compose = createComposeRule()

    private var row by mutableStateOf(
        CatalogRow(
            addonId = "addon", addonName = "Addon", addonBaseUrl = "https://example.com",
            catalogId = "one", catalogName = "one", type = ContentType.MOVIE,
            items = List(4) {
                MetaPreview(
                    id = "tt$it", type = ContentType.MOVIE, name = "Title $it", poster = null, posterShape = PosterShape.POSTER,
                    background = null, logo = null, description = null, releaseInfo = null, imdbRating = null, genres = emptyList()
                )
            }
        )
    )
    private var asked = 0

    private fun settle() = repeat(6) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }

    /** Shows the loading card, then ends the page that was asked for. */
    private fun answer(end: (CatalogRow) -> CatalogRow) {
        compose.runOnIdle { row = row.copy(isLoading = true) }
        settle()
        compose.runOnIdle { row = end(row.copy(isLoading = false)) }
        settle()
    }

    @Test
    fun `a page that failed waits for the highlight to move, one with nothing new goes straight on`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme {
                TabbedGridContent(
                    uiState = FolderDetailUiState(viewMode = FolderViewMode.TABBED_GRID, tabs = listOf(FolderTab(label = "One", isLoading = false, catalogRow = row))),
                    folder = mockk<CollectionFolder>(relaxed = true),
                    tabFocusState = FolderDetailGridFocusState(),
                    onSelectTab = {},
                    onRetry = {},
                    onNavigateToDetail = { _, _, _ -> },
                    onSaveFocusState = { _, _, _ -> },
                    onLoadMore = { asked++ }
                )
            }
        }
        settle()
        assertEquals(1, asked)
        answer { it }
        assertEquals("failed: not again by itself", 1, asked)

        repeat(2) { compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }; settle() }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        settle()
        val moved = asked
        assertEquals("again once the highlight has moved", true, moved > 1)
        answer { it.copy(currentPage = it.currentPage + 1) }
        assertEquals("a page of titles already here", moved + 1, asked)
    }
}
