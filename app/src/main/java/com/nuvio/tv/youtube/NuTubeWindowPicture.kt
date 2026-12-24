package com.nuvio.tv.youtube

import android.view.TextureView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import coil3.compose.AsyncImage
import com.nuvio.tv.music.InAppMusic
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * [videoId]'s picture for the picture-in-picture window ([com.nuvio.tv.launcher.PipWindowHost]), kept at the
 * background sound's position. The sound stays with the background player ([NuTubeBackground]), which keeps Now
 * Playing, the remote's play/pause and the saved position as they are; this is a muted picture that follows it.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun NuTubeWindowPicture(videoId: String) {
    val context = LocalContext.current
    val player = remember(videoId) {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            volume = 0f
            // Picture only, at a small size: the sound comes from the background player.
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .setMaxVideoSize(854, 480)
                .build()
        }
    }
    var drawn by remember(videoId) { mutableStateOf(false) }
    DisposableEffect(player) {
        player.addListener(object : Player.Listener { override fun onRenderedFirstFrame() { drawn = true } })
        onDispose { player.release() }
    }
    LaunchedEffect(player) {
        val playable = NuTubeStreamRefresh.lookup(videoId)?.getOrNull() ?: return@LaunchedEffect
        val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(playable.headers)
        player.setMediaSource(
            DefaultMediaSourceFactory(http).createMediaSource(
                MediaItem.Builder().setUri(playable.url).setMimeType(MimeTypes.APPLICATION_MPD).build()
            )
        )
        player.seekTo(InAppMusic.currentPositionMs())
        player.prepare()
        // Follow the sound: play and pause with it at once, and catch up when the two drift apart.
        launch { InAppMusic.state.collect { player.playWhenReady = it.isPlaying } }
        while (isActive) {
            val drift = InAppMusic.currentPositionMs() - player.currentPosition
            if (abs(drift) > 400L) player.seekTo(InAppMusic.currentPositionMs())
            delay(1_000L)
        }
    }
    AndroidView(
        factory = { TextureView(it).also { view -> player.setVideoTextureView(view) } },
        modifier = Modifier.fillMaxSize()
    )
    // The video's still until its picture is there, instead of an empty window. Before the sound is ready the picture
    // stands at the video's first moment, often black.
    var heard by remember(videoId) { mutableStateOf(false) }
    LaunchedEffect(videoId) {
        while (InAppMusic.currentPositionMs() <= 0L) delay(200L)
        delay(300L) // The picture's jump to it
        heard = true
    }
    if (!drawn || !heard) AsyncImage("https://i.ytimg.com/vi/$videoId/hqdefault.jpg", contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
}
