package com.nuvio.tv.mobile

import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import com.nuvio.tv.livetv.lists.ListChannelSourcePage
import com.nuvio.tv.livetv.ondemand.VodHomeIds
import com.nuvio.tv.youtube.NuTubeHandoff
import com.nuvio.tv.youtube.YouTubeProgress

/** While the phone is connected to a TV ([PhoneTvLink]), what would start playing here plays there instead. */
internal object PlayOnTv {
    private var channelWentAt = 0L
    /** The channel just picked went to the TV, so there is nothing to show full screen here. */
    val hasChannel: Boolean get() = channelWentAt > 0L && SystemClock.elapsedRealtime() - channelWentAt < 3_000L

    /** For a channel about to start: true when the TV plays it. [picked]: someone chose it, not a reconnect or a replay. */
    fun takesChannel(key: String, name: String, picked: Boolean): Boolean {
        val went = picked && PhoneTvLink.play(PlayOnTvRequest(PlayOnTvRequest.Kind.CHANNEL, key, name))
        channelWentAt = if (went) SystemClock.elapsedRealtime() else 0L
        return went
    }

    /** What the pages of sources and the player were opened with, as the TV is asked for it; null for what only this phone has. */
    internal fun requestOf(args: Bundle): PlayOnTvRequest? {
        fun text(name: String) = args.getString(name)?.takeIf { it.isNotBlank() }
        val type = text("contentType") ?: return null
        val id = text("contentId") ?: text("videoId") ?: return null
        if (type == "cloud" || text("downloadMode") == "true" || text("cloudSessionToken") != null) return null
        if (VodHomeIds.uidOf(id) != null) return null // Known only to the provider's own list, which the TV can't look up
        val title = text("title").orEmpty()
        if (YouTubeProgress.isYouTubeId(id)) return PlayOnTvRequest(PlayOnTvRequest.Kind.NUTUBE, id.removePrefix(YouTubeProgress.ID_PREFIX), title)
        return PlayOnTvRequest(
            PlayOnTvRequest.Kind.TITLE, id, name = text("contentName") ?: title, type = type, videoId = text("videoId") ?: id, title = title,
            season = text("season")?.toIntOrNull(), episode = text("episode")?.toIntOrNull(), episodeName = text("episodeName") ?: text("episodeTitle"),
            poster = text("poster"), backdrop = text("backdrop"), logo = text("logo"), year = text("year"), genres = text("genres"),
            runtime = text("runtime")?.toIntOrNull(), language = text("contentLanguage"),
            fromStart = text("startFromBeginning") == "true", chooseSource = text("manualSelection") == "true",
        )
    }
}

/**
 * At the top of the pages of sources and the player: true when the TV plays it instead, and the page closes again before
 * it shows anything. Decided as the page opens, so a video already playing here stays here when a TV is picked.
 */
@Composable
internal fun playsOnTv(nav: NavHostController, entry: NavBackStackEntry): Boolean {
    val went = remember(entry.id) {
        entry.savedStateHandle.get<Boolean>(WENT)?.let { return@remember it }
        val args = entry.arguments
        // A nuTube video growing back out of its small window, and a source being chosen for a channel, stay here.
        val takes = if (args == null || NuTubeHandoff.growing != null || ListChannelSourcePage.choosing) false
        else PlayOnTv.requestOf(args)?.let(PhoneTvLink::play) == true
        takes.also { entry.savedStateHandle[WENT] = it }
    }
    if (went) LaunchedEffect(entry.id) { nav.popBackStack(entry.destination.id, inclusive = true) }
    return went
}

private const val WENT = "went_to_tv"
