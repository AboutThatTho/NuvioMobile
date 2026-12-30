package com.nuvio.tv.ui.screens.party

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyChatMessage
import com.nuvio.tv.core.party.PartyCorner
import com.nuvio.tv.core.party.PartyLook
import com.nuvio.tv.core.party.PartyReaction
import com.nuvio.tv.core.party.PartyShown
import com.nuvio.tv.core.party.PartyTextSize
import com.nuvio.tv.ui.screens.player.OverVideoShadow
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.components.SkinPanelKind
import com.nuvio.tv.ui.components.skinPanel
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

/**
 * The watch party's chat over the picture, the way [look] says: messages that fade, or a box with the last ones, and the
 * reactions floating up at the side. [messages] are those that may be read here now. Nothing in it takes the highlight.
 * [room] keeps it clear of subtitles and the player's own buttons.
 */
@Composable
internal fun BoxScope.PartyChatOnTv(party: ActiveParty, messages: List<PartyChatMessage>, reactions: Flow<PartyReaction>, look: PartyLook, room: PaddingValues) {
    val corner = when (look.corner) {
        PartyCorner.TOP_END -> AbsoluteAlignment.TopRight
        PartyCorner.TOP_START -> AbsoluteAlignment.TopLeft
        PartyCorner.BOTTOM_END -> AbsoluteAlignment.BottomRight
        PartyCorner.BOTTOM_START -> AbsoluteAlignment.BottomLeft
    }
    val place = Modifier.align(corner).padding(room)
    PopUps(party, messages, look, showing = look.onScreen && look.shown == PartyShown.POP_UPS, place)
    if (look.onScreen && look.shown == PartyShown.CHAT_BOX && messages.isNotEmpty()) ChatBox(party, messages.takeLast(BOX_LINES), look, place)
    if (look.onScreen) Reactions(reactions, Modifier.align(AbsoluteAlignment.BottomRight))
}

private class PopUp(val message: PartyChatMessage) {
    val shown = MutableTransitionState(false).apply { targetState = true }
}

/** Always here while there is a party, so what arrived while they were off doesn't pop up later. */
@Composable
private fun PopUps(party: ActiveParty, messages: List<PartyChatMessage>, look: PartyLook, showing: Boolean, modifier: Modifier) {
    val seen = remember(party.id) { messages.mapTo(mutableSetOf()) { it.key } }
    val shown = remember(party.id) { mutableStateListOf<PopUp>() }
    LaunchedEffect(messages, showing) {
        // What you wrote yourself is on your phone; one without a moment is from before this TV joined.
        val fresh = messages.filter { seen.add(it.key) && it.momentMs != null && !(it.mine && it.guest == null) }
        if (!showing) shown.clear() else shown += fresh.takeLast(MOST_POP_UPS).map(::PopUp)
        while (shown.size > MOST_POP_UPS) shown.removeAt(0)
    }
    val right = look.corner == PartyCorner.TOP_END || look.corner == PartyCorner.BOTTOM_END
    Column(modifier, horizontalAlignment = if (right) AbsoluteAlignment.Right else AbsoluteAlignment.Left) {
        shown.forEach { popUp ->
            key(popUp.message.key) {
                LaunchedEffect(popUp) {
                    delay(STAYS_MS)
                    popUp.shown.targetState = false
                    delay(FADES_MS.toLong())
                    shown.remove(popUp)
                }
                AnimatedVisibility(popUp.shown, enter = fadeIn(tween(200)) + expandVertically(tween(200)), exit = fadeOut(tween(FADES_MS)) + shrinkVertically(tween(FADES_MS, delayMillis = FADES_MS / 2))) {
                    PopUpLine(party, popUp.message, look, Modifier.padding(vertical = NuvioTheme.spacing.xs))
                }
            }
        }
    }
}

@Composable
private fun PopUpLine(party: ActiveParty, message: PartyChatMessage, look: PartyLook, modifier: Modifier) {
    val writer = party.writerOf(message)
    val size = look.size
    Row(
        modifier.widthIn(max = size.width).skinPanel(RoundedCornerShape(NuvioTheme.radii.xl), fill = Shade.copy(alpha = look.background / 100f), border = null, kind = SkinPanelKind.OVER_VIDEO)
            .padding(start = NuvioTheme.spacing.sm, end = NuvioTheme.spacing.lg, top = NuvioTheme.spacing.sm, bottom = NuvioTheme.spacing.sm),
        Arrangement.spacedBy(NuvioTheme.spacing.sm), Alignment.CenterVertically
    ) {
        PartyAvatar(writer.name, writer.picture, writer.color, size = size.face)
        Column {
            Text(writer.name, style = size.nameStyle().overVideo(), color = Words.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(message.body, style = size.wordStyle().overVideo(), color = Words, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ChatBox(party: ActiveParty, messages: List<PartyChatMessage>, look: PartyLook, modifier: Modifier) = Column(
    modifier.width(look.size.width * 0.85f).skinPanel(RoundedCornerShape(NuvioTheme.radii.lg), fill = Shade.copy(alpha = look.background / 100f), border = null, kind = SkinPanelKind.OVER_VIDEO)
        .padding(NuvioTheme.spacing.md),
    Arrangement.spacedBy(NuvioTheme.spacing.sm)
) {
    messages.forEach { message ->
        key(message.key) {
            val writer = party.writerOf(message)
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = partyNameColor(writer.color), fontWeight = FontWeight.SemiBold)) { append(writer.name) }
                    append(" ")
                    append(message.body)
                }, style = look.size.wordStyle().overVideo(), color = Words, maxLines = 4, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ActiveParty.writerOf(message: PartyChatMessage): PartyWriter {
    val member = member(message.memberId)
    val guest = message.guest ?: return PartyWriter(message.name, member?.avatarUrl, member?.avatarColor ?: partyColorOf(message.name))
    return PartyWriter(partyName(guest, member?.displayName ?: message.name), null, partyColorOf(guest))
}

private class Floating(val reaction: PartyReaction, val left: Float = Random.nextFloat())

/** Each floats up from the lower right with who sent it, and is gone in three seconds. */
@Composable
private fun Reactions(reactions: Flow<PartyReaction>, modifier: Modifier) {
    val floating = remember { mutableStateListOf<Floating>() }
    LaunchedEffect(reactions) { reactions.collect { if (floating.size < MOST_FLOATING) floating += Floating(it) } }
    Box(modifier.fillMaxHeight().width(FLOAT_WIDTH + 96.dp)) {
        floating.forEach { one ->
            key(one) {
                val way = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    way.animateTo(1f, tween(FLOATS_MS, easing = LinearOutSlowInEasing))
                    floating.remove(one)
                }
                Column(
                    Modifier.align(Alignment.BottomStart).padding(bottom = 56.dp).width(96.dp).graphicsLayer {
                        translationX = FLOAT_WIDTH.toPx() * one.left
                        translationY = -FLOATS_UP.toPx() * way.value
                        alpha = ((1f - way.value) / FADE_FROM).coerceIn(0f, 1f)
                    }, horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(one.reaction.emoji, style = MaterialTheme.typography.displaySmall, maxLines = 1, softWrap = false)
                    Text(one.reaction.name, style = MaterialTheme.typography.bodySmall.overVideo(), color = Words, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private val PartyTextSize.width: Dp get() = when (this) { PartyTextSize.SMALL -> 280.dp; PartyTextSize.MEDIUM -> 340.dp; PartyTextSize.LARGE -> 440.dp }
private val PartyTextSize.face: Dp get() = when (this) { PartyTextSize.SMALL -> 26.dp; PartyTextSize.MEDIUM -> 32.dp; PartyTextSize.LARGE -> 40.dp }

@Composable
private fun PartyTextSize.wordStyle(): TextStyle = when (this) {
    PartyTextSize.SMALL -> MaterialTheme.typography.bodySmall
    PartyTextSize.MEDIUM -> MaterialTheme.typography.bodyLarge
    PartyTextSize.LARGE -> MaterialTheme.typography.titleLarge
}

@Composable
private fun PartyTextSize.nameStyle(): TextStyle = when (this) {
    PartyTextSize.SMALL -> MaterialTheme.typography.labelSmall
    PartyTextSize.MEDIUM -> MaterialTheme.typography.bodySmall
    PartyTextSize.LARGE -> MaterialTheme.typography.bodyMedium
}

private fun TextStyle.overVideo() = copy(shadow = OverVideoShadow)

private val Words = Color.White // theme-check: ok: over video
private val Shade = Color.Black // theme-check: ok: over video

private const val MOST_POP_UPS = 3
private const val BOX_LINES = 5
private const val STAYS_MS = 7_000L
private const val FADES_MS = 600
private const val MOST_FLOATING = 12
private const val FLOATS_MS = 3_000
/** The last part of the way up in which a reaction fades. */
private const val FADE_FROM = 0.35f
private val FLOAT_WIDTH = 130.dp
private val FLOATS_UP = 300.dp
