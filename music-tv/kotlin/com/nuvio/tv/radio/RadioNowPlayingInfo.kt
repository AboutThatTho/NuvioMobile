package com.nuvio.tv.radio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import com.nuvio.tv.music.musicPanel
import com.nuvio.tv.youtube.focusSoon
import com.nuvio.tv.music.MusicPalette
import com.nuvio.tv.music.MusicType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R

/**
 * Now Playing's Info for a radio station: the station, what's on
 * air, its country, genres, stream quality and website. Laid out like Now Playing's own Info panel.
 */
@Composable
internal fun RadioNowPlayingInfo(song: Song?, modifier: Modifier = Modifier) {
    val onAir by RadioSongLike.onAir.collectAsState()
    val station = stationOf(song)
    val fields = listOf(
        stringResource(R.string.radio_info_station) to (song?.title ?: station?.name),
        stringResource(R.string.radio_info_on_air) to onAir?.takeIf { it.songId == song?.videoId }?.text,
        stringResource(R.string.radio_info_country) to station?.place,
        stringResource(R.string.radio_info_genres) to station?.tags?.take(4)?.joinToString(", "),
        stringResource(R.string.radio_info_quality) to station?.quality,
        stringResource(R.string.radio_info_website) to station?.website
    ).mapNotNull { (label, value) -> value?.takeIf { it.isNotBlank() }?.let { label to it } }
    Column(modifier.fillMaxSize().padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        fields.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                pair.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = label.uppercase(),
                            color = MusicPalette.textMuted,
                            fontSize = MusicType.Tiny,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = value,
                            color = MusicPalette.textSecondary,
                            fontSize = MusicType.Small,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** The station that plays as [song]. Played stations are in Recently Played, so it is always found there (read so it updates). */
@Composable
private fun stationOf(song: Song?): RadioStation? {
    val recents by RadioLibrary.recents.collectAsState()
    val id = song?.videoId?.removePrefix(RadioStation.ID_PREFIX) ?: return null
    return recents.firstOrNull { it.id == id } ?: RadioLibrary.find(id)
}

/** The stream's format and bitrate. Details the station doesn't give are left out, not shown as a dash or "UNKNOWN". */
private val RadioStation.quality: String
    get() = listOfNotNull(
        codec.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) },
        bitrate.takeIf { it > 0 }?.let { "$it kbps" }
    ).joinToString(" \u00b7 ")

private val RadioStation.website: String
    get() = homepage.substringAfter("://").substringBefore('/').removePrefix("www.")

/**
 * What stands beside a station's logo in Now Playing: a card for the song on air with [songButtons], and under it one for
 * the station with [stationButtons], so it is clear which of the two a button is for. An ad has no song buttons.
 */
@Composable
internal fun RadioCards(
    song: Song,
    /** The way into the station's buttons from below, and to Play when an ad takes away the song button that was highlighted. */
    stationFocus: FocusRequester,
    playFocus: FocusRequester,
    songButtons: @Composable () -> Unit,
    stationButtons: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val station = stationOf(song)
    val onAir by RadioSongLike.onAir.collectAsState()
    val text = onAir?.takeIf { it.songId == song.videoId }?.text
    val named = text?.let(RadioSongLike::parse)
    val likeable = named != null && RadioSongLike.isSong(text, song.title)
    var onSong by remember { mutableStateOf(false) }
    val lost = remember(likeable) { !likeable && Snapshot.withoutReadObservation { onSong } }
    LaunchedEffect(lost) { if (lost) focusSoon(playFocus) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        CardOf(stringResource(R.string.radio_info_on_air), Modifier.onFocusChanged { onSong = it.hasFocus }, songButtons.takeIf { likeable }) {
            if (named == null) Line(stringResource(R.string.radio_like_no_song), MusicType.Body, MusicPalette.textSecondary, lines = 2)
            else {
                Line(named.title, MusicType.Title, MusicPalette.text, FontWeight.Bold, lines = 2)
                if (named.artist.isNotBlank()) Line(named.artist, MusicType.Body, MusicPalette.textSecondary)
            }
        }
        CardOf(stringResource(R.string.radio_info_station), Modifier.focusRequester(stationFocus).focusGroup(), stationButtons) {
            val about = listOf(station?.place.orEmpty(), station?.tags.orEmpty().take(3).joinToString(", "))
            val stream = listOf(station?.quality.orEmpty(), station?.website.orEmpty())
            listOf(about, stream).map { facts -> facts.filter { it.isNotBlank() }.joinToString(" \u00b7 ") }.filter { it.isNotBlank() }
                .forEach { Line(it, MusicType.Body, MusicPalette.textSecondary) }
        }
    }
}

/** One of the [RadioCards]: its [label] and lines, with its buttons at the end. */
@Composable
private fun CardOf(label: String, modifier: Modifier, buttons: (@Composable () -> Unit)?, lines: @Composable () -> Unit) = Row(
    // Room for the name under a highlighted button, also without buttons, so an ad doesn't move the cards.
    modifier.fillMaxWidth().heightIn(min = 108.dp).musicPanel().padding(horizontal = 20.dp, vertical = 14.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Line(label.uppercase(), MusicType.Tiny, MusicPalette.textMuted, FontWeight.Bold)
        lines()
    }
    buttons?.invoke()
}

@Composable
private fun Line(text: String, size: TextUnit, color: Color, weight: FontWeight? = null, lines: Int = 1) =
    Text(text, color = color, fontSize = size, fontWeight = weight, maxLines = lines, overflow = TextOverflow.Ellipsis)

/** Now Playing's stand-in for the seek bar on a station: a dot and "Live", as a stream has no length. */
@Composable
internal fun RadioLiveBar() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Spacer(Modifier.size(8.dp).clip(CircleShape).background(MusicPalette.accent))
        Text(
            text = stringResource(R.string.radio_live).uppercase(),
            color = MusicPalette.text,
            fontSize = MusicType.Tiny,
            fontWeight = FontWeight.Bold
        )
    }
}

/** Whether the song on air on [station] is in Liked Songs. */
@Composable
internal fun rememberRadioLiked(station: Song?): Boolean {
    val library = com.nuvio.tv.music.MusicRuntime.open.collectAsState().value?.musicLibrary ?: return false
    val liked by library.liked.collectAsState()
    val onAir by RadioSongLike.onAir.collectAsState()
    return androidx.compose.runtime.remember(station?.videoId, onAir, liked) { radioLiked(station, onAir, liked) }
}

/** Whether the song [onAir] on [station] is one of the [liked]. */
internal fun radioLiked(station: Song?, onAir: RadioSongLike.OnAir?, liked: List<com.nuvio.tv.music.StoredSong>): Boolean =
    onAir?.takeIf { it.songId == station?.videoId }?.let { RadioSongLike.parse(it.text) }
        ?.let { com.nuvio.tv.core.media.NowPlayingLike.findAll(liked, it) }?.isNotEmpty() == true
