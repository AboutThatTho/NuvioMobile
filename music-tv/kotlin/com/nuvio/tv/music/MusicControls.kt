package com.nuvio.tv.music

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonColors
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.livetv.mui.MuiFocusMemory
import com.nuvio.tv.livetv.ui.rememberHomeWideCardSize
import com.nuvio.tv.mobile.MobileActionRow
import com.nuvio.tv.mobile.mobileTap
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.NUVIO_TAB_ROUND
import com.nuvio.tv.ui.components.NuvioSubTab
import com.nuvio.tv.ui.components.nuvioLift
import com.nuvio.tv.ui.components.skinControlBorder
import com.nuvio.tv.ui.components.skinControlRing
import com.nuvio.tv.ui.components.skinFocusFill
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.components.SkinPanelKind
import com.nuvio.tv.ui.screens.player.ControlButton
import com.nuvio.tv.ui.theme.NuvioButtonColors
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading

/*
 * Music's buttons, chips, highlights and page parts: Nuvio's own, at Nuvio's size (docs/THEME.md). Every Music page
 * uses these; none draws its own.
 */

/** The screen's own density. Music's pages are laid out a little smaller; Nuvio's buttons and card sizes are not. */
internal val LocalNuvioDensity = compositionLocalOf<Density?> { null }

/** Draws [content] at Nuvio's size inside Music's smaller pages. */
@Composable
internal fun MusicNuvioSize(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDensity provides (LocalNuvioDensity.current ?: LocalDensity.current), content = content)
}

/** The side of a square cover: as wide as Home's posters, so it follows the poster size setting. */
@Composable
internal fun rememberMusicCoverSize(): Dp = rememberMusicVideoWidth() / HOME_WIDE_TO_POSTER

/** The width of a music video's 16:9 picture: Home's wide card. */
@Composable
internal fun rememberMusicVideoWidth(): Dp {
    val width = rememberHomeWideCardSize().width
    val nuvio = LocalNuvioDensity.current ?: return width
    return width * (nuvio.density / LocalDensity.current.density)
}

/** Home's wide card is this much wider than its poster (HomeCardSize.kt). */
private const val HOME_WIDE_TO_POSTER = 1.34f

/** A panel that closes gives the highlight back to the button it was opened from ([MuiFocusMemory]). */
private fun Modifier.musicReturnFocus(): Modifier = composed {
    val own = remember { FocusRequester() }
    focusRequester(own).onFocusChanged { if (it.isFocused) MuiFocusMemory.last = own }
}

@Composable
private fun musicButtonColors(active: Boolean): ButtonColors = ButtonDefaults.colors(
    containerColor = if (active) NuvioTheme.colors.FocusBackground else NuvioButtonColors.container,
    contentColor = NuvioButtonColors.content,
    focusedContainerColor = skinFocusFill(NuvioButtonColors.focusedContainer),
    focusedContentColor = if (NuvioTheme.skin.softRows) NuvioTheme.colors.TextPrimary else NuvioButtonColors.focusedContent
)

/** A button with a name, and an icon in front of it. [active]: it is on (Shuffle, Liked). [progress]: a line fills under the name. */
@Composable
internal fun MusicButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    active: Boolean = false,
    enabled: Boolean = true,
    /** False: a focused button keeps its size (a row that scrolls would cut it). */
    lift: Boolean = true,
    progress: Float? = null,
    /** Less room at the sides, for a long row of them. */
    compact: Boolean = false
) = MusicNuvioSize {
    val accent = NuvioTheme.colors.Secondary
    var width by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .musicReturnFocus()
            .onSizeChanged { width = with(density) { it.width.toDp() } }
            .then(if (enabled) Modifier.mobileTap(onClick = onClick) else Modifier),
        colors = musicButtonColors(active),
        border = ButtonDefaults.border(border = skinControlBorder(CircleShape)),
        scale = ButtonDefaults.scale(focusedScale = if (lift) nuvioLift(width) else 1f),
        contentPadding = if (compact) PaddingValues(horizontal = NuvioTheme.spacing.md) else if (icon != null) ButtonDefaults.ButtonWithIconContentPadding else ButtonDefaults.ContentPadding
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(NuvioTheme.spacing.sm))
        }
        Text(
            label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (progress == null) Modifier else Modifier.drawWithContent {
                drawContent()
                val y = size.height + 2.dp.toPx()
                drawLine(accent, Offset(0f, y), Offset(size.width * progress.coerceIn(0f, 1f), y), 2.dp.toPx(), StrokeCap.Round)
            }
        )
    }
}

/** An icon-only button (Back, Settings, Remove). [label] is what TalkBack says. [progress]: a ring fills round it. */
@Composable
internal fun MusicRoundButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    progress: Float? = null,
    /** A picture instead of the icon (the account's). */
    picture: String? = null,
    /** Shows its name beside the icon while focused, for a row of icons that need explaining. */
    named: Boolean = false
) = MusicNuvioSize {
    var focused by remember { mutableStateOf(false) }
    val wide = named && focused
    val accent = NuvioTheme.colors.Secondary
    val track = NuvioTheme.colors.Border
    Button(
        onClick = onClick,
        modifier = modifier
            .musicReturnFocus()
            .onFocusChanged { focused = it.isFocused }
            .then(if (wide) Modifier.height(NUVIO_TAB_ROUND) else Modifier.size(NUVIO_TAB_ROUND))
            .mobileTap(onClick = onClick)
            .drawWithContent {
                drawContent()
                if (progress != null) {
                    val width = 2.dp.toPx()
                    val arc = Size(size.width - width, size.height - width)
                    val at = Offset(width / 2f, width / 2f)
                    drawArc(track, -90f, 360f, false, at, arc, style = Stroke(width))
                    drawArc(accent, -90f, 360f * progress.coerceIn(0f, 1f), false, at, arc, style = Stroke(width, cap = StrokeCap.Round))
                }
            },
        colors = musicButtonColors(active),
        border = ButtonDefaults.border(border = skinControlBorder(CircleShape)),
        contentPadding = PaddingValues(horizontal = if (wide) NuvioTheme.spacing.lg else NuvioTheme.spacing.none)
    ) {
        if (wide) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(NuvioTheme.spacing.sm))
            Text(label, maxLines = 1)
        } else Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (picture != null) AsyncImage(picture, label, Modifier.size(28.dp).clip(CircleShape), contentScale = ContentScale.Crop) else
            Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
        }
    }
}

/** The arrow that leaves a page. */
@Composable
internal fun MusicBackButton(onClick: () -> Unit, modifier: Modifier = Modifier) =
    MusicRoundButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.music_back), onClick, modifier)

/** What is playing, for the top bar (and Home's): its cover, name and artist. OK opens Now Playing. */
@Composable
internal fun NowPlayingChip(
    playback: MusicPlayerStore.State,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** Only the cover, where the name has no room. */
    coverOnly: Boolean = false
) = MusicNuvioSize {
    val name = playback.song?.let { "${it.title}, ${it.artist}" }.orEmpty()
    Button(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .then(if (coverOnly) Modifier.semantics { contentDescription = name } else Modifier)
            .musicReturnFocus()
            .height(NUVIO_TAB_ROUND)
            .widthIn(max = 190.dp)
            .mobileTap(onClick = onClick, onLongPress = onLongClick),
        colors = musicButtonColors(false),
        border = ButtonDefaults.border(border = skinControlBorder(CircleShape)),
        contentPadding = PaddingValues(start = 6.dp, end = if (coverOnly) 6.dp else NuvioTheme.spacing.md)
    ) {
        MusicArtwork(url = playback.song?.thumbnailUrl, modifier = Modifier.size(28.dp), cornerRadius = 14.dp, iconSize = 13.dp, artworkPx = 180, name = playback.song?.title)
        if (coverOnly) return@Button
        Spacer(Modifier.width(NuvioTheme.spacing.sm))
        Column(Modifier.weight(1f, fill = false)) {
            Text(playback.song?.title.orEmpty(), fontSize = MusicType.Small, lineHeight = MusicType.HeadingLine, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                playback.song?.artist.orEmpty(), fontSize = MusicType.Tiny, lineHeight = MusicType.HeadingLine, maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = LocalContentColor.current.copy(alpha = 0.7f)
            )
        }
        Spacer(Modifier.width(NuvioTheme.spacing.sm))
        MusicPlayingIndicator(playing = playback.isPlaying, modifier = Modifier.width(14.dp), color = LocalContentColor.current)
    }
}

/** A player's button (play, skip, shuffle), the same as the video player's. [active]: it is on. */
@Composable
internal fun MusicPlayerButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    active: Boolean = false
) = MusicNuvioSize {
    ControlButton(
        icon = icon,
        contentDescription = label,
        onClick = onClick,
        focusRequester = focusRequester,
        contentColor = if (active) NuvioTheme.colors.Secondary else MusicLook.OnImage
    )
}

/** A filter or a part of a page, under Music's tabs. */
@Composable
internal fun MusicSubTab(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) =
    MusicNuvioSize { NuvioSubTab(label, selected, onClick, modifier) }

/** A row or tile that lights up under the remote: Nuvio's highlight and ring, on [rest] otherwise. */
@Composable
internal fun Modifier.musicHighlight(focused: Boolean, shape: Shape, rest: Color = Color.Transparent): Modifier =
    clip(shape)
        .background(if (focused) skinFocusFill(NuvioTheme.colors.FocusBackground) else rest)
        .border(if (focused) skinControlRing(NuvioTheme.spacing.xxs) else BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent), shape)

/** A panel that is part of a page. */
@Composable
internal fun Modifier.musicPanel(corner: Dp = NuvioTheme.radii.xl): Modifier =
    skinPanel(RoundedCornerShape(corner), kind = SkinPanelKind.IN_PAGE)

/** The top of a page: Back, its name with a line under it, and its buttons (on an upright phone under the name). */
@Composable
internal fun MusicPageHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backFocus: FocusRequester? = null,
    actions: (@Composable () -> Unit)? = null
) {
    val upright = rememberIsMobileView()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            MusicBackButton(onBack, if (backFocus != null) Modifier.focusRequester(backFocus) else Modifier)
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = MusicPalette.text,
                    fontFamily = MusicDisplay,
                    fontSize = if (upright) MusicType.Headline else MusicType.Display,
                    lineHeight = MusicType.HeadingLine,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.spokenHeading()
                )
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        color = MusicPalette.textMuted,
                        fontSize = MusicType.Body,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!upright) actions?.invoke()
        }
        if (upright && actions != null) MusicActions { actions() }
    }
}

/** A row of buttons; on an upright phone they wrap. */
@Composable
internal fun MusicActions(content: @Composable () -> Unit) =
    MobileActionRow(Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically) { content() }

/** Two things side by side; on an upright phone one under the other. Each gets the modifier for its width. */
@Composable
internal fun MusicPair(
    gap: Dp = NuvioTheme.spacing.md,
    vertical: Alignment.Vertical = Alignment.Top,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit
) {
    if (rememberIsMobileView()) Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        first(Modifier.fillMaxWidth())
        second(Modifier.fillMaxWidth())
    } else Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = vertical) {
        first(Modifier.weight(1f))
        second(Modifier.weight(1f))
    }
}

/** Text with its buttons or picture beside it; on an upright phone under it. [text] gets the modifier for its width. */
@Composable
internal fun MusicTextAndActions(
    modifier: Modifier = Modifier,
    gap: Dp = NuvioTheme.spacing.md,
    text: @Composable (Modifier) -> Unit,
    actions: @Composable () -> Unit
) {
    if (rememberIsMobileView()) Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        text(Modifier.fillMaxWidth())
        MusicActions(actions)
    } else Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
        text(Modifier.weight(1f))
        actions()
    }
}

/** A card of Integrations and Sources: its icon, name and state, then its fields and buttons. */
@Composable
internal fun MusicServiceCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    tint: Color = MusicPalette.accent,
    content: @Composable () -> Unit
) {
    Column(modifier.fillMaxWidth().musicPanel().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp)) }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = MusicPalette.text,
                    fontSize = MusicType.Large,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.spokenHeading()
                )
                Text(text = subtitle, color = MusicPalette.textSecondary, fontSize = MusicType.Small)
            }
        }
        Spacer(Modifier.height(14.dp))
        content()
    }
}

/** The QR code of [content], or null when there is none yet. */
@Composable
internal fun rememberMusicQr(content: String?): ImageBitmap? = remember(content) {
    content?.takeIf { it.isNotBlank() }?.let { runCatching { QrCodeGenerator.generate(it, 480, margin = 1).asImageBitmap() }.getOrNull() }
}
