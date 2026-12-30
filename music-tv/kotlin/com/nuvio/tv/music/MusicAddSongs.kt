package com.nuvio.tv.music

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.listTopFade
import com.nuvio.tv.youtube.focusSoon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Add Songs, in the queue's place beside the cover: a search box over songs like the one that plays ([playing]), or what
 * was searched for. OK puts a song at the end of the queue ([waiting]) and OK again takes it out. Back returns to the queue.
 */
@Composable
internal fun MusicAddSongs(playing: Song?, waiting: List<Song>, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val seed = remember { playing } // The list stays when the next song starts
    var query by remember { mutableStateOf("") }
    // Null while they are looked up.
    var similar by remember { mutableStateOf<List<Song>?>(null) }
    var found by remember { mutableStateOf<List<Song>?>(null) }
    val searching = query.isNotBlank()
    val box = remember { FocusRequester() }
    val first = remember { FocusRequester() }

    LaunchedEffect(Unit) { focusSoon(box) }
    LaunchedEffect(Unit) {
        similar = seed?.let { MusicPlayer.similarTo(it).getOrNull() }.orEmpty().filter { it.videoId != seed?.videoId }.distinctBy { it.videoId }
    }
    LaunchedEffect(query) {
        found = null
        if (!searching) return@LaunchedEffect
        delay(TYPING_MS)
        found = withContext(Dispatchers.IO) { YtMusicRepository.searchPage(query.trim(), SearchFilter.SONGS) }.getOrNull()?.rows.orEmpty()
            .mapNotNull { (it as? SearchResult.Track)?.song ?: (it as? SearchResult.TopTrack)?.song }.distinctBy { it.videoId }
    }

    val songs = if (searching) found else similar
    Column(Modifier.fillMaxSize()) {
        GlassButtons {
            MusicTextField(
                label = stringResource(R.string.tv_link_add_songs), value = query, placeholder = stringResource(R.string.nutube_search),
                onValueChange = { query = it }, modifier = Modifier.fillMaxWidth().focusRequester(box), downFocus = first
            )
        }
        when {
            songs == null -> MusicLoading(Modifier.fillMaxWidth().weight(1f))
            songs.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp), contentAlignment = Alignment.TopStart) {
                if (searching) Text(stringResource(R.string.music_p2_no_results), color = MusicPalette.textMuted, fontSize = MusicType.Small)
            }
            else -> {
                val list = rememberLazyListState()
                LaunchedEffect(songs) { list.scrollToItem(0) }
                LazyColumn(
                    Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp).listTopFade(list), state = list,
                    contentPadding = PaddingValues(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(songs, key = { _, song -> song.videoId }) { index, song ->
                        val added = waiting.any { it.videoId == song.videoId }
                        QueueSongRow(
                            song, if (index == 0) Modifier.focusRequester(first) else Modifier,
                            trailing = { ink ->
                                Icon(
                                    if (added) Icons.Default.Check else Icons.Default.Add,
                                    stringResource(if (added) R.string.nutube_queue_remove else R.string.nutube_queue_add), Modifier.size(20.dp), tint = ink
                                )
                            }
                        ) { if (added) MusicPlayer.removeUpcoming(song.videoId) else MusicPlayer.enqueue(song) }
                    }
                }
            }
        }
    }
}

/** How long typing rests before the search is asked, so that not every letter is. */
private const val TYPING_MS = 500L
