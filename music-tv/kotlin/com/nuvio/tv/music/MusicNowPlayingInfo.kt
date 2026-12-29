package com.nuvio.tv.music

import android.util.LruCache
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.listEdgeFade
import com.nuvio.tv.ui.components.pageCardShape
import com.nuvio.tv.ui.components.rowEdgeFade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The artists of the last songs whose Info was opened. */
private val artistPages = LruCache<String, ArtistPage>(12)

/** [song]'s artist on YouTube Music, looked up by name when the song doesn't link to them; null when there is none. */
private suspend fun artistPageOf(song: Song): ArtistPage? = artistPages.get(song.artist) ?: withContext(Dispatchers.IO) {
    val linked = song.artistId?.takeIf { it.isNotBlank() } ?: song.artists.firstOrNull()?.browseId?.takeIf { it.isNotBlank() }
    val id = linked ?: YtMusicRepository.findArtistPageId(song.artist).getOrNull()
    id?.let { YtMusicRepository.artistLanding(it).getOrNull() }?.also { artistPages.put(song.artist, it) }
}

/** Now Playing's Info: who the artist is, the song's album, and more of their releases. Read only once it is opened. */
@Composable
internal fun NowInfoPanel(song: Song?, albumId: String?, albumName: String?, onOpenArtist: (() -> Unit)?, onOpenAlbum: (Song) -> Unit) {
    if (song == null) return
    val artist by produceState(artistPages.get(song.artist), song.videoId) {
        value = artistPages.get(song.artist)
        if (value == null) value = artistPageOf(song)
    }
    val releases = remember(artist) { artist?.let { releasesOf(it.sections) }.orEmpty() }
    val name = artist?.name ?: song.artist
    val listeners = artist?.monthlyListenerCount ?: artist?.subscriberCountText
    val year = releases.firstOrNull { it.browseId == albumId }?.let { releaseYear(it.subtitle) }?.toString()
    val openAlbum: (() -> Unit)? = if (albumId != null && song.localUri == null) ({ onOpenAlbum(song.copy(albumId = albumId, albumName = albumName)) }) else null
    val others = releases.filter { it.browseId != albumId }
    val openRelease: (ShelfItem) -> Unit = { onOpenAlbum(song.copy(albumId = it.browseId, albumName = it.title, thumbnailUrl = it.thumbnailUrl)) }
    val aboutArtist = stringResource(R.string.music_about_artist)
    val album = stringResource(R.string.music_p2_album)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= WIDE && maxHeight >= WIDE_HEIGHT) Column(Modifier.fillMaxSize()) {
            // All of it at once: the artist and the album side by side, and the releases in the height that is left.
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val bio = ((this@BoxWithConstraints.maxHeight - WIDE_HEIGHT) / 30.dp).toInt().coerceAtMost(6)
                if (song.artist.isNotBlank()) InfoCard(
                    aboutArtist, name, MusicType.Large, listeners, artist?.description?.takeIf { bio > 0 }, artist?.thumbnailUrl, side = 64.dp, corner = 32.dp,
                    onClick = onOpenArtist, modifier = Modifier.weight(1.3f).fillMaxHeight(), textLines = bio
                )
                if (!albumName.isNullOrBlank()) InfoCard(
                    album, albumName, MusicType.Large, year, null, song.thumbnailUrl, side = 64.dp, corner = 10.dp,
                    onClick = openAlbum, modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
            if (others.isNotEmpty()) {
                MoreFrom(name, Modifier.padding(top = 14.dp, bottom = 2.dp))
                BoxWithConstraints(Modifier.weight(1f).requiredWidth(this@BoxWithConstraints.maxWidth + ROW_ROOM * 2)) { // So its first cover lines up with the cards above
                    // Under a cover stand its name and its year.
                    ReleaseRow(others, minOf(rememberMusicCoverSize(), maxHeight - CARD_TEXT), openRelease)
                }
            }
        } else {
            val list = rememberLazyListState()
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().listEdgeFade(list),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (song.artist.isNotBlank()) item(key = "artist") {
                    InfoCard(aboutArtist, name, MusicType.Headline, listeners, artist?.description, artist?.thumbnailUrl, side = 104.dp, corner = 52.dp, onClick = onOpenArtist)
                }
                if (!albumName.isNullOrBlank()) item(key = "album") {
                    InfoCard(album, albumName, MusicType.Large, year, null, song.thumbnailUrl, side = 72.dp, corner = 10.dp, onClick = openAlbum)
                }
                if (others.isNotEmpty()) item(key = "more") {
                    Column {
                        MoreFrom(name, Modifier.padding(top = 8.dp, bottom = 10.dp))
                        ReleaseRow(others, null, openRelease)
                    }
                }
            }
        }
    }
}

/** A panel this wide and this tall shows all of Info without scrolling. */
private val WIDE = 480.dp
private val WIDE_HEIGHT = 260.dp

/** A release's name and year under its cover, with the row's own room above and below. */
private val CARD_TEXT = 66.dp

@Composable
private fun MoreFrom(artist: String, modifier: Modifier) = Text(
    text = stringResource(R.string.music_more_from, artist), color = MusicLook.OnImage,
    fontSize = MusicType.Large, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier
)

@Composable
private fun ReleaseRow(releases: List<ShelfItem>, cover: Dp?, onOpen: (ShelfItem) -> Unit) {
    val row = rememberLazyListState()
    LazyRow(
        state = row, modifier = Modifier.fillMaxWidth().rowEdgeFade(row, ROW_ROOM),
        contentPadding = PaddingValues(horizontal = ROW_ROOM, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(releases, key = { it.browseId.orEmpty() }) { item -> MusicCard(item, coverSize = cover, frosted = true, onClick = { onOpen(item) }) }
    }
}

/** Room at a row's ends for a highlighted card. */
private val ROW_ROOM = 8.dp

/** One thing about the song: a picture, what it is, its name, a [line] and maybe a longer [text]. OK opens its page. */
@Composable
private fun InfoCard(
    label: String, name: String, nameSize: TextUnit, line: String?, text: String?,
    picture: String?, side: Dp, corner: Dp, onClick: (() -> Unit)?, modifier: Modifier = Modifier, textLines: Int = 4
) {
    var focused by remember { mutableStateOf(false) }
    val opens = if (onClick == null) Modifier else Modifier.onFocusChanged { focused = it.isFocused }.clickable(role = Role.Button, onClick = onClick)
    val ink = musicInk(focused)
    Row(
        modifier
            .fillMaxWidth()
            .then(opens)
            .musicFrosted(focused, pageCardShape(16.dp), rest = MusicLook.OnImage.copy(alpha = 0.1f))
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = if (text.isNullOrBlank()) Alignment.CenterVertically else Alignment.Top
    ) {
        MusicArtwork(url = picture, name = name, cornerRadius = corner, artworkPx = 360, modifier = Modifier.size(side))
        Column(Modifier.weight(1f)) {
            Text(
                text = label.uppercase(), color = ink.copy(alpha = 0.66f), fontSize = MusicType.Small,
                letterSpacing = MusicType.LabelSpacing, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                text = name, color = ink, fontSize = nameSize, lineHeight = MusicType.HeadingLine, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)
            )
            if (!line.isNullOrBlank()) Text(
                text = line, color = ink.copy(alpha = 0.78f), fontSize = MusicType.Body, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)
            )
            if (!text.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = text, color = ink.copy(alpha = 0.86f), fontSize = MusicType.Title, lineHeight = MusicType.TitleLine,
                    maxLines = textLines, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
