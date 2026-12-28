package com.nuvio.tv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.outlined.Share
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.OnTvParty
import com.nuvio.tv.core.tvlink.PartyChange
import com.nuvio.tv.core.tvlink.PartyRequest
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.util.knownText
import com.nuvio.tv.livetv.ui.spokenSwitch
import com.nuvio.tv.music.MusicArtwork
import com.nuvio.tv.music.MusicLook
import com.nuvio.tv.music.rememberMusicQr
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.components.NuvioSwitch
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import com.nuvio.tv.youtube.shareLink

/** On the page about the song: a party is on, and how many songs wait for a yes. A tap opens [TvPartyPage]. */
@Composable
internal fun PartyLine(party: OnTvParty, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).heightIn(min = 52.dp).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
    Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically
) {
    Icon(Icons.Default.Groups, null, tint = NuvioTheme.colors.Secondary)
    TvTitle(stringResource(R.string.music_party_notification_title), if (party.requests.isEmpty()) "" else "${stringResource(R.string.music_party_requests)}: ${party.requests.size}", Modifier.weight(1f))
}

/** The party in the TV's Music, run from the phone: the code guests scan, who may add songs, and the songs that wait for a yes. */
@Composable
internal fun ColumnScope.TvPartyPage(party: OnTvParty, send: (PhoneSays) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    fun change(what: PartyChange, id: String = "") = send(PhoneSays.Party(what, id))
    Row(Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.sm, end = NuvioTheme.spacing.lg), verticalAlignment = Alignment.CenterVertically) {
        TapButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), onClick = onClose)
        Text(
            stringResource(R.string.music_sidebar_party), Modifier.weight(1f).spokenHeading(), style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (party.running) NuvioActionButton(stringResource(R.string.music_party_end), { change(PartyChange.END); onClose() }, compact = true, lift = false)
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = NuvioTheme.spacing.lg), Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterHorizontally) {
        if (!party.running) {
            Icon(Icons.Default.Groups, null, Modifier.size(56.dp), tint = NuvioTheme.colors.TextSecondary)
            Title(stringResource(R.string.music_party_start_title))
            About(stringResource(R.string.music_party_start_help))
            party.error?.let { About(knownText(it)) }
            NuvioActionButton(stringResource(R.string.music_party_start_button), { change(PartyChange.START) }, primary = true, lift = false)
            return@Column
        }
        if (party.requests.isNotEmpty()) {
            NuvioSectionHeading(stringResource(R.string.music_party_requests), Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg), small = true)
            party.requests.forEach { Request(it, onAccept = { change(PartyChange.ACCEPT, it.id) }, onDecline = { change(PartyChange.DECLINE, it.id) }) }
        }
        val url = party.url
        if (url == null) About(stringResource(R.string.music_party_connect_wifi)) else {
            val context = LocalContext.current
            val name = stringResource(R.string.music_sidebar_party)
            rememberMusicQr(url)?.let { code ->
                Box(Modifier.size(220.dp).clip(RoundedCornerShape(NuvioTheme.radii.lg)).background(MusicLook.QrPaper).padding(NuvioTheme.spacing.md)) {
                    Image(code, stringResource(R.string.music_party_qr), Modifier.fillMaxSize())
                }
            }
            Title(stringResource(R.string.music_party_scan_join))
            About(stringResource(R.string.music_party_everyone))
            NuvioActionButton(stringResource(R.string.nutube_share), { context.shareLink(url, name) }, icon = Icons.Outlined.Share, compact = true, lift = false)
        }
        Column {
            Switch(stringResource(R.string.tv_link_party_open), !party.locked) { change(if (it) PartyChange.UNLOCK else PartyChange.LOCK) }
            Switch(stringResource(R.string.tv_link_party_ask), party.asksFirst) { change(if (it) PartyChange.ASK_FIRST else PartyChange.ASK_NOT) }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, Modifier.padding(horizontal = NuvioTheme.spacing.xl), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center)

@Composable
private fun About(text: String) = Text(text, Modifier.padding(horizontal = NuvioTheme.spacing.xl), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary, textAlign = TextAlign.Center)

@Composable
private fun Switch(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clickable { onChange(!on) }.spokenSwitch(on).heightIn(min = 52.dp).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
    Arrangement.spacedBy(NuvioTheme.spacing.md), Alignment.CenterVertically
) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
    NuvioSwitch(on)
}

/** A song a guest asked for, with yes and no. */
@Composable
private fun Request(song: PartyRequest, onAccept: () -> Unit, onDecline: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.xs), Arrangement.spacedBy(NuvioTheme.spacing.xs), Alignment.CenterVertically
) {
    MusicArtwork(song.picture, Modifier.size(44.dp), cornerRadius = NuvioTheme.radii.sm, iconSize = 16.dp, name = song.title)
    TvTitle(song.title, listOf(song.guest, song.artist).filter { it.isNotBlank() }.joinToString("  •  "), Modifier.weight(1f).padding(start = NuvioTheme.spacing.sm))
    TapButton(Icons.Default.Check, stringResource(R.string.music_party_approve, song.title), onClick = onAccept)
    TapButton(Icons.Default.Close, stringResource(R.string.music_party_decline, song.title), onClick = onDecline)
}
