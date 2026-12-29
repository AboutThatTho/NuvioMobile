package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.core.apps.AppsBackdropMode
import com.nuvio.tv.core.apps.INSTALLED_APPS_CATALOG_KEY
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.ui.util.StableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppsRowHeroAnchorTest {

    @Test
    fun `finds continue watching or catalog row immediately above apps`() {
        val cwRow = fakeRow(MODERN_CONTINUE_WATCHING_ROW_KEY, itemCount = 3)
        val appsRow = fakeRow(INSTALLED_APPS_CATALOG_KEY, itemCount = 5)
        val catalogRow = fakeRow("catalog_movies", itemCount = 10)

        val cwAnchor = findAppsRowHeroAnchor(listOf(cwRow, appsRow, catalogRow))
        assertEquals(AppsRowHeroAnchor(appsRowIndex = 1, anchorRowIndex = 0, anchorRowKey = MODERN_CONTINUE_WATCHING_ROW_KEY), cwAnchor)

        val catalogAnchor = findAppsRowHeroAnchor(listOf(cwRow, catalogRow, appsRow))
        assertEquals(AppsRowHeroAnchor(appsRowIndex = 2, anchorRowIndex = 1, anchorRowKey = "catalog_movies"), catalogAnchor)
    }

    @Test
    fun `returns null when apps is first, above live tv, or preceded by an empty row`() {
        val appsRow = fakeRow(INSTALLED_APPS_CATALOG_KEY, itemCount = 4)
        val liveRow = fakeRow("${HomeLiveRow.KEY_PREFIX}channels", itemCount = 3)
        val emptyCatalog = fakeRow("catalog_empty", itemCount = 0)
        val catalogRow = fakeRow("catalog_movies", itemCount = 3)

        assertNull(findAppsRowHeroAnchor(listOf(appsRow, catalogRow)))
        assertNull(findAppsRowHeroAnchor(listOf(liveRow, appsRow)))
        assertNull(findAppsRowHeroAnchor(listOf(emptyCatalog, appsRow)))
        assertNull(findAppsRowHeroAnchor(listOf(catalogRow)))
    }

    @Test
    fun `resolves hero row and remembered item index from anchor while apps row is active`() {
        val anchor = AppsRowHeroAnchor(appsRowIndex = 1, anchorRowIndex = 0, anchorRowKey = MODERN_CONTINUE_WATCHING_ROW_KEY)
        val focusedByRow = mapOf(MODERN_CONTINUE_WATCHING_ROW_KEY to 2, INSTALLED_APPS_CATALOG_KEY to 4)

        assertEquals(
            MODERN_CONTINUE_WATCHING_ROW_KEY,
            resolveHeroRowKeyForAppsAnchor(INSTALLED_APPS_CATALOG_KEY, anchor, keepHeroEnabled = true)
        )
        assertEquals(
            2,
            resolveHeroItemIndexForAppsAnchor(INSTALLED_APPS_CATALOG_KEY, 4, focusedByRow, anchor, keepHeroEnabled = true)
        )

        // Disabled mode keeps Apps row itself.
        assertEquals(
            INSTALLED_APPS_CATALOG_KEY,
            resolveHeroRowKeyForAppsAnchor(INSTALLED_APPS_CATALOG_KEY, anchor, keepHeroEnabled = false)
        )
        assertEquals(
            4,
            resolveHeroItemIndexForAppsAnchor(INSTALLED_APPS_CATALOG_KEY, 4, focusedByRow, anchor, keepHeroEnabled = false)
        )

        // Other rows are untouched.
        assertEquals(
            "catalog_movies",
            resolveHeroRowKeyForAppsAnchor("catalog_movies", anchor, keepHeroEnabled = true)
        )
        assertEquals(
            3,
            resolveHeroItemIndexForAppsAnchor("catalog_movies", 3, focusedByRow, anchor, keepHeroEnabled = true)
        )
    }

    @Test
    fun `moving down from continue watching to apps locks vertical scroll at zero when both fit`() {
        val anchor = AppsRowHeroAnchor(appsRowIndex = 1, anchorRowIndex = 0, anchorRowKey = MODERN_CONTINUE_WATCHING_ROW_KEY)
        val visible = listOf(
            VerticalRowSpan(index = 0, offset = 0, size = 240),
            VerticalRowSpan(index = 1, offset = 288, size = 180),
            VerticalRowSpan(index = 2, offset = 516, size = 320)
        )
        val heights = mapOf(
            MODERN_CONTINUE_WATCHING_ROW_KEY to 240f,
            INSTALLED_APPS_CATALOG_KEY to 180f
        )

        val distance = calculateModernHomeVerticalScrollDistance(
            offset = 322f, // 288 + 34 title inset
            size = 146f,
            containerSize = 560f,
            topInsetPx = 38f,
            canScrollBackward = false,
            visibleRows = visible,
            anchor = anchor,
            keepHeroEnabled = true,
            activeRowKey = INSTALLED_APPS_CATALOG_KEY,
            rowHeightsPx = heights,
            rowSpacingPx = 48f,
            bottomFocusMarginPx = 16f,
            anchorTopPaddingPx = 4f
        )

        assertEquals(0f, distance, 0.01f)
    }

    @Test
    fun `moving down from apps to next catalog row scrolls normally`() {
        val anchor = AppsRowHeroAnchor(appsRowIndex = 1, anchorRowIndex = 0, anchorRowKey = MODERN_CONTINUE_WATCHING_ROW_KEY)
        val visible = listOf(
            VerticalRowSpan(index = 0, offset = 0, size = 240),
            VerticalRowSpan(index = 1, offset = 288, size = 180),
            VerticalRowSpan(index = 2, offset = 516, size = 320)
        )
        val heights = mapOf(
            MODERN_CONTINUE_WATCHING_ROW_KEY to 240f,
            INSTALLED_APPS_CATALOG_KEY to 180f
        )

        val distance = calculateModernHomeVerticalScrollDistance(
            offset = 550f, // row 2 card
            size = 280f,
            containerSize = 560f,
            topInsetPx = 38f,
            canScrollBackward = false,
            visibleRows = visible,
            anchor = anchor,
            keepHeroEnabled = true,
            activeRowKey = INSTALLED_APPS_CATALOG_KEY, // even if BringIntoView runs before activeRowKey flips
            rowHeightsPx = heights,
            rowSpacingPx = 48f,
            bottomFocusMarginPx = 16f,
            anchorTopPaddingPx = 4f
        )

        assertEquals(550f - 38f, distance, 0.01f)
    }

    @Test
    fun `moving up from catalog below apps scrolls all the way back to anchor row plus apps`() {
        val anchor = AppsRowHeroAnchor(appsRowIndex = 1, anchorRowIndex = 0, anchorRowKey = MODERN_CONTINUE_WATCHING_ROW_KEY)
        val heights = mapOf(
            MODERN_CONTINUE_WATCHING_ROW_KEY to 240f,
            INSTALLED_APPS_CATALOG_KEY to 180f
        )
        // Frame 0: row 2 is at top (offset 0), apps row sits off-screen above at [-228, -48], tile at -194.
        val visibleBeforeScroll = listOf(
            VerticalRowSpan(index = 2, offset = 0, size = 320),
            VerticalRowSpan(index = 3, offset = 368, size = 320)
        )

        val startDistance = calculateModernHomeVerticalScrollDistance(
            offset = -194f,
            size = 146f,
            containerSize = 560f,
            topInsetPx = 38f,
            canScrollBackward = true,
            visibleRows = visibleBeforeScroll,
            anchor = anchor,
            keepHeroEnabled = true,
            activeRowKey = INSTALLED_APPS_CATALOG_KEY,
            rowHeightsPx = heights,
            rowSpacingPx = 48f,
            bottomFocusMarginPx = 16f,
            anchorTopPaddingPx = 4f
        )
        // Scrolling by -516 brings row 0 from -516 to 0 and apps from -228 to +288 (tile at 322).
        assertEquals(-516f, startDistance, 0.01f)

        // Mid-scroll frame: apps row has entered viewport at offset -60, tile at -26.
        val visibleMidScroll = listOf(
            VerticalRowSpan(index = 1, offset = -60, size = 180),
            VerticalRowSpan(index = 2, offset = 168, size = 320)
        )
        val midDistance = calculateModernHomeVerticalScrollDistance(
            offset = -26f,
            size = 146f,
            containerSize = 560f,
            topInsetPx = 38f,
            canScrollBackward = true,
            visibleRows = visibleMidScroll,
            anchor = anchor,
            keepHeroEnabled = true,
            activeRowKey = INSTALLED_APPS_CATALOG_KEY,
            rowHeightsPx = heights,
            rowSpacingPx = 48f,
            bottomFocusMarginPx = 16f,
            anchorTopPaddingPx = 4f
        )
        // Scrolling by -348 brings apps from -60 to +288 (exact same target, zero discontinuity).
        assertEquals(-348f, midDistance, 0.01f)
    }

    @Test
    fun `falls back to standard top scroll when anchor and apps do not fit without clipping`() {
        val anchor = AppsRowHeroAnchor(appsRowIndex = 1, anchorRowIndex = 0, anchorRowKey = "catalog_portrait")
        val visible = listOf(
            VerticalRowSpan(index = 0, offset = 0, size = 360),
            VerticalRowSpan(index = 1, offset = 408, size = 220)
        )
        val heights = mapOf(
            "catalog_portrait" to 360f,
            INSTALLED_APPS_CATALOG_KEY to 220f
        )

        assertFalse(appsRowFitsBelowAnchor(360f, 220f, 48f, 560f, 16f))

        val distance = calculateModernHomeVerticalScrollDistance(
            offset = 442f,
            size = 186f,
            containerSize = 560f,
            topInsetPx = 38f,
            canScrollBackward = false,
            visibleRows = visible,
            anchor = anchor,
            keepHeroEnabled = true,
            activeRowKey = INSTALLED_APPS_CATALOG_KEY,
            rowHeightsPx = heights,
            rowSpacingPx = 48f,
            bottomFocusMarginPx = 16f,
            anchorTopPaddingPx = 4f
        )

        assertEquals(442f - 38f, distance, 0.01f)
    }

    @Test
    fun `anchor below row zero preserves anchor top padding with zero wiggle`() {
        val anchor = AppsRowHeroAnchor(appsRowIndex = 2, anchorRowIndex = 1, anchorRowKey = "catalog_landscape")
        val visible = listOf(
            VerticalRowSpan(index = 1, offset = 4, size = 220),
            VerticalRowSpan(index = 2, offset = 272, size = 180)
        )
        val heights = mapOf(
            "catalog_landscape" to 220f,
            INSTALLED_APPS_CATALOG_KEY to 180f
        )

        val distance = calculateModernHomeVerticalScrollDistance(
            offset = 306f, // 272 + 34
            size = 146f,
            containerSize = 560f,
            topInsetPx = 38f,
            canScrollBackward = true,
            visibleRows = visible,
            anchor = anchor,
            keepHeroEnabled = true,
            activeRowKey = INSTALLED_APPS_CATALOG_KEY,
            rowHeightsPx = heights,
            rowSpacingPx = 48f,
            bottomFocusMarginPx = 16f,
            anchorTopPaddingPx = 4f
        )

        assertEquals(0f, distance, 0.01f)
    }

    @Test
    fun `apps row jump targets anchor row when paired and fits, otherwise apps row`() {
        val anchor = AppsRowHeroAnchor(appsRowIndex = 1, anchorRowIndex = 0, anchorRowKey = MODERN_CONTINUE_WATCHING_ROW_KEY)
        val fittingHeights = mapOf(
            MODERN_CONTINUE_WATCHING_ROW_KEY to 240f,
            INSTALLED_APPS_CATALOG_KEY to 180f
        )
        val overflowingHeights = mapOf(
            MODERN_CONTINUE_WATCHING_ROW_KEY to 380f,
            INSTALLED_APPS_CATALOG_KEY to 220f
        )

        assertEquals(
            0,
            resolveAppsRowJumpScrollIndex(1, anchor, true, fittingHeights, 48f, 560f, 16f, 4f)
        )
        assertEquals(
            1,
            resolveAppsRowJumpScrollIndex(1, anchor, true, overflowingHeights, 48f, 560f, 16f, 4f)
        )
        assertEquals(
            1,
            resolveAppsRowJumpScrollIndex(1, anchor, false, fittingHeights, 48f, 560f, 16f, 4f)
        )
    }

    @Test
    fun `hero backdrop mode key round trips`() {
        assertEquals("hero", AppsBackdropMode.HERO.key)
        assertTrue(AppsBackdropMode.values().any { it == AppsBackdropMode.HERO })
        assertEquals(
            AppsBackdropMode.HERO,
            AppsBackdropMode.values().firstOrNull { it.key == "hero" }
        )
    }

    private fun fakeRow(key: String, itemCount: Int): HeroCarouselRow {
        val items = (0 until itemCount).map { idx ->
            ModernCarouselItem(
                key = "${key}_$idx",
                title = "Item $idx",
                subtitle = null,
                imageUrl = null,
                heroPreview = HeroPreview(
                    title = "Item $idx",
                    logo = null,
                    description = null,
                    contentTypeText = null,
                    yearText = null,
                    imdbText = null,
                    genres = StableList(emptyList()),
                    poster = null,
                    backdrop = null,
                    imageUrl = null
                ),
                payload = ModernPayload.Catalog(
                    focusKey = "${key}_$idx",
                    itemId = "id_$idx",
                    itemType = "movie",
                    addonBaseUrl = "https://example.invalid",
                    trailerTitle = "Item $idx",
                    trailerReleaseInfo = null,
                    trailerApiType = "movie"
                )
            )
        }
        return HeroCarouselRow(
            key = key,
            title = key,
            globalRowIndex = 0,
            items = StableList(items)
        )
    }
}
