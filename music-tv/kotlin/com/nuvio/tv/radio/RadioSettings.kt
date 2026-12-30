package com.nuvio.tv.radio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.livetv.mui.MuiItem
import com.nuvio.tv.music.MusicRuntime
import com.nuvio.tv.music.MusicSecurePreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Radio's part of the Music settings: the country the Radio tab opens on, and Last.fm. */
@Composable
internal fun RadioSettingsRows(
    profile: Int,
    action: @Composable (String, String?, String?, Modifier, () -> Unit) -> Unit,
    choice: @Composable (String, String?, List<String>, Int, (Int) -> Unit) -> Unit
) {
    val context = LocalContext.current
    remember(context) { prepareRadio(context); RadioScrobble.init(context) }
    val standard by RadioLibrary.standardCountry.collectAsState()
    val scrobble by RadioScrobble.enabled.collectAsState()
    var picking by remember { mutableStateOf(false) }
    action(
        stringResource(R.string.radio_settings_country), stringResource(R.string.radio_settings_country_sub),
        standard?.let(RadioLibrary::countryName) ?: stringResource(R.string.radio_settings_country_last), Modifier
    ) { picking = true }
    if (rememberSongAccount(profile)) choice(
        stringResource(R.string.radio_scrobble_title), stringResource(R.string.radio_scrobble_sub),
        listOf(stringResource(R.string.music_mx_off), stringResource(R.string.music_mx_on)), if (scrobble) 1 else 0,
        { RadioScrobble.setEnabled(it == 1) }
    )
    if (picking) {
        val countries by produceState(emptyList<RadioCategory>()) {
            value = runCatching { RadioBrowserApi.topCountries(limit = 250) }.getOrDefault(emptyList())
        }
        RadioCountryPicker(
            countries = countries,
            current = standard,
            onPick = RadioLibrary::setStandardCountry,
            onClose = { picking = false },
            first = MuiItem(stringResource(R.string.radio_settings_country_last), selected = standard == null) {
                RadioLibrary.setStandardCountry(null)
                picking = false
            }
        )
    }
}

/** Whether the songs a station names have somewhere to go: [profile] is signed in to Last.fm or ListenBrainz. */
@Composable
private fun rememberSongAccount(profile: Int): Boolean {
    val context = LocalContext.current
    val music = MusicRuntime.open.collectAsState().value?.takeIf { it.profile == profile }
    // Signing in or out in Integrations looks again.
    val lastFm = music?.musicScrobbler?.config?.collectAsState()?.value
    val listenBrainz = music?.musicListenBrainz?.config?.collectAsState()?.value
    return produceState(false, profile, lastFm, listenBrainz) {
        value = withContext(Dispatchers.IO) {
            MusicSecurePreferencesStore.has(context, "nuvio_music_lastfm_secure", profile, "session_key") ||
                MusicSecurePreferencesStore.has(context, "nuvio_music_listenbrainz_secure", profile, "token")
        }
    }.value
}
