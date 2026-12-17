package com.nuvio.tv.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.nuvio.tv.ui.theme.NuvioColors
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Music's colours (docs/MUSIC_REDESIGN.md, "Look"): Nuvio's, so Music follows Settings → Appearance (accent, AMOLED).
 * The album art adds its own colour on top ([MusicArtColors]).
 */
internal object MusicLook {
    val background: Color @Composable @ReadOnlyComposable get() = NuvioColors.Background
    /** The top bar's fade. */
    val backgroundTop: Color @Composable @ReadOnlyComposable get() = NuvioColors.BackgroundElevated
    val surface: Color @Composable @ReadOnlyComposable get() = NuvioColors.BackgroundCard
    val surfaceRaised: Color @Composable @ReadOnlyComposable get() = NuvioColors.SurfaceVariant
    val surfaceFocused: Color @Composable @ReadOnlyComposable get() = NuvioTheme.colors.FocusBackground
    val border = NuvioColors.Border
    val text = NuvioColors.TextPrimary
    val textSecondary = NuvioColors.TextSecondary
    val textMuted = NuvioColors.TextTertiary
    /** The user's theme colour: selection, progress, what's playing. */
    val accent: Color @Composable @ReadOnlyComposable get() = NuvioColors.Secondary
    /** A row or chip marked with the accent (the current song, a selected filter). */
    val accentSoft: Color @Composable @ReadOnlyComposable get() = NuvioColors.Secondary.copy(alpha = 0.18f)
    /** Done, connected, saved. */
    val positive = NuvioColors.Success
    /** Errors, locked, destructive actions. */
    val error = NuvioColors.Error
}
