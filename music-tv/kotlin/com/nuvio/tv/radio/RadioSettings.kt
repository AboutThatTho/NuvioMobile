package com.nuvio.tv.radio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.livetv.mui.MuiItem

/** Radio's part of the Music settings: the country the Radio tab opens on, collections in Library, and Last.fm. */
@Composable
internal fun RadioSettingsRows(
    action: @Composable (String, String?, String?, Modifier, () -> Unit) -> Unit,
    choice: @Composable (String, String?, List<String>, Int, (Int) -> Unit, FocusRequester?) -> Unit
) {
    val context = LocalContext.current
    remember(context) { prepareRadio(context); RadioScrobble.init(context) }
    val standard by RadioLibrary.standardCountry.collectAsState()
    val inLibrary by RadioCollections.inLibrary.collectAsState()
    val scrobble by RadioScrobble.enabled.collectAsState()
    var picking by remember { mutableStateOf(false) }
    action(
        stringResource(R.string.radio_settings_country), stringResource(R.string.radio_settings_country_sub),
        standard?.let(RadioLibrary::countryName) ?: stringResource(R.string.radio_settings_country_last), Modifier
    ) { picking = true }
    choice(
        stringResource(R.string.radio_settings_in_library), stringResource(R.string.radio_settings_in_library_sub),
        listOf(stringResource(R.string.music_mx_off), stringResource(R.string.music_mx_on)), if (inLibrary) 1 else 0,
        { RadioCollections.setInLibrary(it == 1) }, null
    )
    choice(
        stringResource(R.string.radio_scrobble_title), stringResource(R.string.radio_scrobble_sub),
        listOf(stringResource(R.string.music_mx_off), stringResource(R.string.music_mx_on)), if (scrobble) 1 else 0,
        { RadioScrobble.setEnabled(it == 1) }, null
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
