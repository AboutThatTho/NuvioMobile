// theme-check: off: works out a theme's own colours
package com.nuvio.tv.ui.theme

import androidx.compose.ui.graphics.Color

/** 0 to 360. */
internal fun Color.hue(): Float {
    val max = maxOf(red, green, blue)
    val range = max - minOf(red, green, blue)
    if (range == 0f) return 0f
    val sixth = when (max) {
        red -> (green - blue) / range
        green -> (blue - red) / range + 2f
        else -> (red - green) / range + 4f
    }
    return (sixth * 60f + 360f) % 360f
}

/** White, black, or too grey to have a hue worth using. */
internal fun Color.isGrey(): Boolean = maxOf(red, green, blue) - minOf(red, green, blue) < 0.12f

/**
 * The dark Material scheme of one [hue]. The recipe is M3Style.seed from m3-home
 * (https://github.com/saranshma/m3-home, MIT, assets/licenses/m3_home_NOTICE.md).
 */
internal class MaterialTones(hue: Float) {
    val primary = Color.hsl(hue, .90f, .82f)
    val onPrimary = Color.hsl(hue, .60f, .20f)
    val primaryContainer = Color.hsl(hue, .42f, .32f)
    val secondaryContainer = Color.hsl(hue, .18f, .28f)
    val onSecondaryContainer = Color.hsl(hue, .55f, .92f)
    val tertiary = Color.hsl((hue + 60f) % 360f, .90f, .80f)
    val surface = Color.hsl(hue, .14f, .06f)
    val surfaceContainer = Color.hsl(hue, .12f, .105f)
    val surfaceHigh = Color.hsl(hue, .10f, .15f)
    val surfaceHighest = Color.hsl(hue, .09f, .20f)
    val onSurfaceVariant = Color.hsl(hue, .10f, .78f)
    val outline = Color.hsl(hue, .06f, .58f)

    companion object {
        /** Used where the accent is white or grey. */
        const val DEFAULT_HUE = 252f
    }
}
