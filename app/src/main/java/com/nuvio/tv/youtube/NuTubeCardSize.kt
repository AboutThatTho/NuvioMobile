package com.nuvio.tv.youtube

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.livetv.ui.HomeCardSizeEntryPoint
import com.nuvio.tv.livetv.ui.homeWideCardSize
import dagger.hilt.android.EntryPointAccessors

/** The card's room around its thumbnail and text, which the highlight fills. */
internal val CARD_PADDING = 6.dp

/** Space a row or grid leaves around its cards, so the highlighted one can grow without being clipped. */
internal val FOCUS_ROOM = 8.dp

/** Where the highlighted card sits from the top of the feed: leaves its row title showing above it. */
internal val ROW_TOP_INSET = 56.dp

/** Space between two cards beside each other: only their padding. */
internal val CARD_GAP = 0.dp

/** Space between two lines of cards in a grid (their padding adds to it). */
internal val CARD_LINE_GAP = 8.dp

/** Where a card's thumbnail starts inside its row: row titles and the header line up with it. */
internal val CARD_EDGE = FOCUS_ROOM + CARD_PADDING

/**
 * A nuTube thumbnail's width: Home's wide card, which follows the poster width (Settings > Layout). nuTube's own Card
 * Size setting replaces the poster width.
 */
@Composable
private fun rememberNuTubeThumbWidth(): Dp {
    val context = LocalContext.current
    val layout = remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, HomeCardSizeEntryPoint::class.java).layoutPreferences()
    }
    val homePoster by layout.posterCardWidthDp.collectAsState(initial = 126)
    val chosen = remember(context) { YouTubeSettings.cardSizeDp(context) }
    return homeWideCardSize(if (chosen > 0) chosen else homePoster).width
}

/**
 * A nuTube card's width, padding included. A phone fits two across the page, less [pageInsets].
 */
@Composable
internal fun rememberNuTubeCardWidth(pageInsets: Dp): Dp {
    val home = rememberNuTubeHomeCardWidth()
    val screenWidth = LocalConfiguration.current.screenWidthDp
    if (screenWidth < 600) return (screenWidth.dp - pageInsets - FOCUS_ROOM * 2 - CARD_GAP) / 2
    return home
}

/** A nuTube card whose thumbnail is as wide as Home's cards, on a phone too: its Library's rows, which scroll sideways. */
@Composable
internal fun rememberNuTubeHomeCardWidth(): Dp = rememberNuTubeThumbWidth() + CARD_PADDING * 2

/** How many [cardWidth] cards fit across [available]. */
internal fun nuTubeGridColumns(available: Dp, cardWidth: Dp): Int =
    ((available + CARD_GAP) / (cardWidth + CARD_GAP)).toInt().coerceAtLeast(1)

/**
 * [count] columns of exactly [cardWidth], so grid cards match the rows' instead of stretching. With [toEdge] the last
 * one takes what is left, so a row across all columns runs to the page's edge: its cards then set their own width.
 */
internal fun nuTubeGridCells(count: Int, cardWidth: Dp, toEdge: Boolean = false): GridCells = object : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val px = cardWidth.roundToPx().coerceAtMost(availableSize)
        val rest = availableSize - (px + spacing) * (count - 1)
        return List(count) { if (toEdge && it == count - 1) rest.coerceAtLeast(px) else px }
    }
}
