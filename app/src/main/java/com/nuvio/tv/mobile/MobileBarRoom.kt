package com.nuvio.tv.mobile

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDeepLink
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable

/**
 * The room the phone's bottom bar takes, and the pages it shows on. Also the status bar's room ([top]), and whether
 * Live TV fills the screen ([fullScreen]: no room for either).
 */
class MobileBarRoom(val routes: Set<String>, val height: Dp, val top: Dp = 0.dp, val fullScreen: Boolean = false)

/** Set by [MobileScaffold]; null on a TV and on a sideways phone, which have no bottom bar. */
val LocalMobileBarRoom = compositionLocalOf<MobileBarRoom?> { null }

/**
 * A page of the app (used in place of Navigation's `composable`). On a phone each page leaves its own room for the
 * bottom bar: when the bar gave the room, opening a title made Home taller while it faded out, and its title and
 * button dropped onto the rows. The status bar's room is left here too, but for [routesBehindStatusBar], so a page's
 * background can be drawn up into it ([behindStatusBar], [pageBackground]), also while pages fade into each other.
 */
internal fun NavGraphBuilder.mobilePage(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    deepLinks: List<NavDeepLink> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = composable(route, arguments, deepLinks) { entry ->
    val page = this
    val bar = LocalMobileBarRoom.current
    val room = bar?.takeIf { route in it.routes }
    // Eased when Live TV fills the screen, so the page doesn't jump.
    val share by animateFloatAsState(if (bar?.fullScreen == true) 0f else 1f, tween(300), label = "statusBarRoom") // theme-check: ok: an animation's debug name, never shown
    val clear = bar != null && route.substringBefore('?').substringBefore('/') !in routesBehindStatusBar
    val top = if (bar != null && clear) bar.top * share else 0.dp
    val topPx = rememberUpdatedState(with(LocalDensity.current) { top.roundToPx() })
    val statusBarRoom = remember { { topPx.value } }
    // One Box either way: with the page in an if and an else, turning the phone (no bar sideways) made it again
    // from nothing, on its first tab. Without the bar it changes nothing about the page's size.
    Box(
        (if (room != null) Modifier.fillMaxSize().padding(top = top, bottom = room.height) else Modifier.padding(top = top))
            // Pages that keep clear by themselves (statusBarsPadding) don't do it twice.
            .then(if (clear && bar?.fullScreen == false) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier),
        propagateMinConstraints = room == null
    ) { CompositionLocalProvider(LocalStatusBarRoom provides statusBarRoom) { page.content(entry) } }
}
