package com.nuvio.tv.mobile

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A phone or tablet held sideways always has the floating pill to tap for the side menu, whatever the menu's settings:
 * a swipe from the edge is Android's Back there, and the older menu closes as soon as the highlight, which touch never
 * gives it, is gone. Upright there is the bottom bar.
 */
@Composable
internal fun rememberMenuPillAlways(): Boolean = rememberIsPhoneDevice() && !rememberUprightLayout()

/** The side menu to draw, from the settings [modern] and [collapsed] (hidden until opened), in that order. */
@Composable
internal fun menuLook(modern: Boolean, collapsed: Boolean): Pair<Boolean, Boolean> =
    if (rememberMenuPillAlways()) true to false else modern to collapsed

/** Sideways: the app keeps clear of Android's taskbar and navigation buttons, which took the taps on what was under them. */
@Composable
internal fun besideSystemButtons(): Modifier =
    if (rememberMenuPillAlways()) Modifier.windowInsetsPadding(systemButtons()) else Modifier

/** How much of the screen's height [besideSystemButtons] leaves out. */
@Composable
internal fun systemButtonsHeight(): Dp =
    if (rememberMenuPillAlways()) systemButtons().asPaddingValues().calculateBottomPadding() else 0.dp

/** Empty with gesture navigation: its thin bar lets taps through. */
@Composable
private fun systemButtons(): WindowInsets = WindowInsets.tappableElement.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
