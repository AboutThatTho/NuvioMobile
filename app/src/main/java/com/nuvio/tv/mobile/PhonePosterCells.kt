package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val LEAST_GAP = 12.dp

/**
 * An upright phone's grid of posters: as many across as fit at [least] each, never wider than [card] (Home's size). The room
 * left over goes between them ([phonePosterGaps]), so the last one ends at the page's margin as the first starts at it.
 */
internal class PhonePosterCells(private val least: Dp, private val card: Dp) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val gap = LEAST_GAP.roundToPx()
        val count = ((availableSize + gap) / (least.roundToPx() + gap)).coerceAtLeast(1)
        val cell = (availableSize - gap * (count - 1)) / count
        return List(count) { minOf(cell, card.roundToPx()) }
    }

    override fun equals(other: Any?) = other is PhonePosterCells && other.least == least && other.card == card
    override fun hashCode() = 31 * least.hashCode() + card.hashCode()
}

/** The gaps that go with [PhonePosterCells]; [tv] where the page isn't an upright phone's. */
@Composable
internal fun phonePosterGaps(tv: Dp): Arrangement.Horizontal = if (rememberIsMobileView()) Arrangement.SpaceBetween else Arrangement.spacedBy(tv)
