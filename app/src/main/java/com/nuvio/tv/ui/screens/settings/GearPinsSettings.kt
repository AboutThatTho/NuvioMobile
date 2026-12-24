package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.home.ChannelGearPins
import com.nuvio.tv.ui.screens.home.GearPage
import com.nuvio.tv.ui.screens.home.HomeGearPins
import com.nuvio.tv.ui.screens.home.gearPinsEntryPoint
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.combine

/** Settings → Launcher → Quick Settings Bar: the pages of Nuvio and favorite channels among the gear panel's pins. */
@Composable
internal fun GearPinsSettingsRow() {
    val context = LocalContext.current
    val pins by remember { HomeGearPins.flow(context) }.collectAsState()
    val pinned = pins.orEmpty().count { GearPage.of(it) != null || ChannelGearPins.isChannel(it) }
    var open by remember { mutableStateOf(false) }
    PageRow(
        label = stringResource(R.string.app_action_pin_to_gear_panel),
        icon = Icons.Default.PushPin,
        description = stringResource(R.string.launcher_settings_gear_pins_desc),
        value = if (pinned == 0) stringResource(R.string.launcher_settings_none) else pinned.toString(),
        onClick = { open = true }
    )
    if (!open) return
    val pages by produceState(emptyList<GearPage>()) { value = GearPage.available(context) }
    val channels by produceState(emptyList<LiveChannel>()) {
        val entry = gearPinsEntryPoint(context)
        entry.liveTvRepository().ensureLoaded()
        combine(entry.channelStore().displayChannels, entry.liveTvPreferences().userState, entry.liveTvPreferences().settings, ChannelGearPins::favorites)
            .collect { value = it }
    }
    if (pages.isNotEmpty()) GearPinsDialog(
        pages = pages,
        channels = channels,
        pinned = pins.orEmpty(),
        onPage = { page, pin -> HomeGearPins.setPinned(context, page.pinId, pin) },
        onChannel = { channel, pin -> ChannelGearPins.setPinned(context, channel, pin) },
        onDismiss = { open = false }
    )
}

/** Switches for the pages and favorite channels that can be pinned to the gear panel. */
@Composable
internal fun GearPinsDialog(
    pages: List<GearPage>,
    channels: List<LiveChannel>,
    pinned: List<String>,
    onPage: (GearPage, Boolean) -> Unit,
    onChannel: (LiveChannel, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocusAfterFrames() }
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.app_action_pin_to_gear_panel),
        subtitle = stringResource(R.string.launcher_settings_gear_pins_desc),
        width = 560.dp
    ) {
        LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            itemsIndexed(pages, key = { _, page -> page.pinId }) { index, page ->
                val on = page.pinId in pinned
                SettingsToggleRow(
                    title = page.label(context),
                    subtitle = null,
                    checked = on,
                    onToggle = { onPage(page, !on) },
                    modifier = if (index == 0) Modifier.focusRequester(focus) else Modifier
                )
            }
            if (channels.isNotEmpty()) item(key = "channels") {
                Text(
                    text = stringResource(R.string.home_rows_favorites_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = NuvioTheme.colors.TextTertiary,
                    modifier = Modifier.padding(start = NuvioTheme.spacing.lg, top = NuvioTheme.spacing.sm)
                )
            }
            itemsIndexed(channels, key = { _, channel -> ChannelGearPins.idOf(channel) }) { _, channel ->
                val on = ChannelGearPins.idOf(channel) in pinned
                SettingsToggleRow(title = channel.name, subtitle = null, checked = on, onToggle = { onChannel(channel, !on) })
            }
        }
    }
}
