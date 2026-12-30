package com.nuvio.tv.livetv.mui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import com.nuvio.tv.livetv.modern.ModernPrefs
import com.nuvio.tv.livetv.ui.rememberHomePosterCardStyle
import com.nuvio.tv.livetv.ui.rememberHomeWideCardSize
import com.nuvio.tv.ui.components.LocalNuvioDensity

/**
 * Home's wide card as it looks on the TV. The redesigned pages are laid out on a wider page than Home and scaled to fit
 * ([MuiScale]), which would draw the same number of dp smaller, so it is turned into this page's dp.
 */
@Composable
internal fun rememberMuiWideCardSize(): DpSize = rememberHomeWideCardSize() * muiCardFactor()

/** Home's poster as it looks on the TV, in this page's dp ([rememberMuiWideCardSize]). */
@Composable
internal fun rememberMuiPosterSize(): DpSize = rememberHomePosterCardStyle().let { DpSize(it.width, it.height) } * muiCardFactor()

@Composable
private fun muiCardFactor(): Float = LocalContext.current.resources.displayMetrics.density / LocalDensity.current.density

/**
 * How big the design is drawn on a page this big. Fitted both ways: a 16:10 monitor, a 4:3 or an ultrawide screen keeps
 * the design's proportions (nothing is cut at the bottom) and the spare width just shows more content.
 */
@Composable
internal fun muiFactor(widthDp: Float, heightDp: Float): Float =
    ((com.nuvio.tv.mobile.mobileMuiFactor(widthDp, MUI_DESIGN_WIDTH) ?: minOf(widthDp / MUI_DESIGN_WIDTH, heightDp / (MUI_DESIGN_WIDTH * 9f / 16f))) * ModernPrefs.sizeFactor).coerceIn(0.5f, 2.4f)

/** One of the redesign's parts on another page (a game on Home), as big as on its own page. [MuiScale] is for a whole page. */
@Composable
internal fun MuiPartScale(content: @Composable () -> Unit) {
    if (LocalMuiScaled.current) { content(); return }
    val d = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val k = muiFactor(window.width / d.density, window.height / d.density)
    CompositionLocalProvider(
        LocalDensity provides Density(d.density * k, d.fontScale),
        com.nuvio.tv.mobile.touchSizeAt(Density(d.density * k)),
        LocalMuiK provides k,
        LocalNuvioDensity provides Density(d.density * ModernPrefs.sizeFactor, d.fontScale),
        LocalMuiScaled provides true,
        content = content,
    )
}
