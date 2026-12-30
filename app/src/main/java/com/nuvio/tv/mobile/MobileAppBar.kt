package com.nuvio.tv.mobile

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.theme.NuvioTheme

/** A page of nuTube's or Music's own, as a button of the phone's bar. */
internal data class AppPage(val label: String, val icon: ImageVector, val selected: Boolean, val mark: AppMark? = null)

/** The [pages] of the app open at [route], drawn with its [look]; [open] goes to one by its place in the list. */
internal data class AppPages(val route: String, val look: AppBarLook, val pages: List<AppPage>, val open: (Int) -> Unit)

/**
 * Settings › Menu Bar › "Contextual Menu Bar" (upright phones, on unless switched off): while nuTube or Music is open
 * the bar at the bottom has that app's pages ([AppBarPages]), and More has all of Nuvio's.
 */
internal object MobileAppBar {
    /** What the page that is open put in the bar. */
    var app by mutableStateOf<AppPages?>(null)

    private var changes by mutableIntStateOf(0)
    private fun store(context: Context) = context.getSharedPreferences("mobile_app_bar", Context.MODE_PRIVATE) // sync-check: ok: LauncherSettingsSync carries it

    fun on(context: Context): Boolean {
        changes // read, so what shows it follows a change
        return store(context).getBoolean("on", true)
    }

    fun set(context: Context, on: Boolean) { store(context).edit().putBoolean("on", on).apply(); changes++ }

    /** How the bar looks (Settings › Menu Bar › "Navigation Bar"). */
    fun style(context: Context): BarStyle {
        changes
        return BarStyle.of(store(context).getString("style", null))
    }

    fun setStyle(context: Context, style: BarStyle) { store(context).edit().putString("style", style.key).apply(); changes++ }

    /** Whether a TV that is around has its bar, [MobileOnTvBar], before it is connected. */
    fun showsTv(context: Context): Boolean {
        changes
        return store(context).getBoolean("tv", true)
    }

    fun showTv(context: Context, on: Boolean) { store(context).edit().putBoolean("tv", on).apply(); changes++ }

    /** After Setup Sync wrote the settings. */
    fun reload() { changes++ }
}

/** Whether nuTube and Music have their pages in the bar at the bottom, so not at their top. */
@Composable
internal fun rememberAppBarOn(): Boolean = rememberIsMobileView() && rememberIsPhoneDevice() && MobileAppBar.on(LocalContext.current)

/** Puts the [pages] of the app at [route] in the bar while it is on screen: its Home, its Search, then the rest. */
@Composable
internal fun AppBarPages(route: String, look: AppBarLook, pages: List<AppPage>, onOpen: (Int) -> Unit) {
    val latest by rememberUpdatedState(onOpen)
    val open = remember { { place: Int -> latest(place) } }
    SideEffect { MobileAppBar.app = AppPages(route, look, pages, open) }
    DisposableEffect(open) { onDispose { if (MobileAppBar.app?.open === open) MobileAppBar.app = null } }
}

private const val QUIET_TINT = 0.2f
private const val LIT_TINT = 0.45f

/** How many pages fit beside More; with more than that, the last place is Browse, which has the rest. */
private const val APP_PAGES = 4

/** The bar at the bottom while nuTube or Music is open: its pages, Browse for those that don't fit, then Nuvio's More. */
@Composable
internal fun MobileAppPagesBar(app: AppPages, onMore: () -> Unit, modifier: Modifier = Modifier) {
    val inBar = if (app.pages.size > APP_PAGES) APP_PAGES - 1 else app.pages.size
    val rest = app.pages.drop(inBar)
    var browsing by remember(app.route) { mutableStateOf(false) }
    // Only a touch of the app's colour, more of it on the page that is open; More is Nuvio's and stays as it was.
    val quiet = lerp(NuvioTheme.colors.TextSecondary, app.look.color, QUIET_TINT)
    val lit = lerp(NuvioTheme.colors.TextPrimary, app.look.color, LIT_TINT)
    MobileBarRow(modifier) {
        app.pages.take(inBar).forEachIndexed { place, page ->
            MobileBarButton(rememberAppBarIcon(page, app.look), page.label, page.selected, Modifier.selectable(page.selected, role = Role.Tab) { app.open(place) }, lit, quiet)
        }
        if (rest.isNotEmpty()) MobileBarButton(
            rememberVectorPainter(Icons.Default.GridView), stringResource(R.string.button_mapper_x_browse), rest.any { it.selected },
            Modifier.clickable(role = Role.Button) { browsing = true }, lit, quiet
        )
        MobileMoreButton(selected = false, onMore)
    }
    if (browsing) MobileSheet({ browsing = false }) { close ->
        rest.forEachIndexed { place, page ->
            MobileSheetRow(page.label, page.selected, onClick = { close { app.open(inBar + place) } }) {
                Icon(page.icon, contentDescription = null, tint = if (page.selected) lit else quiet)
            }
        }
    }
}

/** The setting's row on Settings › Menu Bar. */
@Composable
internal fun AppBarRow() {
    val context = LocalContext.current
    val on = MobileAppBar.on(context)
    SettingsToggleRow(stringResource(R.string.phone_app_bar), stringResource(R.string.phone_app_bar_sub), checked = on, onToggle = { MobileAppBar.set(context, !on) })
}

/** Settings › Menu Bar: brings back the bar to connect to a TV once its X has hidden it. */
@Composable
internal fun TvBarRow() {
    val context = LocalContext.current
    val on = MobileAppBar.showsTv(context)
    SettingsToggleRow(stringResource(R.string.tv_link_bar), stringResource(R.string.tv_link_bar_sub), checked = on, onToggle = { MobileAppBar.showTv(context, !on) })
}
