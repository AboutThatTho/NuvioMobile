package com.nuvio.tv.livetv.ondemand

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.spokenSwitch
import com.nuvio.tv.mobile.LocalStatusBarRoom
import com.nuvio.tv.mobile.MobileTopLine
import com.nuvio.tv.mobile.mobileRowScroll
import com.nuvio.tv.mobile.rememberIsCompact
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.NuvioSwitch
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.rememberSettingsButton
import com.nuvio.tv.ui.screens.home.homeBarAlpha
import com.nuvio.tv.ui.screens.home.homeBarLeaves
import com.nuvio.tv.ui.theme.NuvioTheme

/** The room [OnDemandTopBar] takes above the page on an upright phone, where it doesn't lie over the page's top corner. */
internal val OnDemandTopLineHeight = 56.dp

/**
 * On Demand's buttons with Home's layouts (Tidy View off, or not in the Modern Interface): in the top corner over the
 * page, and on an upright phone a line of its own above it, like Sports' and Calendar's. On a phone or tablet held sideways they
 * leave while the page is scrolled, as Home's bar does: there is no height for a line of their own. [kind]: the kind
 * shown, null for no Movies / Series tabs.
 */
@Composable
internal fun OnDemandTopBar(
    playlist: (@Composable () -> Unit)?,
    kind: VodKind?,
    onKind: (VodKind) -> Unit,
    tidyOn: Boolean,
    onTidy: () -> Unit,
    onDownloads: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    toolbarFocus: FocusRequester,
    downloadsFocus: FocusRequester,
    searchFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val gear = rememberSettingsButton(onSettings)
    val kinds = @Composable {
        KindTab(stringResource(R.string.iptv_od_movies), selected = kind == VodKind.MOVIE) { onKind(VodKind.MOVIE) }
        KindTab(stringResource(R.string.iptv_od_series), selected = kind == VodKind.SERIES) { onKind(VodKind.SERIES) }
    }
    val downloads = @Composable {
        KindTab(stringResource(R.string.iptv_od_downloads), selected = false, modifier = Modifier.focusRequester(downloadsFocus), onClick = onDownloads)
    }
    val tidy = @Composable { TidySwitch(on = tidyOn, modifier = Modifier.focusRequester(toolbarFocus), onClick = onTidy) }
    val round = @Composable {
        NuvioRoundButton(Icons.Default.Search, stringResource(R.string.nav_search), onSearch, Modifier.focusRequester(searchFocus))
        NuvioRoundButton(Icons.Default.Settings, stringResource(R.string.mui_od_settings), gear.onClick, gear.modifier)
    }
    val sliding = @Composable {
        if (kind != null) kinds()
        downloads()
        tidy()
        if (playlist != null) playlist() // Its name can be long: last, so the tabs are in view.
    }
    if (rememberIsMobileView()) MobileTopLine(
        modifier.height(OnDemandTopLineHeight).padding(horizontal = NuvioTheme.spacing.lg), buttons = round, tabs = sliding
    ) else Row(
        modifier.padding(top = if (rememberIsPhoneDevice()) 18.dp else 24.dp, end = 32.dp) // By touch, level with the menu's button
            .leavesByTouch(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // A phone held sideways has no room for them all: a finger slides them, beside the menu's button.
        if (rememberIsCompact()) Row(
            Modifier.padding(start = 72.dp).weight(1f, fill = false).mobileRowScroll(),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
        ) { sliding() } else {
            if (playlist != null) {
                playlist()
                Spacer(Modifier.size(6.dp))
            }
            tidy()
            Spacer(Modifier.size(6.dp))
            if (kind != null) {
                kinds()
                Spacer(Modifier.size(6.dp))
            }
            downloads()
        }
        round()
    }
}

@Composable
private fun Modifier.leavesByTouch(): Modifier {
    if (!rememberIsPhoneDevice()) return this
    var focused by remember { mutableStateOf(false) }
    val alpha by homeBarAlpha(focused)
    return homeBarLeaves(touch = true) { alpha }.onFocusChanged { focused = it.hasFocus }
}

/**
 * The page [OnDemandTopBar] belongs to ([content]): under it on an upright phone while it is [shown], and on a TV when
 * the layout starts with headings instead of a picture ([headingsFirst]: Classic and Grid); its own background
 * still reaches up behind the bar and the status bar.
 */
@Composable
internal fun OnDemandUnderTopBar(shown: Boolean, headingsFirst: Boolean = false, content: @Composable () -> Unit) {
    val bar = if (shown && (rememberIsMobileView() || headingsFirst && !rememberIsPhoneDevice())) OnDemandTopLineHeight else 0.dp
    val above = LocalStatusBarRoom.current
    val barPx = with(LocalDensity.current) { bar.roundToPx() }
    CompositionLocalProvider(LocalStatusBarRoom provides remember(above, barPx) { { above() + barPx } }) {
        Box(Modifier.fillMaxSize().padding(top = bar)) { content() }
    }
}

/** "Tidy View" with a small on/off switch: Trending rows and Genres / Directors instead of the groups. */
@Composable
internal fun TidySwitch(on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = NuvioActionButton(
    stringResource(R.string.iptv_od_tidy_view), onClick, modifier.spokenSwitch(on),
    // The switch is taller than a line of text: it takes no more room than an icon, so the button is as tall as those beside it.
    trailing = { Box(Modifier.height(ButtonDefaults.IconSize).wrapContentHeight(unbounded = true)) { NuvioSwitch(on, ink = LocalContentColor.current) } }
)

/** "Playlist  All Playlists ▾", as the buttons beside it. */
@Composable
internal fun PlaylistButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) = NuvioActionButton(
    label, onClick, modifier,
    leading = { Text(stringResource(R.string.iptv_od_playlist), color = LocalContentColor.current.copy(alpha = 0.7f), maxLines = 1) },
    trailing = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize)) }
)

/** Movies, Series or Downloads: Nuvio's tab (ui/components/NuvioTabs.kt). */
@Composable
internal fun KindTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    NuvioTab(text = label, selected = selected, onClick = onClick, modifier = modifier)
}
