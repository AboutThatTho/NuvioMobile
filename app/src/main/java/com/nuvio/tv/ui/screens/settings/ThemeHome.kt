package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.mobile.touchSizeAt
import com.nuvio.tv.ui.components.NuvioButtonLook
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.components.NuvioSwitch
import com.nuvio.tv.ui.components.SkinPanelKind
import com.nuvio.tv.ui.components.nuvioRowLook
import com.nuvio.tv.ui.components.nuvioTileLook
import com.nuvio.tv.ui.components.skinNavContent
import com.nuvio.tv.ui.components.skinNavFill
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.ThemeColorPalette
import com.nuvio.tv.ui.theme.ThemeColors

/** A small Home in the theme around it, called [name]: drawn only, with the shared parts at a TV's own sizes, made smaller together. */
@Composable
internal fun ThemeHome(name: String, modifier: Modifier = Modifier) {
    val frame = RoundedCornerShape(NuvioTheme.radii.xl)
    BoxWithConstraints(modifier.clearAndSetSemantics { }.aspectRatio(TV_WIDTH / TV_HEIGHT).clip(frame).background(NuvioTheme.colors.Page).border(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border, frame)) {
        val small = Density(LocalDensity.current.density * (maxWidth.value / TV_WIDTH), fontScale = 1f)
        CompositionLocalProvider(LocalDensity provides small, touchSizeAt(small)) {
            Box(Modifier.fillMaxSize()) {
                Scenery(
                    ThemeColors.Violet, ThemeColors.Rose, ThemeColors.Amber,
                    Modifier.align(Alignment.TopEnd).size(700.dp, 390.dp).fadeIntoPage(),
                    // Clear of the menu, on the side it fades out to.
                    flipped = LocalLayoutDirection.current == LayoutDirection.Rtl, sunAt = 0.4f
                )
                SideMenu(Modifier.align(Alignment.CenterStart).padding(start = NuvioTheme.spacing.lg))
                Hero(name, Modifier.padding(start = CONTENT_START, top = 72.dp).width(400.dp))
                Menu(Modifier.align(Alignment.TopEnd).padding(NuvioTheme.spacing.xxl).width(280.dp))
                Cards(Modifier.align(Alignment.BottomStart).padding(start = CONTENT_START, end = NuvioTheme.spacing.xxl, bottom = NuvioTheme.spacing.xl))
            }
        }
    }
}

@Composable
private fun SideMenu(modifier: Modifier) {
    val pill = if (NuvioTheme.skin.sideMenuPill) Modifier.skinPanel(CircleShape, kind = SkinPanelKind.RESTING) else Modifier
    Column(modifier.then(pill).padding(NuvioTheme.spacing.sm), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        listOf(Icons.Filled.Home, Icons.Filled.Search, Icons.Filled.LiveTv, Icons.Filled.VideoLibrary, Icons.Filled.Settings).forEachIndexed { i, icon ->
            val here = i == 0
            Box(
                Modifier.size(44.dp).background(if (here) skinNavFill(false, NuvioTheme.colors.FocusBackground, selected = true) else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon, null, Modifier.size(NuvioTheme.spacing.xl),
                    tint = if (here) skinNavContent(false, NuvioTheme.colors.TextPrimary, selected = true) else NuvioTheme.skin.navIcon ?: NuvioTheme.colors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun Hero(name: String, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)) {
    Text(name, style = MaterialTheme.typography.displaySmall, color = NuvioTheme.colors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(
        listOf(R.string.genre_adventure, R.string.genre_fantasy, R.string.genre_family).map { stringResource(it) }.joinToString("  ·  "),
        style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary
    )
    Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        NuvioButtonLook(stringResource(R.string.hero_play), false, icon = Icons.Filled.PlayArrow, primary = true)
        NuvioButtonLook(stringResource(R.string.tmdb_details_title), false)
    }
}

/** An open menu: a highlighted button, a highlighted row and one at rest. */
@Composable
private fun Menu(modifier: Modifier) = Column(
    modifier.skinPanel(RoundedCornerShape(NuvioTheme.skin.parts.dialogCorner), kind = SkinPanelKind.OVER_VIDEO).padding(NuvioTheme.skin.parts.panelRoom),
    verticalArrangement = Arrangement.spacedBy(NuvioTheme.skin.parts.menuGap)
) {
    NuvioButtonLook(stringResource(R.string.nav_settings), true, Modifier.fillMaxWidth())
    MenuRow(true) { NuvioSwitch(true) }
    MenuRow(false) { NuvioSwitch(false) }
}

@Composable
private fun MenuRow(lit: Boolean, end: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().nuvioRowLook(lit, rest = NuvioTheme.colors.BackgroundCard).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.md),
    verticalAlignment = Alignment.CenterVertically
) {
    Text(
        stringResource(if (lit) R.string.playback_section_subtitles else R.string.playback_section_up_next), Modifier.weight(1f),
        style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
    )
    end()
}

@Composable
private fun Cards(modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
    NuvioSectionHeading(stringResource(R.string.continue_watching))
    Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)) {
        SHOWS.forEachIndexed { i, (genre, colors) ->
            Column(Modifier.weight(1f).nuvioTileLook(i == 0, RoundedCornerShape(NuvioTheme.radii.lg), NuvioTheme.colors.BackgroundCard)) {
                Box(Modifier.fillMaxWidth().height(104.dp)) {
                    Scenery(colors[0], colors[1], colors[2], Modifier.fillMaxSize(), flipped = i % 2 == 1)
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.75f - i * 0.15f).height(NuvioTheme.spacing.xs).background(NuvioTheme.colors.Secondary))
                }
                Column(Modifier.padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm)) {
                    Text(stringResource(genre), style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.nav_series), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = 1)
                }
            }
        }
    }
}

/** A made-up film's picture: hills under a low sun, from [sky] down through [glow] to [sun]. */
@Composable
private fun Scenery(sky: ThemeColorPalette, glow: ThemeColorPalette, sun: ThemeColorPalette, modifier: Modifier, flipped: Boolean = false, sunAt: Float = 0.62f) {
    val night = NuvioTheme.colors.BackgroundElevated
    Box(modifier.drawWithCache {
        val (w, h) = size
        val dusk = Brush.verticalGradient(0f to lerp(sky.secondaryVariant, night, 0.35f), 0.45f to glow.secondary, 0.8f to sun.focusRing)
        val halo = Brush.radialGradient(listOf(sun.focusRing.copy(alpha = 0.9f), Color.Transparent), Offset(w * sunAt, h * 0.5f), h * 0.45f)
        val hills = HILLS.map { (from, curve, to) ->
            Path().apply {
                moveTo(0f, h * from)
                cubicTo(w * 0.25f, h * (from - curve), w * 0.4f, h * (from + curve), w * 0.6f, h * (from + to) / 2f)
                cubicTo(w * 0.75f, h * (to - curve), w * 0.9f, h * (to - curve / 2f), w, h * to)
                lineTo(w, h); lineTo(0f, h); close()
            }
        }
        onDrawBehind {
            scale(if (flipped) -1f else 1f, 1f) {
                drawRect(dusk)
                drawRect(halo)
                drawCircle(lerp(sun.focusRing, Color.White, 0.6f), h * 0.12f, Offset(w * sunAt, h * 0.5f)) // theme-check: ok: the sun in a drawn picture
                hills.forEachIndexed { i, hill -> drawPath(hill, lerp(glow.secondaryVariant, lerp(sky.secondaryVariant, Color.Black, 0.75f), (i + 1f) / hills.size)) } // theme-check: ok: a drawn picture's shade
            }
        }
    })
}

/** The picture runs out into the page, whatever the page is painted with. */
private fun Modifier.fadeIntoPage() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
    val fromStart = if (layoutDirection == LayoutDirection.Ltr) 0f to size.width * 0.7f else size.width to size.width * 0.3f
    val side = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), fromStart.first, fromStart.second) // theme-check: ok: a mask, never seen
    val down = Brush.verticalGradient(0.35f to Color.Black, 1f to Color.Transparent) // theme-check: ok: a mask, never seen
    onDrawWithContent {
        drawContent()
        drawRect(side, blendMode = BlendMode.DstIn)
        drawRect(down, size = Size(size.width, size.height), blendMode = BlendMode.DstIn)
    }
}

private const val TV_WIDTH = 960f
private const val TV_HEIGHT = 540f
private val CONTENT_START = 104.dp

/** Each hill's height at the start, its swell, and its height at the end, down the picture. */
private val HILLS = listOf(Triple(0.62f, 0.16f, 0.58f), Triple(0.76f, 0.12f, 0.70f), Triple(0.84f, 0.08f, 0.90f))

private val SHOWS = listOf(
    R.string.genre_adventure to listOf(ThemeColors.Ocean, ThemeColors.Rose, ThemeColors.Amber),
    R.string.genre_mystery to listOf(ThemeColors.Ocean, ThemeColors.Emerald, ThemeColors.Ocean),
    R.string.genre_drama to listOf(ThemeColors.Crimson, ThemeColors.Crimson, ThemeColors.Amber),
    R.string.genre_fantasy to listOf(ThemeColors.Violet, ThemeColors.Violet, ThemeColors.Rose)
)
