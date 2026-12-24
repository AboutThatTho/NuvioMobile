package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.core.apps.AppTileShape
import com.nuvio.tv.core.apps.rememberAppTileShape
import com.nuvio.tv.core.apps.rememberAppsRowLandscape
import com.nuvio.tv.core.apps.rememberAppsRowSize
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * The height Modern Home's rows get at the bottom of the screen: [usual], less what Settings → Layout → Home Layout,
 * Selected Row Position takes off. The selected row sits at the top of it, so less height is a lower row.
 */
internal fun homeRowsHeight(usual: Dp, tallestRow: Dp, percent: Int): Dp =
    usual - (usual - tallestRow).coerceAtLeast(0.dp) * (percent / 100f)

/**
 * [homeRowsHeight] for the rows on the page. At 100% the tallest row's pictures just fit. Names under them don't count:
 * with room kept for those, posters with names could hardly move. The phone's rows scroll by touch and stay where they are.
 */
@Composable
internal fun rememberHomeRowsHeight(
    usual: Dp,
    rows: List<HeroCarouselRow>,
    /** From the top of the rows to the selected card. */
    titleHeight: Dp,
    portraitCardHeight: Dp,
    landscapeCardHeight: Dp,
    landscapePosters: Boolean,
    watchingCardHeight: Dp
): Dp {
    val percent = HomeSize.remembered().rowPositionPercent
    if (percent == 0 || rememberIsMobileView()) return usual

    // The same tile sizes as ModernHomeRows gives the Apps row.
    val appsLandscape = rememberAppsRowLandscape()
    val appWidth = rememberAppsRowSize().widthDp.dp * if (appsLandscape) 1.24f * 1.34f else 0.84f * 1.08f
    val appHeight = appWidth * if (rememberAppTileShape() == AppTileShape.BANNER && !appsLandscape) 1.5f else 9f / 16f

    val tallestCard = remember(rows, portraitCardHeight, landscapeCardHeight, landscapePosters, watchingCardHeight, appHeight) {
        rows.maxOfOrNull { row ->
            when (val card = row.items.list.firstOrNull()?.payload) {
                is ModernPayload.ContinueWatching -> watchingCardHeight
                is ModernPayload.InstalledApp -> appHeight
                is ModernPayload.CollectionFolder ->
                    if (card.posterShape == PosterShape.LANDSCAPE) landscapeCardHeight else portraitCardHeight
                else -> if (landscapePosters) landscapeCardHeight else portraitCardHeight
            }
        } ?: portraitCardHeight
    }
    return homeRowsHeight(usual, titleHeight + tallestCard + NuvioTheme.spacing.lg, percent)
}
