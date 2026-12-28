package com.nuvio.tv.launcher

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.deeplink.AreaLink
import com.nuvio.tv.core.player.WatchQueue
import com.nuvio.tv.core.tvlink.MovedVideo
import com.nuvio.tv.core.tvlink.PARTY
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import com.nuvio.tv.core.tvlink.TvLinkHost
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge
import com.nuvio.tv.music.MusicLaunch
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.navigation.playQueued
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionRow
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/** On a TV: listens for phones on the same Wi-Fi, asks about a new one, and opens what a phone asks to play. */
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
    val asking by TvLinkHost.asking.collectAsStateWithLifecycle()
    asking?.let { TvLinkQuestion(it.name, it.code, onAnswer = TvLinkHost::answer) }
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

/** Asks the person at the TV whether a phone may play here. [code] is on that phone too. */
@Composable
internal fun TvLinkQuestion(phone: String, code: String, onAnswer: (Boolean) -> Unit) {
    val no = remember { FocusRequester() }
    LaunchedEffect(Unit) { no.requestFocusAfterFrames() }
    NuvioDialog(onDismiss = { onAnswer(false) }, title = "") {
        // Not the dialog's own title, which is one line: a phone's name can be long.
        Text(stringResource(R.string.tv_link_ask_title, phone), Modifier.spokenHeading(), style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary)
        Text(stringResource(R.string.tv_link_ask_text), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
        Text(code, style = MaterialTheme.typography.displaySmall, color = NuvioTheme.colors.TextPrimary)
        SettingsDialogActionRow {
            SettingsDialogActionButton(stringResource(R.string.action_cancel), { onAnswer(false) }, modifier = Modifier.focusRequester(no))
            SettingsDialogActionButton(stringResource(R.string.tv_link_allow), { onAnswer(true) }, primary = true)
        }
    }
}
