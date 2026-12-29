package com.nuvio.tv.launcher

import android.content.Context
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavHostController
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.core.deeplink.AreaLink
import com.nuvio.tv.core.deeplink.AreaLink.Area
import com.nuvio.tv.livetv.home.LiveTvLauncherRows
import com.nuvio.tv.livetv.ui.LiveTvFullscreen
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge
import com.nuvio.tv.music.MusicLaunch
import com.nuvio.tv.music.MusicLinks
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.youtube.NuTubeLinks

/** Opens the links to Music, Live TV, nuTube and search ([AreaLink]). */
internal object AreaLinks {
    private val players = setOf(
        Screen.Player.route, Screen.LiveTvPlayer.route, Screen.LiveTvMultiview.route, Screen.SportsMultiview.route
    )

    /** The pages a phone can open on the TV as it connects. Not Home: that says nothing about what is wanted. */
    private val pages = setOf(
        Screen.YouTube.route, Screen.Music.route, Screen.LiveTv.route, Screen.Sports.route, Screen.Search.route, Screen.Library.route, Screen.Calendar.route, Screen.Discover.route
    )

    /** Opens the menu's page [route], unless it is open or a video fills the screen. */
    fun openPage(nav: NavHostController, route: String) {
        val now = nav.currentDestination?.route
        if (route !in pages || now == route || now in players || LiveTvFullscreen.active.value) return
        if (route == Screen.Search.route) LiveTvSearchBridge.origin.value = LiveTvSearchBridge.HOME
        openMenuPageOnly(nav, route)
    }

    /** The menu's page as it was left, without a video that was left open on it (Home pressed while it played). */
    private fun openMenuPageOnly(nav: NavHostController, route: String) {
        nav.openMenuPage(route)
        closeVideo(nav)
    }

    suspend fun open(context: Context, nav: NavHostController, link: AreaLink) {
        if (link is AreaLink.LiveTv) {
            closeVideo(nav)
            LiveTvLauncherRows.open(context, nav, link.url)
            return
        }
        closePlayers(nav)
        when (link) {
            is AreaLink.Search -> search(nav, link)
            is AreaLink.NuTubeVideo -> nuTube(nav, NuTubeLinks.Link.Video(link.id))
            is AreaLink.NuTubePlaylist -> nuTube(nav, NuTubeLinks.Link.Playlist(link.id, play = true))
            is AreaLink.NuTubeChannel -> nuTube(nav, NuTubeLinks.Link.Channel(link.id))
            is AreaLink.MusicPlaylist, is AreaLink.MusicSong, is AreaLink.MusicPlay -> music(context, nav, link)
            is AreaLink.LiveTv -> Unit
        }
    }

    /** Closed, not kept underneath: a page opened again later must not come back with the old video. */
    private fun closePlayers(nav: NavHostController) {
        while (nav.currentDestination?.route in players && nav.popBackStack()) Unit
    }

    /** Closes an open film or nuTube video, which would play on unseen under the page a link opens. */
    fun closeVideo(nav: NavHostController) {
        while (nav.currentDestination?.route == Screen.Player.route && nav.popBackStack()) Unit
    }

    private fun search(nav: NavHostController, link: AreaLink.Search) {
        when (link.area) {
            Area.MUSIC -> {
                MusicLaunch.search.value = link.query
                openMenuPageOnly(nav, Screen.Music.route)
            }
            Area.NUTUBE -> nuTube(nav, NuTubeLinks.Link.Search(link.query))
            Area.MAIN, Area.LIVE_TV -> {
                LiveTvSearchBridge.origin.value =
                    if (link.area == Area.LIVE_TV) LiveTvSearchBridge.LIVE_TV else LiveTvSearchBridge.HOME
                LiveTvSearchBridge.pending.value = link.query
                nav.navigate(Screen.Search.route) { launchSingleTop = true }
            }
        }
    }

    private fun nuTube(nav: NavHostController, link: NuTubeLinks.Link) {
        NuTubeLinks.pending.value = link
        openMenuPageOnly(nav, Screen.YouTube.route)
    }

    /** Plays [songs] in Music, with Now Playing on screen. */
    @OptIn(UnstableApi::class)
    suspend fun playSongs(context: Context, nav: NavHostController, songs: List<Song>, start: Int) {
        closePlayers(nav)
        openMenuPageOnly(nav, Screen.Music.route)
        if (MusicLinks.playSongs(context, songs, start)) MusicLaunch.openNowPlaying()
    }

    @OptIn(UnstableApi::class)
    private suspend fun music(context: Context, nav: NavHostController, link: AreaLink) {
        openMenuPageOnly(nav, Screen.Music.route)
        val (words, playing) = when (link) {
            is AreaLink.MusicPlaylist -> link.id to MusicLinks.playPlaylist(context, link.id)
            is AreaLink.MusicSong -> link.id to MusicLinks.playSong(context, link.id)
            is AreaLink.MusicPlay -> link.words to MusicLinks.playWords(context, link.words)
            else -> return
        }
        if (playing) {
            MusicLaunch.openNowPlaying()
        } else {
            val text = context.withAppLocale()
            Toast.makeText(
                context,
                if (words.isEmpty()) text.getString(R.string.link_music_nothing) else text.getString(R.string.link_music_not_found, words),
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
