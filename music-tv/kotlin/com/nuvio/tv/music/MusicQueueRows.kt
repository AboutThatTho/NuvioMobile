package com.nuvio.tv.music

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.mobile.PhoneTvLink
import com.nuvio.tv.mobile.PlayOnTv
import com.nuvio.tv.radio.RadioStation
import com.nuvio.tv.youtube.NuTubeSheetRow

/**
 * Play Next and Add to Queue in a song's menu, or Move Up, Move Down and Remove from Queue while it waits there. With nothing on, Add to Queue
 * starts the queue with it. Neither shows during radio, which never ends, nor over a video or channel on a connected TV.
 * On a phone connected to a TV the queue is the TV's.
 */
@Composable
internal fun MusicQueueRows(song: Song, onDone: () -> Unit) {
    val context = LocalContext.current
    val here by MusicPlayer.state.collectAsState()
    val tv by PhoneTvLink.state.collectAsState()
    val on = if (tv.connected) tv.now.song else here.song?.takeUnless(RadioStation::isRadio)?.videoId.orEmpty()
    val sent = if (tv.connected) PlayOnTv.songForTv(song) else song
    val nothingOn = if (tv.connected) tv.now.kind == TvState.Kind.NOTHING else here.song == null
    if ((on.isEmpty() && !nothingOn) || on == song.videoId || RadioStation.isRadio(song) || sent == null) return
    val added = stringResource(R.string.nutube_queue_added)
    fun put(next: Boolean) {
        if (!PhoneTvLink.send(PhoneSays.QueueSong(sent.toStored(), next))) InAppMusic.queueFromMenu(context, song, next)
        Toast.makeText(context, added, Toast.LENGTH_SHORT).show()
        onDone()
    }
    // These stay open, to move it several places.
    val at = if (tv.connected) -1 else here.queue.withIndex().indexOfFirst { (index, queued) -> index > here.index && queued.videoId == song.videoId }
    if (at > here.index + 1) NuTubeSheetRow(stringResource(R.string.cd_move_up), onClick = { MusicPlayer.moveUpcoming(at, -1) })
    if (at in here.index + 1 until here.queue.lastIndex) NuTubeSheetRow(stringResource(R.string.cd_move_down), onClick = { MusicPlayer.moveUpcoming(at, 1) })
    val waits = if (tv.connected) tv.now.songs.any { it.id == song.videoId } else here.upNext.any { it.videoId == song.videoId }
    if (!nothingOn) NuTubeSheetRow(stringResource(R.string.nutube_queue_next), onClick = { put(next = true) })
    if (waits) NuTubeSheetRow(stringResource(R.string.nutube_queue_remove), onClick = {
        if (!PhoneTvLink.send(PhoneSays.PickSong(song.videoId, 0, remove = true))) MusicPlayer.removeUpcoming(song.videoId)
        onDone()
    }) else NuTubeSheetRow(stringResource(R.string.nutube_queue_add), onClick = { put(next = false) })
}
