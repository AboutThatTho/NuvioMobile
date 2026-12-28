package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlin.math.floor

/*
 * A phone held sideways has the TV's pages at three quarters of a TV's height. What gives way there: Home's top bar and
 * hero. Also the Apps page, which fills a phone's width.
 */

/** A phone (not a tablet, which has a TV's room) held sideways. */
@Composable
internal fun rememberSidewaysPhone(): Boolean = rememberIsCompact() && !rememberIsMobileView()

private const val BAR_SCALE = .88f
/** The top bar's buttons end here, so the title's logo starts under it. */
private val BAR_BOTTOM = 60.dp

/** Home's top bar a little smaller on a phone held sideways: with a score in it, it reached over the title. */
@Composable
internal fun SidewaysPhoneScale(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val own = if (rememberSidewaysPhone()) Density(density.density * BAR_SCALE, density.fontScale) else density
    CompositionLocalProvider(LocalDensity provides own, touchSizeAt(own), content = content)
}

/** The top bar's middle is level with the menu's pill, on a tablet held sideways too. */
@Composable
internal fun homeTopBarTop(tv: Dp): Dp = when {
    rememberSidewaysPhone() -> 25.dp
    rememberIsPhoneDevice() && !rememberIsMobileView() -> 20.dp
    else -> tv
}

/** The bar ends where it did, so the smaller one is no closer to the edge. */
@Composable
internal fun homeTopBarEnd(tv: Dp): Dp = if (rememberSidewaysPhone()) tv / BAR_SCALE else tv

/** Under the full-screen hero's buttons, above the first row. */
@Composable
internal fun heroTextBottom(tv: Dp): Dp = if (rememberSidewaysPhone()) NuvioTheme.spacing.lg else tv

/** The hero's logo: what is left between the top bar and the lines under it. [rowPx]: what the first row takes of [screen]'s height. */
@Composable
internal fun heroLogoHeight(tv: Dp, screen: Dp, rowPx: Density.() -> Float): Dp {
    if (!rememberSidewaysPhone()) return tv
    val row = with(LocalDensity.current) { rowPx().toDp() }
    return sidewaysLogoHeight(screen, row, tv)
}

/** The facts, the buttons and the gaps round them, under the logo. */
private val HERO_LINES = 92.dp
private val LOGO_LEAST = 32.dp

internal fun sidewaysLogoHeight(screen: Dp, row: Dp, most: Dp): Dp = (screen - row - BAR_BOTTOM - HERO_LINES).coerceIn(LOGO_LEAST, most)

// The Apps page.

/** Sideways the apps start beside the menu's pill, not under it. */
@Composable
internal fun appsPageEdges(tv: PaddingValues): PaddingValues = when {
    rememberSidewaysPhone() -> PaddingValues(start = 64.dp, end = NuvioTheme.spacing.lg)
    rememberIsCompact() -> PaddingValues(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.lg)
    else -> tv
}

@Composable
internal fun appsPageTop(tv: Dp): Dp = if (rememberIsCompact()) NuvioTheme.spacing.lg else tv

@Composable
internal fun appsLineGap(tv: Dp): Dp = if (rememberIsCompact()) NuvioTheme.spacing.md else tv

/** A pill at least this wide shows most names whole, on two lines if need be. */
private val PILL_LEAST = 164.dp

@Composable
internal fun appPillWidth(available: Dp, longestName: Dp, gap: Dp): Dp =
    if (rememberIsCompact()) filledPillWidth(available, longestName, gap) else longestName

/** As many pills to a line as fit, together as wide as the line. */
internal fun filledPillWidth(available: Dp, longestName: Dp, gap: Dp): Dp = filledWidth(available, min(PILL_LEAST, longestName), gap)

/** The other tile shapes, a little wider so that a line of them leaves no strip empty. One to a line keeps its size. */
@Composable
internal fun appTileWidth(available: Dp, tile: Dp, gap: Dp): Dp =
    if (rememberIsCompact() && tile * 2 + gap <= available) filledWidth(available, tile, gap) else tile

/** As many as fit of [least] wide, sharing out what is left. */
private fun filledWidth(available: Dp, least: Dp, gap: Dp): Dp {
    val columns = floor((available + gap) / (least + gap)).toInt().coerceAtLeast(1)
    return floor(((available - gap * (columns - 1)) / columns).value).dp
}
