package com.nuvio.tv.thor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Today
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.LocalRootContentInset

/**
 * Nuvio Thor's own pages: Daily Dose and Anime. They are side menu pages like Nuvio Launcher's
 * (Settings → Sidebar moves them or takes them off: [com.nuvio.tv.livetv.calendar.SideMenuPages]).
 */
object ThorRoutes {
    const val DOSE = "thor_dose"
    const val ANIME = "thor_anime"

    val roots = listOf(DOSE, ANIME)

    /** The side menu entry for a Thor page id (SideMenuPages.DOSE, ANIME), or null. */
    fun menuItem(page: String, label: String): DrawerItem? = when (page) {
        com.nuvio.tv.livetv.calendar.SideMenuPages.DOSE -> DrawerItem(route = DOSE, label = label, icon = Icons.Default.Today)
        com.nuvio.tv.livetv.calendar.SideMenuPages.ANIME -> DrawerItem(route = ANIME, label = label, icon = Icons.Default.AutoAwesome)
        else -> null
    }

    fun NavGraphBuilder.thorDestinations(nav: NavHostController) {
        composable(DOSE) { Root { com.nuvio.tv.thor.dose.DoseScreen(nav) } }
        composable(ANIME) { Root { com.nuvio.tv.thor.media.AnimeScreen(nav) } }
    }

    @Composable
    private fun Root(content: @Composable () -> Unit) {
        // Nuvio Launcher's theme and page background, clear of the side menu.
        com.nuvio.tv.thor.ui.redesign.ThorPage {
            Box(Modifier.padding(start = LocalRootContentInset.current)) { content() }
        }
    }
}
