package com.nuvio.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.home.HomeQuickTiles
import com.nuvio.tv.ui.screens.home.HomeTopBarOrder
import com.nuvio.tv.ui.screens.home.HomeWeather
import com.nuvio.tv.ui.screens.home.LauncherClockFormat
import com.nuvio.tv.ui.screens.home.LauncherClockVisibility
import com.nuvio.tv.ui.screens.home.rememberHiddenClockSpots
import com.nuvio.tv.ui.screens.home.rememberHomeQuickTiles
import com.nuvio.tv.ui.screens.home.rememberHomeTopBarOrder
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlinx.coroutines.launch

/** Settings → Launcher → Quick Settings Bar: the order of Home's top bar, what shows on Home and in Ambient Mode, 12/24-hour, °C/°F and where the weather is for. */
@Composable
internal fun LauncherClockWeatherSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clockMode by LauncherClockFormat.mode.collectAsState()
    var units by remember { mutableStateOf(HomeWeather.units(context)) }
    var city by remember { mutableStateOf(HomeWeather.city(context)) }
    var typingCity by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var notFound by remember { mutableStateOf(false) }

    val hidden = rememberHiddenClockSpots()
    var ordering by remember { mutableStateOf(false) }
    PageRow(
        label = stringResource(R.string.launcher_settings_top_bar_order),
        icon = Icons.Default.SwapHoriz,
        description = stringResource(R.string.launcher_settings_top_bar_order_desc),
        onClick = { ordering = true }
    )
    if (ordering) {
        OrderEditor(
            title = stringResource(R.string.launcher_settings_top_bar_order),
            subtitle = stringResource(com.nuvio.tv.mobile.touchHint(R.string.launcher_settings_top_bar_order_hint, R.string.mobile_order_hint_touch)),
            order = rememberHomeTopBarOrder(),
            label = { stringResource(it.labelRes) },
            isHidden = { it.hiddenBy in hidden },
            onChange = { HomeTopBarOrder.set(context, it) },
            onDone = { ordering = false }
        )
    }
    HiddenTilesSettingsRow()
    // Off by default: Notifications keep their own button. On, the button goes and the gear panel lists them.
    SettingsToggleRow(
        title = stringResource(R.string.launcher_settings_notifications_in_gear),
        subtitle = stringResource(R.string.launcher_settings_notifications_in_gear_desc),
        checked = LauncherClockVisibility.Spot.NOTIFICATIONS_BUTTON in hidden,
        onToggle = {
            LauncherClockVisibility.setShown(
                context,
                LauncherClockVisibility.Spot.NOTIFICATIONS_BUTTON,
                LauncherClockVisibility.Spot.NOTIFICATIONS_BUTTON in hidden
            )
        }
    )
    listOf(
        Triple(LauncherClockVisibility.Spot.HOME_CLOCK, R.string.launcher_settings_show_home_clock, R.string.launcher_settings_show_home_clock_desc),
        Triple(LauncherClockVisibility.Spot.HOME_WEATHER, R.string.launcher_settings_show_home_weather, R.string.launcher_settings_show_home_weather_desc),
        Triple(LauncherClockVisibility.Spot.AMBIENT_CLOCK, R.string.launcher_settings_show_ambient_clock, R.string.launcher_settings_show_ambient_clock_desc),
        Triple(LauncherClockVisibility.Spot.AMBIENT_WEATHER, R.string.launcher_settings_show_ambient_weather, R.string.launcher_settings_show_ambient_weather_desc),
        Triple(LauncherClockVisibility.Spot.HOME_VPN_BADGE, R.string.launcher_settings_show_home_vpn_badge, R.string.launcher_settings_show_home_vpn_badge_desc)
    ).forEach { (spot, label, description) ->
        SettingsToggleRow(
            title = stringResource(label),
            subtitle = stringResource(description),
            checked = spot !in hidden,
            onToggle = { LauncherClockVisibility.setShown(context, spot, spot in hidden) }
        )
    }
    PageChoice(
        label = stringResource(R.string.launcher_settings_clock_format),
        icon = Icons.Default.Schedule,
        description = stringResource(R.string.launcher_settings_clock_format_desc),
        options = LauncherClockFormat.Mode.entries,
        selected = clockMode ?: LauncherClockFormat.get(context),
        optionLabel = {
            stringResource(
                when (it) {
                    LauncherClockFormat.Mode.AUTO -> R.string.launcher_settings_clock_auto
                    LauncherClockFormat.Mode.H12 -> R.string.launcher_settings_clock_12
                    LauncherClockFormat.Mode.H24 -> R.string.launcher_settings_clock_24
                }
            )
        },
        onSelect = { LauncherClockFormat.set(context, it) }
    )
    PageChoice(
        label = stringResource(R.string.launcher_settings_weather_units),
        icon = Icons.Default.Cloud,
        description = stringResource(R.string.launcher_settings_weather_units_desc),
        options = listOf("auto", "c", "f"),
        selected = units,
        optionLabel = {
            stringResource(
                when (it) {
                    "c" -> R.string.launcher_settings_weather_celsius
                    "f" -> R.string.launcher_settings_weather_fahrenheit
                    else -> R.string.launcher_settings_clock_auto
                }
            )
        },
        onSelect = {
            units = it
            HomeWeather.setUnits(context, it)
            scope.launch { HomeWeather.refresh(context) }
        }
    )
    if (!typingCity) {
        PageRow(
            label = stringResource(R.string.launcher_settings_weather_location),
            icon = Icons.Default.LocationOn,
            description = if (notFound) stringResource(R.string.launcher_settings_weather_city_not_found)
            else stringResource(R.string.launcher_settings_weather_location_desc),
            value = city ?: stringResource(R.string.launcher_settings_clock_auto),
            onClick = {
                typed = city.orEmpty()
                typingCity = true
            }
        )
    } else {
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            runCatching { focus.requestFocus() }
            keyboard?.show()
        }
        // Back puts the box away without changing anything.
        BackHandler { typingCity = false }
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            singleLine = true,
            label = { Text(stringResource(R.string.launcher_settings_weather_city_hint)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                keyboard?.hide()
                typingCity = false
                scope.launch {
                    notFound = !HomeWeather.setCity(context, typed)
                    city = HomeWeather.city(context)
                }
            }),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                cursorColor = Color.White,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.Gray,
                focusedLabelColor = Color.White,
                unfocusedLabelColor = Color.Gray
            ),
            modifier = Modifier.fillMaxWidth().focusRequester(focus)
        )
    }
}

/** The gear panel's tiles hidden with a held OK; selecting one shows it again. */
@Composable
private fun HiddenTilesSettingsRow() {
    val context = LocalContext.current
    val tiles = rememberHomeQuickTiles()
    val hidden = tiles.order.filter { it in tiles.hidden }
    var open by remember { mutableStateOf(false) }
    PageRow(
        label = stringResource(R.string.launcher_settings_hidden_tiles),
        icon = Icons.Default.VisibilityOff,
        description = stringResource(R.string.launcher_settings_hidden_tiles_desc),
        value = if (hidden.isEmpty()) stringResource(R.string.hidden_apps_none) else hidden.size.toString(),
        enabled = hidden.isNotEmpty() || open,
        onClick = { open = true }
    )
    if (!open) return
    if (hidden.isEmpty()) {
        open = false
        return
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(hidden.size) { first.tryRequestFocus() }
    NuvioMenuDialog(
        title = stringResource(R.string.launcher_settings_hidden_tiles),
        subtitle = stringResource(R.string.launcher_settings_hidden_tiles_hint),
        onDismiss = { open = false },
        suppressFirstKeyUp = false
    ) {
        hidden.forEachIndexed { i, tile ->
            NuvioMenuRow(
                stringResource(tile.labelRes),
                onClick = { HomeQuickTiles.setHidden(context, tile, false) },
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier
            )
        }
    }
}
