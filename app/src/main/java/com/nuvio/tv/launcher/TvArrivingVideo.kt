package com.nuvio.tv.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.tvlink.PlayOnTvRequest
import com.nuvio.tv.core.tvlink.TvLinkHost
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** A video a phone sent over slides up over the page, and gives way to the player as soon as that plays. The remote reaches what is under it. */
@Composable
internal fun TvArrivingVideo(what: PlayOnTvRequest, onGone: () -> Unit) {
    val below = remember { Animatable(1f) }
    val shown = remember { Animatable(1f) }
    LaunchedEffect(what) {
        below.animateTo(0f, tween(NuvioMotion.tokens.durations.slow))
        withTimeoutOrNull(WAIT_MS) { while (TvLinkHost.player?.state()?.let { it.playing && it.positionMs > 0L } != true) delay(100) }
        shown.animateTo(0f, tween(NuvioMotion.tokens.durations.medium))
        onGone()
    }
    Popup(properties = PopupProperties(focusable = false, clippingEnabled = false)) {
        ArrivingPicture(what, Modifier.graphicsLayer { translationY = below.value * size.height; alpha = shown.value })
    }
}

@Composable
internal fun ArrivingPicture(what: PlayOnTvRequest, modifier: Modifier = Modifier) = Box(modifier.fillMaxSize().background(Color.Black)) { // theme-check: ok: behind a video
    val picture = if (what.kind == PlayOnTvRequest.Kind.NUTUBE) "https://i.ytimg.com/vi/${what.id}/hqdefault.jpg" else what.backdrop ?: what.poster
    AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.6f)
    Text(
        what.title.ifBlank { what.name }, Modifier.align(Alignment.BottomStart).padding(NuvioTheme.spacing.xxxl),
        style = MaterialTheme.typography.headlineMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis
    )
}

/** The person may have to pick a source, on a page this would hide. */
private const val WAIT_MS = 4_000L
