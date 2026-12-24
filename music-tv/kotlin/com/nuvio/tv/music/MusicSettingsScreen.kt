/*
 * Nuvio One by zoga2o3-ops and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicSettingsScreen.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.nuvio.tv.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.livetv.mui.MuiReturnFocusOnClose
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuHeading
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.settings.AllSettingsRow
import com.nuvio.tv.core.media.SleepTimer
import com.nuvio.tv.core.media.rememberSleepTimerMinutesLeft
import com.nuvio.tv.radio.RadioSettingsRows
import com.nuvio.tv.ui.screens.settings.LocalAllSettings
import com.nuvio.tv.ui.screens.settings.SettingsCategory
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Playback, sound and timer preferences for the Music section, in the small panel every page's settings button opens.
 * Left/Right (or OK, or a tap) change a value, Up/Down move between rows, Back closes.
 */
@Composable
internal fun MusicSettingsScreen(onClose: () -> Unit, onOpenIntegrations: () -> Unit) {
    val runtime = MusicRuntime.current ?: return
    val firstFocus = remember { FocusRequester() }
    MuiReturnFocusOnClose()
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(120)
        runCatching { firstFocus.requestFocus() }
    }
    NuvioMenuDialog(
        title = stringResource(R.string.music_settings_screen_title),
        subtitle = stringResource(R.string.music_settings_subtitle),
        onDismiss = onClose,
        suppressFirstKeyUp = false,
    ) {
        MusicSettingsBody(
            profile = runtime.profile,
            runtime = runtime,
            first = firstFocus,
            choice = { title, detail, options, selected, onSelect, requester ->
                ChoiceRow(title, detail, options, selected, onSelect, requester)
            },
            action = { title, detail, value, modifier, onClick ->
                NuvioMenuRow(title, onClick = onClick, modifier = modifier, value = value, description = detail)
            },
            group = { title, content -> Group(title, content) },
        )
        // Where downloaded songs are saved and their quality: Settings › Downloads, with every other download.
        // Last.fm, music sources and your own server (Navidrome, WebDAV): they used to sit in the tab row.
        NuvioMenuRow(
            stringResource(R.string.music_integrations_title), onClick = onOpenIntegrations,
            description = stringResource(R.string.music_integrations_subtitle),
        )
        val allSettings = LocalAllSettings.current
        AllSettingsRow { onClose(); allSettings(SettingsCategory.MUSIC) }
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.padding(bottom = NuvioTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        NuvioMenuHeading(title)
        content()
    }

/** A choice from a short list: Left/Right, OK or a tap step through it and wrap round. */
@Composable
private fun ChoiceRow(title: String, detail: String?, options: List<String>, selected: Int, onSelect: (Int) -> Unit, requester: FocusRequester?) {
    val at = selected.coerceIn(0, (options.size - 1).coerceAtLeast(0))
    fun step(by: Int) { if (options.isNotEmpty()) onSelect((at + by + options.size) % options.size) }
    val keys = Modifier.onPreviewKeyEvent { event ->
        val by = when (event.key) {
            Key.DirectionLeft -> -1
            Key.DirectionRight -> 1
            else -> return@onPreviewKeyEvent false
        }
        if (event.type == KeyEventType.KeyDown) step(by)
        true
    }
    NuvioMenuRow(
        title, onClick = { step(1) }, value = options.getOrElse(at) { "" }, description = detail,
        modifier = (if (requester != null) Modifier.focusRequester(requester) else Modifier).then(keys),
    )
}

/** Set by Settings › Music's Integrations row; the Music page opens on Integrations once. */
internal object MusicLaunch {
    @Volatile private var integrations = false
    fun openIntegrations() { integrations = true }
    fun takeIntegrations(): Boolean = integrations.also { integrations = false }
    /** Show Now Playing: the pill on Home, a song a link started. The Music page takes it back to false. */
    val nowPlaying = MutableStateFlow(false)
    fun openNowPlaying() { nowPlaying.value = true }
    /** Words to search for, and an album, artist or playlist to open, on the Music page. It takes them back to null. */
    val search = MutableStateFlow<String?>(null)
    val page = MutableStateFlow<com.music.bitchord.data.model.BrowseItem?>(null)
    /** Songs to play (and Now playing to show) when the Music page opens, e.g. from the Downloads page's Music tab. */
    @Volatile private var play: Pair<List<com.music.bitchord.data.model.Song>, Int>? = null
    fun playOnOpen(songs: List<com.music.bitchord.data.model.Song>, index: Int) { play = songs to index }
    fun takePlay(): Pair<List<com.music.bitchord.data.model.Song>, Int>? = play.also { play = null }
    /** Open on the Local tab (Settings › Downloads › Google Drive: Drive lives there). */
    @Volatile private var local = false
    fun openLocal() { local = true }
    /** Open on the Radio tab (the side menu's Radio, a station's Now Playing). The Music page takes it back to false. */
    val radio = MutableStateFlow(false)
    fun openRadio() { radio.value = true }
    fun takeLocal(): Boolean = local.also { local = false }
}

/**
 * Every Music option, drawn by [choice] and [group] so the drawer on the Music page (Modern rows) and the Music
 * category in Settings (Nuvio rows) show the same list and write the same saved values.
 */
@Composable
internal fun MusicSettingsBody(
    profile: Int,
    runtime: MusicRuntime?,
    first: FocusRequester?,
    choice: @Composable (String, String?, List<String>, Int, (Int) -> Unit, FocusRequester?) -> Unit,
    action: @Composable (String, String?, String?, Modifier, () -> Unit) -> Unit,
    group: @Composable (String, @Composable ColumnScope.() -> Unit) -> Unit,
) {
    val context = LocalContext.current

    // Music is attached lazily on the first visit to the Music tab. Until then
    // edit the same per-profile preferences without accessing the global player.
    val settings = remember(profile, runtime) {
        runtime?.musicSettings ?: MusicSettingsStore(profile)
    }
    LaunchedEffect(settings) { settings.init(context) }
    fun player() = runtime?.takeIf { it === MusicRuntime.current }?.musicPlayer

    val audioQuality by settings.audioQuality.collectAsState()
    val autoplay by settings.autoplay.collectAsState()
    val skipSilence by settings.skipSilence.collectAsState()
    val playbackSpeed by settings.playbackSpeed.collectAsState()
    val fadeSeconds by settings.fadeSeconds.collectAsState()
    val equalizerPreset by settings.equalizerPreset.collectAsState()
    val artistBackground by settings.artistBackground.collectAsState()
    val equalizerAvailable = runtime?.musicEqualizer?.available?.collectAsState()?.value == true

    Column {
        group(stringResource(R.string.music_mx_h_playback)) {
            choice(
                stringResource(R.string.music_settings_audio_quality), stringResource(audioQuality.detailRes),
                MusicAudioQuality.entries.map { stringResource(it.labelRes) }, MusicAudioQuality.entries.indexOf(audioQuality),
                {
                    val value = MusicAudioQuality.entries[it]
                    player()?.setAudioQuality(value) ?: settings.setAudioQuality(value)
                }, first
            )
            choice(
                stringResource(R.string.music_settings_autoplay), stringResource(R.string.music_settings_detail_radio),
                listOf(stringResource(R.string.music_mx_off), stringResource(R.string.music_mx_on)), if (autoplay) 1 else 0,
                { player()?.setAutoplay(it == 1) ?: settings.setAutoplay(it == 1) }, null
            )
            choice(
                stringResource(R.string.music_settings_track_transition), stringResource(R.string.music_settings_detail_gapless),
                listOf(stringResource(R.string.music_mx_gapless), stringResource(R.string.music_mx_fade, 2), stringResource(R.string.music_mx_fade, 4)),
                when (fadeSeconds) {
                    2 -> 1
                    4 -> 2
                    else -> 0
                },
                {
                    val value = if (it == 0) 0 else it * 2
                    player()?.setFadeSeconds(value) ?: settings.setFadeSeconds(value)
                }, null
            )
            choice(
                stringResource(R.string.music_settings_skip_silence), stringResource(R.string.music_settings_detail_skip_silence),
                listOf(stringResource(R.string.music_mx_off), stringResource(R.string.music_mx_on)), if (skipSilence) 1 else 0,
                { player()?.setSkipSilence(it == 1) ?: settings.setSkipSilence(it == 1) }, null
            )
            choice(
                stringResource(R.string.music_artist_background), stringResource(R.string.music_artist_background_desc),
                listOf(stringResource(R.string.music_mx_off), stringResource(R.string.music_mx_on)), if (artistBackground) 1 else 0,
                { settings.setArtistBackground(it == 1) }, null
            )
        }

        val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
        group(stringResource(R.string.music_mx_h_sound)) {
            choice(
                stringResource(R.string.music_settings_playback_speed), stringResource(R.string.music_settings_detail_lyrics_speed),
                speeds.map(::speedLabel), speeds.indexOf(playbackSpeed).coerceAtLeast(0),
                { player()?.setPlaybackSpeed(speeds[it]) ?: settings.setPlaybackSpeed(speeds[it]) }, null
            )
            choice(
                stringResource(R.string.music_settings_equalizer),
                if (equalizerAvailable) stringResource(R.string.music_settings_applied) else stringResource(R.string.music_settings_unsupported),
                MusicEqualizerPreset.entries.map { if (it == MusicEqualizerPreset.OFF) stringResource(R.string.music_mx_off) else it.label }, MusicEqualizerPreset.entries.indexOf(equalizerPreset),
                {
                    val value = MusicEqualizerPreset.entries[it]
                    player()?.setEqualizerPreset(value) ?: settings.setEqualizerPreset(value)
                }, null
            )
        }

        // Download quality moved to Settings › Downloads.

        group(stringResource(R.string.radio_nav_label)) { RadioSettingsRows(action, choice) }

        MusicHomeRowSettings(profile, choice, action, group)

        // The one sleep timer for the whole app, never saved as a setting.
        val timer = SleepTimer.running(context).collectAsState().value
        val timerLeft = rememberSleepTimerMinutesLeft()
        val timerOptions = listOf<Int?>(null) + SleepTimer.OPTIONS
        group(stringResource(R.string.music_mx_h_timer)) {
            choice(
                stringResource(R.string.music_settings_sleep_timer),
                if (timerLeft != null) stringResource(R.string.sleep_timer_left, timerLeft) else stringResource(R.string.sleep_timer_desc),
                timerOptions.map { if (it == null) stringResource(R.string.music_mx_off) else stringResource(R.string.music_mx_timer_minutes, it) },
                timerOptions.indexOf(timer?.minutes).coerceAtLeast(0),
                { SleepTimer.set(context, timerOptions[it]) }, null
            )
        }
    }
}

private fun speedLabel(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"
