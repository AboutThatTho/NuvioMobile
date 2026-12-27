package com.nuvio.tv.livetv.player

import android.content.Context
import android.net.ConnectivityManager
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import com.nuvio.tv.R
import com.nuvio.tv.core.player.SourceHealth
import com.nuvio.tv.core.util.KnownText
import com.nuvio.tv.livetv.lists.ListChannelTimeline
import com.nuvio.tv.livetv.lists.ListChannels
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvLoadReport
import com.nuvio.tv.livetv.record.LiveTvNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Links tried for one programme before the channel says it can't play it. */
private const val MAX_LINKS = 6
private const val READY_WAIT_MS = 20_000L
private const val SETTLE_MS = 400L
private const val AGAIN_AFTER_MS = 1_000L
private const val NETWORK_LOOK_MS = 2_000L

/** What the player remembers of the programme on a list channel (a channel made from the viewer's lists). */
internal class ListChannelWatch {
    /** Where the link about to open starts; null: where the schedule has got to. */
    @Volatile var startAt: Long? = null
    /** A link that stopped once and was opened again: the next time, another one takes over. */
    var openedAgain: String? = null
    var switches = 0
    var searchedAgain = false
}

/**
 * Plays what is on now on a list channel (made from the viewer's lists): its link is resolved to a
 * stream through their addons and debrid service, joined part-way through the programme, and when
 * the programme ends the channel carries on with the next one ([listChannelEnded]).
 */
internal fun LiveTvPlaybackController.playListChannel(channel: LiveChannel) = tuneListChannel(channel, settle = true)

private fun LiveTvPlaybackController.tuneListChannel(channel: LiveChannel, settle: Boolean, afresh: Boolean = true) {
    listJob?.cancel()
    listChannelUrl = channel.url
    if (afresh) listWatch = ListChannelWatch()
    listJob = scope.launch {
        // Moving over channels in the guide plays each one for a moment: wait until one is settled on.
        if (settle) delay(SETTLE_MS)
        val playable = try {
            ListChannels.resolve(channel)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            val reason = text(R.string.live_tv_list_unavailable_reason, KnownText.of(context, ListChannels.lastFailure.orEmpty()))
            LiveTvNotice.show(reason)
            if (!afresh) _state.value = _state.value.copy(error = reason, isBuffering = false)
            return@launch
        }
        if (listChannelUrl != channel.url) return@launch
        if (playable.url.startsWith("torrent://")) {
            LiveTvNotice.show(text(R.string.iptv_player_notice_torrent_only))
            return@launch
        }
        openListLink(channel, playable, startAt = null)
    }
}

/** Opens [playable] for the programme on [channel] at [startAt], or where the schedule has got to. */
private suspend fun LiveTvPlaybackController.openListLink(channel: LiveChannel, playable: LiveChannel, startAt: Long?) {
    val watch = listWatch
    watch.startAt = startAt
    play(channel.copy(headers = playable.headers), overrideUrl = playable.url)
    ListChannels.setWatching(channel.url)
    val p = _player ?: return
    var waited = 0L
    while (waited < READY_WAIT_MS && p.playbackState != Player.STATE_READY && listChannelUrl == channel.url) { delay(150); waited += 150 }
    if (listChannelUrl != channel.url || p.playbackState != Player.STATE_READY) return
    watch.startAt = null
    val duration = p.duration.takeIf { it != C.TIME_UNSET && it > 0 }
    if (duration != null) {
        if (ListChannelTimeline.isStandIn(duration, ListChannels.openedSlot(channel.url))) {
            switchListLink("a short clip came instead of the programme", dead = true)
            return
        }
        ListChannels.reconcileDuration(channel.url, duration)
    }
    ListChannels.linkStarted(channel.url)
}

/**
 * Switches the list channel being watched to another source for the same programme, keeping
 * the position: [playable] is from [ListChannels.resolveSource].
 */
fun LiveTvPlaybackController.playListSource(channel: LiveChannel, playable: LiveChannel) {
    val at = _player?.currentPosition ?: 0L
    listJob?.cancel()
    listChannelUrl = channel.url
    listWatch = ListChannelWatch()
    ListChannels.sourceChosen(channel.url, playable.url, playable.headers)
    listJob = scope.launch { openListLink(channel, playable, at) }
}

/** The list channel's programme ended: on to the next one. */
internal fun LiveTvPlaybackController.listChannelEnded() {
    val url = listChannelUrl ?: return
    val channel = currentChannel ?: return
    if (ListChannelTimeline.isStandIn(_player?.duration ?: 0L, ListChannels.openedSlot(url)) &&
        switchListLink("a short clip came instead of the programme", dead = true)
    ) return
    ListChannels.finishOpenedNow(url)
    tuneListChannel(channel, settle = false)
}

internal fun LiveTvPlaybackController.stopListChannel() {
    listJob?.cancel()
    listChannelUrl?.let { ListChannels.stopWatching(it) }
    listChannelUrl = null
}

/**
 * The link a list channel plays from failed: another one goes on from the same place. One that had been playing is
 * opened once more first, as a dropped connection is no reason to leave it, and without internet it waits for that to
 * come back. False when no list channel is playing.
 */
internal fun LiveTvPlaybackController.switchListLink(reason: String, dead: Boolean = false): Boolean {
    val channel = currentChannel?.takeIf { it.url == listChannelUrl && _state.value.catchupTitle == null } ?: return false
    val p = _player ?: return false
    val url = currentUrl ?: return false
    val watch = listWatch
    val at = listPosition(p)
    val played = _state.value.hasRenderedVideoFrame
    p.stop()
    reconnectJob?.cancel()
    listJob?.cancel()
    _state.value = _state.value.copy(error = null, isBuffering = true)
    listJob = scope.launch {
        while (!hasInternet()) delay(NETWORK_LOOK_MS)
        if (played && !dead && watch.openedAgain != url) {
            watch.openedAgain = url
            delay(AGAIN_AFTER_MS)
            openListLink(channel, channel.copy(url = url), at)
            return@launch
        }
        val next = if (++watch.switches < MAX_LINKS) ListChannels.nextLink(channel, dead) else null
        LiveTvLoadReport.add("Channel ${channel.name}: $reason; " + if (next != null) "trying another source" else "no other source left")
        when {
            next != null -> openListLink(channel, next, at)
            // Links run out after some hours: one new search before giving up.
            !watch.searchedAgain && watch.switches < MAX_LINKS -> {
                watch.searchedAgain = true
                ListChannels.forgetLinks(channel.url)
                tuneListChannel(channel, settle = false, afresh = false)
            }
            else -> _state.value = _state.value.copy(error = text(R.string.iptv_pl_no_sources), isBuffering = false)
        }
    }
    return true
}

/** Try Again on a list channel: every source gets another chance. False when no list channel is playing. */
internal fun LiveTvPlaybackController.retryListChannel(): Boolean {
    val channel = currentChannel?.takeIf { it.url == listChannelUrl && _state.value.catchupTitle == null } ?: return false
    currentUrl = null
    ListChannels.forgetLinks(channel.url)
    tuneListChannel(channel, settle = false)
    return true
}

/** The server's answer says the video isn't there. */
internal fun isDeadLink(error: PlaybackException?): Boolean =
    generateSequence(error as Throwable?) { it.cause }.take(8).any { it is HttpDataSource.InvalidResponseCodeException && SourceHealth.isDeadAnswer(it.responseCode) }

/** Opens [source]; a list channel's starts part-way, where its programme has got to. */
internal fun LiveTvPlaybackController.openSource(p: ExoPlayer, source: MediaSource) {
    val url = listChannelUrl
    if (url == null || currentChannel?.url != url || _state.value.catchupTitle != null) p.setMediaSource(source)
    else p.setMediaSource(source, listWatch.startAt ?: ListChannels.startOffsetMs(url))
}

/** Opens [source] in place of the one that just failed; a list channel's goes on from the same place. */
internal fun LiveTvPlaybackController.reopenSource(p: ExoPlayer, source: MediaSource) {
    if (listChannelUrl == null || currentChannel?.url != listChannelUrl || _state.value.catchupTitle != null) p.setMediaSource(source)
    else p.setMediaSource(source, listPosition(p))
}

/** Where the programme is; before the player has opened anything, where it was going to start. */
private fun LiveTvPlaybackController.listPosition(p: ExoPlayer): Long =
    p.currentPosition.takeIf { it > 0L } ?: listWatch.startAt ?: ListChannels.startOffsetMs(listChannelUrl.orEmpty())

private fun LiveTvPlaybackController.hasInternet(): Boolean =
    (context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.activeNetwork != null
