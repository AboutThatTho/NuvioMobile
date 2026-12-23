package com.nuvio.tv.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.tv.material3.Border
import com.nuvio.tv.core.performance.PerformanceMode
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * The surfaces a theme (NuvioSkin) draws its own way. Every panel, menu, drawer and control goes through one of
 * these, so a new theme changes them all at once: docs/THEMES.md, and docs/THEME_SURFACES.md for where they are used.
 */

/** Where a panel sits, which decides what a see-through one shows. */
enum class SkinPanelKind {
    /** Opens over a page (a dialog, a drawer): over one blurred copy of it. */
    FLOATING,
    /** Stays over a page that moves under it (the side menu's pill): see-through, nothing blurred. */
    RESTING,
    /** Opens beside a playing picture (the player's side panels): see-through but dark, as there is no copy of a video. */
    OVER_VIDEO,
    /** Part of its page (Settings' frame): the page's own paint shows through. */
    IN_PAGE
}

/**
 * The body of a panel: clipped to [shape], filled and edged as the theme draws panels. Classic: [fill] with a
 * [border] line. Glass: see-through with a light rim, as [kind] says.
 */
@Composable
fun Modifier.skinPanel(
    shape: Shape,
    fill: Color = NuvioTheme.colors.BackgroundElevated,
    border: Color? = NuvioTheme.colors.Border,
    borderWidth: Dp = NuvioTheme.spacing.hairline,
    kind: SkinPanelKind = SkinPanelKind.FLOATING
): Modifier {
    val panel = NuvioTheme.skin.panel
    if (panel == null) {
        val filled = this.clip(shape).background(fill, shape)
        return if (border == null) filled else filled.border(borderWidth, border, shape)
    }
    // Pure Black Surfaces: black stays black, only the rim is the theme's.
    if (NuvioTheme.colors.blackSurfaces) return this.clip(shape).background(fill, shape).border(borderWidth, panel.rim, shape)
    if (kind != SkinPanelKind.FLOATING) {
        val still = when (kind) {
            SkinPanelKind.RESTING -> panel.fillResting
            SkinPanelKind.IN_PAGE -> panel.fillInPage
            else -> panel.fill
        }
        return this.clip(shape).background(still, shape).border(borderWidth, panel.rim, shape)
    }

    val frost by rememberFrost(enabled = panel.frost && !PerformanceMode.active.value)
    val fade = remember { Animatable(0f) }
    LaunchedEffect(frost) { if (frost != null) fade.animateTo(1f, tween(FROST_FADE_MS)) else fade.snapTo(0f) }
    var position by remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { position = it.positionOnScreen() }
        .clip(shape)
        .drawBehind {
            val behind = frost
            val shown = if (behind == null) 0f else fade.value
            if (shown < 1f) drawRect(panel.fill)
            if (behind != null && shown > 0f) {
                // The part of the copy that is under the panel, so it lines up with the page around it.
                translate(behind.origin.x - position.x, behind.origin.y - position.y) {
                    drawImage(behind.image, dstOffset = IntOffset.Zero, dstSize = behind.size, alpha = shown)
                }
                drawRect(panel.fillOverFrost, alpha = shown)
            }
        }
        .border(borderWidth, panel.rim, shape)
}

/** True for what opens from Quick Settings: its pop-ups are drawn like the panel itself, dark and slightly see-through. */
val LocalDarkPanels = staticCompositionLocalOf { false }

/** The Classic fill of a panel or dialog: black and slightly see-through under [LocalDarkPanels], so its solid buttons stand out. */
@Composable
fun panelFill(): Color =
    if (LocalDarkPanels.current) Color.Black.copy(alpha = 0.86f) // theme-check: ok: the owner's choice for Quick Settings, whatever the colours
    else NuvioTheme.colors.BackgroundElevated

/** The edge of a small control (tab, tile, top bar button): the theme's light rim, or [classic]. */
@Composable
fun skinControlBorder(shape: Shape, classic: Border = Border.None): Border =
    NuvioTheme.skin.controlRim?.let { Border(BorderStroke(NuvioTheme.spacing.hairline, it), shape = shape) } ?: classic

/** Fill of a highlighted button, row or tile whose own look only gains a ring: the theme's highlight, or [classic]. */
@Composable
fun skinFocusFill(classic: Color): Color =
    if (NuvioTheme.skin.controlFocusRim != null) NuvioTheme.colors.FocusBackground else classic

/**
 * Edge of a highlighted button, row or tile: the theme's light rim, or the accent ring. Artwork keeps the ring, and
 * so does a control that is [filled] with a solid colour: its fill doesn't show that it is highlighted.
 */
@Composable
fun skinControlRing(width: Dp, alpha: Float = 1f, filled: Boolean = false): BorderStroke =
    NuvioTheme.skin.controlFocusRim?.takeUnless { filled }?.let { BorderStroke(NuvioTheme.spacing.hairline, it.copy(alpha = it.alpha * alpha)) }
        ?: NuvioTheme.focusRing.border(width, alpha)

/** Fill of a side menu entry that is highlighted, or the page you are on: the theme's, or [classic]. */
@Composable
fun skinNavFill(focused: Boolean, classic: Color, selected: Boolean = false): Color =
    skinNavEntry(focused, selected)?.fill ?: classic

/** Text and icon of a side menu entry that is highlighted, or the page you are on: the theme's, or [classic]. */
@Composable
fun skinNavContent(focused: Boolean, classic: Color, selected: Boolean = false): Color =
    skinNavEntry(focused, selected)?.content ?: classic

@Composable
private fun skinNavEntry(focused: Boolean, selected: Boolean) = when {
    focused -> NuvioTheme.skin.navFocus
    selected -> NuvioTheme.skin.navSelected
    else -> null
}

private const val FROST_FADE_MS = 220
