@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import com.nuvio.tv.ui.components.scrollArrowRoomDown
import androidx.compose.foundation.lazy.LazyListState
import com.nuvio.tv.ui.components.listEdgeFade
import com.nuvio.tv.ui.components.rowEdgeFade
import com.nuvio.tv.ui.components.scrollArrowRoom
import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon

private const val INDICATOR_FADE_MS = 150
private const val INDICATOR_ALPHA = 0.55f
private val IndicatorIconSize = NuvioTheme.spacing.xxl
private val IndicatorEdgeInset = NuvioTheme.spacing.xxs

/** For the row under [SettingsHorizontalScrollIndicators]: it fades out before its arrows, or at its edges on the phone, which has none. */
@Composable
internal fun Modifier.settingsRowArrowRoom(state: LazyListState): Modifier =
    if (com.nuvio.tv.mobile.rememberIsMobileView()) rowEdgeFade(state)
    else scrollArrowRoom(state, IndicatorIconSize + IndicatorEdgeInset)

/** For the list under [SettingsVerticalScrollIndicators]: it fades out before its arrows, so they never lie on text. A touchscreen has none: held sideways, the list just fades out. */
@Composable
internal fun Modifier.settingsArrowRoom(state: LazyListState): Modifier =
    when {
        com.nuvio.tv.mobile.rememberIsMobileView() -> this // Runs to the end of the screen
        com.nuvio.tv.mobile.rememberIsPhoneDevice() -> listEdgeFade(state)
        else -> scrollArrowRoomDown(state, IndicatorIconSize + IndicatorEdgeInset)
    }

@Composable
internal fun Modifier.settingsArrowRoom(state: ScrollState): Modifier =
    when {
        com.nuvio.tv.mobile.rememberIsMobileView() -> this // Runs to the end of the screen
        com.nuvio.tv.mobile.rememberIsPhoneDevice() -> listEdgeFade(state)
        else -> scrollArrowRoomDown(state, IndicatorIconSize + IndicatorEdgeInset)
    }

/** The arrows and their room in one, for a list that is not in a Box of its own. */
@Composable
internal fun Modifier.settingsScrollArrows(state: LazyListState): Modifier = drawnArrows(state).settingsArrowRoom(state)

@Composable
internal fun Modifier.settingsScrollArrows(state: ScrollState): Modifier = drawnArrows(state).settingsArrowRoom(state)

@Composable
private fun Modifier.drawnArrows(state: ScrollableState): Modifier {
    if (com.nuvio.tv.mobile.rememberIsPhoneDevice()) return this
    val up = rememberVectorPainter(Icons.Default.KeyboardArrowUp)
    val down = rememberVectorPainter(Icons.Default.KeyboardArrowDown)
    val tint = ColorFilter.tint(NuvioTheme.colors.TextSecondary.copy(alpha = INDICATOR_ALPHA))
    return drawWithContent {
        drawContent()
        val icon = Size(IndicatorIconSize.toPx(), IndicatorIconSize.toPx())
        val left = (size.width - icon.width) / 2f
        if (state.canScrollBackward) translate(left, IndicatorEdgeInset.toPx()) { with(up) { draw(icon, colorFilter = tint) } }
        if (state.canScrollForward) translate(left, size.height - icon.height - IndicatorEdgeInset.toPx()) { with(down) { draw(icon, colorFilter = tint) } }
    }
}

@Composable
internal fun BoxScope.SettingsVerticalScrollIndicators(
    state: ScrollableState,
    modifier: Modifier = Modifier,
    suppressBackward: Boolean = false,
    suppressForward: Boolean = false,
    forceBackward: Boolean = false,
    forceForward: Boolean = false
) {
    if (com.nuvio.tv.mobile.rememberIsPhoneDevice()) return // A finger swipes the page, no arrows
    AnimatedVisibility(
        visible = (state.canScrollBackward || forceBackward) && !suppressBackward,
        modifier = modifier
            .align(Alignment.TopCenter)
            .padding(top = IndicatorEdgeInset),
        enter = fadeIn(animationSpec = tween(INDICATOR_FADE_MS)),
        exit = fadeOut(animationSpec = tween(INDICATOR_FADE_MS))
    ) {
        Icon(
            imageVector = Icons.Default.KeyboardArrowUp,
            contentDescription = null,
            tint = NuvioTheme.colors.TextSecondary.copy(alpha = INDICATOR_ALPHA),
            modifier = Modifier.size(IndicatorIconSize)
        )
    }
    AnimatedVisibility(
        visible = (state.canScrollForward || forceForward) && !suppressForward,
        modifier = modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = IndicatorEdgeInset),
        enter = fadeIn(animationSpec = tween(INDICATOR_FADE_MS)),
        exit = fadeOut(animationSpec = tween(INDICATOR_FADE_MS))
    ) {
        Icon(
            imageVector = Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            tint = NuvioTheme.colors.TextSecondary.copy(alpha = INDICATOR_ALPHA),
            modifier = Modifier.size(IndicatorIconSize)
        )
    }
}

@Composable
internal fun BoxScope.SettingsHorizontalScrollIndicators(
    state: ScrollableState,
    modifier: Modifier = Modifier
) {
    if (com.nuvio.tv.mobile.rememberIsMobileView()) return // A finger swipes the rail, no arrows
    AnimatedVisibility(
        visible = state.canScrollBackward,
        modifier = modifier
            .align(Alignment.CenterStart)
            .padding(start = IndicatorEdgeInset),
        enter = fadeIn(animationSpec = tween(INDICATOR_FADE_MS)),
        exit = fadeOut(animationSpec = tween(INDICATOR_FADE_MS))
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = null,
            tint = NuvioTheme.colors.TextSecondary.copy(alpha = INDICATOR_ALPHA),
            modifier = Modifier.size(IndicatorIconSize)
        )
    }
    AnimatedVisibility(
        visible = state.canScrollForward,
        modifier = modifier
            .align(Alignment.CenterEnd)
            .padding(end = IndicatorEdgeInset),
        enter = fadeIn(animationSpec = tween(INDICATOR_FADE_MS)),
        exit = fadeOut(animationSpec = tween(INDICATOR_FADE_MS))
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = NuvioTheme.colors.TextSecondary.copy(alpha = INDICATOR_ALPHA),
            modifier = Modifier.size(IndicatorIconSize)
        )
    }
}
