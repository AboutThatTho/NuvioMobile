@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.sidebarLabelInline
import com.nuvio.tv.sidebarLabelText
import com.nuvio.tv.ui.screens.ambient.AmbientDialogEffect
import com.nuvio.tv.ui.theme.AppColors
import com.nuvio.tv.ui.theme.NuvioButtonColors
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading

/*
 * Nuvio's long-press menu (docs/THEME.md): a NuvioDialog with the item's name, then one Nuvio button per action,
 * as upstream's Profile Options draws it. Every long-press menu uses it, so they all look alike.
 */

/**
 * A long-press menu. The rows scroll (focus carries them) when there are more than fit. NuvioDialog ignores the
 * select key still down from the long-press. [onHome]: Home was pressed.
 */
@Composable
fun NuvioMenuDialog(
    title: String,
    onDismiss: () -> Unit,
    /** A line under the name (what Play would do: "Resume S1E3"). */
    subtitle: String? = null,
    onHome: (() -> Unit)? = null,
    /** More under the name, before the rows (a second line, status badges). */
    details: (@Composable ColumnScope.() -> Unit)? = null,
    /** False when the menu was not opened by a held select key (nothing to swallow). */
    suppressFirstKeyUp: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    NuvioDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = subtitle,
        width = NuvioMenuWidth,
        suppressFirstKeyUp = suppressFirstKeyUp
    ) {
        details?.invoke(this)
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                // Room for the focused button, which grows a little: the scroll clips at its edges.
                .padding(vertical = NuvioTheme.spacing.sm)
                .onPreviewKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    if (onHome == null || native.keyCode != AndroidKeyEvent.KEYCODE_HOME) return@onPreviewKeyEvent false
                    if (native.action == AndroidKeyEvent.ACTION_UP) onHome()
                    true
                },
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
            content = content
        )
    }
}

/**
 * How wide every menu and pick list is, so going from one into the next never makes the window jump. A TV draws an
 * ordinary dialog no wider than this, so a larger number would only widen those that fill the screen (Live TV's).
 */
val NuvioMenuWidth = 440.dp

/** A small heading over a group of rows. */
@Composable
fun NuvioMenuHeading(text: String) = NuvioGroupHeading(text)

/** The most a row [width] wide may grow with the highlight: its ends stay inside the room at a dialog's sides. */
internal fun menuRowLift(width: Dp): Float = if (width <= 0.dp) 1f else 1f + MENU_ROW_ROOM * 2 / width

/** How far a highlighted row may reach over each of its ends. */
private val MENU_ROW_ROOM = 14.dp

/**
 * One action: a Nuvio button. [value] shows at its end; [description] is one short line under the label;
 * [leading] is a channel's logo or a flag in front of it (never an icon).
 */
@Composable
fun NuvioMenuRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    description: String? = null,
    leading: (@Composable () -> Unit)? = null,
    /** How much it grows with the highlight: less for a row that fills a panel, which would cut off its sides. */
    focusedScale: Float = 1.1f
) {
    var width by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    Button(
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        // TV buttons take no touch: a finger on the phone goes through mobileTap.
        modifier = modifier.fillMaxWidth()
            .onSizeChanged { width = with(density) { it.width.toDp() } }
            .then(if (enabled) Modifier.mobileTap(onClick = onClick, onLongPress = onLongClick) else Modifier),
        shape = ButtonDefaults.shape(skinControlShape()),
        scale = ButtonDefaults.scale(focusedScale = minOf(focusedScale, NuvioTheme.skin.parts.buttonLift, menuRowLift(width))),
        colors = ButtonDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            contentColor = NuvioTheme.colors.TextPrimary,
            focusedContainerColor = NuvioButtonColors.focusedContainer,
            focusedContentColor = NuvioButtonColors.focusedContent,
            disabledContainerColor = NuvioTheme.colors.DisabledContainer
        )
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                Box(Modifier.padding(end = NuvioTheme.spacing.md)) { leading() }
            }
            Column(Modifier.weight(1f)) {
                Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) // Two lines: a phone is too narrow for the longer ones
                if (description != null) {
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalContentColor.current.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            if (value != null) {
                Text(
                    value,
                    style = MaterialTheme.typography.labelMedium,
                    color = LocalContentColor.current.copy(alpha = 0.7f),
                    maxLines = 1,
                    modifier = Modifier.padding(start = NuvioTheme.spacing.md)
                )
            }
        }
    }
}

/** The row of top bar buttons a page's quick settings close round: its place on the screen in pixels, and the buttons again for the panel. */
internal class MenuBar(val place: Rect, val buttons: @Composable () -> Unit)

/** [NuvioMenuDropDown] round a whole row of buttons ([bar]), which stay where they were; the [title] goes under them. */
@Composable
internal fun NuvioMenuDropDown(title: String, bar: MenuBar, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    NuvioMenuDropDown(title, bar.place, onDismiss, picture = bar.buttons, inRow = true, content = content)

/** The panel's edge while it opens: from the buttons it closes round ([start], [corner]) out to its whole size, [grown] 0 to 1. */
private class GrowingPanel(private val start: Size, private val corner: Float, private val grown: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val width = start.width + (size.width - start.width).coerceAtLeast(0f) * grown
        val height = start.height + (size.height - start.height).coerceAtLeast(0f) * grown
        val left = if (layoutDirection == LayoutDirection.Rtl) 0f else size.width - width
        return Outline.Rounded(RoundRect(left, 0f, left + width, height, CornerRadius(corner)))
    }
}

/**
 * Sets up a drop-down's window so nothing on the page moves: Android's own pop-up animation would shrink its copy of
 * the buttons over the page's, and a status bar the page has hidden ([barHidden]) would come back and push things down.
 */
@Composable
private fun StillWindow(barHidden: Boolean) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    // While composing, before the window is first shown.
    remember(window) {
        window.setWindowAnimations(0)
        if (barHidden) WindowCompat.getInsetsController(window, window.decorView).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
        }
        window
    }
}

/**
 * A page's quick settings, dropping down from the round picture that opens them: the panel closes round the picture
 * ([anchor], its place on the screen in pixels), which stays where it was, now in the panel's top corner beside the [title].
 * [inRow]: the picture is a row of buttons, drawn as they are, with the title under it. The panel grows out of the picture
 * and shrinks back into it; the picture itself never moves.
 */
@Composable
internal fun NuvioMenuDropDown(
    title: String,
    anchor: Rect,
    onDismiss: () -> Unit,
    picture: @Composable () -> Unit,
    inRow: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) = AppColors {
    val page = LocalView.current
    val barHidden = remember(page) { ViewCompat.getRootWindowInsets(page)?.isVisible(WindowInsetsCompat.Type.statusBars()) == false }
    var closing by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = { closing = true }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        StillWindow(barHidden)
        AmbientDialogEffect(onDismiss)
        // The dialog's own place on the screen, to line the panel up with the page under it.
        var window by remember { mutableStateOf<Rect?>(null) }
        Box(
            Modifier.fillMaxSize().mobileTap(onClick = { closing = true }).onGloballyPositioned { window = Rect(it.positionOnScreen(), it.size.toSize()) },
            contentAlignment = Alignment.TopEnd
        ) {
            val screen = window ?: return@Box
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val density = LocalDensity.current
            // Whole pixels, or the picture could land one beside where it was.
            val gapPx = with(density) { NuvioTheme.spacing.md.roundToPx() }
            val gap = with(density) { gapPx.toDp() }
            val side = with(density) { anchor.width.toDp() }
            val tall = with(density) { anchor.height.toDp() }
            val top = (with(density) { (anchor.top - screen.top).toDp() } - gap).coerceAtLeast(0.dp)
            val end = (with(density) { (if (rtl) anchor.left - screen.left else screen.right - anchor.right).toDp() } - gap).coerceAtLeast(0.dp)
            // Stays as wide as it has been: a row whose value gets shorter ("No Sound" to "Off") must not pull the panel in.
            var widest by remember { mutableStateOf(maxOf(280.dp, side + gap * 2)) }
            val opened = remember { Animatable(0f) }
            LaunchedEffect(closing) {
                opened.animateTo(if (closing) 0f else 1f, tween(NuvioMotion.tokens.durations.fast))
                if (closing) onDismiss()
            }
            Column(
                Modifier
                    .padding(top = top, end = end, bottom = gap)
                    .graphicsLayer {
                        val grown = opened.value
                        alpha = (grown * 3).coerceAtMost(1f)
                        clip = grown < 1f
                        if (clip) shape = GrowingPanel(Size(anchor.width + gapPx * 2, anchor.height + gapPx * 2), anchor.height / 2 + gapPx, grown)
                    }
                    .mobileTap(onClick = {}) // A tap on an empty part of the panel isn't one beside it.
                    .widthIn(min = widest, max = maxOf(widest, 460.dp))
                    .width(IntrinsicSize.Max)
                    .onSizeChanged { widest = maxOf(widest, with(density) { it.width.toDp() }) }
                    .skinPanel(RoundedCornerShape(tall / 2 + gap), fill = NuvioTheme.colors.BackgroundElevated, borderWidth = NuvioTheme.spacing.hairline) // round the picture
                    .padding(top = gap)
            ) {
                val name: @Composable (Modifier) -> Unit = { room ->
                    Text(
                        sidebarLabelText(title),
                        inlineContent = sidebarLabelInline(NuvioTheme.colors.TextPrimary),
                        style = MaterialTheme.typography.titleLarge,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = room.spokenHeading()
                    )
                }
                if (inRow) {
                    Box(Modifier.padding(horizontal = gap).align(Alignment.End).size(side, tall)) { picture() }
                    name(Modifier.padding(start = NuvioTheme.spacing.xl, end = NuvioTheme.spacing.xl, top = NuvioTheme.spacing.md))
                } else Row(
                    Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.xl, end = gap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    name(Modifier.weight(1f).padding(end = NuvioTheme.spacing.md))
                    Box(
                        Modifier.size(side).skinCard(CircleShape, NuvioTheme.colors.BackgroundCard).clip(CircleShape),
                        contentAlignment = Alignment.Center
                    ) { picture() }
                }
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
                    content = content
                )
            }
        }
    }
}
