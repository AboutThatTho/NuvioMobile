package com.nuvio.tv.livetv.home

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.music.MusicAccountRepository
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.youtube.NuTubeHomeFeed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What OK, hold OK and See all do on Home's nuTube and Music rows (given by the navigation). */
data class HomeAppRowActions(
    /** Opens a nuTube video in the player (id, title, thumbnail). */
    val playNuTube: (videoId: String, title: String, thumbnail: String?) -> Unit = { _, _, _ -> },
    val openNuTube: () -> Unit = {},
    val openMusic: () -> Unit = {}
)

/** A nuTube row's cards: wide thumbnails, the channel and views underneath, as on the nuTube page. */
@Composable
internal fun nuTubeHomeCards(source: String): List<SavedCard> {
    val context = LocalContext.current
    val videos by produceState(NuTubeHomeFeed.cached(source), source) {
        value = withContext(Dispatchers.IO) { NuTubeHomeFeed.load(context.applicationContext, source) }
    }
    return videos.map { v ->
        SavedCard(
            id = SavedHomeIds.nuTubeVideo(v.videoId),
            name = v.title,
            series = false,
            poster = v.thumbnail,
            wide = v.thumbnail,
            background = v.thumbnail,
            description = listOfNotNull(v.channel, v.details).joinToString(" · ").ifBlank { null },
            releaseInfo = v.channel,
            shape = PosterShape.LANDSCAPE
        )
    }
}

/** The Music row's cards: your YouTube Music playlists, square covers. Empty when Music isn't signed in. */
@Composable
internal fun musicPlaylistCards(): List<SavedCard> {
    val context = LocalContext.current
    val playlists by produceState(emptyList<SavedCard>()) {
        value = withContext(Dispatchers.IO) {
            MusicAccountRepository.init(context.applicationContext)
            if (!MusicAccountRepository.isSignedIn()) return@withContext emptyList()
            MusicAccountRepository.library().getOrNull()?.playlists.orEmpty().map { p ->
                SavedCard(
                    id = SavedHomeIds.musicPlaylist(p.id),
                    name = p.title,
                    series = false,
                    poster = p.thumbnailUrl,
                    wide = p.thumbnailUrl,
                    background = p.thumbnailUrl,
                    shape = PosterShape.SQUARE
                )
            }
        }
    }
    return playlists
}

/** OK on a Music playlist card: plays it from the top in the background, so Now Playing shows it. */
internal fun playMusicPlaylist(context: Context, scope: CoroutineScope, playlistId: String) {
    scope.launch {
        val songs = withContext(Dispatchers.IO) { MusicAccountRepository.playlistSongs(playlistId).getOrNull().orEmpty() }
        if (songs.isEmpty()) return@launch
        MusicPlayer.init(context.applicationContext)
        MusicPlayer.playQueue(songs)
    }
}
