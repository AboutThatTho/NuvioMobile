// theme-check: off: works out a theme's own colours
package com.nuvio.tv.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/*
 * A theme's colours, written down as values (docs/THEMES.md). A colour is either typed in or worked out from the accent
 * picked in Settings, and there is no code in a theme: only these.
 */

/** One colour of a theme. */
@Immutable
sealed interface SkinTone {
    /** The same whatever the accent is. */
    data class Fixed(val color: Color) : SkinTone

    /** The accent, lightened until it can be seen on a nearly black page. */
    data object Accent : SkinTone

    /** The accent's ring, lightened the same way. */
    data object Ring : SkinTone

    /** A tone of the accent's hue, [turn] degrees further round the colour wheel. */
    data class Hue(val saturation: Float, val lightness: Float, val turn: Float = 0f) : SkinTone

    /**
     * The accent's hue as Android's Material works it out: [chroma] is how colourful (0 is grey, 48 vivid) and [tone] how
     * light (0 black, 100 white), the same to the eye for every accent. [turn] as in [Hue].
     */
    data class Pastel(val chroma: Float, val tone: Float, val turn: Float = 0f) : SkinTone

    /** [part] of the way from one colour to the other. */
    data class Mix(val from: SkinTone, val to: SkinTone, val part: Float) : SkinTone

    /** [tone] at another strength. */
    data class Clear(val tone: SkinTone, val alpha: Float) : SkinTone
}

/** A colour, or several running into each other: from the top down, or from corner to corner ([diagonal]). */
@Immutable
data class SkinPaint(val stops: List<Pair<Float, SkinTone>>, val diagonal: Boolean = false) {
    constructor(tone: SkinTone) : this(listOf(0f to tone))
    constructor(top: SkinTone, bottom: SkinTone) : this(listOf(0f to top, 1f to bottom))
}

/** The page's background, lit in places: how much of [light] is mixed in, from corner to corner. */
@Immutable
data class SkinPageLight(val light: Color, val stops: List<Pair<Float, Float>>) {
    /** Pure Black stays black. */
    fun brush(background: Color): Brush =
        if (background == Color.Black) SolidColor(background)
        else Brush.linearGradient(*stops.map { (at, part) -> at to lerp(background, light, part) }.toTypedArray(), start = Offset.Zero, end = Offset.Infinite)
}

/** Works out a theme's [SkinTone]s for one accent. */
internal class SkinToneMixer(private val base: ThemeColorPalette) {
    // White and grey have no hue to follow.
    private val hue = if (base.secondary.isGrey()) DEFAULT_HUE else base.secondary.hue()
    private val seenHue = (if (base.secondary.isGrey()) Color.hsl(DEFAULT_HUE, .90f, .82f) else base.secondary).seenHue()

    fun color(tone: SkinTone): Color = when (tone) {
        is SkinTone.Fixed -> tone.color
        SkinTone.Accent -> base.secondary.readable()
        SkinTone.Ring -> base.focusRing.readable()
        is SkinTone.Hue -> Color.hsl((hue + tone.turn) % 360f, tone.saturation, tone.lightness)
        is SkinTone.Pastel -> pastel(seenHue + tone.turn, tone.chroma, tone.tone)
        is SkinTone.Mix -> lerp(color(tone.from), color(tone.to), tone.part)
        is SkinTone.Clear -> color(tone.tone).copy(alpha = tone.alpha)
    }

    fun brush(paint: SkinPaint): Brush = brush(paint) { it }

    /** [fix] puts right each of its colours. */
    fun brush(paint: SkinPaint, fix: (Color) -> Color): Brush {
        val stops = paint.stops.map { (at, tone) -> at to fix(color(tone)) }.toTypedArray()
        return when {
            stops.size == 1 -> SolidColor(stops[0].second)
            paint.diagonal -> Brush.linearGradient(*stops, start = Offset.Zero, end = Offset.Infinite)
            else -> Brush.verticalGradient(*stops)
        }
    }

    companion object {
        /** Used where the accent is white or grey. */
        const val DEFAULT_HUE = 252f
    }
}

internal fun Color.readable(bright: Float = 0.30f): Color {
    var c = this
    while (c.luminance() < bright) c = lerp(c, Color.White, 0.08f)
    return c
}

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

/** The hue as the eye sees it (Oklab's), 0 to 360: evenly spread, where [hue] bunches the blues and greens. */
internal fun Color.seenHue(): Float {
    val lab = convert(ColorSpaces.Oklab)
    return (Math.toDegrees(atan2(lab.blue, lab.green).toDouble()).toFloat() + 360f) % 360f
}

/** Oklab's measure of one step of Material's chroma, close enough over all hues and tones. */
private const val CHROMA_STEP = 0.0024f

/** The colour of [hue] at a Material [chroma] and [tone], as colourful as a screen can show it. */
private fun pastel(hue: Float, chroma: Float, tone: Float): Color {
    // A tone is CIE lightness; Oklab's lightness is the cube root of the same brightness.
    val lightness = if (tone > 8f) (tone + 16f) / 116f else cbrt(tone / 903.3f)
    val angle = Math.toRadians(hue.toDouble()).toFloat()
    var strength = chroma * CHROMA_STEP
    while (true) {
        val a = strength * cos(angle)
        val b = strength * sin(angle)
        val l = (lightness + 0.3963378f * a + 0.2158038f * b).pow(3)
        val m = (lightness - 0.1055613f * a - 0.0638542f * b).pow(3)
        val s = (lightness - 0.0894842f * a - 1.2914855f * b).pow(3)
        val rgb = floatArrayOf(
            4.0767417f * l - 3.3077116f * m + 0.2309699f * s,
            -1.2684380f * l + 2.6097574f * m - 0.3413194f * s,
            -0.0041961f * l - 0.7034186f * m + 1.7076147f * s
        )
        if (strength <= 0f || rgb.all { it in 0f..1f })
            return Color(rgb[0].coerceIn(0f, 1f), rgb[1].coerceIn(0f, 1f), rgb[2].coerceIn(0f, 1f), 1f, ColorSpaces.LinearSrgb).convert(ColorSpaces.Srgb)
        strength -= CHROMA_STEP / 2
    }
}

/** This colour's hue at a Material [chroma] and [tone]; a colour with little hue of its own gets less of it. */
internal fun Color.pastelOf(chroma: Float, tone: Float): Color {
    val lab = convert(ColorSpaces.Oklab)
    val own = hypot(lab.green, lab.blue)
    return pastel(seenHue(), chroma * (own / 0.03f).coerceAtMost(1f), tone)
}

/** White, black, or too grey to have a hue worth using. */
internal fun Color.isGrey(): Boolean = maxOf(red, green, blue) - minOf(red, green, blue) < 0.12f
