@file:OptIn(ExperimentalLayoutApi::class)

package com.nuvio.tv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.party.PARTY_CODE_LENGTH
import com.nuvio.tv.core.party.PartyChat
import com.nuvio.tv.core.party.PartyLook
import com.nuvio.tv.core.party.PartyMemberStatus
import com.nuvio.tv.core.party.formatPartyCode
import com.nuvio.tv.core.party.next
import com.nuvio.tv.core.party.normalizePartyCode
import com.nuvio.tv.core.tvlink.OnTvPartyMessage
import com.nuvio.tv.core.tvlink.OnTvPartyPerson
import com.nuvio.tv.core.tvlink.OnTvWatchParty
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.WatchPartyChange
import com.nuvio.tv.livetv.ui.spokenSwitch
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioSwitch
import com.nuvio.tv.ui.components.nuvioFieldLook
import com.nuvio.tv.ui.screens.party.PartyAvatar
import com.nuvio.tv.ui.screens.party.label
import com.nuvio.tv.ui.screens.party.messageRes
import com.nuvio.tv.ui.screens.party.partyColorOf
import com.nuvio.tv.ui.screens.party.partyName
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import com.nuvio.tv.ui.util.textBoxKeys
import com.nuvio.tv.youtube.shareLink
import com.nuvio.tv.ui.screens.player.formatTime

/** The remote's Watch Party tab: starting or joining one on the TV, and its chat once the TV is in one. */
@Composable
internal fun ColumnScope.TvWatchPartyPage(state: PhoneTvState, party: OnTvWatchParty, send: (PhoneSays) -> Unit) =
    if (party.running) PartyChatPage(state, party, send) else StartOrJoin(state, party, send)

@Composable
private fun ColumnScope.StartOrJoin(state: PhoneTvState, party: OnTvWatchParty, send: (PhoneSays) -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    /** Asked to start or join: a problem from before that is an old one. */
    var asked by remember { mutableStateOf(false) }
    val blocked = party.blocked
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.md), Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        Text(stringResource(R.string.party_start_title), Modifier.spokenHeading(), style = MaterialTheme.typography.headlineSmall, color = NuvioTheme.colors.TextPrimary)
        Quiet(stringResource(R.string.party_chat_start_help))
        if (blocked != null) {
            Text(stringResource(blocked.messageRes), style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextPrimary)
            return@Column
        }
        if (party.canStart) {
            NuvioActionButton(
                stringResource(R.string.party_start_action), { asked = true; code = ""; send(PhoneSays.WatchParty(WatchPartyChange.START)) }, Modifier.fillMaxWidth(),
                primary = true, enabled = !party.busy, lift = false, textModifier = Modifier.fillMaxWidth(), maxLines = 2 // In the middle
            )
            Quiet(stringResource(R.string.party_chat_starts_with, state.now.title))
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(NuvioTheme.colors.Border))
        }
        Text(stringResource(R.string.party_join_title), Modifier.spokenHeading(), style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary)
        Quiet(stringResource(R.string.party_chat_join_help))
        CodeBoxes(code, enabled = !party.busy) { typed ->
            code = typed
            asked = typed.length == PARTY_CODE_LENGTH
            if (asked) send(PhoneSays.WatchParty(WatchPartyChange.JOIN, typed))
        }
        val problem = party.problem
        when {
            party.busy -> Quiet(stringResource(R.string.music_mx_connecting))
            asked && problem != null -> Text(stringResource(problem.messageRes), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.Error)
        }
    }
}

/** A box for each letter of the party's code; a pasted code or link fills them all. */
@Composable
private fun CodeBoxes(code: String, enabled: Boolean, onCode: (String) -> Unit) = BasicTextField(
    code, { text -> normalizePartyCode(text.substringAfterLast('/')).take(PARTY_CODE_LENGTH).let { if (it != code) onCode(it) } }, enabled = enabled, singleLine = true, cursorBrush = SolidColor(androidx.compose.ui.graphics.Color.Transparent),
    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false, KeyboardType.Password, ImeAction.Done),
    modifier = Modifier.fillMaxWidth().textBoxKeys(),
    decorationBox = {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            repeat(PARTY_CODE_LENGTH) { place ->
                Box(Modifier.weight(1f).height(56.dp).nuvioFieldLook(place == code.length), Alignment.Center) {
                    Text(code.getOrNull(place)?.toString().orEmpty(), style = MaterialTheme.typography.headlineSmall, color = NuvioTheme.colors.TextPrimary)
                }
            }
        }
    }
)

@Composable
private fun ColumnScope.PartyChatPage(state: PhoneTvState, party: OnTvWatchParty, send: (PhoneSays) -> Unit) {
    var options by remember { mutableStateOf(false) }
    // Over the keyboard there is only room for the messages.
    val typing = WindowInsets.isImeVisible
    TvPageParts(
        head = {
            if (!typing) {
                Row(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.lg), Arrangement.spacedBy(NuvioTheme.spacing.xs), Alignment.CenterVertically) {
                    val time = formatTime(rememberTvPosition(state)).takeIf { party.watching }
                    TvTitle(party.title, listOfNotNull(time, party.status()).joinToString(" • "), Modifier.weight(1f), underLines = 2)
                    if (party.watching) {
                        SkipButton(state.now, forward = false, send)
                        PlayPause(state.now, 48.dp, filled = true, send = send)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.sm), Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(-NuvioTheme.spacing.sm)) {
                        party.people.take(MOST_FACES).forEach { person ->
                            Box(Modifier.background(NuvioTheme.colors.Background, CircleShape).padding(2.dp)) { Face(person.name, person, 28.dp) }
                        }
                    }
                    Text(formatPartyCode(party.code), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary, maxLines = 1)
                    TapButton(Icons.Default.MoreVert, stringResource(R.string.party_chat_more)) { options = true }
                }
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(NuvioTheme.colors.Border))
            }
        }
    ) {
        Messages(party, send)
        if (!typing) Reactions(send)
        MessageField(send)
    }
    if (options) PartyOptions(party, send) { options = false }
}

/** What to say under the title: that everyone watches, or who doesn't yet. */
@Composable
private fun OnTvWatchParty.status(): String {
    if (!connected) return stringResource(R.string.party_reconnecting)
    if (!watching) return stringResource(R.string.party_chat_choose_source)
    if (people.size < 2) return stringResource(R.string.party_seats, people.size, mostPeople)
    val (person, does) = people.firstNotNullOfOrNull { person ->
        when (person.status) {
            null -> R.string.party_status_offline
            PartyMemberStatus.Buffering.name -> R.string.party_status_buffering
            PartyMemberStatus.Loading.name -> R.string.party_status_loading
            PartyMemberStatus.Browsing.name -> R.string.party_status_choosing
            else -> null
        }?.let { person to it }
    } ?: return stringResource(R.string.party_chat_all_watching)
    return stringResource(R.string.party_chat_person_status, person.name, stringResource(does))
}

@Composable
private fun ColumnScope.Messages(party: OnTvWatchParty, send: (PhoneSays) -> Unit) {
    val messages = party.messages
    val newestFirst = remember(messages) { messages.asReversed() }
    val list = rememberLazyListState()
    // Follows the newest one, unless someone scrolled back to read; a message of your own always shows.
    LaunchedEffect(messages.lastOrNull()?.key) { if (list.firstVisibleItemIndex <= 1 || messages.lastOrNull()?.mine == true) list.animateScrollToItem(0) }
    if (messages.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth().padding(NuvioTheme.spacing.lg), Alignment.Center) { Quiet(stringResource(R.string.party_chat_empty)) }
    else LazyColumn(
        Modifier.weight(1f).fillMaxWidth(), list, reverseLayout = true, contentPadding = PaddingValues(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.md)
    ) {
        itemsIndexed(newestFirst, key = { _, it -> it.key }) { at, message ->
            val before = newestFirst.getOrNull(at + 1)
            Message(message, party.people.firstOrNull { it.id == message.from }, named = before == null || before.mine || before.name != message.name || before.from != message.from, send)
        }
    }
    if (party.waiting > 0) Text(
        stringResource(R.string.party_chat_waiting, party.waiting), Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.xs),
        style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, textAlign = TextAlign.Center
    )
}

@Composable
private fun Message(message: OnTvPartyMessage, person: OnTvPartyPerson?, named: Boolean, send: (PhoneSays) -> Unit) {
    val colors = NuvioTheme.colors
    val round = NuvioTheme.radii.xl
    if (message.mine) Column(Modifier.fillMaxWidth().padding(top = NuvioTheme.spacing.sm), horizontalAlignment = Alignment.End) {
        Bubble(message, colors.TextPrimary, colors.Background, RoundedCornerShape(round, round, NuvioTheme.radii.xs, round), if (message.failed) ({ send(PhoneSays.Say(message.key, again = true)) }) else null)
        if (message.failed) Text(stringResource(R.string.party_chat_again), Modifier.padding(top = NuvioTheme.spacing.xs), style = MaterialTheme.typography.bodySmall, color = colors.Error)
    } else Row(Modifier.fillMaxWidth().padding(top = NuvioTheme.spacing.sm), Arrangement.spacedBy(NuvioTheme.spacing.sm), Alignment.Bottom) {
        Face(message.name, person.takeUnless { message.guest }, 30.dp)
        Column(Modifier.weight(1f)) {
            if (named) Text(
                partyName(message.name, person?.name.takeIf { message.guest }), Modifier.padding(start = NuvioTheme.spacing.xs, bottom = NuvioTheme.spacing.xs),
                style = MaterialTheme.typography.bodySmall, color = colors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Bubble(message, colors.TextPrimary.copy(alpha = 0.12f), colors.TextPrimary, RoundedCornerShape(round, round, round, NuvioTheme.radii.xs), null)
        }
    }
}

@Composable
private fun Bubble(message: OnTvPartyMessage, fill: androidx.compose.ui.graphics.Color, words: androidx.compose.ui.graphics.Color, shape: RoundedCornerShape, onClick: (() -> Unit)?) = Text(
    message.words,
    Modifier.widthIn(max = 300.dp).alpha(if (message.sent) 1f else 0.6f).clip(shape).background(fill).then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).wrapContentHeight())
        .padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm),
    style = MaterialTheme.typography.bodyLarge, color = words
)

/** [person] is null for a guest: they have only their [name]. */
@Composable
private fun Face(name: String, person: OnTvPartyPerson?, size: androidx.compose.ui.unit.Dp) = PartyAvatar(name, person?.picture, person?.color ?: partyColorOf(name), size = size)

@Composable
private fun Reactions(send: (PhoneSays) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.xs, end = NuvioTheme.spacing.lg)) {
    val brb = stringResource(R.string.party_chat_brb)
    val style = MaterialTheme.typography.titleSmall
    val measurer = rememberTextMeasurer()
    val wide = with(LocalDensity.current) { measurer.measure(brb, style, maxLines = 1).size.width.toDp() }
    // The cup alone where its word, longer in some languages, would squeeze the reactions together.
    val named = maxWidth - wide - 18.dp - NuvioTheme.spacing.md * 2 - NuvioTheme.spacing.sm - NuvioTheme.spacing.xs >= 42.dp * PartyChat.REACTIONS.size
    ReactionsRow(brb.takeIf { named }, brb, send)
}

@Composable
private fun ReactionsRow(label: String?, brb: String, send: (PhoneSays) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    val haptics = LocalHapticFeedback.current
    PartyChat.REACTIONS.forEach { emoji ->
        Box(
            Modifier.weight(1f).height(48.dp).clip(CircleShape).clickable(role = Role.Button) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); send(PhoneSays.React(emoji)) }, Alignment.Center
        ) { Text(emoji, style = MaterialTheme.typography.headlineSmall, maxLines = 1, softWrap = false) }
    }
    val ask = stringResource(R.string.party_chat_brb_message)
    Box(Modifier.padding(start = NuvioTheme.spacing.sm).height(48.dp).clip(CircleShape).clickable(onClickLabel = ask, role = Role.Button) { send(PhoneSays.Say(ask)) }, Alignment.Center) {
        Row(
            Modifier.background(NuvioTheme.colors.TextPrimary.copy(alpha = 0.12f), CircleShape).padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm),
            Arrangement.spacedBy(NuvioTheme.spacing.xs), Alignment.CenterVertically
        ) {
            Icon(Icons.Default.LocalCafe, brb.takeIf { label == null }, Modifier.size(18.dp), tint = NuvioTheme.colors.TextPrimary)
            if (label != null) Text(label, style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.TextPrimary, maxLines = 1)
        }
    }
}

@Composable
private fun MessageField(send: (PhoneSays) -> Unit) {
    var words by rememberSaveable { mutableStateOf("") }
    val hint = stringResource(R.string.party_chat_message)
    val go = { if (words.isNotBlank()) { send(PhoneSays.Say(words.trim())); words = "" } }
    Row(Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm), Arrangement.spacedBy(NuvioTheme.spacing.sm), Alignment.Bottom) {
        BasicTextField(
            words, { words = it.take(PartyChat.MAX_LENGTH) }, maxLines = 4,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = NuvioTheme.colors.TextPrimary), cursorBrush = SolidColor(NuvioTheme.colors.Secondary),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { go() }),
            modifier = Modifier.weight(1f).textBoxKeys(), decorationBox = { text -> TvTextBox(words.isEmpty(), hint, text) }
        )
        TapButton(Icons.Default.ArrowUpward, stringResource(R.string.party_chat_send), 48.dp, filled = true, onClick = go)
    }
}

/** The three dots: inviting someone, how the TV shows the messages, who controls playback, and leaving. */
@Composable
private fun PartyOptions(party: OnTvWatchParty, send: (PhoneSays) -> Unit, onDismiss: () -> Unit) = MobileSheet(onDismiss) { close ->
    val context = LocalContext.current
    val title = stringResource(R.string.party_title)
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { keyboard?.hide() }
    fun show(look: PartyLook) = send(PhoneSays.ShowParty(look))
    fun change(what: WatchPartyChange) = send(PhoneSays.WatchParty(what))
    val look = party.look
    Text(title, Modifier.fillMaxWidth().padding(bottom = NuvioTheme.spacing.sm).spokenHeading(), style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center)
    val invite = "$title ${formatPartyCode(party.code)}\n${party.link}"
    Option(Icons.Default.Groups, stringResource(R.string.party_open_seat), stringResource(R.string.party_chat_invite_help)) { close { context.shareLink(invite, title) } }
    Option(Icons.Default.Tv, stringResource(R.string.party_chat_on_tv), value = stringResource(look.shown.label)) { show(look.copy(shown = look.shown.next())) }
    if (look.onScreen) Option(Icons.Default.ChatBubble, stringResource(R.string.party_chat_corner), value = stringResource(look.corner.label)) { show(look.copy(corner = look.corner.next())) }
    Option(Icons.Default.Notifications, stringResource(R.string.party_chat_quiet), stringResource(R.string.party_chat_quiet_help), on = look.quiet) { show(look.copy(quiet = !look.quiet)) }
    Option(Icons.Default.Movie, stringResource(R.string.party_chat_no_spoilers), stringResource(R.string.party_chat_no_spoilers_help), on = look.noSpoilers) { show(look.copy(noSpoilers = !look.noSpoilers)) }
    if (party.host) Option(Icons.Default.Pause, stringResource(R.string.party_host_only_title), on = party.hostOnly) { change(if (party.hostOnly) WatchPartyChange.EVERYONE else WatchPartyChange.ONLY_HOST) }
    Option(Icons.Default.Close, stringResource(R.string.party_leave)) { close { change(WatchPartyChange.LEAVE) } }
    if (party.host && party.people.size > 1) Option(Icons.Default.StopCircle, stringResource(R.string.party_end)) { close { change(WatchPartyChange.END) } }
}

/** A row of the three dots' menu, with a [value] or a switch ([on]) at its end. */
@Composable
private fun Option(icon: ImageVector, label: String, help: String = "", value: String? = null, on: Boolean? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = if (on == null) Role.Button else null, onClick = onClick).then(if (on == null) Modifier else Modifier.spokenSwitch(on)).heightIn(min = 56.dp)
        .padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.sm),
    Arrangement.spacedBy(NuvioTheme.spacing.lg), Alignment.CenterVertically
) {
    Icon(icon, null, Modifier.size(24.dp), tint = NuvioTheme.colors.TextSecondary)
    TvTitle(label, help, Modifier.weight(1f), underLines = 2)
    if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary, maxLines = 1)
    if (on != null) NuvioSwitch(on)
}

@Composable
private fun Quiet(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)

private const val MOST_FACES = 4
