package com.nuvio.tv.ui.screens.collection

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.FolderViewMode
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.screens.settings.CollectionItemPreviewSetting
import com.nuvio.tv.ui.screens.settings.LayoutSettingsEvent
import com.nuvio.tv.ui.screens.settings.LayoutSettingsUiState
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CollectionItemPreviewTest {
    @get:Rule val compose = createComposeRule()

    private val remote = object : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }

    private fun item(index: Int) = MetaPreview(
        id = "test_$index", type = ContentType.MOVIE, name = "Title $index",
        poster = null, posterShape = PosterShape.POSTER, background = null, logo = null,
        description = "Synopsis $index", releaseInfo = "2026", imdbRating = 8.2f,
        genres = listOf("Drama", "Mystery"), runtime = "90"
    )

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(8) { compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    @Test fun previewUsesTheCurrentItemsAndHandlesAnEmptyOrChangedTab() {
        val entries = listOf(item(0), item(1))
        assertEquals(entries[1], collectionPreviewItem(entries, "test_1_1"))
        assertEquals(entries[0], collectionPreviewItem(entries, "previous_tab_1"))
        assertEquals(entries[0], collectionPreviewItem(entries, null))
        assertNull(collectionPreviewItem(emptyList(), "test_1_1"))
    }

    @Test fun previewTracksPosterFocusAndOnlyAppearsForTabsWhenEnabled() {
        asTelevision()
        val items = (0..8).map(::item)
        val folder = CollectionFolder(id = "test", title = "Collection")
        val row = CatalogRow(
            addonId = "test", addonName = "Test", addonBaseUrl = "https://example.invalid",
            catalogId = "test", catalogName = "Movies", type = ContentType.MOVIE,
            items = items, hasMore = false
        )
        val state = mutableStateOf(FolderDetailUiState(
            folder = folder, isLoading = false, viewMode = FolderViewMode.TABBED_GRID,
            collectionItemPreviewEnabled = true,
            tabs = listOf(
                FolderTab(label = "Movies", catalogRow = row, isLoading = false),
                FolderTab(label = "Series", catalogRow = row.copy(
                    catalogId = "series", catalogName = "Series", items = (10..18).map(::item)
                ), isLoading = false)
            )
        ))
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalInputModeManager provides remote) {
                    Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
                        TabbedGridContent(
                            uiState = state.value, folder = folder, tabFocusState = FolderDetailGridFocusState(),
                            onSelectTab = { index ->
                                state.value = state.value.copy(selectedTabIndex = index)
                            }, onRetry = {}, onNavigateToDetail = { _, _, _ -> },
                            onSaveFocusState = { _, _, _ -> }
                        )
                    }
                }
            }
        }
        settle()
        compose.onNode(hasClickAction() and hasContentDescription("Title 1"))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        compose.onNode(hasClickAction() and hasContentDescription("Title 1")).assertIsFocused()
        compose.onNodeWithText("Synopsis 1").assertExists()
        compose.onNodeWithText("Synopsis 0").assertDoesNotExist()
        compose.picture("collection preview")
        compose.assertNothingCutOff { settle() }

        // Focus alone selects the other tab; no OK press is needed.
        compose.onNode(hasClickAction() and hasText("Series"))
            .performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        compose.onNodeWithText("Synopsis 10").assertExists()
        compose.onNodeWithText("Synopsis 1").assertDoesNotExist()

        compose.runOnIdle { state.value = state.value.copy(collectionItemPreviewEnabled = false) }
        settle()
        compose.onNodeWithText("Synopsis 10").assertDoesNotExist()

        compose.runOnIdle {
            state.value = state.value.copy(collectionItemPreviewEnabled = true, viewMode = FolderViewMode.FOLLOW_LAYOUT)
        }
        settle()
        compose.onNodeWithText("Synopsis 10").assertDoesNotExist()
    }

    @Test fun previewHandlesMissingArtworkMetadataAndRatingVisibility() {
        asTelevision()
        val showRating = mutableStateOf(false)
        val incompleteItem = item(20).copy(
            logo = null,
            description = null,
            releaseInfo = null,
            released = null,
            runtime = "",
            genres = emptyList()
        )

        compose.setContent {
            NuvioTheme {
                CollectionItemPreview(
                    item = incompleteItem,
                    showRating = showRating.value
                )
            }
        }

        settle()
        compose.onNodeWithText("Title 20").assertExists()
        compose.onNodeWithText("Synopsis 20").assertDoesNotExist()
        compose.onNodeWithText("8.2").assertDoesNotExist()
        compose.onNodeWithText("2026").assertDoesNotExist()

        compose.runOnIdle { showRating.value = true }
        settle()
        compose.onNodeWithText("8.2").assertExists()

        compose.runOnIdle { showRating.value = false }
        settle()
        compose.onNodeWithText("8.2").assertDoesNotExist()
    }

    @Test fun previewToggleFitsAndUsesTheExistingSettingsRow() {
        asTelevision()
        val enabled = mutableStateOf(false)
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalInputModeManager provides remote) {
                    Column(Modifier.fillMaxSize()) {
                        CollectionItemPreviewSetting(LayoutSettingsUiState(collectionItemPreviewEnabled = enabled.value)) { event ->
                            if (event is LayoutSettingsEvent.SetCollectionItemPreviewEnabled) enabled.value = event.enabled
                        }
                    }
                }
            }
        }
        settle()
        compose.assertNothingCutOff { settle() }
    }
}
