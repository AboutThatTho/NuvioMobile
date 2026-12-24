package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.StableList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings → Layout → Home Layout, Selected Row Position, on the real Modern Home. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class HomeRowPositionTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val titles = listOf("First", "Second", "Third", "Fourth")

    @After fun reset() = HomeSize.set(context, HomeSize())

    private fun settle() = repeat(12) { compose.mainClock.advanceTimeBy(200); Thread.sleep(20); compose.waitForIdle() }
    private fun press(key: Key) { compose.onRoot().performKeyInput { pressKey(key) }; settle() }
    private fun titleTop(title: String) = compose.onAllNodesWithText(title, useUnmergedTree = true)[0].getUnclippedBoundsInRoot().top.value

    private fun row(title: String, index: Int) = HeroCarouselRow("row$index", title, index, StableList(List(6) {
        val hero = HeroPreview("Show $it", null, null, null, yearText = null, imdbText = null, genres = StableList(), poster = null, backdrop = null, imageUrl = null)
        val progress = WatchProgress("$index-$it", "series", "Show $it", null, null, null, "v$it", 1, 2, "Episode", 10, 100, 1)
        ModernCarouselItem("$index-$it", "Show $it", null, null, hero, ModernPayload.ContinueWatching(ContinueWatchingItem.InProgress(progress)))
    }))

    private fun showHome(style: ContinueWatchingCardStyle) {
        val rows = StableList(titles.mapIndexed { index, title -> row(title, index) })
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme { CompositionLocalProvider(LocalContentFocusRequester provides remember { FocusRequester() }) {
                ModernHomeContent(
                    uiState = HomeUiState(isLoading = false, continueWatchingCardStyle = style, posterLabelsEnabled = false),
                    modernPresentation = ModernHomePresentationState(rows = rows),
                    focusState = HomeScreenFocusState(),
                    enrichingItemId = mutableStateOf(null),
                    enrichedPreviews = mutableStateOf(emptyMap()),
                    failedEnrichmentIds = mutableStateOf(emptySet()),
                    onNavigateToDetail = { _, _, _ -> },
                    onContinueWatchingClick = {},
                    onRequestTrailerPreview = { _, _, _, _ -> },
                    onLoadMoreCatalog = { _, _, _ -> },
                    onRemoveContinueWatching = { _, _, _, _ -> },
                    onSaveFocusState = { _, _, _, _, _, _, _, _ -> }
                )
            } }
        }
        settle()
    }

    /** Every step is lower than the one before, and every row, reached with Down, sits there with its picture whole. [names]: what is under it, in dp. */
    private fun checkSteps(style: ContinueWatchingCardStyle, names: Float = 0f) {
        showHome(style)
        val places = HomeSize.ROW_POSITIONS.map { percent ->
            HomeSize.set(context, HomeSize(rowPositionPercent = percent))
            settle()
            val place = titleTop(titles[0])
            titles.forEachIndexed { index, title ->
                if (index > 0) press(Key.DirectionDown)
                assertEquals("$percent%: $title", place, titleTop(title), 8f) // the first row, not scrolled, sits a little higher
                val card = compose.onNode(isFocused(), useUnmergedTree = true).getUnclippedBoundsInRoot()
                assertTrue("$percent%: $title's card is highlighted", card.top.value in place..place + 70f)
                assertTrue("$percent%: $title's picture is whole: $card", card.bottom.value - names <= 540f - 15f)
            }
            repeat(titles.size - 1) { press(Key.DirectionUp) }
            place
        }
        println("$style: rows at $places")
        assertEquals("0% is where it always was", 540f * 0.48f, places.first(), 3f)
        places.zipWithNext { higher, lower -> assertTrue("a step you can see: $places", lower > higher + 10f) }
    }

    @Test fun `wide cards`() = checkSteps(ContinueWatchingCardStyle.CARD)

    @Test fun `posters with their titles`() = checkSteps(ContinueWatchingCardStyle.POSTER, names = 32f)

    @Test
    fun `a row too tall for the usual place stays there`() {
        assertEquals(280.dp, homeRowsHeight(usual = 280.dp, tallestRow = 300.dp, percent = 100))
        assertEquals(240.dp, homeRowsHeight(usual = 280.dp, tallestRow = 200.dp, percent = 50))
        assertEquals(280.dp, homeRowsHeight(usual = 280.dp, tallestRow = 200.dp, percent = 0))
    }
}
