package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.nuvio.tv.ui.components.NuvioMenuDropDown
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sports.SportsViewModel
import com.nuvio.tv.livetv.ui.LiveTvSettingsViewModel
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuHeading
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.youtube.YouTubeAccountViewModel
import com.nuvio.tv.youtube.YouTubeSettings
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.refreshNow
import kotlinx.coroutines.delay

/*
 * A page's settings button opens a small panel over the page: what you change most, then All Settings
 * (docs/THEME.md). The panels of Sports, nuTube ([NuTubePanel], opened by its page), Recordings and Downloads; Home, Live TV, Calendar, Search, Music
 * and On Demand have their own, with the same last row ([AllSettingsRow]).
 */

/** Opens Settings over the page you're on, at one of its sections (null: where it was). Set by NuvioNavHost. */
internal val LocalAllSettings = staticCompositionLocalOf<(SettingsCategory?) -> Unit> { {} }

internal enum class SettingsPanelPage { SPORTS, RECORDINGS, DOWNLOADS }

/** The page's settings button: what this returns opens [page]'s panel. [onAll]: its All Settings row. */
@Composable
internal fun pageSettingsButton(page: SettingsPanelPage, onAll: () -> Unit): () -> Unit {
    var open by remember { mutableStateOf(false) }
    if (open) {
        val close = { open = false }
        val all = { open = false; onAll() }
        when (page) {
            SettingsPanelPage.SPORTS -> SportsPanel(close, all)
            SettingsPanelPage.RECORDINGS -> RecordingsPanel(close, all)
            SettingsPanelPage.DOWNLOADS -> DownloadsPanel(close, all)
        }
    }
    return { open = true }
}

/** [pageSettingsButton] whose All Settings opens Settings at [category], and at one [section] of Playback. */
@Composable
internal fun settingsPanel(page: SettingsPanelPage, category: SettingsCategory, section: PlaybackSection? = null): () -> Unit {
    val all = LocalAllSettings.current
    return pageSettingsButton(page) {
        com.nuvio.tv.launcher.SettingsCategoryLaunch.pendingSection = section
        all(category)
    }
}

/** The last row of every page's panel. */
@Composable
internal fun AllSettingsRow(onClick: () -> Unit) =
    NuvioMenuRow(stringResource(R.string.quick_settings_all_settings), onClick = onClick)

@Composable
private fun Panel(title: String, onClose: () -> Unit, onAll: () -> Unit, rows: @Composable (FocusRequester) -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
    NuvioMenuDialog(title = title, onDismiss = onClose, suppressFirstKeyUp = false) {
        rows(first)
        AllSettingsRow(onAll)
    }
}

@Composable
private fun Switch(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = NuvioMenuRow(
    label, onClick = onClick, modifier = modifier,
    value = stringResource(if (on) R.string.launcher_settings_on else R.string.launcher_settings_off),
)

@Composable
private fun SportsPanel(onClose: () -> Unit, onAll: () -> Unit, viewModel: SportsViewModel = hiltViewModel()) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    fun update(t: (SportsSettings) -> SportsSettings) = viewModel.repo.updateSettings(t)
    Panel(stringResource(R.string.msp_sports_settings), onClose, onAll) { first ->
        Switch(stringResource(R.string.sportsui_sx_t_hide_scores), s.hideScores, Modifier.focusRequester(first)) {
            update { it.copy(hideScores = !it.hideScores) }
        }
        Switch(stringResource(R.string.sportsui_sx_t_only_games_on_my_channels), s.onlyOnMyChannels) {
            update { it.copy(onlyOnMyChannels = !it.onlyOnMyChannels) }
        }
        Switch(stringResource(R.string.iptv_sports_best_channel_first), s.bestChannelFirst) {
            update { it.copy(bestChannelFirst = !it.bestChannelFirst) }
        }
        Switch(stringResource(R.string.sportsui_sx_t_video_window_in_sports), s.videoWindow) {
            update { it.copy(videoWindow = !it.videoWindow) }
        }
        Switch(stringResource(R.string.sportsui_sx_t_remind_me_about_my_teams), s.remindMyTeams) {
            update { it.copy(remindMyTeams = !it.remindMyTeams) }
        }
        Switch(stringResource(R.string.sportsui_sx_t_scoring_alerts_for_my_teams), s.scoringAlerts) {
            update { it.copy(scoringAlerts = !it.scoringAlerts) }
        }
    }
}

/** nuTube's quick settings, open round the [profile] picture at the page's top right (its place on the screen). */
@Composable
internal fun NuTubePanel(
    profile: Rect,
    picture: String?,
    accounts: YouTubeAccountViewModel,
    page: YouTubeViewModel,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val settings = LocalAllSettings.current
    // Signing in (the code to type on another device) is in Settings.
    val account by accounts.state.collectAsState()
    var accountMenu by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(YouTubeSettings.previewMode(context)) }
    var autoplay by remember { mutableStateOf(YouTubeSettings.autoplayNext(context)) }
    var skip by remember { mutableStateOf(YouTubeSettings.sponsorBlockEnabled(context)) }
    var hideShorts by remember { mutableStateOf(YouTubeSettings.hideShorts(context)) }
    var hideWatched by remember { mutableStateOf(YouTubeSettings.hideWatched(context)) }
    val before = remember { hideShorts to hideWatched }
    // What's left out of the page changed: load its videos again.
    val apply = { if (before != hideShorts to hideWatched) page.refreshNow() }
    val onAll = { apply(); onClose(); settings(SettingsCategory.YOUTUBE) }
    val first = remember { FocusRequester() }
    NuvioMenuDropDown(
        title = stringResource(R.string.nutube_settings_title), anchor = profile, onDismiss = { apply(); onClose() },
        picture = {
            if (picture != null) AsyncImage(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Default.Settings, contentDescription = null, tint = NuvioTheme.colors.TextPrimary)
        },
    ) {
        LaunchedEffect(Unit) { delay(80); first.tryRequestFocus() }
        if (account.signedIn) NuvioMenuRow(
            stringResource(R.string.nutube_settings_account), onClick = { accountMenu = true },
            modifier = Modifier.focusRequester(first), value = account.accountName,
        ) else NuvioMenuRow(
            stringResource(R.string.nutube_settings_sign_in), onClick = onAll, modifier = Modifier.focusRequester(first),
        )
        NuvioMenuRow(
            stringResource(R.string.nutube_settings_thumbnail_previews), value = stringResource(preview.labelRes),
            onClick = { preview = preview.next(); YouTubeSettings.setPreviewMode(context, preview) },
        )
        Switch(stringResource(R.string.nutube_settings_autoplay_next_video), autoplay) {
            autoplay = !autoplay; YouTubeSettings.setAutoplayNext(context, autoplay)
        }
        Switch(stringResource(R.string.nutube_settings_skip_marked_segments), skip) {
            skip = !skip; YouTubeSettings.setSponsorBlockEnabled(context, skip)
        }
        Switch(stringResource(R.string.nutube_settings_hide_shorts), hideShorts) {
            hideShorts = !hideShorts; YouTubeSettings.setHideShorts(context, hideShorts)
        }
        Switch(stringResource(R.string.nutube_settings_hide_watched_videos), hideWatched) {
            hideWatched = !hideWatched; YouTubeSettings.setHideWatched(context, hideWatched)
        }
        AllSettingsRow(onAll)
        if (accountMenu) NuTubeAccountMenu(account, accounts, onAdd = onAll) { accountMenu = false }
    }
}

@Composable
private fun RecordingsPanel(onClose: () -> Unit, onAll: () -> Unit, viewModel: LiveTvSettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val s by viewModel.settings.collectAsStateWithLifecycle()
    fun update(t: (LiveTvSettings) -> LiveTvSettings) = viewModel.update(t)
    var early by remember { mutableStateOf(false) }
    var late by remember { mutableStateOf(false) }
    Panel(stringResource(R.string.iptv_rec_settings_cd), onClose, onAll) { first ->
        NuvioMenuRow(
            stringResource(R.string.iptv_settings_start_recording_early), onClick = { early = true },
            modifier = Modifier.focusRequester(first), value = padLabel(context, s.recordPreMinutes),
        )
        NuvioMenuRow(
            stringResource(R.string.iptv_settings_keep_recording_after), onClick = { late = true },
            value = padLabel(context, s.recordPostMinutes),
        )
        Switch(stringResource(R.string.iptv_settings_skip_commercials), s.showCommercialSkip) {
            update { it.copy(showCommercialSkip = !it.showCommercialSkip) }
        }
        // As in Settings: skipping by itself needs the breaks found first.
        Switch(stringResource(R.string.iptv_dvr_auto_skip), s.autoSkipCommercials) {
            update {
                it.copy(autoSkipCommercials = !it.autoSkipCommercials, detectCommercials = it.detectCommercials || !it.autoSkipCommercials)
            }
        }
        if (early) RecordEarlyPicker(s, ::update) { early = false }
        if (late) RecordLatePicker(s, ::update) { late = false }
    }
}

/** How long before a show its recording starts. */
@Composable
internal fun RecordEarlyPicker(s: LiveTvSettings, update: ((LiveTvSettings) -> LiveTvSettings) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    SettingsSingleChoiceDialog(
        title = context.getString(R.string.iptv_settings_start_recording_early_2),
        options = listOf(0, 1, 2, 5, 10, 15).map { SettingsPickerOption(it, padLabel(context, it)) },
        selectedValue = s.recordPreMinutes,
        onOptionSelected = { v -> update { it.copy(recordPreMinutes = v) }; close() },
        onDismiss = close,
    )
}

/** How long after a show its recording goes on. */
@Composable
internal fun RecordLatePicker(s: LiveTvSettings, update: ((LiveTvSettings) -> LiveTvSettings) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    SettingsSingleChoiceDialog(
        title = context.getString(R.string.iptv_settings_keep_recording_after_2),
        options = listOf(0, 2, 5, 10, 15, 30).map { SettingsPickerOption(it, padLabel(context, it)) },
        selectedValue = s.recordPostMinutes,
        onOptionSelected = { v -> update { it.copy(recordPostMinutes = v) }; close() },
        onDismiss = close,
    )
}

@Composable
private fun DownloadsPanel(onClose: () -> Unit, onAll: () -> Unit) {
    val profile = com.nuvio.tv.livetv.ondemand.activeDownloadProfile()
    Panel(stringResource(R.string.mui_dl_settings), onClose, onAll) { first ->
        // The folder or quality goes under the name: beside it, a phone has no room for both.
        val row: DownloadRow = { title, _, value, modifier, onClick -> NuvioMenuRow(title, onClick = onClick, modifier = modifier, description = value) }
        if (profile != null) {
            NuvioMenuHeading(stringResource(R.string.dls_where))
            DownloadPlaces(profile, first, row)
        }
        NuvioMenuHeading(stringResource(R.string.dls_quality))
        DownloadQualities(first.takeIf { profile == null }, row)
    }
}
