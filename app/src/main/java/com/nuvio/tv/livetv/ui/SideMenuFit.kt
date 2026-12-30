package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil

/** Settings → Sidebar → Shrink the Menu to Fit (provided around the side menus). */
val LocalSideMenuFit = compositionLocalOf { true }

/** The gap between two pages in the menu: this at least, up to [MAX_PAGE_GAP] when there is room. */
private val PAGE_GAP = 4.dp
private val MAX_PAGE_GAP = 24.dp
/** An entry of the menu and the gap after it. */
private val PINNED_ROW = 46.dp

/**
 * Places the side menu's pages in the middle of the whole menu, [pinned] entries kept at its bottom included, and
 * spreads them out a little when there is room to spare.
 */
fun sideMenuArrangement(pinned: Int): Arrangement.Vertical = object : Arrangement.Vertical {
    override val spacing = PAGE_GAP
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val free = totalSize - sizes.sum()
        val gap = (free / (sizes.size + 1)).coerceIn(PAGE_GAP.roundToPx(), MAX_PAGE_GAP.roundToPx())
        val start = free - gap * (sizes.size - 1)
        // Half of the room around the list, and half of what the pinned entries below take, as far as there is room
        // (a gap is left before them).
        var y = ((start + PINNED_ROW.roundToPx() * pinned) / 2).coerceIn(0, (start - gap).coerceAtLeast(0))
        sizes.forEachIndexed { i, size -> outPositions[i] = y; y += size + gap }
    }
}

/** The size the menu's pages are drawn at, for the entries kept under them (Settings): those stood out at full size. */
class SideMenuSize {
    var scale by mutableFloatStateOf(1f)
        private set
    /** Where across the menu they shrink towards. */
    var originX by mutableFloatStateOf(0.5f)
        private set

    /** Smaller entries below leave the pages more room, so the two settle on a size: a change too small to see is left alone. */
    internal fun drawnAt(new: Float, towards: Float) {
        originX = towards
        if (abs(new - scale) > SAME_SIZE || (new == 1f && scale != 1f)) scale = new
    }
}

private const val SAME_SIZE = 0.01f

/** The entries kept at the menu's bottom, at the size of the pages above them. */
fun Modifier.sizedAsPages(enabled: Boolean, size: SideMenuSize): Modifier =
    if (!enabled) this else layout { measurable, constraints ->
        val p = measurable.measure(constraints)
        val scale = size.scale
        layout(p.width, ceil(p.height * scale).toInt()) {
            p.placeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(size.originX, 0f)
            }
        }
    }

/** Smallest size the menu shrinks to; below this it scrolls as before so items stay readable. */
private const val MIN_MENU_SCALE = 0.65f

/**
 * Side menu: when the pages don't fit in [available] height, draw them all a little smaller
 * (down to [MIN_MENU_SCALE]) instead of scrolling. Used inside the menu's scrolling column, so
 * if even the smallest size doesn't fit it still scrolls. [originX] 0 = left edge, 0.5 = centre.
 */
fun Modifier.shrinkToFit(enabled: Boolean, available: Dp, originX: Float, size: SideMenuSize? = null): Modifier =
    if (!enabled) this else layout { measurable, constraints ->
        val p = measurable.measure(constraints)
        val room = available.roundToPx()
        val scale = if (p.height <= room || p.height == 0) 1f
            else (room.toFloat() / p.height).coerceIn(MIN_MENU_SCALE, 1f)
        size?.drawnAt(scale, originX)
        val h = ceil(p.height * scale).toInt()
        layout(p.width, h) {
            if (scale == 1f) p.place(0, 0)
            else p.placeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(originX, 0f)
            }
        }
    }
