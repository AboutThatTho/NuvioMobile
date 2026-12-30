package com.nuvio.tv.ui.screens.party

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyLook
import com.nuvio.tv.core.party.PartyLookStore
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.core.party.PartyScanToChat
import com.nuvio.tv.core.party.formatPartyCode
import com.nuvio.tv.core.party.next
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.theme.NuvioTheme

/** The address of the guests' chat page of the party this TV is in, which starts with the first look at it: empty until it has, null without a home network. */
@Composable
internal fun rememberPartyChatAddress(repository: PartyRepository, party: ActiveParty?): String? {
    val context = LocalContext.current
    val address by produceState<String?>("", party?.id) { value = party?.let { PartyScanToChat.address(context, repository) } }
    return address
}

/** The code guests scan to chat from their phone's browser, beside the party's own code. [address]: from [rememberPartyChatAddress]. */
@Composable
internal fun ScanToChat(party: ActiveParty, address: String?, modifier: Modifier = Modifier, codeSize: Dp = 132.dp) {
    val qr = remember(address) { address?.ifEmpty { null }?.let { runCatching { QrCodeGenerator.generate(it, 420, margin = 1) }.getOrNull() } }
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(NuvioTheme.spacing.lg), Alignment.CenterVertically) {
        if (qr != null) Image(qr.asImageBitmap(), stringResource(R.string.party_chat_scan), Modifier.size(codeSize).clip(RoundedCornerShape(NuvioTheme.radii.md)))
        Column(Modifier.weight(1f), Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
            Text(stringResource(R.string.party_chat_scan), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
            Text(stringResource(if (address != null) R.string.party_chat_scan_help else R.string.party_chat_no_wifi), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
            Text(
                stringResource(if (party.connected) R.string.party_code_label else R.string.party_reconnecting), Modifier.padding(top = NuvioTheme.spacing.sm),
                style = MaterialTheme.typography.labelLarge, color = if (party.connected) NuvioTheme.colors.TextTertiary else NuvioTheme.colors.Secondary
            )
            Text(formatPartyCode(party.code), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = NuvioTheme.colors.TextPrimary, maxLines = 1)
        }
    }
}

/** How this TV shows the party's messages: a row that opens the choices. */
@Composable
internal fun PartyMessagesRow() {
    val store = PartyLookStore.of(LocalContext.current)
    val look by store.look.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    SettingsActionRow(title = stringResource(R.string.party_chat_on_tv), subtitle = null, value = stringResource(if (look.quiet) R.string.party_chat_quiet else look.shown.label), onClick = { choosing = true })
    if (choosing) PartyMessagesMenu(look, store::save) { choosing = false }
}

@Composable
internal fun PartyMessagesMenu(look: PartyLook, onChange: (PartyLook) -> Unit, onDismiss: () -> Unit) = NuvioMenuDialog(stringResource(R.string.party_chat_on_tv), onDismiss, suppressFirstKeyUp = false) {
    fun switch(on: Boolean) = if (on) R.string.diag_value_on else R.string.diag_value_off
    NuvioMenuRow(stringResource(R.string.party_chat_show_as), { onChange(look.copy(shown = look.shown.next())) }, value = stringResource(look.shown.label))
    if (look.onScreen) {
        NuvioMenuRow(stringResource(R.string.party_chat_corner), { onChange(look.copy(corner = look.corner.next())) }, value = stringResource(look.corner.label))
        NuvioMenuRow(stringResource(R.string.party_chat_text_size), { onChange(look.copy(size = look.size.next())) }, value = stringResource(look.size.label))
        NuvioMenuRow(
            stringResource(R.string.party_chat_background), { onChange(look.copy(background = PartyLook.BACKGROUNDS.firstOrNull { it > look.background } ?: PartyLook.BACKGROUNDS.first())) },
            value = stringResource(R.string.party_chat_percent, look.background)
        )
    }
    NuvioMenuRow(stringResource(R.string.party_chat_quiet), { onChange(look.copy(quiet = !look.quiet)) }, value = stringResource(switch(look.quiet)), description = stringResource(R.string.party_chat_quiet_help_tv))
    NuvioMenuRow(stringResource(R.string.party_chat_no_spoilers), { onChange(look.copy(noSpoilers = !look.noSpoilers)) }, value = stringResource(switch(look.noSpoilers)), description = stringResource(R.string.party_chat_no_spoilers_help))
}
