package com.nuvio.tv.mobile

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDeepLink
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable

/** The room the phone's bottom bar takes, and the pages it shows on. */
class MobileBarRoom(val routes: Set<String>, val height: Dp)

/** Set by [MobileScaffold]; null on a TV and on a sideways phone, which have no bottom bar. */
val LocalMobileBarRoom = compositionLocalOf<MobileBarRoom?> { null }

/**
 * A page of the app (used in place of Navigation's `composable`). On a phone each page leaves its own room for the
 * bottom bar: when the bar gave the room, opening a title made Home taller while it faded out, and its title and
 * button dropped onto the rows.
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
    // One Box either way: with the page in an if and an else, turning the phone (no bar sideways) made it again
    // from nothing, on its first tab. Without the bar it changes nothing about the page's size.
    Box(
        if (room != null) Modifier.fillMaxSize().padding(bottom = room.height) else Modifier,
        propagateMinConstraints = room == null
    ) { page.content(entry) }
}
