// theme-check: off: the table of each theme's own colours
package com.nuvio.tv.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import com.nuvio.tv.domain.model.AppSkin

/*
 * Themes (docs/THEMES.md): everything that differs between Classic, Glass and any later theme is in a [NuvioSkin].
 * Screens never ask which theme is on: they read the tokens (NuvioTheme.colors) and draw with the shared pieces in
 * ui/components/SkinSurfaces.kt, which read the skin. A new theme is one more [NuvioSkin] below, and an AppSkin.
 */

/** What a floating panel (dialog, menu, drawer, side menu) is made of; null in a [NuvioSkin] = the plain card. */
@Immutable
data class SkinPanel(
    /** Fill while nothing blurred is behind it: see-through, dark enough to read on anything. */
    val fill: Brush,
    /** Tint over the blurred copy of the page. */
    val fillOverFrost: Brush,
    /** Fill of a panel that stays on screen over a moving page (the side menu's pill), never blurred. */
    val fillResting: Brush,
    /** Fill of a panel that is part of a page (Settings' frame): the page's own paint shows through it. */
    val fillInPage: Brush,
    /** The light edge. */
    val rim: Brush,
    /** Take one blurred copy of the page when the panel opens (never live; off in Performance Mode). */
    val frost: Boolean
)

/** Fill and ink of an entry in the side menu. */
@Immutable
data class SkinNavEntry(val fill: Color, val content: Color)

/** The redesigned Live TV pages' greys ([com.nuvio.tv.livetv.mui.Mui]). */
@Immutable
data class SkinPageColors(val card: Color, val raised: Color, val focus: Color, val line: Color, val track: Color)

/** One theme. */
@Immutable
class NuvioSkin(
    val id: AppSkin,
    /** The surface colours of a colour theme as this theme draws them. */
    val surfaces: (ThemeColorPalette) -> ThemeColorPalette = { it },
    val border: Color = NuvioPrimitives.neutral750,
    /** Rows and tiles set into a card; null: the page's background colour. */
    val inset: Color? = null,
    /** Settings rows light up in the highlight colour, with no ring and no fill of their own. */
    val softRows: Boolean = false,
    val panel: SkinPanel? = null,
    /** How dark the page gets behind the quick access panel. */
    val drawerScrim: Float = 0.65f,
    /** Corners of the quick access panel. */
    val drawerCorner: Dp = NuvioRadii.tokens.xl,
    /** The side menu's highlighted entry, and the page you are on. Null: the side menu's own colours. */
    val navFocus: SkinNavEntry? = null,
    val navSelected: SkinNavEntry? = null,
    /** The classic side menu floats as one long pill instead of standing against the edge. */
    val sideMenuPill: Boolean = false,
    /** Buttons over artwork (the top bar's). */
    val overlayButton: Color = Color.Black.copy(alpha = 0.35f),
    /** Light edge on tabs and small buttons; null: none. */
    val controlRim: Color? = null,
    /** Light edge on a highlighted button or row, which then lights up in the highlight colour; null: the accent ring. */
    val controlFocusRim: Color? = null,
    /** Null: the redesigned pages' own greys. */
    val pages: SkinPageColors? = null,
    /** What a page is painted with, from its background and accent colours. */
    val page: (background: Color, accent: Color, accent2: Color) -> Brush = { background, _, _ -> SolidColor(background) }
)

object NuvioSkins {
    val Classic = NuvioSkin(AppSkin.CLASSIC)

    // Neutral smoked glass, whatever the colour theme: that one still colours the accents, rings and progress.
    // These are greys with an alpha, not white with a small one: `Card.copy(alpha = 0.8f)` stays dark.
    private val glassPanel = Color(0xE01C1C21)
    private val glassCard = Color(0x803C3C46)
    private val glassRaised = Color(0x99484852)
    private val glassFocus = Color(0xB3707079)
    private val glassLine = Color(0xFF55555E).copy(alpha = 0.55f)

    val Glass = NuvioSkin(
        id = AppSkin.GLASS,
        surfaces = {
            it.copy(
                backgroundElevated = glassPanel,
                backgroundCard = glassCard,
                surface = glassPanel,
                surfaceVariant = glassRaised,
                panel = glassPanel,
                field = Color(0x8026262C),
                menu = glassPanel,
                modal = glassPanel,
                playerOverlay = Color(0xB3101014),
                focusBackground = glassFocus
            )
        },
        border = glassLine,
        inset = Color(0x4D0E0E12),
        softRows = true,
        panel = SkinPanel(
            fill = Brush.verticalGradient(listOf(Color(0xE62A2A31), Color(0xEB151518))),
            fillOverFrost = Brush.verticalGradient(listOf(Color(0xA62C2C34), Color(0xC4141418))),
            fillResting = Brush.verticalGradient(listOf(Color(0xB32C2C34), Color(0xBF161619))),
            fillInPage = Brush.verticalGradient(listOf(Color(0x8C2C2C34), Color(0x991A1A1F))),
            // Brightest at the top left, where the light falls, and again a little at the far corner.
            rim = Brush.linearGradient(
                0f to Color(0x8CFFFFFF), 0.35f to Color(0x38FFFFFF), 0.7f to Color(0x24FFFFFF), 1f to Color(0x52FFFFFF),
                start = Offset.Zero, end = Offset.Infinite
            ),
            frost = true
        ),
        drawerScrim = 0.35f,
        drawerCorner = NuvioRadii.tokens.panel,
        navFocus = SkinNavEntry(fill = Color(0xF2FFFFFF), content = Color(0xFF141416)),
        navSelected = SkinNavEntry(fill = Color(0x2EFFFFFF), content = Color.White),
        sideMenuPill = true,
        overlayButton = Color(0x7326262C),
        controlRim = Color(0x2EFFFFFF),
        controlFocusRim = Color(0x59FFFFFF),
        pages = SkinPageColors(
            card = Color(0xA62A2A31), raised = Color(0xB33A3A43), focus = Color(0xCC5E5E68),
            line = glassLine, track = Color(0x99606069)
        ),
        // A faint light in two corners, so the glass has something to show. One gradient, painted in the page's own
        // fill: no extra layer.
        page = { background, accent, accent2 ->
            // The white theme's light is fainter: at full strength it reads as grey haze.
            val k = if (accent.luminance() > 0.5f) 0.45f else 1f
            if (background == Color.Black) SolidColor(background) else Brush.linearGradient(
                0f to lerp(background, accent, 0.18f * k), 0.45f to lerp(background, accent, 0.04f * k),
                0.65f to background, 1f to lerp(background, accent2, 0.13f * k),
                start = Offset.Zero, end = Offset.Infinite
            )
        }
    )

    fun of(id: AppSkin): NuvioSkin = when (id) {
        AppSkin.CLASSIC -> Classic
        AppSkin.GLASS -> Glass
    }
}
