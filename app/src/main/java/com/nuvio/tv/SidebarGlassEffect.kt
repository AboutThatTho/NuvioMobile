package com.nuvio.tv

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.components.artwork.CONTROL_ALPHA
import com.nuvio.tv.ui.theme.NuvioTheme
import dev.chrisbanes.haze.HazeEffectScope
import dev.chrisbanes.haze.HazeTint

private val LIGHT_GLASS_BLUR = 44.dp
internal val LIGHT_GLASS_DIM = Color(0xFFC7C7C7) // theme-check: ok: how much the light glass dims, not a theme colour
internal val LIGHT_GLASS_LIMIT = Color(0xFF818181) // theme-check: ok: how much the light glass dims, not a theme colour

/** The live blur behind the side menu as dark or [light] glass; light is dimmed only as far as white text needs. */
internal fun HazeEffectScope.applySidebarGlass(light: Boolean, behind: Color, progress: Float = 1f) {
    if (light) {
        backgroundColor = behind
        tints = listOf(
            HazeTint(lerp(Color.White, LIGHT_GLASS_DIM, progress), BlendMode.Modulate), // theme-check: ok: white leaves the page as it is
            HazeTint(lerp(Color.White, LIGHT_GLASS_LIMIT, progress), BlendMode.Darken) // theme-check: ok: white leaves the page as it is
        )
    } else {
        backgroundColor = Color.Unspecified
        tints = emptyList()
    }
}

internal fun sidebarPanelBlur(light: Boolean, default: Dp): Dp =
    if (light) LIGHT_GLASS_BLUR else default

@Composable
internal fun sidebarGlassColor(light: Boolean, default: Color): Color =
    if (light) NuvioTheme.colors.TextPrimary.copy(alpha = CONTROL_ALPHA) else default
