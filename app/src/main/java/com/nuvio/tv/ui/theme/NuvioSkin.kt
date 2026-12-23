// theme-check: off: the table of each theme's own colours
package com.nuvio.tv.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.domain.model.AppSkin

/*
 * Themes (docs/THEMES.md): everything that differs between Classic, Glass, Material and any later theme is in a
 * [NuvioSkin]. Screens never ask which theme is on: they read the tokens (NuvioTheme.colors) and draw with the shared
 * pieces in ui/components/SkinSurfaces.kt, which read the skin. A new theme is one more function below, and an AppSkin.
 */

/** What a floating panel (dialog, menu, drawer, side menu) is made of; null in a [NuvioSkin] = the plain card. */
@Immutable
data class SkinPanel(
    /** Fill while nothing blurred is behind it: dark enough to read on anything. */
    val fill: Brush,
    /** Tint over the blurred copy of the page. */
    val fillOverFrost: Brush,
    /** Fill of a panel that stays on screen over a moving page (the side menu's pill), never blurred. */
    val fillResting: Brush,
    /** Fill of a panel that is part of a page (Settings' frame). */
    val fillInPage: Brush,
    /** The edge. */
    val rim: Brush,
    /** Light falling on the panel, over its fill; null: none. */
    val sheen: Brush? = null,
    /** Take one blurred copy of the page when the panel opens (never live; off in Performance Mode). */
    val frost: Boolean = false
)

/** Fill and ink of a highlighted entry whose text changes colour with it (menus, the side menu). */
@Immutable
data class SkinNavEntry(val fill: Color, val content: Color)

/** The redesigned Live TV pages' greys ([com.nuvio.tv.livetv.mui.Mui]). */
@Immutable
data class SkinPageColors(val card: Color, val raised: Color, val focus: Color, val line: Color, val track: Color)

/** One theme, worked out for one colour theme. Everything left out is as in Classic. */
@Immutable
class NuvioSkin(
    val id: AppSkin,
    /** The colour theme as this theme draws it. */
    val palette: ThemeColorPalette,
    val border: Color = NuvioPrimitives.neutral750,
    /** Less important text; lighter where the surfaces are. */
    val textSecondary: Color = NuvioPrimitives.neutral400,
    val textTertiary: Color = NuvioPrimitives.neutral550,
    /** Rows and tiles set into a card; null: the page's background colour. */
    val inset: Color? = null,
    /** Settings rows have no fill of their own, and light up in the highlight colour. */
    val softRows: Boolean = false,
    val panel: SkinPanel? = null,
    /** How dark the page gets behind the quick access panel. */
    val drawerScrim: Float = 0.65f,
    /** Corners of the quick access panel. */
    val drawerCorner: Dp = NuvioRadii.tokens.xl,
    /** The highlighted entry of a menu, and the page you are on in the side menu. Null: Classic's colours. */
    val navFocus: SkinNavEntry? = null,
    val navSelected: SkinNavEntry? = null,
    /** The classic side menu floats over the page as one long pill, instead of standing beside it on a bar. */
    val sideMenuPill: Boolean = false,
    /** Icons of the closed side menu; null: Classic's grey. */
    val navIcon: Color? = null,
    /** Buttons over artwork (the top bar's). */
    val overlayButton: Color = Color.Black.copy(alpha = 0.35f),
    /** Light edge on tabs and small buttons; null: none. */
    val controlRim: Color? = null,
    /** The ring on a highlighted button or row, which also lights up in the highlight colour; null: the accent ring only. */
    val controlFocusRing: Color? = null,
    /** Null: the redesigned pages' own greys. */
    val pages: SkinPageColors? = null,
    /** What a page is painted with, from its background and accent colours. */
    val page: (background: Color, accent: Color, accent2: Color) -> Brush = { background, _, _ -> SolidColor(background) },
    /** The font of titles and headings; null: the one picked in Settings. */
    val headings: FontFamily? = null
)

object NuvioSkins {
    fun of(id: AppSkin, palette: ThemeColorPalette): NuvioSkin = when (id) {
        AppSkin.CLASSIC -> classic(palette)
        AppSkin.GLASS -> glass(palette)
        AppSkin.MATERIAL -> material(palette)
    }

    fun classic(palette: ThemeColorPalette) = NuvioSkin(AppSkin.CLASSIC, palette)

    /**
     * Clear glass, after Apple TV: what is behind shows through in its own colours, a light veil and a bright edge make
     * it a surface, and the highlight is white. The veils are colours with an alpha, dark enough for white text.
     */
    private fun glass(base: ThemeColorPalette): NuvioSkin {
        val light = glassLight(base.secondary)
        // A breath of the page's light in every surface: neutral grey reads as plastic.
        fun tinted(grey: Color, alpha: Float) = lerp(grey, light, 0.45f).copy(alpha = alpha)
        val panel = tinted(Color(0xFF14161F), 0.90f)
        val card = tinted(Color(0xFF5A6278), 0.26f)
        val raised = tinted(Color(0xFF747D96), 0.36f)
        val focus = Color(0xFFB4BCCB).copy(alpha = 0.46f)
        val line = Color(0xFFC3CADB).copy(alpha = 0.22f)
        return NuvioSkin(
            id = AppSkin.GLASS,
            palette = base.copy(
                backgroundElevated = panel,
                backgroundCard = card,
                surface = panel,
                surfaceVariant = raised,
                panel = panel,
                field = Color(0x66080A10),
                menu = panel,
                modal = panel,
                playerOverlay = Color(0xA60A0C12),
                focusBackground = focus
            ),
            border = line,
            textSecondary = Color(0xFFD5DAE6),
            textTertiary = Color(0xFFB0B8C9),
            inset = tinted(Color(0xFF5A6278), 0.18f),
            softRows = true,
            panel = SkinPanel(
                fill = Brush.verticalGradient(listOf(tinted(Color(0xFF242836), 0.88f), tinted(Color(0xFF0D0F16), 0.92f))),
                fillOverFrost = Brush.verticalGradient(listOf(Color(0x4D3A3F4C), Color(0x73101219))),
                fillResting = Brush.verticalGradient(listOf(tinted(Color(0xFFAAB4C8), 0.26f), tinted(Color(0xFF788296), 0.20f))),
                fillInPage = Brush.verticalGradient(listOf(tinted(Color(0xFFAAB4C8), 0.12f), tinted(Color(0xFF8C96AA), 0.08f))),
                // Brightest at the top left, where the light falls, and again at the far corner.
                rim = Brush.linearGradient(
                    0f to Color(0xD9FFFFFF), 0.3f to Color(0x4DFFFFFF), 0.65f to Color(0x2EFFFFFF), 1f to Color(0x8CFFFFFF),
                    start = Offset.Zero, end = Offset.Infinite
                ),
                sheen = Brush.linearGradient(
                    0f to Color(0x29FFFFFF), 0.18f to Color(0x0AFFFFFF), 0.35f to Color.Transparent, 1f to Color(0x0AFFFFFF),
                    start = Offset.Zero, end = Offset.Infinite
                ),
                frost = true
            ),
            drawerScrim = 0.18f,
            drawerCorner = NuvioRadii.tokens.panel,
            navFocus = SkinNavEntry(fill = Color(0xFAFFFFFF), content = Color(0xFF101114)),
            navSelected = SkinNavEntry(fill = Color(0x3DFFFFFF), content = Color.White),
            sideMenuPill = true,
            navIcon = Color(0xE6FFFFFF),
            overlayButton = Color(0x4DAAB4C8),
            controlRim = Color(0x52FFFFFF),
            controlFocusRing = Color.White,
            pages = SkinPageColors(card = card, raised = raised, focus = focus, line = line, track = Color(0x66B4BCCB)),
            // Light in two corners, so the glass has something to show. One gradient, painted in the page's own fill.
            page = { background, _, _ ->
                if (background == Color.Black) SolidColor(background) else Brush.linearGradient(
                    0f to lerp(background, light, 0.60f), 0.38f to lerp(background, light, 0.32f),
                    0.68f to lerp(background, light, 0.16f), 1f to lerp(background, light, 0.46f),
                    start = Offset.Zero, end = Offset.Infinite
                )
            }
        )
    }

    /** The colour of the light on Glass's pages: the accent, or a cool blue where that is white or grey. */
    private fun glassLight(accent: Color): Color = when {
        accent.isGrey() -> Color(0xFF3F6CC8)
        accent.luminance() > 0.5f -> lerp(accent, Color.Black, 0.35f)
        else -> accent
    }

    /**
     * Material 3 Expressive, after m3-home (docs/THEMES.md): every colour is a tone of the accent's hue. Solid, with no
     * edges; the highlight is a filled shape in the light tone.
     */
    private fun material(base: ThemeColorPalette): NuvioSkin {
        val tones = MaterialTones(if (base.secondary.isGrey()) MaterialTones.DEFAULT_HUE else base.secondary.hue())
        val line = tones.outline.copy(alpha = 0.35f)
        return NuvioSkin(
            id = AppSkin.MATERIAL,
            palette = base.copy(
                secondary = tones.primary,
                secondaryVariant = tones.tertiary,
                onSecondary = tones.onPrimary,
                onSecondaryVariant = tones.onPrimary,
                accentGradient = listOf(tones.primary),
                focusRing = tones.primary,
                focusRingGradient = listOf(tones.primary),
                focusBackground = tones.primaryContainer,
                background = tones.surface,
                backgroundElevated = tones.surfaceContainer,
                backgroundCard = tones.surfaceHigh,
                surface = tones.surfaceContainer,
                surfaceVariant = tones.surfaceHighest,
                panel = tones.surfaceContainer,
                field = tones.surfaceHigh,
                menu = tones.surfaceContainer,
                modal = tones.surfaceContainer,
                playerOverlay = tones.surface.copy(alpha = 0.85f)
            ),
            border = line,
            textSecondary = tones.onSurfaceVariant,
            textTertiary = tones.outline,
            inset = tones.surfaceHigh,
            softRows = true,
            panel = SolidColor(tones.surfaceContainer).let { solid ->
                SkinPanel(solid, solid, solid, solid, rim = SolidColor(Color.Transparent))
            },
            drawerScrim = 0.6f,
            drawerCorner = 28.dp,
            navFocus = SkinNavEntry(fill = tones.primary, content = tones.onPrimary),
            navSelected = SkinNavEntry(fill = tones.secondaryContainer, content = tones.onSecondaryContainer),
            sideMenuPill = true,
            navIcon = tones.onSurfaceVariant,
            overlayButton = tones.surfaceContainer.copy(alpha = 0.92f),
            controlFocusRing = tones.primary,
            pages = SkinPageColors(
                card = tones.surfaceContainer, raised = tones.surfaceHigh, focus = tones.primaryContainer,
                line = line, track = tones.surfaceHighest
            ),
            headings = RobotoFlexFamily
        )
    }
}
