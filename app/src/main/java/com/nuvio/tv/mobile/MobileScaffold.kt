package com.nuvio.tv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.ui.components.SkinPanelKind
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.theme.NuvioTheme

/** Every page the menu shows, as the mobile view can list them (no groups, children, apps, or the Apps page). */
private fun pageItems(all: List<DrawerItem>): List<DrawerItem> =
    all.filter { !it.isGroup && !it.isChild && it.appPackage == null && it.route != com.nuvio.tv.ui.navigation.Screen.Apps.route }

/** How many pages the bar has beside More: any more and their names don't fit under them. */
private const val BAR_PAGES = 4

/** The bar shows the first [BAR_PAGES] of these that are on the menu; everything else goes in the More list. */
private val mainRoutes = listOf(
    com.nuvio.tv.ui.navigation.Screen.Home.route,
    com.nuvio.tv.ui.navigation.Screen.Search.route,
    com.nuvio.tv.ui.navigation.Screen.Library.route,
    com.nuvio.tv.ui.navigation.Screen.LiveTv.route,
    com.nuvio.tv.ui.navigation.Screen.YouTube.route,
    com.nuvio.tv.ui.navigation.Screen.Sports.route,
    com.nuvio.tv.ui.navigation.Screen.Music.route,
    com.nuvio.tv.ui.navigation.Screen.Calendar.route,
)

/** [ownOrder]: the phone has its own menu ([PhoneOwnMenu]), so the bar is its first pages in the order chosen there. */
private fun barItems(pages: List<DrawerItem>, ownOrder: Boolean): List<DrawerItem> =
    (if (ownOrder) pages.filter { it.route != com.nuvio.tv.ui.navigation.Screen.Settings.route } else mainRoutes.mapNotNull { r -> pages.firstOrNull { it.route == r } }).take(BAR_PAGES)

private fun morePages(pages: List<DrawerItem>, ownOrder: Boolean): List<DrawerItem> {
    val bar = barItems(pages, ownOrder)
    return pages.filter { it !in bar && it.route != com.nuvio.tv.ui.navigation.Screen.Settings.route }
}

/** The menu page being shown; Settings is one even when it was taken off the menu. */
internal fun menuRoute(selected: String?, current: String?): String? =
    selected ?: current.takeIf { it == com.nuvio.tv.ui.navigation.Screen.Settings.route }

/** The phone's replacement for the side menu: the same pages in a bottom bar, with the NavHost above it. */
@Composable
fun MobileScaffold(
    navController: NavHostController,
    startDestination: String,
    currentRoute: String?,
    rootRoutes: Set<String>,
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    hideBuiltInHeaders: Boolean,
    onSelect: (DrawerItem) -> Unit,
    activeProfile: com.nuvio.tv.domain.model.UserProfile? = null,
) {
    // The mobile view hides the Apps row; tell Home to re-read it when this view comes and goes (rotation).
    androidx.compose.runtime.DisposableEffect(Unit) {
        MobileMode.scaffoldShown = true
        com.nuvio.tv.core.apps.AppsRowVisibility.refresh()
        onDispose {
            MobileMode.scaffoldShown = false
            com.nuvio.tv.core.apps.AppsRowVisibility.refresh()
        }
    }
    // A phone shows its status bar, as phone apps do (the TV theme hides it; it came back anyway after a landscape
    // video, or with a swipe, over the pages' top buttons). Full-screen players still hide it while they play.
    val statusActivity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    androidx.compose.runtime.LaunchedEffect(statusActivity) {
        val window = statusActivity?.window ?: return@LaunchedEffect
        // The TV theme is full screen. Left on, Android could keep the page below the status bar and tell it there was
        // no navigation bar (seen on a first start after an install).
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            .show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
    }
    // The phone has no gear on Home, so Settings stays reachable even if it was taken off the menu.
    val settingsLabel = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.nav_settings)
    val items = if (drawerItems.any { it.route == com.nuvio.tv.ui.navigation.Screen.Settings.route }) drawerItems else
        drawerItems + DrawerItem(
            route = com.nuvio.tv.ui.navigation.Screen.Settings.route,
            label = settingsLabel,
            iconRes = com.nuvio.tv.R.raw.sidebar_settings,
            pinnedBottom = true,
        )
    // Settings is reached from More even when it was taken off the menu, so More is lit there too.
    val menuRoute = menuRoute(selectedDrawerRoute, currentRoute)
    // A page opened from a menu page (a title, Discover from Search) belongs to it: that button stays lit.
    var lastMenuRoute by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(currentRoute, menuRoute) { if (currentRoute in rootRoutes) lastMenuRoute = menuRoute }
    val litRoute = menuRoute ?: lastMenuRoute
    val ownMenus by PhoneOwnMenu.state.collectAsState()
    val ownOrder = com.nuvio.tv.core.profile.ActiveProfile.id in ownMenus
    var showMore by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val pages = pageItems(items)
    val searchNuvio = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.phone_search_nuvio)
    // nuTube and Music have their own pages in the bar; Nuvio's are then all in More, its Home and Search first.
    val app = MobileAppBar.app?.takeIf { rememberAppBarOn() && it.route == currentRoute?.substringBefore('?') }
    val more = if (app == null) morePages(pages, ownOrder) else nuvioPagesInMore(pages, searchNuvio)
    val settingsItem = items.firstOrNull { it.route == com.nuvio.tv.ui.navigation.Screen.Settings.route }
    if (showMore) {
        MobileMoreSheet(
            pages = more,
            settings = settingsItem,
            profile = activeProfile,
            selectedRoute = litRoute,
            onSelect = { showMore = false; onSelect(it) },
            onDismiss = { showMore = false },
            title = if (app == null) null else androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.app_name),
        )
    }
    // The bar's own height, once drawn; before that, what it will be.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val navigationRoom = androidx.compose.foundation.layout.WindowInsets.Companion.navigationBars.asPaddingValues().calculateBottomPadding()
    var barHeight by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(BAR_HEIGHT + navigationRoom) }
    Box(Modifier.fillMaxSize()) {
        val baseRoute = currentRoute?.substringBefore('?')
        val liveFullNow by com.nuvio.tv.livetv.ui.LiveTvFullscreen.active.collectAsState()
        val topInset = androidx.compose.foundation.layout.WindowInsets.Companion.statusBars.asPaddingValues().calculateTopPadding()
        Box(Modifier.fillMaxSize()) {
            // Each page keeps clear of the bar and the clock itself (mobilePage), so it doesn't change size as the bar goes.
            androidx.compose.runtime.CompositionLocalProvider(
                LocalMobileBarRoom provides MobileBarRoom(if (liveFullNow) 0.dp else barHeight, topInset, liveFullNow)
            ) {
                AppPages(
                    navController = navController,
                    startDestination = startDestination,
                    hideBuiltInHeaders = hideBuiltInHeaders,
                    discoverInMenu = drawerItems.any { it.route == com.nuvio.tv.ui.navigation.Screen.Discover.route },
                )
            }
            // A title's page and Home are drawn behind the clock and scroll under it: a dark fade keeps the two apart.
            val underClock = baseRoute?.substringBefore('/') == "detail" || baseRoute == "home" && com.nuvio.tv.ui.screens.home.HomeTopBarScroll.contentScrolled
            if (underClock && !liveFullNow) Box(
                Modifier.fillMaxWidth().height(topInset * 1.6f).background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(com.nuvio.tv.ui.theme.NuvioTheme.colors.Background.let { listOf(it.copy(alpha = 0.9f), it.copy(alpha = 0.7f), it.copy(alpha = 0f)) })
                )
            )
        }
        if (!liveFullNow) androidx.compose.animation.AnimatedVisibility(
            visible = hasBottomBar(currentRoute),
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.fadeIn(com.nuvio.tv.ui.theme.NuvioMotion.mediumTween()),
            exit = androidx.compose.animation.fadeOut(com.nuvio.tv.ui.theme.NuvioMotion.mediumTween()), // With the page it belongs to
        ) {
            Column(Modifier.onSizeChanged { barHeight = with(density) { it.height.toDp() } }) {
                val newTv = if (baseRoute == "home") rememberNewTv() else null
                if (newTv != null) MobileTvFoundCard(newTv)
                MobileOnTvBar(baseRoute, introduced = newTv != null)
                if (app != null) MobileAppPagesBar(app, onMore = { showMore = true })
                else MobileBottomBar(
                    pages = barItems(pages, ownOrder), selectedRoute = litRoute, moreSelected = litRoute == settingsItem?.route || more.any { it.route == litRoute },
                    onSelect = onSelect, onMore = { showMore = true }
                )
            }
        }
    }
}

/** The bar at the bottom of a phone: [pages], then More, each with its name. */
@Composable
internal fun MobileBottomBar(pages: List<DrawerItem>, selectedRoute: String?, moreSelected: Boolean, onSelect: (DrawerItem) -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier) {
    MobileBarRow(modifier) {
        pages.forEach { item ->
            val selected = selectedRoute == item.route
            MobileBarButton(item.painter(), item.label, selected, Modifier.selectable(selected, role = Role.Tab) { onSelect(item) })
        }
        MobileMoreButton(moreSelected, onMore)
    }
}

/** The panel at the bottom of a phone that holds the bar's buttons. */
@Composable
internal fun MobileBarRow(modifier: Modifier = Modifier, buttons: @Composable RowScope.() -> Unit) = Row(
    modifier
        .fillMaxWidth()
        .skinPanel(androidx.compose.ui.graphics.RectangleShape, border = null, kind = SkinPanelKind.IN_PAGE)
        .navigationBarsPadding(),
    content = buttons,
)

/** The bar's last button, always on the far right. */
@Composable
internal fun RowScope.MobileMoreButton(selected: Boolean, onMore: () -> Unit) = MobileBarButton(
    rememberVectorPainter(Icons.Default.Menu), androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.mobile_more), selected, Modifier.clickable(role = Role.Button, onClick = onMore)
)

/** The height of the bar's buttons. */
private val BAR_HEIGHT = 56.dp

/** One of the bar's buttons: its icon with its name under it, in [lit] for the page that is open, else its icon in [quiet]. */
@Composable
internal fun RowScope.MobileBarButton(icon: Painter?, label: String, selected: Boolean, press: Modifier, lit: Color = NuvioTheme.colors.Secondary, quiet: Color = NuvioTheme.colors.TextSecondary) {
    val tint = if (selected) lit else NuvioTheme.colors.TextSecondary
    Column(
        Modifier
            .weight(1f)
            .heightIn(min = BAR_HEIGHT)
            .then(press)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = if (selected) lit else quiet, modifier = Modifier.size(NuvioTheme.spacing.xl))
        Text(com.nuvio.tv.sidebarLabelText(label), inlineContent = com.nuvio.tv.sidebarLabelInline(tint), color = tint, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified), textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis) // Live TV is three words in Russian
    }
}

@Composable
private fun DrawerItem.painter(): Painter? = icon?.let { rememberVectorPainter(it) } ?: iconRes?.let { com.nuvio.tv.ui.util.rememberRawSvgPainter(it) }

/** What the More button opens: who is watching, which opens [settings], and the pages that aren't in the bar. */
@Composable
internal fun MobileMoreSheet(
    pages: List<DrawerItem>,
    settings: DrawerItem?,
    profile: com.nuvio.tv.domain.model.UserProfile?,
    selectedRoute: String?,
    onSelect: (DrawerItem) -> Unit,
    onDismiss: () -> Unit,
    /** Whose [pages] these are, over them, when another app's are in the bar. */
    title: String? = null,
) {
    MobileSheet(onDismiss) { close ->
        if (settings != null) {
            MobileSheetRow(settings.label, selected = settings.route == selectedRoute, above = profile?.name, onClick = { close { onSelect(settings) } }) {
                if (profile != null) com.nuvio.tv.ui.components.ProfileAvatarCircle(
                    name = profile.name, colorHex = profile.avatarColorHex, size = 40.dp, avatarImageUrl = profile.avatarUrl,
                ) else settings.painter()?.let { Icon(it, contentDescription = null, tint = NuvioTheme.colors.TextSecondary) }
            }
            if (pages.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.xs).height(NuvioTheme.spacing.hairline).background(NuvioTheme.colors.Border))
        }
        MobileTvRow(close)
        if (title != null) Text(
            title, Modifier.padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.xs),
            style = MaterialTheme.typography.labelLarge, color = NuvioTheme.colors.TextTertiary
        )
        pages.forEach { item ->
            val selected = item.route == selectedRoute
            MobileSheetRow(item.label, selected, onClick = { close { onSelect(item) } }) {
                item.painter()?.let { Icon(it, contentDescription = null, tint = if (selected) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary) }
            }
        }
    }
}

/** Nuvio's pages in More while nuTube or Music has the bar: Home and Search first, Search called [searchNuvio] as the bar has a Search of its own. */
internal fun nuvioPagesInMore(pages: List<DrawerItem>, searchNuvio: String): List<DrawerItem> =
    pages.filter { it.route != com.nuvio.tv.ui.navigation.Screen.Settings.route }
        .sortedBy { p -> mainRoutes.take(2).indexOf(p.route).let { if (it < 0) 2 else it } }
        .map { if (it.route == com.nuvio.tv.ui.navigation.Screen.Search.route) it.copy(label = searchNuvio) else it }

/** Pages that play full screen, sideways on a phone ([MobileMode.hold]). */
internal val routesHoldingLandscape = setOf("player", "live_tv_player", "live_tv_multiview", "sports_multiview")

/**
 * Pages drawn behind the status bar on purpose: Home's hero, a title's backdrop, the players, the profile picker.
 * Every other page sits below it; listing the pages that needed it missed Library, Apps, Settings and more.
 */
internal val routesBehindStatusBar = setOf(
    "home", "detail", "player", "live_tv_player", "live_tv_multiview", "sports_multiview", "profile_selection",
)
