package com.nuvio.tv.youtube

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * nuTube's background is the highlighted card's thumbnail, as Home's is its highlighted poster's picture: the
 * whole page, fading into the page colour on the left and at the bottom like Home's full-page backdrop
 * (HeroCarouselBackdrop), changing once the highlight rests.
 */
internal object YouTubeFocusBackdrop {
    /** The page on screen (tab, channel or search), set by [YouTubeFocusBackdropLayer]. */
    @Volatile var page: Any? = null
    /** The thumbnail of the card the remote is on, and the page it's on: another page's picture isn't shown. */
    val thumbnail = MutableStateFlow<Pair<Any?, String>?>(null)

    fun focused(item: YtItem) {
        item.thumbnail?.let { thumbnail.value = page to it }
    }
}

/** Wait this long on a card before its picture comes in, so moving along a row doesn't flash every one. */
private const val REST_MS = 300L
private const val FADE_MS = 400
/** How far down the tab bar's shade reaches: past the bar, fading out. */
private val HEADER_SHADE = 190.dp

/** Behind the page: the highlighted card's picture. */
@Composable
internal fun YouTubeFocusBackdropLayer(page: Any?, headerShown: Boolean) {
    YouTubeFocusBackdrop.page = page
    val last by YouTubeFocusBackdrop.thumbnail.collectAsState()
    // Only a card on this page: Channels (whose list isn't cards) starts plain, not on the last tab's picture.
    val focused = last?.takeIf { it.first == page }?.second
    var shown by remember { mutableStateOf(focused) }
    LaunchedEffect(focused) {
        delay(REST_MS)
        shown = focused
    }
    val bg = NuvioTheme.colors.Background
    // The tab bar sits on the page colour, the picture starting under it (it fades away with the bar).
    val topFade by androidx.compose.animation.core.animateFloatAsState(if (headerShown) 1f else 0f, tween(FADE_MS), label = "nuTubeTopFade") // theme-check: ok: animation label, not shown
    val headerPx = with(androidx.compose.ui.platform.LocalDensity.current) { HEADER_SHADE.toPx() }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                // Home's full-page stops: the page colour from the left over two thirds, and up from the bottom.
                val bottomStartY = size.height * 0.45f
                val leftEndX = size.width * 0.66f
                val bottom = Brush.verticalGradient(
                    0f to Color.Transparent, 0.42f to bg.copy(alpha = 0.45f), 0.78f to bg.copy(alpha = 0.75f), 1f to bg.copy(alpha = 0.88f),
                    startY = bottomStartY, endY = size.height
                )
                val left = Brush.horizontalGradient(
                    0f to bg.copy(alpha = 0.98f), 0.24f to bg.copy(alpha = 0.88f), 0.52f to bg.copy(alpha = 0.56f),
                    0.79f to bg.copy(alpha = 0.20f), 1f to Color.Transparent,
                    startX = 0f, endX = leftEndX
                )
                onDrawWithContent {
                    drawContent()
                    // Dimmed overall too: the cards sit right on top of it.
                    drawRect(bg.copy(alpha = 0.35f))
                    drawRect(bottom, topLeft = Offset(0f, bottomStartY), size = Size(size.width, size.height - bottomStartY))
                    drawRect(left, size = Size(leftEndX, size.height))
                    if (topFade > 0f) drawRect(
                        Brush.verticalGradient(0f to bg, 0.6f to bg.copy(alpha = 0.9f), 1f to Color.Transparent, endY = headerPx),
                        size = Size(size.width, headerPx), alpha = topFade
                    )
                }
            }
    ) {
        Crossfade(targetState = shown, animationSpec = tween(FADE_MS), label = "nuTubeBackdrop") { url -> // theme-check: ok: animation label, not shown
            if (url != null) {
                coil3.compose.AsyncImage(
                    model = url, contentDescription = null, contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
