package com.nuvio.tv.mobile

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.AutoResizeText
import com.nuvio.tv.ui.components.SkinPanelKind
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlin.math.roundToInt

/**
 * Settings › Menu Bar › "Navigation Bar": how the phone's bar looks. [STANDARD] is ours; the other four are the
 * official Nuvio phone app's (NuvioMobile's NavBarStyle), and look and behave as there.
 */
internal enum class BarStyle(val key: String, @StringRes val label: Int) {
    /** Across the whole width, each button with its name. */
    STANDARD("standard", R.string.layout_preset_standard),
    /** Floats over the page; shrinks to its icons while you scroll down. */
    ADAPTIVE("adaptive", R.string.phone_bar_adaptive),
    EXPANDED("expanded", R.string.phone_bar_expanded),
    COMPACT("compact", R.string.phone_bar_compact),
    /** Across the whole width, icons only. */
    CLASSIC("classic", R.string.phone_bar_classic);

    /** The bar is a pill the page runs on under. */
    val floats get() = this != STANDARD && this != CLASSIC

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: STANDARD
    }
}

/** The bar as it looks now: its [style], and what scrolling the page did to it. */
internal class BarLook(val style: BarStyle) {
    /** Only the icons. */
    var small by mutableStateOf(style == BarStyle.COMPACT)
        private set

    /** The open page was moved up to clear its last rows from under the bar ([liftsOverBar]). */
    var lifted by mutableStateOf(false)

    fun grow() { small = style == BarStyle.COMPACT }

    /** Adaptive: down the page the bar shrinks, up the page its names are back. */
    val follows = object : NestedScrollConnection {
        private var moved = 0f
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y == 0f) return Offset.Zero
            moved = if (moved * available.y < 0f) available.y else moved + available.y
            if (moved < -SCROLLED_PX) small = true else if (moved > SCROLLED_PX) small = false
            return Offset.Zero
        }
    }

    private companion object {
        const val SCROLLED_PX = 60f
    }
}

private val standardLook = BarLook(BarStyle.STANDARD)
internal val LocalBarLook = compositionLocalOf { standardLook }

/** The pages that run on under a floating bar. The others, with a player or buttons at their foot, end above it. */
private val routesUnderBar = setOf("home", "library", "search", "discover", "detail", "catalog_see_all", "folder_detail", "cast_detail", "on_demand")

internal fun runsUnderBar(route: String) = baseOf(route) in routesUnderBar

/**
 * A page that runs on under the floating bar: when it can't be scrolled further, it moves up by [room] (px), so that its
 * last rows stand clear of the bar. Done here and not as room at the end of each list, of which there are dozens.
 */
@Composable
internal fun Modifier.liftsOverBar(look: BarLook, room: Float): Modifier {
    var up by remember { mutableFloatStateOf(0f) }
    val scroll = remember(look, room) {
        object : NestedScrollConnection {
            private fun move(by: Float): Float {
                val before = up
                up = (up - by).coerceIn(0f, room)
                look.lifted = up > 0f
                return before - up
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource) =
                if (available.y > 0f && up > 0f) Offset(0f, move(available.y)) else Offset.Zero

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
                if (available.y < 0f) Offset(0f, move(available.y)) else Offset.Zero
        }
    }
    return nestedScroll(scroll).offset { IntOffset(0, -up.coerceAtMost(room).roundToInt()) }
}

/** The height of the bar's buttons. */
internal val BAR_HEIGHT = 56.dp
private val CLASSIC_HEIGHT = 48.dp
private val PILL_HEIGHT = 60.dp
private val PILL_SMALL = 48.dp

/** What holds the bar's buttons at the bottom of a phone, with a see-through [tint] over it: a panel across it, or a pill that floats ([BarStyle.floats]). */
@Composable
internal fun MobileBarRow(modifier: Modifier = Modifier, tint: Color = Color.Transparent, buttons: @Composable RowScope.() -> Unit) {
    val look = LocalBarLook.current
    if (!look.style.floats) {
        Row(
            modifier.fillMaxWidth().skinPanel(RectangleShape, border = null, kind = SkinPanelKind.IN_PAGE).background(tint).navigationBarsPadding(),
            content = buttons,
        )
        return
    }
    val names by animateFloatAsState(if (look.small) 0f else 1f, NuvioMotion.mediumTween(), label = "barNames") // theme-check: ok: an animation's debug name, never shown
    // The room the bar takes stays that of its full size, or the pages would change size as it shrinks.
    val tallest = remember(look, LocalDensity.current) { intArrayOf(0) }
    Box(
        modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = NuvioTheme.spacing.sm).layout { pill, space ->
            val shown = pill.measure(space.copy(minHeight = 0))
            tallest[0] = maxOf(tallest[0], shown.height)
            layout(shown.width, tallest[0]) { shown.place(0, tallest[0] - shown.height) }
        },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            Modifier
                .padding(horizontal = lerp(NuvioTheme.spacing.xxxl, NuvioTheme.spacing.lg, names))
                .widthIn(max = PILL_WIDTH)
                .fillMaxWidth()
                .skinPanel(RoundedCornerShape(NuvioTheme.radii.full), kind = SkinPanelKind.RESTING)
                .background(tint, RoundedCornerShape(NuvioTheme.radii.full))
                .pointerInput(Unit) { detectTapGestures { } } // Between its buttons a tap isn't for the page under it
                .padding(NuvioTheme.spacing.xs),
            content = buttons,
        )
    }
}

private val PILL_WIDTH = 460.dp

/** One of the bar's buttons: its icon with its name under it, in the theme's accent for the page that is open. */
@Composable
internal fun RowScope.MobileBarButton(icon: Painter?, label: String, selected: Boolean, press: Modifier) {
    val look = LocalBarLook.current
    val tint = if (selected) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary
    val style = MaterialTheme.typography.labelSmall.copy(letterSpacing = TextUnit.Unspecified)
    if (look.style.floats) {
        val names by animateFloatAsState(if (look.small) 0f else 1f, NuvioMotion.mediumTween(), label = "barName") // theme-check: ok: an animation's debug name, never shown
        val behind by animateColorAsState(NuvioTheme.colors.Secondary.copy(alpha = if (selected) 0.16f else 0f), label = "barButton") // theme-check: ok: an animation's debug name, never shown
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(NuvioTheme.radii.full)).background(behind).then(press)
                .heightIn(min = lerp(PILL_SMALL, PILL_HEIGHT, names) - NuvioTheme.spacing.sm)
                .padding(horizontal = NuvioTheme.spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Without its name shown, a button still says it.
            if (icon != null) Icon(icon, contentDescription = label.takeIf { look.small }, tint = tint, modifier = Modifier.size(NuvioTheme.spacing.xl))
            if (names > 0f) Box(
                Modifier.graphicsLayer { alpha = names }.layout { name, space ->
                    val shown = name.measure(space)
                    layout(shown.width, (shown.height * names).roundToInt()) { shown.place(0, 0) }
                }
            ) {
                // nuTube has its own lettering, which needs no shrinking.
                if (com.nuvio.tv.NUTUBE_LABEL in label) Text(com.nuvio.tv.sidebarLabelText(label), inlineContent = com.nuvio.tv.sidebarLabelInline(tint), color = tint, style = style, maxLines = 1)
                else AutoResizeText(label, tint, style = style.copy(textAlign = TextAlign.Center), minFontSize = SMALLEST_NAME)
            }
        }
        return
    }
    val named = look.style != BarStyle.CLASSIC
    Column(
        Modifier
            .weight(1f)
            .heightIn(min = if (named) BAR_HEIGHT else CLASSIC_HEIGHT)
            .then(press)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        if (icon != null) Icon(icon, contentDescription = label.takeIf { !named }, tint = tint, modifier = Modifier.size(if (named) NuvioTheme.spacing.xl else 28.dp))
        if (named) Text(com.nuvio.tv.sidebarLabelText(label), inlineContent = com.nuvio.tv.sidebarLabelInline(tint), color = tint, style = style, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis) // Live TV is three words in Russian
    }
}

private val SMALLEST_NAME = 8.sp // theme-check: ok: the least a long name shrinks to, under the smallest text style

/** The setting's row on Settings › Menu Bar; it opens the styles with a bar to try them on. */
@Composable
internal fun BarStyleRow() {
    val context = LocalContext.current
    val style = MobileAppBar.style(context)
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(title = stringResource(R.string.phone_bar_style), subtitle = null, value = stringResource(style.label), onClick = { open = true })
    if (open) MobileSheet({ open = false }) { BarStyles(style) { MobileAppBar.setStyle(context, it) } }
}

@Composable
internal fun BarStyles(style: BarStyle, onStyle: (BarStyle) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = NuvioTheme.spacing.xl), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            Text(stringResource(R.string.phone_bar_style), style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary)
            BarPreview(style)
            Text(
                stringResource(if (style == BarStyle.ADAPTIVE) R.string.phone_bar_try_adaptive else R.string.phone_bar_try),
                style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary
            )
        }
        Spacer(Modifier.height(NuvioTheme.spacing.sm))
        BarStyle.entries.forEach { each ->
            val chosen = each == style
            Row(
                Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton) { onStyle(each) }.heightIn(min = 52.dp).padding(horizontal = NuvioTheme.spacing.xl),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(each.label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = if (chosen) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextPrimary)
                if (chosen) Icon(Icons.Default.Check, contentDescription = null, tint = NuvioTheme.colors.Secondary)
            }
        }
    }
}

/** A small page with the bar in [style]; its buttons light up and, for Adaptive, scrolling it shrinks the bar. */
@Composable
private fun BarPreview(style: BarStyle) {
    val look = remember(style) { BarLook(style) }
    var open by remember { mutableIntStateOf(0) }
    val buttons = listOf(
        R.string.nav_home to Icons.Default.Home, R.string.nav_search to Icons.Default.Search,
        R.string.nav_library to Icons.Default.VideoLibrary, R.string.mobile_more to Icons.Default.Menu,
    )
    Box(Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(NuvioTheme.radii.lg)).background(NuvioTheme.colors.Background)) {
        Column(
            Modifier.fillMaxWidth().then(if (style == BarStyle.ADAPTIVE) Modifier.nestedScroll(look.follows) else Modifier)
                .verticalScroll(rememberScrollState()).padding(NuvioTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            repeat(4) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                    repeat(3) { place ->
                        Box(
                            Modifier.weight(1f).height(84.dp).clip(RoundedCornerShape(NuvioTheme.radii.md))
                                .background(Brush.linearGradient(listOf(NuvioTheme.colors.Secondary.copy(alpha = 0.15f + (row + place) * 0.1f), NuvioTheme.colors.SurfaceVariant)))
                        )
                    }
                }
            }
        }
        CompositionLocalProvider(LocalBarLook provides look) {
            MobileBarRow(Modifier.align(Alignment.BottomCenter)) {
                buttons.forEachIndexed { place, (name, icon) ->
                    MobileBarButton(rememberVectorPainter(icon), stringResource(name), open == place, Modifier.selectable(open == place, role = Role.Tab) { open = place })
                }
            }
        }
    }
}
