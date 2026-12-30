package com.nuvio.tv.livetv.mui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nuvio.tv.livetv.sports.SportsImages
import com.nuvio.tv.livetv.sports.SportsLogoResolver
import com.nuvio.tv.livetv.sports.SportsLookPrefs
import com.nuvio.tv.livetv.sports.TeamInfo
import kotlin.math.roundToInt

/** Round a crest on a card of its own team's colour: a blue one on blue couldn't be seen (Penn State, Duke). */
private val EDGE = ColorFilter.tint(Color.White) // theme-check: ok: an edge round a team's logo, the same on every theme
private const val EDGE_ALPHA = 0.55f
private val EDGE_WIDTH = 1.dp
// Four, not eight: rows of these move while they scroll.
private val AROUND = listOf(0.8f to 0.8f, -0.8f to 0.8f, 0.8f to -0.8f, -0.8f to -0.8f)

/** [image] fitted into [px] square round [centre], with a thin light edge in its own shape behind it when [edge]. */
internal fun DrawScope.drawCrest(image: ImageBitmap, centre: Offset, px: Float, edge: Boolean = true, crest: Boolean = true) {
    val scale = px / maxOf(image.width, image.height)
    val w = (image.width * scale).roundToInt()
    val h = (image.height * scale).roundToInt()
    val at = Offset(centre.x - w / 2f, centre.y - h / 2f)
    val size = IntSize(w, h)
    if (edge) {
        val wide = EDGE_WIDTH.toPx()
        AROUND.forEach { (x, y) ->
            drawImage(image, dstOffset = IntOffset((at.x + x * wide).roundToInt(), (at.y + y * wide).roundToInt()), dstSize = size, alpha = EDGE_ALPHA, colorFilter = EDGE)
        }
    }
    if (crest) drawImage(image, dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()), dstSize = size)
}

/** The edge alone, behind a crest that [SportsLogoImage] draws in [size]; it comes with the crest ([shown]). */
@Composable
internal fun CrestEdge(url: String, size: Dp, shown: Boolean) {
    val ctx = LocalContext.current.applicationContext
    val px = with(LocalDensity.current) { size.roundToPx() }
    val image by produceState<ImageBitmap?>(null, url, px, shown) {
        if (!shown || px <= 0) return@produceState
        // The card's own request, so it comes from memory.
        value = (coil3.SingletonImageLoader.get(ctx).execute(crestRequest(ctx, url, px)).image as? coil3.BitmapImage)?.bitmap?.asImageBitmap()
    }
    image?.takeIf { shown }?.let { Spacer(Modifier.size(size).drawBehind { drawCrest(it, center, this.size.minDimension, crest = false) }) }
}

/** Reuse the card's exact request. Draw a moving badge without laying out an image, mask and shadow. */
@Composable
private fun movingCrest(window: SportsCrestWindow<android.graphics.Bitmap>, team: TeamInfo, px: Int): State<ImageBitmap?> {
    val ctx = LocalContext.current.applicationContext
    val url = remember(team, SportsLogoResolver.generation, SportsLookPrefs.logoProvider) { SportsLogoResolver.peek(team) ?: team.logo }
    return androidx.compose.runtime.key(window, url, px) {
        val cached = remember { url?.let { window.get(it, px) }?.takeUnless { it.isRecycled } }
        if (cached != null) {
            remember { mutableStateOf(cached.asImageBitmap()) }
        } else produceState<ImageBitmap?>(null, url, px) {
            if (url.isNullOrBlank() || px <= 0) return@produceState
            val loader = coil3.SingletonImageLoader.get(ctx)
            val request = crestRequest(ctx, url, px)
            val result = loader.execute(request)
            val image = if (result is coil3.request.ErrorResult && request.data != SportsImages.secure(url)) {
                loader.execute(SportsImages.request(ctx, SportsImages.secure(url), px)).image
            } else result.image
            val bitmap = (image as? coil3.BitmapImage)?.bitmap ?: return@produceState
            window.put(url, px, bitmap)
            value = bitmap.asImageBitmap()
        }
    }
}

/** The two crests on a card whose row is still moving: only the pictures at hand, loaded at [crest]. [place]: each one's centre and size. */
@Composable
internal fun MovingCrests(
    window: SportsCrestWindow<android.graphics.Bitmap>, left: TeamInfo, right: TeamInfo, crest: Dp, modifier: Modifier,
    place: DrawScope.(Int) -> Pair<Offset, Float>,
) {
    val px = with(LocalDensity.current) { crest.roundToPx() }
    val images = listOf(movingCrest(window, left, px), movingCrest(window, right, px))
    Spacer(modifier.drawBehind {
        images.forEachIndexed { side, image ->
            image.value?.let { val (centre, size) = place(side); drawCrest(it, centre, size) }
        }
    })
}
