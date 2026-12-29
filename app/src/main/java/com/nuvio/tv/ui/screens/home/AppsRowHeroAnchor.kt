package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.lazy.LazyListItemInfo
import com.nuvio.tv.core.apps.INSTALLED_APPS_CATALOG_KEY
import kotlin.math.abs

/**
 * Pairs Modern Home's Apps row with the eligible hero-bearing row immediately above it when
 * [com.nuvio.tv.core.apps.AppsBackdropMode.HERO] is active.
 */
internal data class AppsRowHeroAnchor(
    val appsRowIndex: Int,
    val anchorRowIndex: Int,
    val anchorRowKey: String
)

/** Snapshot of a visible vertical row's index and pixel bounds for pure scroll-distance math. */
internal data class VerticalRowSpan(
    val index: Int,
    val offset: Int,
    val size: Int
)

/** Finds the eligible hero row immediately above the Apps row, or null when none qualifies. */
internal fun findAppsRowHeroAnchor(rows: List<HeroCarouselRow>): AppsRowHeroAnchor? {
    val appsIndex = rows.indexOfFirst { it.key == INSTALLED_APPS_CATALOG_KEY }
    if (appsIndex <= 0) return null
    val prevRow = rows[appsIndex - 1]
    if (!isHomeStartRow(prevRow.key) || prevRow.items.list.isEmpty()) return null
    return AppsRowHeroAnchor(
        appsRowIndex = appsIndex,
        anchorRowIndex = appsIndex - 1,
        anchorRowKey = prevRow.key
    )
}

/** True when both the anchor row and the Apps row fit inside the vertical rows viewport without clipping. */
internal fun appsRowFitsBelowAnchor(
    anchorRowHeightPx: Float,
    appsRowHeightPx: Float,
    rowSpacingPx: Float,
    viewportHeightPx: Float,
    bottomFocusMarginPx: Float,
    anchorTopInsetPx: Float = 0f
): Boolean {
    if (anchorRowHeightPx <= 0f || appsRowHeightPx <= 0f || viewportHeightPx <= 0f) return false
    return anchorTopInsetPx + anchorRowHeightPx + rowSpacingPx + appsRowHeightPx + bottomFocusMarginPx <= viewportHeightPx
}

/** Resolves which row key drives Modern Home's hero when the Apps row keeps the row above's hero. */
internal fun resolveHeroRowKeyForAppsAnchor(
    activeRowKey: String?,
    anchor: AppsRowHeroAnchor?,
    keepHeroEnabled: Boolean
): String? = if (keepHeroEnabled && anchor != null && activeRowKey == INSTALLED_APPS_CATALOG_KEY) {
    anchor.anchorRowKey
} else {
    activeRowKey
}

/** Resolves which item index drives Modern Home's hero when the Apps row keeps the row above's hero. */
internal fun resolveHeroItemIndexForAppsAnchor(
    activeRowKey: String?,
    activeItemIndex: Int,
    focusedItemByRow: Map<String, Int>,
    anchor: AppsRowHeroAnchor?,
    keepHeroEnabled: Boolean
): Int = if (keepHeroEnabled && anchor != null && activeRowKey == INSTALLED_APPS_CATALOG_KEY) {
    focusedItemByRow[anchor.anchorRowKey] ?: 0
} else {
    activeItemIndex
}

/** Returns the row index AppsRowJump should scroll to so the Apps row stays paired beneath its anchor when it fits. */
internal fun resolveAppsRowJumpScrollIndex(
    appsRowIndex: Int,
    anchor: AppsRowHeroAnchor?,
    keepHeroEnabled: Boolean,
    rowHeightsPx: Map<String, Float>,
    rowSpacingPx: Float,
    viewportHeightPx: Float,
    bottomFocusMarginPx: Float,
    anchorTopPaddingPx: Float = 0f
): Int {
    if (!keepHeroEnabled || anchor == null || anchor.appsRowIndex != appsRowIndex) return appsRowIndex
    val anchorHeight = rowHeightsPx[anchor.anchorRowKey] ?: return appsRowIndex
    val appsHeight = rowHeightsPx[INSTALLED_APPS_CATALOG_KEY] ?: return appsRowIndex
    val anchorTopInsetPx = if (anchor.anchorRowIndex == 0) 0f else anchorTopPaddingPx
    return if (
        appsRowFitsBelowAnchor(
            anchorRowHeightPx = anchorHeight,
            appsRowHeightPx = appsHeight,
            rowSpacingPx = rowSpacingPx,
            viewportHeightPx = viewportHeightPx,
            bottomFocusMarginPx = bottomFocusMarginPx,
            anchorTopInsetPx = anchorTopInsetPx
        )
    ) {
        anchor.anchorRowIndex
    } else {
        appsRowIndex
    }
}

/**
 * Computes Modern Home's vertical BringIntoView scroll distance. When [keepHeroEnabled] is active and the focused card
 * belongs to the Apps row, keeps the anchor row at the top of the rows viewport with the Apps row visible below it
 * (both when entering from above and when returning from below), falling back to standard scrolling if both rows
 * cannot fit without clipping.
 */
internal fun calculateModernHomeVerticalScrollDistance(
    offset: Float,
    size: Float,
    containerSize: Float,
    topInsetPx: Float,
    canScrollBackward: Boolean,
    visibleRows: List<VerticalRowSpan>,
    anchor: AppsRowHeroAnchor?,
    keepHeroEnabled: Boolean,
    activeRowKey: String?,
    rowHeightsPx: Map<String, Float>,
    rowSpacingPx: Float,
    bottomFocusMarginPx: Float,
    anchorTopPaddingPx: Float = 0f
): Float {
    val defaultDistance = run {
        if (abs(offset - topInsetPx) < 1f) return@run 0f
        val d = offset - topInsetPx
        if (d < 0f && !canScrollBackward) 0f else d
    }

    if (!keepHeroEnabled || anchor == null) return defaultDistance

    val childMid = offset + size * 0.5f
    val containingRow = visibleRows.firstOrNull { childMid >= it.offset - 1f && childMid <= it.offset + it.size + 1f }

    val appsTileOffsetInRow: Float
    val appsHeightPx: Float
    val anchorHeightPx: Float

    if (containingRow != null) {
        if (containingRow.index != anchor.appsRowIndex) return defaultDistance
        appsHeightPx = containingRow.size.toFloat()
        appsTileOffsetInRow = (offset - containingRow.offset).coerceIn(0f, appsHeightPx)
        anchorHeightPx = visibleRows.firstOrNull { it.index == anchor.anchorRowIndex }?.size?.toFloat()
            ?: rowHeightsPx[anchor.anchorRowKey]
            ?: return defaultDistance
    } else {
        // When moving Up from the row immediately below Apps, Apps sits in the behind-viewport cache window
        // (offset < 0) and is not yet included in visibleRows.
        val firstVisible = visibleRows.firstOrNull()
        val isAppsJustAbove = childMid < 0f && (
            (firstVisible != null && firstVisible.index == anchor.appsRowIndex + 1) ||
                activeRowKey == INSTALLED_APPS_CATALOG_KEY
            )
        if (!isAppsJustAbove) return defaultDistance
        anchorHeightPx = rowHeightsPx[anchor.anchorRowKey] ?: return defaultDistance
        appsHeightPx = rowHeightsPx[INSTALLED_APPS_CATALOG_KEY] ?: return defaultDistance
        appsTileOffsetInRow = if (firstVisible != null && firstVisible.index == anchor.appsRowIndex + 1) {
            val estimatedAppsTop = firstVisible.offset - rowSpacingPx - appsHeightPx
            (offset - estimatedAppsTop).coerceIn(0f, appsHeightPx)
        } else {
            topInsetPx.coerceIn(0f, appsHeightPx)
        }
    }

    val anchorTopInsetPx = if (anchor.anchorRowIndex == 0) 0f else anchorTopPaddingPx
    if (
        !appsRowFitsBelowAnchor(
            anchorRowHeightPx = anchorHeightPx,
            appsRowHeightPx = appsHeightPx,
            rowSpacingPx = rowSpacingPx,
            viewportHeightPx = containerSize,
            bottomFocusMarginPx = bottomFocusMarginPx,
            anchorTopInsetPx = anchorTopInsetPx
        )
    ) {
        return defaultDistance
    }

    val targetTileTopPx = anchorTopInsetPx + anchorHeightPx + rowSpacingPx + appsTileOffsetInRow
    val distance = offset - targetTileTopPx
    if (abs(distance) < 1f) return 0f
    if (distance < 0f && !canScrollBackward) return 0f
    return distance
}

/** Converts Compose LazyColumn visible item bounds to [VerticalRowSpan] snapshots. */
internal fun List<LazyListItemInfo>.toVerticalRowSpans(): List<VerticalRowSpan> =
    map { VerticalRowSpan(index = it.index, offset = it.offset, size = it.size) }
