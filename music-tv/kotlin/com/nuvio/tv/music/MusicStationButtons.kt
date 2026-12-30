package com.nuvio.tv.music

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.radio.RadioCollectionsMenu
import com.nuvio.tv.radio.RadioLibrary
import com.nuvio.tv.radio.RadioStation
import com.nuvio.tv.radio.prepareRadio

/** Now Playing's buttons for a radio [playing]: its station's Favorite and Collections. [button] draws one: its icon, name and whether it is on. */
@Composable
internal fun MusicStationButtons(
    playing: Song,
    button: @Composable (ImageVector, String, Boolean, () -> Unit) -> Unit = { icon, label, on, onClick -> MusicPlayerButton(icon, label, onClick, active = on) }
) {
    val context = LocalContext.current
    remember(context) { prepareRadio(context) }
    val favorites by RadioLibrary.favorites.collectAsState()
    val recents by RadioLibrary.recents.collectAsState()
    var collecting by remember { mutableStateOf(false) }
    val id = playing.videoId.removePrefix(RadioStation.ID_PREFIX)
    // A station that has played is in Recently Played, with its country and genres.
    val station = remember(id, recents) { RadioLibrary.find(id) ?: RadioStation(id, playing.title, playing.localUri.orEmpty(), playing.thumbnailUrl) }
    val saved = favorites.any { it.id == id }
    button(if (saved) Icons.Default.Star else Icons.Default.StarBorder, stringResource(if (saved) R.string.radio_favorited else R.string.radio_favorite), saved) { RadioLibrary.toggleFavorite(station) }
    button(Icons.Outlined.CreateNewFolder, stringResource(R.string.radio_collections), false) { collecting = true }
    if (collecting) RadioCollectionsMenu(station, onClose = { collecting = false })
}
