package com.nuvio.tv.youtube

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.livetv.ui.rememberHomeWideCardSize

/** The card's room around its thumbnail and text, which the highlight fills. */
internal val CARD_PADDING = 8.dp

/** Space a row or grid leaves around its cards, so the highlighted one can grow without being clipped. */
internal val FOCUS_ROOM = 8.dp

/** Where the highlighted card sits from the top of the feed: leaves its row title showing above it. */
internal val ROW_TOP_INSET = 56.dp

/** Space between two cards (their padding adds to it). */
internal val CARD_GAP = 4.dp

/** nuTube's cards are a little smaller than Home's wide cards, so two rows of videos fit on the page. */
private const val CARD_SCALE = 0.82f

/** Where a card's thumbnail starts inside its row: row titles and the header line up with it. */
internal val CARD_EDGE = FOCUS_ROOM + CARD_PADDING

/**
 * A nuTube card's width, padding included: its thumbnail is as wide as Home's wide cards (Settings > Layout poster
 * size). A phone fits two across the page, less [pageInsets].
 */
@Composable
internal fun rememberNuTubeCardWidth(pageInsets: Dp): Dp {
    val screenWidth = LocalConfiguration.current.screenWidthDp
    if (screenWidth < 600) return (screenWidth.dp - pageInsets - FOCUS_ROOM * 2 - CARD_GAP) / 2
    return rememberHomeWideCardSize().width * CARD_SCALE + CARD_PADDING * 2
}

/** How many [cardWidth] cards fit across [available]. */
internal fun nuTubeGridColumns(available: Dp, cardWidth: Dp): Int =
    ((available + CARD_GAP) / (cardWidth + CARD_GAP)).toInt().coerceAtLeast(1)

/** [count] columns of exactly [cardWidth], so grid cards match the rows' instead of stretching. */
internal fun nuTubeGridCells(count: Int, cardWidth: Dp): GridCells = object : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val px = cardWidth.roundToPx().coerceAtMost(availableSize)
        return List(count) { px }
    }
}
