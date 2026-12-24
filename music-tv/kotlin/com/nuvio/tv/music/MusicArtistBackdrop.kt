package com.nuvio.tv.music

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.nuvio.tv.radio.RadioSongLike
import com.nuvio.tv.radio.RadioStation

private const val FADE_MS = 600

/** Wide enough to fill a 1080p screen: artist pictures are wide banners, and keep their shape. */
private const val PICTURE_PX = 1920

/**
 * Now Playing's Artist Picture Background: the artist of [song] (for a radio station, of the song on air) across the
 * whole player, darkened for the text. Draws nothing until a picture has loaded, so the plain background shows until
 * then, and stays when there is no picture.
 */
@Composable
internal fun MusicArtistBackdrop(song: Song) {
    val context = LocalContext.current
    val onAir by RadioSongLike.onAir.collectAsState()
    val artist = if (RadioStation.isRadio(song)) onAir?.takeIf { it.songId == song.videoId }?.let { onAirArtist(it.text) }.orEmpty() else song.artist
    val id = if (RadioStation.isRadio(song)) null else song.knownArtistId
    // The last picture stays up while the next song's is looked up, so songs by one artist don't flicker.
    val picture by produceState<String?>(null, artist, id) {
        val found = id ?: artistNames(artist).firstNotNullOfOrNull { YtMusicRepository.findArtistPageId(it).getOrNull() }
        value = MusicBackdrop.artistPicture(context, found)?.artworkAt(PICTURE_PX)
    }
    Crossfade(picture, animationSpec = tween(FADE_MS), label = "artistPicture") { url -> if (url != null) DarkenedPicture(url) }
}

@Composable
private fun DarkenedPicture(url: String) {
    var loaded by remember { mutableStateOf(false) }
    val shown by animateFloatAsState(if (loaded) 1f else 0f, tween(FADE_MS), label = "artistPictureLoaded")
    val page = MusicPalette.background
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown }) {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0f, -0.6f), // Faces are near the top.
            onSuccess = { loaded = true },
            modifier = Modifier.fillMaxSize().drawWithContent {
                drawContent()
                // Even over the lyrics, darker behind the song's name and at the bottom, behind the buttons.
                drawRect(page.copy(alpha = 0.58f))
                drawRect(Brush.horizontalGradient(0f to page.copy(alpha = 0.5f), 0.55f to page.copy(alpha = 0f)))
                drawRect(Brush.verticalGradient(0.35f to page.copy(alpha = 0f), 1f to page.copy(alpha = 0.8f)))
            }
        )
    }
}

/** The artist in a station's on-air text, or nothing when it names none (a jingle, the news). */
private fun onAirArtist(text: String): String? = RadioSongLike.parse(text)?.artist

private val otherArtists = Regex("""\s+(?:feat\.?|ft\.?|featuring|with|vs\.?|x|&|and)\s+|\s*[,;/]\s*|\s*[(\[]""", RegexOption.IGNORE_CASE)

/** Who to look up for a credit line: the whole of it ("Simon & Garfunkel"), then its first name ("Drake feat. Rihanna"). */
internal fun artistNames(credit: String): List<String> =
    listOf(credit.trim(), credit.split(otherArtists, limit = 2).first().trim()).filter { it.isNotBlank() }.distinct()
