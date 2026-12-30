package com.nuvio.tv.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import com.nuvio.tv.ui.theme.NuvioComponents

val LocalLandscapePosterMode = staticCompositionLocalOf { false }
val LocalAlwaysBackdropWithLogo = staticCompositionLocalOf { false }

@Immutable
data class PosterCardStyle(
    val width: Dp = NuvioComponents.tokens.posterCard.width,
    val height: Dp = NuvioComponents.tokens.posterCard.height,
    val cornerRadius: Dp = NuvioComponents.tokens.posterCard.cornerRadius,
    val focusedBorderWidth: Dp = NuvioComponents.tokens.posterCard.focusedBorderWidth,
    val focusedScale: Float = NuvioComponents.tokens.posterCard.focusedScale,
    /** How wide the card is when Landscape Posters is on; null: as wide as the poster is tall. */
    val wide: Dp? = null
) {
    val aspectRatio: Float
        get() = width.value / height.value
    val landscapeWidth: Dp
        get() = wide ?: height
}

object PosterCardDefaults {
    val Style = PosterCardStyle()
}
