package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Which of the launcher's clocks, weather readings and the notifications button show (Settings → Launcher → Quick Settings Bar): Home's top bar and
 * Ambient Mode, each with its own clock and weather switch. Everything shows by default; only what was switched off is
 * stored, in the same file as [LauncherClockFormat] so Settings Sync carries it to the other TVs.
 */
internal object LauncherClockVisibility {
    enum class Spot(val key: String) {
        HOME_CLOCK("hide_home_clock"),
        HOME_WEATHER("hide_home_weather"),
        AMBIENT_CLOCK("hide_ambient_clock"),
        AMBIENT_WEATHER("hide_ambient_weather"),

        /** The bell button in Home's top bar. Switched off, the notifications show in the gear panel instead. */
        NOTIFICATIONS_BUTTON("hide_notifications_button"),

        /** The VPN badge in Home's top bar while the VPN is on. */
        HOME_VPN_BADGE("hide_home_vpn_badge"),

        /** The spot for Now Playing and the teams' score in Home's top bar. */
        HOME_NOW_PLAYING("hide_home_now_playing"),

        /** The TV inputs button in Home's top bar. */
        HOME_TV_INPUTS("hide_home_tv_inputs"),

        /** The profile picture being Home's settings button. Switched off, the bar has a gear and the profile apart. */
        PROFILE_AS_SETTINGS("separate_home_profile"),

        /** The profile's own button in Home's top bar, while it is apart from the settings button. */
        HOME_PROFILE("hide_home_profile")
    }

    private const val PREFS = "launcher_clock"
    private val _hidden = MutableStateFlow<Set<Spot>?>(null)
    val flow: StateFlow<Set<Spot>?> = _hidden

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun hidden(context: Context): Set<Spot> = _hidden.value
        ?: Spot.entries.filter { prefs(context).getBoolean(it.key, false) }.toSet().also { _hidden.value = it }

    fun isShown(context: Context, spot: Spot): Boolean = spot !in hidden(context)

    fun setShown(context: Context, spot: Spot, shown: Boolean) {
        prefs(context).edit().putBoolean(spot.key, !shown).apply()
        _hidden.value = if (shown) hidden(context) - spot else hidden(context) + spot
    }

    /** Settings Sync wrote this from another TV: read it again. */
    fun reload(context: Context) { _hidden.value = null; hidden(context) }
}

/** The switched-off spots, as a Composable value that follows Settings. */
@Composable
internal fun rememberHiddenClockSpots(): Set<LauncherClockVisibility.Spot> {
    val context = LocalContext.current
    val hidden by LauncherClockVisibility.flow.collectAsState()
    return hidden ?: LauncherClockVisibility.hidden(context)
}
