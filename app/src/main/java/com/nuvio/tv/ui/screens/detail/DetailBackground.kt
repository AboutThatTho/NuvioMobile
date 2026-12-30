package com.nuvio.tv.ui.screens.detail

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.request.ImageRequest
import com.nuvio.tv.domain.model.BackgroundMode
import com.nuvio.tv.ui.components.artwork.ArtworkBackgroundPainter
import com.nuvio.tv.ui.components.artwork.ArtworkBackgroundSpec
import com.nuvio.tv.ui.components.artwork.ArtworkGlass
import com.nuvio.tv.ui.components.artwork.ArtworkPaletteLoader
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.isRtlLayout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val SCROLLED_ARTWORK_ALPHA = 0.15f

private class DetailArtwork(val painter: ArtworkBackgroundPainter, val glass: ArtworkGlass)

/** What a title page is painted with: the theme's colour, or colours from its picture ([painter]) with buttons to match ([glass]). */
@Stable
internal class DetailBackground(
    private val color: Color,
    private val loadedUrl: MutableState<String?>,
    val painter: ArtworkBackgroundPainter?,
    val glass: ArtworkGlass?,
    val scrolledArtworkAlpha: Float,
    val blendsWithArtwork: Boolean
) {
    var coveringArtworkAlpha by mutableStateOf<State<Float>?>(null)

    fun onArtworkLoaded(request: ImageRequest) {
        loadedUrl.value = request.data as? String
    }

    fun drawBase(scope: DrawScope) = with(scope) {
        val covered = (coveringArtworkAlpha?.value ?: 0f) > 0f
        if (painter == null) drawRect(color) else with(painter) { if (covered) drawPlainBase() else drawBase() }
    }
}

/** The title page's [DetailBackground]. A local, not a parameter: MetaDetailsContent can't grow (see DetailPictures). */
internal val LocalDetailBackground = staticCompositionLocalOf<DetailBackground?> { null }

@Composable
internal fun rememberDetailBackground(mode: BackgroundMode, artworkUrl: String?): DetailBackground {
    val color = NuvioTheme.colors.Background
    val loadedUrl = remember { mutableStateOf<String?>(null) }
    val artwork = if (mode == BackgroundMode.NORMAL) {
        null
    } else {
        rememberDetailArtwork(mode, color, artworkUrl, loadedUrl)
    }
    return remember(mode, color, artwork) {
        DetailBackground(
            color = color,
            loadedUrl = loadedUrl,
            painter = artwork?.painter,
            glass = artwork?.glass,
            scrolledArtworkAlpha = if (mode == BackgroundMode.CINEMATIC) 0f else SCROLLED_ARTWORK_ALPHA,
            blendsWithArtwork = mode == BackgroundMode.CINEMATIC
        )
    }
}

@Composable
private fun rememberDetailArtwork(
    mode: BackgroundMode,
    color: Color,
    artworkUrl: String?,
    loadedUrl: State<String?>
): DetailArtwork {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isRtl = isRtlLayout()
    val spec = remember(mode, configuration, isRtl) {
        val width = configuration.screenWidthDp.toFloat()
        val height = configuration.screenHeightDp.toFloat()
        ArtworkBackgroundSpec(
            mode = mode,
            screenWidth = width,
            screenHeight = height,
            mediaLeft = 0f,
            mediaWidth = width,
            mediaHeight = height,
            sideFade = LEFT_GRADIENT_FADE_FRACTION,
            bottomFade = 0f,
            isRtl = isRtl,
            hasGlass = true
        )
    }
    val loader = remember(context, spec, color) { ArtworkPaletteLoader(context, spec, color) }
    val artwork = remember(loader) {
        val palette = loader.cachedOrEmpty(artworkUrl)
        DetailArtwork(ArtworkBackgroundPainter(spec, palette), ArtworkGlass(spec, palette))
    }
    LaunchedEffect(artwork, artworkUrl) {
        if (artworkUrl.isNullOrBlank()) return@LaunchedEffect
        val palette = loader.load(artworkUrl) { snapshotFlow { loadedUrl.value }.first { it == artworkUrl } }
        val fade = tween<Float>(NuvioMotion.tokens.durations.overlay)
        launch { artwork.glass.fadeTo(palette, fade) }
        artwork.painter.fadeTo(palette, fade)
    }
    return artwork
}

@Composable
internal fun DetailBackdropFade(
    background: DetailBackground,
    blendedArtworkAlpha: State<Float>? = null,
    trailerAlpha: () -> Float? = { null },
    alpha: () -> Float
) {
    val painter = background.painter
    if (painter != null && blendedArtworkAlpha != null) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer()
                .drawBehind {
                    val artworkAlpha = blendedArtworkAlpha.value
                    if (artworkAlpha > 0f) with(painter) { drawOverArtwork(artworkAlpha, alpha()) }
                }
        )
    } else if (painter != null) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    this.alpha = if (trailerAlpha() != null) 1f else alpha()
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .drawBehind {
                    val coveredTrailerAlpha = trailerAlpha()
                    with(painter) {
                        if (coveredTrailerAlpha != null) drawOverArtwork(coveredTrailerAlpha, alpha()) else drawFrame()
                    }
                }
        )
    } else {
        val leftGradient = rememberLeftGradient(with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() })
        Spacer(modifier = Modifier.fillMaxSize().drawLeftGradient(leftGradient, alpha))
    }
}
