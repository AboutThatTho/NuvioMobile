package com.nuvio.tv.mobile

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsPickerOption
import com.nuvio.tv.ui.screens.settings.SettingsSingleChoiceDialog

/** When a phone's playing video goes into the small window. Kept, and synced, with the window's size (PipWindow). */
internal object PhonePip {
    enum class Mode(@StringRes val label: Int) {
        AUTOMATIC(R.string.iptv_settings_automatic), BUTTON(R.string.pip_mode_button), OFF(R.string.nutube_still_watching_never)
    }

    private const val PREFS = "launcher_pip"
    private const val KEY = "phone_mode"
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE) // sync-check: ok: launcher_pip syncs as a whole (LauncherSettingsSync)

    fun mode(context: Context): Mode = prefs(context).getString(KEY, null).let { saved -> Mode.entries.firstOrNull { it.name == saved } ?: Mode.AUTOMATIC }
    fun setMode(context: Context, mode: Mode) = prefs(context).edit().putString(KEY, mode.name).apply()

    /** Leaving the app, or Back from a nuTube video, shrinks the video. */
    fun onLeaving(context: Context): Boolean = mode(context) == Mode.AUTOMATIC

    /** nuTube's menu has the button, and a video can be pulled down into the window. */
    fun button(context: Context): Boolean = mode(context) != Mode.OFF
}

/** The setting, on a phone or tablet only. */
@Composable
internal fun PhonePipSettingRow() {
    if (!rememberIsPhoneDevice()) return
    val context = LocalContext.current
    var mode by remember { mutableStateOf(PhonePip.mode(context)) }
    var picking by remember { mutableStateOf(false) }
    val title = stringResource(R.string.pip_title)
    SettingsActionRow(title, stringResource(R.string.pip_mode_sub), stringResource(mode.label), onClick = { picking = true })
    if (picking) SettingsSingleChoiceDialog(
        title = title,
        subtitle = stringResource(R.string.pip_mode_sub),
        options = PhonePip.Mode.entries.map { SettingsPickerOption(it, stringResource(it.label)) },
        selectedValue = mode,
        onOptionSelected = { PhonePip.setMode(context, it); mode = it; picking = false },
        onDismiss = { picking = false }
    )
}
