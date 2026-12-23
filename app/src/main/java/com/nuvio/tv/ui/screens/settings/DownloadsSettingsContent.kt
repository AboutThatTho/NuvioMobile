package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.mediaextras.LocalMediaAccess
import com.nuvio.tv.music.MusicAudioQuality
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.EntryPointAccessors

/*
 * Settings › Downloads (board T2): every download choice in one place. Where movies, NuTube videos and songs are
 * saved, NuTube's video quality and Music's song quality, and Google Drive for songs. The ⚙ on the Downloads page
 * opens this page. The same choices used to sit in Live TV › Recordings, Music's ⚙, Settings › Music and NuTube's
 * settings.
 */
@Composable
fun DownloadsSettingsContent(initialFocusRequester: FocusRequester? = null) {
    val context = LocalContext.current
    val app = context.applicationContext
    val profile = com.nuvio.tv.livetv.ondemand.activeDownloadProfile()
    val access = LocalMediaAccess.current
    val first = initialFocusRequester ?: remember { FocusRequester() }

    val row: DownloadRow = { title, hint, value, modifier, onClick ->
        SettingsActionRow(title = title, subtitle = hint, value = value, modifier = modifier, onClick = onClick)
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SettingsDetailHeader(title = stringResource(R.string.dls_title), subtitle = stringResource(R.string.dls_subtitle))
        LazyColumn(
            state = rememberSettingsSearchListState(),
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
        ) {
            item(key = "where") {
                SettingsGroupCard(title = stringResource(R.string.dls_where)) {
                    if (profile != null) DownloadPlaces(profile, first, row)
                }
            }
            item(key = "quality") {
                SettingsGroupCard(title = stringResource(R.string.dls_quality)) {
                    DownloadQualities(first.takeIf { profile == null }, row)
                }
            }
            if (access != null) item(key = "backup") {
                SettingsGroupCard(title = stringResource(R.string.dls_backup)) {
                    SettingsActionRow(
                        title = stringResource(R.string.dls_drive),
                        subtitle = stringResource(R.string.dls_drive_hint),
                        onClick = {
                            com.nuvio.tv.music.MusicLaunch.openLocal()
                            access.openMusic()
                        },
                    )
                }
            }
        }
    }
}

/** How a download choice is drawn: a row in Settings, a row in the Downloads page's panel (PageSettingsPanels.kt). */
internal typealias DownloadRow = @Composable (title: String, hint: String, value: String, modifier: Modifier, onClick: () -> Unit) -> Unit

/** Where movies, nuTube videos and songs are saved. */
@Composable
internal fun DownloadPlaces(profile: Int, first: FocusRequester, row: DownloadRow) {
    val app = LocalContext.current.applicationContext
    val downloads = remember(app) { com.nuvio.tv.livetv.ondemand.vodDownloads(app) }
    val folder by downloads.folder(profile).collectAsState()
    var picking by remember { mutableStateOf(false) }
    row(stringResource(R.string.dls_movies), stringResource(R.string.dls_movies_hint), folder?.label ?: stringResource(R.string.dls_not_chosen), Modifier.focusRequester(first)) { picking = true }
    com.nuvio.tv.youtube.VideoFolderSetting { value, open ->
        row(stringResource(R.string.dls_videos), stringResource(R.string.dls_videos_hint), value, Modifier, open)
    }
    com.nuvio.tv.youtube.VideoFolderSetting(songs = true) { value, open ->
        row(stringResource(R.string.dl_music_tab), stringResource(R.string.dls_music_hint), value, Modifier, open)
    }
    if (picking) com.nuvio.tv.livetv.ondemand.PlaylistDownloadFolderPicker(
        profile = profile,
        onChosen = { picking = false },
        onDismiss = { picking = false },
    )
}

/** nuTube's video quality and Music's song quality. */
@Composable
internal fun DownloadQualities(first: FocusRequester?, row: DownloadRow) {
    val context = LocalContext.current
    val app = context.applicationContext
    val access = LocalMediaAccess.current
    var height by remember { mutableIntStateOf(com.nuvio.tv.youtube.NuTubeDownloadQuality.get(app)) }
    var choosing by remember { mutableStateOf(false) }
    fun label(h: Int) = if (h == 0) context.getString(R.string.dls_ask) else context.getString(R.string.dls_up_to, h)
    row(stringResource(R.string.dls_video_quality), stringResource(R.string.dls_video_quality_hint), label(height), if (first != null) Modifier.focusRequester(first) else Modifier) { choosing = true }
    if (choosing) SettingsSingleChoiceDialog(
        title = stringResource(R.string.dls_video_quality),
        subtitle = stringResource(R.string.dls_video_quality_hint),
        options = com.nuvio.tv.youtube.NuTubeDownloadQuality.CHOICES.map { SettingsPickerOption(it, label(it)) },
        selectedValue = height,
        onOptionSelected = { h ->
            com.nuvio.tv.youtube.NuTubeDownloadQuality.set(app, h)
            height = h
            choosing = false
        },
        onDismiss = { choosing = false },
    )
    val session = access?.music
    if (session != null) {
        val store = remember(session) { session.online?.musicSettings ?: com.nuvio.tv.music.MusicSettingsStore(session.profile) }
        LaunchedEffect(store) { store.init(app) }
        val quality by store.downloadQuality.collectAsState()
        var choosing by remember { mutableStateOf(false) }
        fun label(q: MusicAudioQuality) = context.getString(
            when (q) {
                MusicAudioQuality.LOW -> R.string.dls_song_low
                MusicAudioQuality.MEDIUM -> R.string.dls_song_medium
                MusicAudioQuality.HIGH -> R.string.dls_song_high
            }
        )
        row(stringResource(R.string.dls_song_quality), stringResource(R.string.dls_song_quality_hint), label(quality), Modifier) { choosing = true }
        if (choosing) SettingsSingleChoiceDialog(
            title = stringResource(R.string.dls_song_quality),
            options = MusicAudioQuality.entries.map { SettingsPickerOption(it, label(it)) },
            selectedValue = quality,
            onOptionSelected = { q -> store.setDownloadQuality(q); choosing = false },
            onDismiss = { choosing = false },
        )
    }
}
