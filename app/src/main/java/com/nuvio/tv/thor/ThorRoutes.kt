package com.nuvio.tv.thor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.SportsFootball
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

/** Nuvio TV Thor's own sections in the sidebar: Live TV, Sports and your avatar. */
object ThorRoutes {
    const val LIVE = "thor_live"
    const val SPORTS = "thor_sports"
    const val AVATAR = "thor_avatar"

    val roots = listOf(LIVE, SPORTS, AVATAR)

    /** Right after Home. */
    fun topItems(): List<DrawerItem> = listOf(
        DrawerItem(route = LIVE, label = "Live TV", icon = Icons.Default.LiveTv),
        DrawerItem(route = SPORTS, label = "Sports", icon = Icons.Default.SportsFootball),
    )

    /** Just before Settings. */
    fun bottomItems(): List<DrawerItem> = listOf(DrawerItem(route = AVATAR, label = "Avatar", icon = Icons.Default.Face))

    fun NavGraphBuilder.thorDestinations(nav: NavHostController) {
        composable(LIVE) { Root { com.nuvio.tv.thor.live.LiveTvScreen(nav) } }
        composable(SPORTS) { Root { com.nuvio.tv.thor.live.SportsScreen(nav) } }
        composable(AVATAR) { Root { AvatarHome() } }
    }

    @Composable
    private fun Root(content: @Composable () -> Unit) {
        Box(Modifier.padding(start = LocalRootContentInset.current)) { content() }
    }

    @Composable
    private fun AvatarHome() {
        Column(Modifier.fillMaxSize().background(Color(0xFF0E1014)).padding(start = 32.dp, end = 32.dp, top = 24.dp)) {
            Text("Avatar", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            com.nuvio.tv.thor.avatar.AvatarProfileContent(null)
        }
    }
}
