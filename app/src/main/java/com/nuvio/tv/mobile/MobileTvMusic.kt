package com.nuvio.tv.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.music.MusicArtwork
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.theme.NuvioTheme

/** The song on the TV and its queue: a tap plays a song there, the X takes it off, and Add Songs opens Music here while the TV plays on. */
@Composable
internal fun ColumnScope.TvMusicPage(tv: PhoneTvState, send: (PhoneSays) -> Unit, onOpenMusic: () -> Unit) {
    val now = tv.now
    TvPageParts(
        head = {
            Row(Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg), Arrangement.spacedBy(NuvioTheme.spacing.lg), Alignment.CenterVertically) {
                MusicArtwork(now.picture, Modifier.size(88.dp), name = now.title)
                TvTitle(now.title, now.detail, Modifier.weight(1f))
            }
            TvTransport(tv, send)
        }
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg), Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically) {
            NuvioSectionHeading(stringResource(R.string.playback_section_up_next), Modifier.weight(1f), small = true)
            NuvioActionButton(stringResource(R.string.tv_link_add_songs), onOpenMusic, icon = Icons.Default.Add, compact = true, lift = false)
        }
        if (now.songs.isEmpty()) Text(
            stringResource(R.string.music_p2_this_is_the_last_track), Modifier.padding(NuvioTheme.spacing.lg), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary
        )
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = NuvioTheme.spacing.xs)) {
            itemsIndexed(now.songs) { at, song ->
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { send(PhoneSays.PickSong(song.id, at, remove = false)) }
                        .padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.xs, top = NuvioTheme.spacing.xs, bottom = NuvioTheme.spacing.xs),
                    Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically
                ) {
                    MusicArtwork(song.picture, Modifier.size(44.dp), cornerRadius = NuvioTheme.radii.sm, iconSize = 16.dp, name = song.title)
                    TvTitle(song.title, song.artist, Modifier.weight(1f))
                    TapButton(Icons.Default.Close, stringResource(R.string.nutube_queue_remove)) { send(PhoneSays.PickSong(song.id, at, remove = true)) }
                }
            }
        }
    }
}
