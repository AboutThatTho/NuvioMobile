package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AmbientModeSettings
import com.nuvio.tv.domain.model.AmbientArtworkSources
import com.nuvio.tv.domain.model.AmbientTrendingPeriod

@Composable
internal fun AmbientModeSettingsCard(
    viewModel: AmbientModeSettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = uiState.settings
    var showTimeoutDialog by remember { mutableStateOf(false) }
    var showCatalogsDialog by remember { mutableStateOf(false) }
    var showSourceDialog by remember { mutableStateOf(false) }
    var showAlbumDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasImagePermission(context)) }
    var denied by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        denied = !ok
        if (ok) viewModel.setUsePhotos(true)
    }
    LaunchedEffect(settings.usePhotos, granted) { if (settings.usePhotos && granted) viewModel.loadAlbums() }
    val selectedCatalogs = settings.catalogKeys.filter { key -> uiState.catalogs.any { it.key == key } }

    SettingsGroupCard(
        modifier = Modifier.fillMaxWidth(),
        title = stringResource(R.string.ambient_mode_title),
        subtitle = stringResource(R.string.ambient_mode_subtitle)
    ) {
        SettingsToggleRow(
            title = stringResource(R.string.ambient_mode_title),
            subtitle = stringResource(com.nuvio.tv.mobile.touchHint(R.string.ambient_mode_enabled_subtitle, R.string.touch_ambient_sub)),
            checked = settings.enabled,
            onToggle = { viewModel.setEnabled(!settings.enabled) }
        )
        if (settings.enabled) {
            SettingsToggleRow(
                title = stringResource(R.string.ambient_mode_music_title),
                subtitle = stringResource(R.string.ambient_mode_music_subtitle),
                checked = settings.showDuringMusic,
                onToggle = { viewModel.setShowDuringMusic(!settings.showDuringMusic) }
            )
            SettingsActionRow(
                title = stringResource(R.string.ambient_mode_timeout),
                subtitle = stringResource(R.string.ambient_mode_timeout_subtitle),
                value = timeoutLabel(settings.timeoutMinutes),
                onClick = { showTimeoutDialog = true }
            )
            SettingsToggleRow(
                title = stringResource(R.string.ambient_allow_tv_sleep),
                subtitle = stringResource(R.string.ambient_allow_tv_sleep_subtitle),
                checked = settings.allowTvSleep,
                onToggle = { viewModel.setAllowTvSleep(!settings.allowTvSleep) }
            )
            AmbientChoiceRow(
                title = stringResource(R.string.ambient_slide_duration),
                subtitle = stringResource(R.string.ambient_slide_duration_subtitle),
                values = AmbientModeSettings.SLIDE_HOLD_OPTIONS_SECONDS,
                selected = settings.slideHoldSeconds,
                label = { stringResource(R.string.ambient_slide_seconds, it) },
                onSelected = viewModel::setSlideHoldSeconds
            )
            SettingsActionRow(
                title = stringResource(R.string.ambient_mode_source),
                subtitle = stringResource(
                    if (denied) R.string.picture_browser_denied else R.string.ambient_mode_source_subtitle
                ),
                value = sourceLabel(settings.usePhotos),
                onClick = { showSourceDialog = true }
            )
            if (!settings.usePhotos) {
                SettingsToggleRow(
                    title = stringResource(R.string.ambient_include_catalogs),
                    subtitle = stringResource(R.string.ambient_include_catalogs_subtitle),
                    checked = settings.artwork.includeCatalogs,
                    onToggle = { viewModel.setIncludeCatalogs(!settings.artwork.includeCatalogs) }
                )
                if (settings.artwork.includeCatalogs) {
                    SettingsActionRow(
                        title = stringResource(R.string.ambient_mode_catalogs),
                        subtitle = stringResource(R.string.ambient_mode_catalogs_subtitle),
                        value = if (selectedCatalogs.isEmpty()) {
                            stringResource(R.string.ambient_mode_catalogs_default)
                        } else {
                            stringResource(
                                R.string.ambient_mode_catalogs_count,
                                selectedCatalogs.size,
                                AmbientModeSettings.MAX_CATALOGS
                            )
                        },
                        enabled = uiState.catalogs.isNotEmpty(),
                        onClick = { showCatalogsDialog = true }
                    )
                }
                AmbientCountRow(
                    stringResource(R.string.ambient_continue_watching),
                    stringResource(R.string.ambient_continue_watching_subtitle),
                    settings.artwork.continueWatchingCount, viewModel::setContinueWatchingCount
                )
                AmbientCountRow(
                    stringResource(R.string.ambient_watchlist),
                    stringResource(R.string.ambient_watchlist_subtitle),
                    settings.artwork.watchlistCount, viewModel::setWatchlistCount
                )
                AmbientCountRow(
                    stringResource(R.string.ambient_tmdb_movies),
                    stringResource(R.string.ambient_tmdb_movies_subtitle),
                    settings.artwork.trendingMovieCount, viewModel::setTrendingMovieCount
                )
                AmbientCountRow(
                    stringResource(R.string.ambient_tmdb_tv),
                    stringResource(R.string.ambient_tmdb_tv_subtitle),
                    settings.artwork.trendingTvCount, viewModel::setTrendingTvCount
                )
                if (settings.artwork.trendingMovieCount > 0 || settings.artwork.trendingTvCount > 0) {
                    AmbientChoiceRow(
                        title = stringResource(R.string.ambient_trending_period),
                        subtitle = stringResource(R.string.ambient_trending_period_subtitle),
                        values = AmbientTrendingPeriod.entries,
                        selected = settings.artwork.trendingPeriod,
                        label = { period ->
                            stringResource(
                                if (period == AmbientTrendingPeriod.DAY) R.string.ambient_trending_day
                                else R.string.ambient_trending_week
                            )
                        },
                        onSelected = viewModel::setTrendingPeriod
                    )
                }
            } else if (granted) {
                SettingsActionRow(
                    title = stringResource(R.string.ambient_mode_album),
                    subtitle = stringResource(
                        if (uiState.albums?.isEmpty() == true) R.string.picture_browser_empty
                        else R.string.ambient_mode_album_subtitle
                    ),
                    value = uiState.albums?.firstOrNull { it.id == settings.photoAlbumId }?.name
                        ?: stringResource(
                            // A chosen folder that isn't there now, such as one on an unplugged USB drive.
                            if (settings.photoAlbumId != null && uiState.albums != null) R.string.ambient_mode_album_missing
                            else R.string.ambient_mode_album_all
                        ),
                    enabled = !uiState.albums.isNullOrEmpty() || settings.photoAlbumId != null,
                    onClick = { showAlbumDialog = true }
                )
            } else {
                SettingsActionRow(
                    title = stringResource(R.string.picture_browser_allow),
                    subtitle = stringResource(R.string.picture_browser_denied),
                    onClick = { permissionLauncher.launch(imagePermission()) }
                )
            }
        }
    }

    if (showTimeoutDialog) {
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.ambient_mode_timeout),
            subtitle = stringResource(R.string.ambient_mode_timeout_subtitle),
            options = AmbientModeSettings.TIMEOUT_OPTIONS_MINUTES.map { minutes ->
                SettingsPickerOption(minutes, timeoutLabel(minutes))
            },
            selectedValue = settings.timeoutMinutes,
            onOptionSelected = { minutes ->
                viewModel.setTimeoutMinutes(minutes)
                showTimeoutDialog = false
            },
            onDismiss = { showTimeoutDialog = false },
            maxHeight = 360.dp
        )
    }

    if (showSourceDialog) {
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.ambient_mode_source),
            subtitle = stringResource(R.string.ambient_mode_source_subtitle),
            options = listOf(false, true).map { SettingsPickerOption(it, sourceLabel(it)) },
            selectedValue = settings.usePhotos,
            onOptionSelected = { usePhotos ->
                showSourceDialog = false
                denied = false
                if (usePhotos && !granted) permissionLauncher.launch(imagePermission())
                else viewModel.setUsePhotos(usePhotos)
            },
            onDismiss = { showSourceDialog = false }
        )
    }

    if (showAlbumDialog) {
        SettingsSingleChoiceDialog<String?>(
            title = stringResource(R.string.ambient_mode_album),
            subtitle = stringResource(R.string.ambient_mode_album_subtitle),
            options = listOf(SettingsPickerOption<String?>(null, stringResource(R.string.ambient_mode_album_all))) +
                uiState.albums.orEmpty().map { album ->
                    SettingsPickerOption<String?>(album.id, album.name, trailing = album.count.toString())
                },
            selectedValue = settings.photoAlbumId,
            onOptionSelected = { albumId ->
                viewModel.setPhotoAlbum(albumId)
                showAlbumDialog = false
            },
            onDismiss = { showAlbumDialog = false },
            maxHeight = 460.dp
        )
    }

    if (showCatalogsDialog) {
        SettingsMultiChoiceDialog(
            title = stringResource(R.string.ambient_mode_catalogs),
            subtitle = stringResource(R.string.ambient_mode_catalogs_dialog_subtitle),
            options = uiState.catalogs.map { catalog ->
                SettingsPickerOption(catalog.key, catalog.title, description = catalog.source)
            },
            selectedValues = selectedCatalogs,
            onValuesSelected = { keys ->
                viewModel.setCatalogKeys(keys)
                showCatalogsDialog = false
            },
            onDismiss = { showCatalogsDialog = false },
            width = 620.dp,
            maxHeight = 460.dp,
            maxSelections = AmbientModeSettings.MAX_CATALOGS
        )
    }
}

@Composable
private fun timeoutLabel(minutes: Int): String =
    pluralStringResource(R.plurals.ambient_mode_timeout_minutes, minutes, minutes)

@Composable
private fun sourceLabel(usePhotos: Boolean): String =
    stringResource(if (usePhotos) R.string.ambient_mode_source_photos else R.string.ambient_mode_source_artwork)

@Composable
private fun AmbientCountRow(title: String, subtitle: String, selected: Int, onSelected: (Int) -> Unit) {
    AmbientChoiceRow(
        title = title,
        subtitle = subtitle,
        values = AmbientArtworkSources.COUNT_OPTIONS,
        selected = selected,
        label = { count ->
            if (count == 0) stringResource(R.string.ambient_source_off)
            else pluralStringResource(R.plurals.ambient_source_count, count, count)
        },
        onSelected = onSelected
    )
}

@Composable
private fun <T> AmbientChoiceRow(
    title: String,
    subtitle: String,
    values: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelected: (T) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    SettingsActionRow(
        title = title,
        subtitle = subtitle,
        value = label(selected),
        onClick = { showDialog = true }
    )
    if (showDialog) {
        SettingsSingleChoiceDialog(
            title = title,
            subtitle = subtitle,
            options = values.map { SettingsPickerOption(it, label(it)) },
            selectedValue = selected,
            onOptionSelected = {
                onSelected(it)
                showDialog = false
            },
            onDismiss = { showDialog = false },
            maxHeight = 360.dp
        )
    }
}
