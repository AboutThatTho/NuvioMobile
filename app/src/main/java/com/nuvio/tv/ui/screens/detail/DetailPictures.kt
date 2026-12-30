package com.nuvio.tv.ui.screens.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.isRtlLayout
import kotlin.math.ceil

/**
 * The picture behind a title page, and the shades over it.
 *
 * This is its own function on purpose. [MetaDetailsContent] had grown so large that the build tools mixed up two of its
 * values, and Android then refused to run it: every title page closed the app. Nothing but a real install shows that, so
 * keep adding to files like this one, not to that function.
 */
internal class DetailPictures(
    val backdrop: ImageRequest,
    /** The picture the page opened with, shown until [backdrop] is there. Null when they are the same. */
    val underlay: ImageRequest?,
    val leftGradient: ImageBitmap,
    val bottomGradient: ImageBitmap,
    val heightPx: Int
)

@Composable
internal fun rememberDetailPictures(meta: Meta, heroBackdropUrl: String?): DetailPictures {
    val backgroundColor = NuvioTheme.colors.Background
    val configuration = LocalConfiguration.current
    val localContext = LocalContext.current
    val localDensity = LocalDensity.current
    val screenWidthDp = remember(configuration) { configuration.screenWidthDp.dp }
    val screenHeightDp = remember(configuration) { configuration.screenHeightDp.dp }
    val backdropWidthPx = remember(screenWidthDp, localDensity) {
        with(localDensity) { screenWidthDp.roundToPx() }
    }
    val backdropHeightPx = remember(screenHeightDp, localDensity) {
        with(localDensity) { screenHeightDp.roundToPx() }
    }
    val hasHeroBackdrop = !heroBackdropUrl.isNullOrBlank()
    val seedBackdropUrl = heroBackdropUrl?.takeIf { it.isNotBlank() }
    val backdropDataUrl = meta.backdropUrl ?: meta.poster
    val shouldReuseSeedBackdrop = seedBackdropUrl != null && seedBackdropUrl == backdropDataUrl
    val shouldShowSeedBackdropUnderlay = seedBackdropUrl != null && !shouldReuseSeedBackdrop
    val heroBackdropRequest = remember(
        localContext,
        seedBackdropUrl,
        backdropWidthPx,
        backdropHeightPx
    ) {
        seedBackdropUrl?.let {
            ImageRequest.Builder(localContext)
                .data(it)
                .crossfade(false)
                .size(width = backdropWidthPx, height = backdropHeightPx)
                .build()
        }
    }
    val backdropRequest = remember(
        localContext,
        backdropDataUrl,
        shouldReuseSeedBackdrop,
        hasHeroBackdrop,
        heroBackdropRequest,
        backdropWidthPx,
        backdropHeightPx
    ) {
        if (shouldReuseSeedBackdrop && heroBackdropRequest != null) {
            heroBackdropRequest
        } else {
            ImageRequest.Builder(localContext)
                .data(backdropDataUrl)
                .apply { if (shouldShowSeedBackdropUnderlay) crossfade(400) else if (hasHeroBackdrop) crossfade(false) else crossfade(400) }
                .size(width = backdropWidthPx, height = backdropHeightPx)
                .build()
        }
    }

    val leftGradientBitmap = rememberLeftGradient(backdropWidthPx)
    val bottomGradientBitmap = remember(backgroundColor, backdropWidthPx, backdropHeightPx) {
        val w = backdropWidthPx.coerceAtLeast(1)
        val h = backdropHeightPx.coerceAtLeast(1)
        val transparent = backgroundColor.copy(alpha = 0f).toArgb()
        val bmp = android.graphics.Bitmap.createBitmap(2, h, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val startY = h * 0.38f
        val shader = android.graphics.LinearGradient(
            0f, startY, 0f, h.toFloat(),
            intArrayOf(
                transparent,
                backgroundColor.copy(alpha = 0.05f).toArgb(),
                backgroundColor.copy(alpha = 0.18f).toArgb(),
                backgroundColor.copy(alpha = 0.38f).toArgb(),
                backgroundColor.copy(alpha = 0.60f).toArgb(),
                backgroundColor.copy(alpha = 0.78f).toArgb(),
                backgroundColor.copy(alpha = 0.91f).toArgb(),
                backgroundColor.copy(alpha = 0.97f).toArgb(),
                backgroundColor.copy(alpha = 1f).toArgb()
            ),
            floatArrayOf(0f, 0.10f, 0.22f, 0.36f, 0.52f, 0.66f, 0.78f, 0.90f, 1f),
            android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, 2f, h.toFloat(), android.graphics.Paint().apply {
            this.shader = shader
        })
        bmp.asImageBitmap()
    }
    return DetailPictures(
        backdrop = backdropRequest,
        underlay = if (shouldShowSeedBackdropUnderlay) heroBackdropRequest else null,
        leftGradient = leftGradientBitmap,
        bottomGradient = bottomGradientBitmap,
        heightPx = backdropHeightPx
    )
}

/** The shade from the side the words start on, [widthPx] wide. Also used while the page loads, so nothing changes when it's in. */
@Composable
internal fun rememberLeftGradient(widthPx: Int): ImageBitmap {
    val backgroundColor = NuvioTheme.colors.Background
    val isRtl = isRtlLayout()
    return remember(backgroundColor, widthPx, isRtl) {
        val w = widthPx.coerceAtLeast(1)
        val bmp = android.graphics.Bitmap.createBitmap(w, 2, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val fadeWidth = w * LEFT_GRADIENT_FADE_FRACTION
        val shader = if (isRtl) {
            android.graphics.LinearGradient(
                w.toFloat(), 0f, w - fadeWidth, 0f,
                titleShade(backgroundColor), TITLE_SHADE_STOPS,
                android.graphics.Shader.TileMode.CLAMP
            )
        } else {
            android.graphics.LinearGradient(
                0f, 0f, fadeWidth, 0f,
                titleShade(backgroundColor), TITLE_SHADE_STOPS,
                android.graphics.Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), 2f, android.graphics.Paint().apply {
            this.shader = shader
        })
        bmp.asImageBitmap()
    }
}

/** Draws [leftGradient] over the picture under it. */
internal fun Modifier.drawLeftGradient(leftGradient: ImageBitmap, alpha: () -> Float): Modifier = drawBehind {
    val shown = alpha()
    if (shown <= 0f) return@drawBehind
    val srcWidth = ceil(leftGradient.width * LEFT_GRADIENT_FADE_FRACTION).toInt().coerceIn(1, leftGradient.width)
    val dstWidth = ceil(size.width * srcWidth / leftGradient.width).toInt()
    val rtl = layoutDirection == LayoutDirection.Rtl
    drawImage(
        leftGradient,
        srcOffset = IntOffset(if (rtl) leftGradient.width - srcWidth else 0, 0),
        srcSize = IntSize(srcWidth, leftGradient.height),
        dstOffset = IntOffset(if (rtl) size.width.toInt() - dstWidth else 0, 0),
        dstSize = IntSize(dstWidth, size.height.toInt()),
        alpha = shown,
        filterQuality = FilterQuality.Low
    )
}
