package com.nuvio.tv.mobile

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.music.MusicArtwork
import com.nuvio.tv.music.MusicLinks
import com.nuvio.tv.music.StoredSong
import com.nuvio.tv.music.searchMusic
import com.nuvio.tv.music.toStored
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.textBoxKeys
import com.nuvio.tv.ui.util.tryRequestFocus
import com.nuvio.tv.youtube.IconAction
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class MusicPart { ADD_SONGS, PLAYLISTS }

/**
 * The song on the TV and its queue: a tap plays a song there, the X takes it off. Its cover and artist open their pages of
 * Music here, Like and Add to Playlist go to the TV's library, and Add Songs searches without leaving. The party is started and run from here too.
 */
@Composable
internal fun ColumnScope.TvMusicPage(tv: PhoneTvState, send: (PhoneSays) -> Unit, onOpenPage: (BrowseItem) -> Unit) {
    val now = tv.now
    var part by remember { mutableStateOf<MusicPart?>(null) }
    when (part) {
        MusicPart.ADD_SONGS -> return TvAddSongsPage(now, send) { part = null }
        MusicPart.PLAYLISTS -> return TvPlaylistsPage(now, send) { part = null }
        null -> Unit
    }
    val open = rememberPageOpener(now, onOpenPage)
    TvPageParts(
        head = {
            Row(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.sm), Arrangement.spacedBy(NuvioTheme.spacing.lg), Alignment.CenterVertically) {
                val album = if (now.song.isEmpty()) Modifier else Modifier.clip(RoundedCornerShape(NuvioTheme.radii.md))
                    .clickable(onClickLabel = stringResource(R.string.music_p2_open_album), role = Role.Button) { open(true) }
                MusicArtwork(now.picture, Modifier.size(112.dp).then(album), name = now.title)
                if (now.title.isEmpty()) TvTitle(stringResource(R.string.music_party_waiting_first), stringResource(R.string.music_party_everyone), Modifier.weight(1f))
                else Column(Modifier.weight(1f)) {
                    TvTitle(now.title, "", large = true)
                    if (now.detail.isNotBlank()) Box(
                        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(NuvioTheme.radii.md))
                            .clickable(enabled = now.song.isNotEmpty(), onClickLabel = stringResource(R.string.music_p2_open_artist), role = Role.Button) { open(false) },
                        Alignment.CenterStart
                    ) { Text(now.detail, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
                if (now.party?.running == false) TapButton(Icons.Default.Groups, stringResource(R.string.music_sidebar_party)) { PhoneTvPages.party = true }
            }
            val liked = now.liked
            if (now.title.isNotEmpty() && liked == null) TvTransport(tv, send)
            else if (now.title.isNotEmpty() && liked != null) TvTransport(
                tv, send,
                start = {
                    IconAction(
                        if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, stringResource(if (liked) R.string.music_menu_unlike else R.string.music_menu_like),
                        { send(PhoneSays.Like(now.song, !liked)) }, on = liked
                    )
                },
                end = { TapButton(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.music_p2_add_to_playlist)) { part = MusicPart.PLAYLISTS } }
            )
            now.party?.takeIf { it.running }?.let { PartyLine(it) { PhoneTvPages.party = true } }
        }
    ) {
        NuvioSectionHeading(stringResource(R.string.playback_section_up_next), Modifier.padding(horizontal = NuvioTheme.spacing.lg), small = true)
        if (now.songs.isEmpty() && now.title.isNotEmpty()) Text(
            stringResource(if (now.party?.running == true) R.string.music_party_nothing_queued else R.string.music_p2_this_is_the_last_track), Modifier.padding(NuvioTheme.spacing.lg), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)) {
            itemsIndexed(now.songs) { at, song ->
                SongLine(
                    song.title, listOfNotNull(song.by?.let { stringResource(R.string.music_party_added_by, it) }, song.artist).joinToString("  •  "), song.picture,
                    onClick = { send(PhoneSays.PickSong(song.id, at, remove = false)) }
                ) { TapButton(Icons.Default.Close, stringResource(R.string.nutube_queue_remove)) { send(PhoneSays.PickSong(song.id, at, remove = true)) } }
            }
        }
        // Looks like the search box it opens.
        Box(Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm).clickable(role = Role.Button) { part = MusicPart.ADD_SONGS }) {
            TvTextBox(empty = true, hint = stringResource(R.string.tv_link_add_songs)) {}
        }
    }
}

/** Finds the page of the song's album (true) or artist (false), and only then leaves the remote for it. */
@Composable
private fun rememberPageOpener(now: TvState, onOpenPage: (BrowseItem) -> Unit): (Boolean) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val failed = stringResource(R.string.music_error_page)
    var finding by remember { mutableStateOf<Job?>(null) }
    return { album ->
        finding?.cancel()
        finding = scope.launch {
            val song = (now.songFacts ?: StoredSong(now.song, now.title, now.detail, now.picture)).toSong()
            val page = MusicLinks.pageOf(context, song, album)
            if (page != null) onOpenPage(page) else Toast.makeText(context, failed, Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun SongLine(title: String, under: String, picture: String?, onClick: () -> Unit, button: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
        .padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.xs, top = NuvioTheme.spacing.xs, bottom = NuvioTheme.spacing.xs),
    Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically
) {
    MusicArtwork(picture, Modifier.size(52.dp), cornerRadius = NuvioTheme.radii.sm, iconSize = 16.dp, name = title)
    TvTitle(title, under, Modifier.weight(1f))
    button()
}

/** The TV's playlists, with a tick at those the song is in: a tap puts it in or takes it out. */
@Composable
private fun ColumnScope.TvPlaylistsPage(now: TvState, send: (PhoneSays) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    Row(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.sm, end = NuvioTheme.spacing.lg), verticalAlignment = Alignment.CenterVertically) {
        TapButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), onClick = onClose)
        TvTitle(stringResource(R.string.music_p2_add_to_playlist), now.title, Modifier.weight(1f), large = true)
    }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)) {
        item { MobileSheetRow(stringResource(R.string.music_action_new_playlist), onClick = { send(PhoneSays.InPlaylist(now.song, "", on = true)) }) { Icon(Icons.Default.Add, null, tint = NuvioTheme.colors.TextSecondary) } }
        items(now.playlists, key = { it.id }) { list ->
            MobileSheetRow(list.name, selected = list.has, onClick = { send(PhoneSays.InPlaylist(now.song, list.id, !list.has)) }) {
                Icon(if (list.has) Icons.Default.Check else Icons.AutoMirrored.Filled.QueueMusic, null, tint = if (list.has) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary)
            }
        }
    }
}

/** Searches songs on this phone and puts them at the end of the TV's queue; the remote stays open. */
@Composable
internal fun ColumnScope.TvAddSongsPage(now: TvState, send: (PhoneSays) -> Unit, find: suspend (Context, String) -> List<Song> = ::findSongs, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    var words by remember { mutableStateOf("") }
    /** Null while they are looked for. */
    var found by remember { mutableStateOf<List<Song>?>(emptyList()) }
    var added by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(words.trim()) {
        val asked = words.trim()
        found = if (asked.isEmpty()) emptyList() else null
        if (asked.isEmpty()) return@LaunchedEffect
        delay(TYPING_MS)
        found = find(context, asked)
    }
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { field.tryRequestFocus(); keyboard?.show() }
    val hint = stringResource(R.string.nav_search)
    Row(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.sm, end = NuvioTheme.spacing.xl), verticalAlignment = Alignment.CenterVertically) {
        TapButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), onClick = onClose)
        BasicTextField(
            words, { words = it }, singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = NuvioTheme.colors.TextPrimary), cursorBrush = SolidColor(NuvioTheme.colors.Secondary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            modifier = Modifier.weight(1f).focusRequester(field).textBoxKeys(),
            decorationBox = { text -> TvTextBox(words.isEmpty(), hint, text) }
        )
    }
    val songs = found
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = NuvioTheme.spacing.sm)) {
        if (songs == null) item { Box(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.lg), Alignment.Center) { LoadingIndicator() } }
        else if (songs.isEmpty() && words.isNotBlank()) item {
            Text(stringResource(R.string.music_p2_no_results), Modifier.padding(NuvioTheme.spacing.lg), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
        }
        items(songs.orEmpty(), key = { it.videoId }) { song ->
            val waits = now.songs.any { it.id == song.videoId }
            val done = !waits && song.videoId in added // Sent, but not in the part of the queue the TV tells about
            val tap = {
                if (waits) { added -= song.videoId; send(PhoneSays.PickSong(song.videoId, 0, remove = true)) }
                else if (!done) { added += song.videoId; send(PhoneSays.QueueSong(song.toStored(), next = false)) }
            }
            SongLine(song.title, song.artist, song.thumbnailUrl, tap) {
                TapButton(
                    if (waits) Icons.Default.Close else if (done) Icons.Default.Check else Icons.Default.Add,
                    stringResource(if (waits) R.string.nutube_queue_remove else if (done) R.string.nutube_queue_added else R.string.nutube_queue_add), onClick = tap
                )
            }
        }
    }
}

private suspend fun findSongs(context: Context, words: String): List<Song> = searchMusic(context, words, SearchFilter.SONGS)
    .mapNotNull { ((it as? SearchResult.Track)?.song ?: (it as? SearchResult.TopTrack)?.song)?.let(PlayOnTv::songForTv) }.distinctBy { it.videoId }

/** Between two letters nothing is asked for yet. */
private const val TYPING_MS = 500L
