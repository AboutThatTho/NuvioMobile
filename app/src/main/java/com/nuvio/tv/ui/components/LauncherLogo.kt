package com.nuvio.tv.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AppIconOption
import com.nuvio.tv.launcher.AppIconSplash
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The start-up animation's canvas, and the box its last frame (the logo with LAUNCHER under it) fills, centred.
private const val CANVAS = 1536f
private const val LOGO_W = 1096f
private const val LOGO_H = 352f

/** Width of the logo as a share of the start-up animation's width (for a box cropped like the animation). */
const val LAUNCHER_LOGO_WIDTH_FRACTION = LOGO_W / CANVAS

/** The Nuvio Launcher logo: the start-up animation's last frame, in [option]'s colours, sized by its height or width. */
@Composable
fun LauncherLogo(
    modifier: Modifier = Modifier,
    option: AppIconOption = AppIconOption.ORIGINAL,
    colouredLauncher: Boolean? = null
) {
    val context = LocalContext.current
    val coloured = colouredLauncher ?: remember(context) { AppIconSplash.launcherFollowsColour(context) }
    val composition by produceState<LottieComposition?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching { LottieCompositionFactory.fromRawResSync(context.applicationContext, R.raw.splash).value }
                .getOrNull()
        }
    }
    val drawable = remember(composition, option, coloured) {
        composition?.let {
            LottieDrawable().apply {
                setComposition(it)
                AppIconSplash.apply(context, this, option, coloured)
                progress = 1f
            }
        }
    }
    val description = stringResource(R.string.cd_nuvio_logo)
    Spacer(
        modifier
            .aspectRatio(LOGO_W / LOGO_H)
            .semantics { contentDescription = description }
            .drawBehind {
                val logo = drawable ?: return@drawBehind
                val side = CANVAS * size.width / LOGO_W
                logo.setBounds(0, 0, side.toInt(), side.toInt())
                drawIntoCanvas { canvas ->
                    canvas.save()
                    canvas.translate((size.width - side) / 2f, (size.height - side) / 2f)
                    logo.draw(canvas.nativeCanvas)
                    canvas.restore()
                }
            }
    )
}

/** [LauncherLogo] in the chosen icon colour as a PNG, for the pages a phone opens. Null if it can't be drawn; call off the main thread. */
fun launcherLogoPng(context: Context, widthPx: Int): ByteArray? = runCatching {
    val app = context.applicationContext
    val composition = LottieCompositionFactory.fromRawResSync(app, R.raw.splash).value ?: return null
    val logo = LottieDrawable().apply {
        setComposition(composition)
        AppIconSplash.apply(app, this, AppIconSplash.selectedOption(app), AppIconSplash.launcherFollowsColour(app))
        progress = 1f
    }
    val bitmap = Bitmap.createBitmap(widthPx, (widthPx * LOGO_H / LOGO_W).toInt(), Bitmap.Config.ARGB_8888)
    val side = CANVAS * widthPx / LOGO_W
    logo.setBounds(0, 0, side.toInt(), side.toInt())
    Canvas(bitmap).apply { translate((bitmap.width - side) / 2f, (bitmap.height - side) / 2f) }.let(logo::draw)
    ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}.getOrNull()
