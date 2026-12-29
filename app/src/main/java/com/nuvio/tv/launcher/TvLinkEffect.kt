package com.nuvio.tv.launcher

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import com.nuvio.tv.core.deeplink.AreaLink
import com.nuvio.tv.core.player.WatchQueue
import com.nuvio.tv.core.tvlink.MovedVideo
import com.nuvio.tv.core.tvlink.PARTY
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import com.nuvio.tv.core.tvlink.TvLinkHost
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge
import com.nuvio.tv.music.MusicLaunch
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.navigation.playQueued
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/** On a TV: listens for phones on the same Wi-Fi, and opens what a phone asks to play. */
@Composable
internal fun TvLinkEffect(navController: NavHostController) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var arriving by remember { mutableStateOf<PlayOnTvRequest?>(null) }
    LaunchedEffect(navController) {
        TvLinkHost.start(context)
        TvLinkHost.wanted.filterNotNull().collect { wanted ->
            lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) } // Another app was in front
            TvLinkHost.wanted.compareAndSet(wanted, null)
            if (!wanted.isFresh()) return@collect
            if (wanted.what.movedAtMs >= 0L) { MovedVideo.comes(wanted.what); arriving = wanted.what }
            openAsked(context, navController, wanted.what)
        }
    }
    arriving?.let { TvArrivingVideo(it) { arriving = null } }
}

/** Opens what the other screen asked for or handed over. */
internal suspend fun openAsked(context: android.content.Context, nav: NavHostController, what: PlayOnTvRequest) {
    when (what.kind) {
        PlayOnTvRequest.Kind.CHANNEL -> AreaLinks.open(context, nav, AreaLink.LiveTv("nuvio://livetv/channel/${Uri.encode(what.id)}?name=${Uri.encode(what.name)}"))
        PlayOnTvRequest.Kind.QUEUED -> WatchQueue.take(what.id)?.let { title ->
            AreaLinks.closeVideo(nav)
            nav.popBackStack(Screen.Stream.route, inclusive = true)
            nav.playQueued(title)
        }
        PlayOnTvRequest.Kind.SONGS -> AreaLinks.playSongs(context, nav, what.songs.map { it.toSong() }, what.startAt)
        PlayOnTvRequest.Kind.SEARCH -> {
            val area = AreaLink.Area.entries.firstOrNull { it.name == what.type } ?: AreaLink.Area.MAIN
            // The search page that is open keeps what it was opened for.
            if (area == AreaLink.Area.MAIN && nav.currentDestination?.route == Screen.Search.route) LiveTvSearchBridge.pending.value = what.name
            else AreaLinks.open(context, nav, AreaLink.Search(area, what.name))
        }
        PlayOnTvRequest.Kind.PAGE -> {
            AreaLinks.openPage(nav, what.id)
            if (what.type == PARTY && nav.currentDestination?.route == Screen.Music.route) MusicLaunch.party.value = true
        }
        PlayOnTvRequest.Kind.NUTUBE -> AreaLinks.open(context, nav, AreaLink.NuTubeVideo(what.id))
        PlayOnTvRequest.Kind.TITLE -> {
            AreaLinks.closeVideo(nav)
            // The page of sources left open by the last thing asked for doesn't stay under this one.
            nav.popBackStack(Screen.Stream.route, inclusive = true)
            nav.navigate(
                Screen.Stream.createRoute(
                    videoId = what.videoId.ifEmpty { what.id }, contentType = what.type, title = what.title.ifEmpty { what.name },
                    poster = what.poster, backdrop = what.backdrop, logo = what.logo, season = what.season, episode = what.episode, episodeName = what.episodeName,
                    genres = what.genres, year = what.year, contentId = what.id, contentName = what.name, runtime = what.runtime, contentLanguage = what.language,
                    manualSelection = what.chooseSource, startFromBeginning = what.fromStart
                )
            )
        }
    }
}
