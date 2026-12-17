package com.nuvio.tv.thor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.filled.Today
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.tv.material3.Text
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.LocalRootContentInset

/** Nuvio TV Thor's own sections in the sidebar: Daily Dose, Live TV, Sports, Anime, Radio, your Nuvitar and Thor Link. */
object ThorRoutes {
    const val LIVE = "thor_live"
    const val SPORTS = "thor_sports"
    const val AVATAR = "thor_avatar"
    const val ANIME = "thor_anime"
    const val RADIO = "thor_radio"
    const val LINK = "thor_link"
    const val DOSE = "thor_dose"

    val roots = listOf(DOSE, LIVE, SPORTS, ANIME, RADIO, AVATAR, LINK)

    /** Right after Home. */
    fun topItems(): List<DrawerItem> = listOf(
        DrawerItem(route = DOSE, label = "Daily Dose", icon = Icons.Default.Today),
        DrawerItem(route = LIVE, label = "Live TV", icon = Icons.Default.LiveTv),
        DrawerItem(route = SPORTS, label = "Sports", icon = Icons.Default.SportsFootball),
        DrawerItem(route = ANIME, label = "Anime", icon = Icons.Default.AutoAwesome),
        DrawerItem(route = RADIO, label = "Radio", icon = Icons.Default.Radio),
    )

    /** Just before Settings. */
    fun bottomItems(): List<DrawerItem> = listOf(
        DrawerItem(route = AVATAR, label = "Nuvitar", icon = Icons.Default.Face),
        DrawerItem(route = LINK, label = "Thor Link", icon = Icons.Default.Devices),
    )

    fun NavGraphBuilder.thorDestinations(nav: NavHostController) {
        composable(LIVE) { Root { com.nuvio.tv.thor.live.LiveTvScreen(nav) } }
        composable(SPORTS) { Root { com.nuvio.tv.thor.live.SportsScreen(nav) } }
        composable(AVATAR) { Root { com.nuvio.tv.thor.avatar.NuvitarHome(nav) } }
        composable(ANIME) { Root { com.nuvio.tv.thor.media.AnimeScreen(nav) } }
        composable(RADIO) { Root { com.nuvio.tv.thor.media.RadioScreen() } }
        composable(DOSE) { Root { com.nuvio.tv.thor.dose.DoseScreen(nav) } }
        composable(LINK) { Root { com.nuvio.tv.thor.link.ThorLinkScreen() } }
    }

    @Composable
    private fun Root(content: @Composable () -> Unit) {
        Box(Modifier.padding(start = LocalRootContentInset.current)) { content() }
    }

    @Composable
    private fun AvatarHome() = com.nuvio.tv.thor.avatar.AvatarHome()
}
