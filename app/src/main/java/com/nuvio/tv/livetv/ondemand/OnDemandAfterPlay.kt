package com.nuvio.tv.livetv.ondemand

import androidx.navigation.NavController
import com.nuvio.tv.ui.navigation.Screen

/**
 * Leaves the player after a title only your provider knows ([contentId]) was watched to its end: back to the page it was
 * opened from, past its list of sources. It has no title page of Nuvio's; that page could only say no add-on knows it.
 * False for any other title.
 */
internal fun NavController.leaveProviderTitle(contentId: String?): Boolean {
    if (contentId == null || VodHomeIds.uidOf(contentId) == null) return false
    // The player can say more than once that it ended: only the first time is there a player to leave.
    if (currentBackStackEntry?.destination?.route != Screen.Player.route) return true
    val overSources = previousBackStackEntry?.destination?.route == Screen.Stream.route
    if (!overSources || !popBackStack(Screen.Stream.route, inclusive = true)) popBackStack()
    return true
}
