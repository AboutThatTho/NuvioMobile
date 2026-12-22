package com.nuvio.tv.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.nuvio.tv.ui.theme.NuvioPrimitives
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlin.math.abs

/**
 * Music's colours (docs/THEME.md). Page, cards, borders, text and errors are Nuvio's theme; only the accents are
 * Music's own, so its violet and teal stay the same whichever theme is picked.
 */
internal object MusicPalette {
    val background: Color
        @Composable
        @ReadOnlyComposable
        get() = NuvioTheme.colors.Background
    /** The top of the page behind the tabs. */
    val backgroundTop: Color
        @Composable
        @ReadOnlyComposable
        get() = NuvioTheme.colors.Background
    val surface: Color
        @Composable
        @ReadOnlyComposable
        get() = NuvioTheme.colors.BackgroundElevated
    val surfaceRaised: Color
        @Composable
        @ReadOnlyComposable
        get() = NuvioTheme.colors.BackgroundCard
    val surfaceFocused: Color
        @Composable
        @ReadOnlyComposable
        get() = NuvioTheme.colors.FocusBackground
    val border: Color
        @Composable
        @ReadOnlyComposable
        get() = NuvioTheme.colors.Border
    /** The ring round a focused card or row. */
    val focusRing: Color
        @Composable
        @ReadOnlyComposable
        get() = NuvioTheme.colors.FocusRing
    val text: Color
        @Composable
        @ReadOnlyComposable
        get() = NuvioTheme.colors.TextPrimary
    val textSecondary: Color
        @Composable
        @ReadOnlyComposable
        get() = NuvioTheme.colors.TextSecondary
    val textMuted: Color
        @Composable
        @ReadOnlyComposable
        get() = NuvioTheme.colors.TextTertiary
    val error: Color
        @Composable
        @ReadOnlyComposable
        get() = NuvioTheme.colors.Error

    val accent = Color(0xFFA78BFA) // theme-check: ok (Music's own violet)
    val accentPurple = Color(0xFF7C3AED) // theme-check: ok (Music's own violet, deeper)
    /** The accent as a quiet fill: the playing row, a chosen tab, an icon's circle. */
    val accentSoft = Color(0xFF231A33) // theme-check: ok (Music's own violet, dimmed)
    val accentTeal = Color(0xFF5EEAD4) // theme-check: ok (Music's own teal: playing, connected, done)
    val accentCoral = Color(0xFFFB7185) // theme-check: ok (Music's own coral: locked, leave, remove)
}

/** Music's fixed white and black, named for what they're for. */
internal object MusicLook {
    /** Text and icons on artwork, video and coloured buttons; glass fills and hairlines with a low alpha. */
    val OnImage = NuvioPrimitives.white
    /** A focused button, as Nuvio's own: white, with dark text. */
    val Focus = NuvioPrimitives.white
    /** Shades over artwork and video, and the black behind a video. */
    val Shade = NuvioPrimitives.black
    /** The record behind the artwork, and the hole in its middle. */
    val Vinyl = NuvioPrimitives.neutral950
    /** A QR code's background: phones read it best on plain white. */
    val QrPaper = NuvioPrimitives.white
}

/** The light an album without a picture wears (and the hero's wash), built round Music's accents. */
private val MusicAuroraPairs = listOf(
    MusicPalette.accentPurple to NuvioPrimitives.info,
    MusicPalette.accentCoral to NuvioPrimitives.amber300,
    MusicPalette.accentTeal to NuvioPrimitives.blue300,
    MusicPalette.accent to NuvioPrimitives.rose300,
    NuvioPrimitives.amber300 to NuvioPrimitives.red500,
    NuvioPrimitives.green300 to NuvioPrimitives.tmdb
)

/** Deterministic album colours, so a shelf always wears the same light. */
internal fun musicAuroraColors(seed: String?): Pair<Color, Color> {
    val index = abs((seed ?: "nuvio").hashCode()) % MusicAuroraPairs.size
    return MusicAuroraPairs[index]
}
