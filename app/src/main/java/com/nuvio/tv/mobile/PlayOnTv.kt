package com.nuvio.tv.mobile

import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.music.bitchord.data.model.Song
import com.nuvio.tv.core.tvlink.MovedVideo
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import com.nuvio.tv.livetv.lists.ListChannelSourcePage
import com.nuvio.tv.livetv.ondemand.VodHomeIds
import com.nuvio.tv.music.toStored
import com.nuvio.tv.youtube.NuTubeHandoff
import com.nuvio.tv.youtube.YouTubeProgress

/** While the phone is connected to a TV ([PhoneTvLink]), what would start playing here plays there instead. A video or channel opens the remote here ([PhoneTvPages]). */
internal object PlayOnTv {
    private var channelWentAt = 0L
    /** The channel just picked went to the TV, so there is nothing to show full screen here. */
    val hasChannel: Boolean get() = channelWentAt > 0L && SystemClock.elapsedRealtime() - channelWentAt < 3_000L

    /** For a channel about to start: true when the TV plays it. [picked]: someone chose it, not a reconnect or a replay. */
    fun takesChannel(key: String, name: String, picked: Boolean): Boolean {
        val went = picked && PhoneTvLink.play(PlayOnTvRequest(PlayOnTvRequest.Kind.CHANNEL, key, name))
        channelWentAt = if (went) SystemClock.elapsedRealtime() else 0L
        if (went) PhoneTvPages.open()
        return went
    }

    /** For songs about to start, a radio station's row among them: true when the TV plays them. */
    fun takesSongs(songs: List<Song>, startIndex: Int): Boolean {
        if (!PhoneTvLink.state.value.connected) return false
        return requestOf(songs, startIndex)?.let(PhoneTvLink::play) == true
    }

    /**
     * The [SONGS] around the one picked, as the TV is asked for them; null when the one picked is a file on this phone.
     * A song downloaded here plays from where it came from; the phone's own files are left out.
     */
    internal fun requestOf(songs: List<Song>, startIndex: Int): PlayOnTvRequest? {
        val picked = songs.getOrNull(startIndex)?.takeIf(::canGo) ?: return null
        val from = (startIndex - SONGS_BEFORE).coerceAtLeast(0)
        val near = songs.subList(from, (from + SONGS).coerceAtMost(songs.size))
        return PlayOnTvRequest(
            PlayOnTvRequest.Kind.SONGS, name = picked.title,
            songs = near.mapNotNull(::songForTv).map { it.toStored() },
            startAt = near.take(startIndex - from).count(::canGo),
        )
    }

    /** [song] without what only this phone has of it; null when that is all there is. */
    fun songForTv(song: Song): Song? = song.takeIf(::canGo)?.let { it.copy(localUri = it.localUri?.takeIf(::isOnline), localPath = null) }

    private fun canGo(song: Song) = song.videoId.isNotBlank() && !song.videoId.startsWith("local:")
    private fun isOnline(uri: String) = uri.startsWith("http://") || uri.startsWith("https://")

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
        // A video the TV handed over, a nuTube video growing back out of its small window, and a source being chosen for a channel, stay here.
        val asked = args?.let(PlayOnTv::requestOf)
        val takes = if (asked == null || MovedVideo.isComing(asked) || NuTubeHandoff.growing != null || ListChannelSourcePage.choosing) false
        else PhoneTvLink.play(asked)
        takes.also { entry.savedStateHandle[WENT] = it }
    }
    if (went) LaunchedEffect(entry.id) {
        nav.popBackStack(entry.destination.id, inclusive = true)
        PhoneTvPages.open()
    }
    return went
}

private const val WENT = "went_to_tv"
/** How much of a long list goes over at once. */
private const val SONGS = 500
private const val SONGS_BEFORE = 50
