package com.nuvio.tv.mediaextras

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicRuntime
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsDetailHeader
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.screens.settings.SettingsTabRow
import com.nuvio.tv.ui.screens.settings.rememberSettingsTabs
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Settings › Music: every option the Music page's own gear button shows (same saved values), in Nuvio's settings look.
 */
@Composable
fun MusicSettingsCategoryContent(initialFocusRequester: FocusRequester? = null) {
    // Keyed by their titles, which is what the shared list of options hands over.
    val tabs = rememberSettingsTabs(
        listOf(
            stringResource(R.string.music_mx_h_playback),
            stringResource(R.string.music_mx_h_sound),
            stringResource(R.string.radio_nav_label),
            stringResource(R.string.music_mx_h_home),
            stringResource(R.string.music_mx_h_timer),
            stringResource(R.string.music_integrations_title)
        ).map { it to it }
    )
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.media_music_enabled),
            subtitle = stringResource(R.string.media_music_hint)
        )
        SettingsTabRow(tabs, initialFocusRequester)
        // Opening Settings must not start the Music account, player or library.
        val session = LocalMediaAccess.current?.music
        if (session != null) {
            val open by MusicRuntime.open.collectAsStateWithLifecycle()
            val online = open?.takeIf { it.profile == session.profile }
            key(session) {
                com.nuvio.tv.music.MusicSettingsBody(
                    profile = session.profile,
                    runtime = online,
                    first = tabs.firstRow(initialFocusRequester),
                    choice = { title, detail, options, selected, onSelect, focus ->
                        SettingsActionRow(
                            title = title,
                            subtitle = detail,
                            value = options.getOrElse(selected) { "" },
                            onClick = { if (options.isNotEmpty()) onSelect((selected + 1) % options.size) },
                            modifier = if (focus != null) Modifier.focusRequester(focus) else Modifier
                        )
                    },
                    action = { title, detail, value, modifier, onClick ->
                        SettingsActionRow(title = title, subtitle = detail, value = value, onClick = onClick, modifier = modifier)
                    },
                    group = { title, content -> if (tabs.shows(title)) SettingsGroupCard(title = title, content = content) },
                )
            }
            // Where downloaded songs are saved: Settings › Playback › Downloads.
            // Last.fm, music sources and your own server, like the Music page's ⚙. They open on the Music page.
            val access = LocalMediaAccess.current
            if (tabs.shows(stringResource(R.string.music_integrations_title))) SettingsGroupCard(title = stringResource(R.string.music_integrations_title)) {
                SettingsActionRow(
                    title = stringResource(R.string.music_integrations_title),
                    subtitle = stringResource(R.string.music_integrations_subtitle),
                    onClick = {
                        com.nuvio.tv.music.MusicLaunch.openIntegrations()
                        access?.openMusic?.invoke()
                    }
                )
            }
        }
    }
}
