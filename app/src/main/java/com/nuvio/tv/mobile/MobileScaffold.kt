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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.tv.material3.Text
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.ui.components.SkinPanelKind
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.navigation.NuvioNavHost
import com.nuvio.tv.ui.theme.NuvioTheme

/** Every page the menu shows, as the mobile view can list them (no groups, children, apps, or the Apps page). */
private fun pageItems(all: List<DrawerItem>): List<DrawerItem> =
    all.filter { !it.isGroup && !it.isChild && it.appPackage == null && it.route != com.nuvio.tv.ui.navigation.Screen.Apps.route }

/** The bar shows these pages; everything else goes in the More list. */
private val mainRoutes = listOf(
    com.nuvio.tv.ui.navigation.Screen.Home.route,
    com.nuvio.tv.ui.navigation.Screen.Search.route,
    com.nuvio.tv.ui.navigation.Screen.Library.route,
    com.nuvio.tv.ui.navigation.Screen.LiveTv.route,
)

/** How many pages fit in the bar beside More and the profile picture. */
private const val BAR_PAGES = 5

/** One more button, the first of these that is on the menu. */
private val extraRoutes = listOf(
    com.nuvio.tv.ui.navigation.Screen.YouTube.route,
    com.nuvio.tv.ui.navigation.Screen.Sports.route,
    com.nuvio.tv.ui.navigation.Screen.Music.route,
    com.nuvio.tv.ui.navigation.Screen.Calendar.route,
)

/** [ownOrder]: the phone has its own menu ([PhoneOwnMenu]), so the bar is its first pages in the order chosen there. */
private fun barItems(pages: List<DrawerItem>, ownOrder: Boolean): List<DrawerItem> =
    if (ownOrder) pages.filter { it.route != com.nuvio.tv.ui.navigation.Screen.Settings.route }.take(BAR_PAGES)
    else (mainRoutes + listOfNotNull(extraRoutes.firstOrNull { r -> pages.any { it.route == r } })).mapNotNull { r -> pages.firstOrNull { it.route == r } }

private fun morePages(pages: List<DrawerItem>, ownOrder: Boolean): List<DrawerItem> {
    val bar = barItems(pages, ownOrder)
    return pages.filter { it !in bar && it.route != com.nuvio.tv.ui.navigation.Screen.Settings.route }
}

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
    val ownMenus by PhoneOwnMenu.state.collectAsState()
    val ownOrder = com.nuvio.tv.core.profile.ActiveProfile.id in ownMenus
    var showMore by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (showMore) {
        MobileMoreSheet(
            pages = morePages(pageItems(items), ownOrder),
            selectedRoute = selectedDrawerRoute,
            onSelect = { showMore = false; onSelect(it) },
            onDismiss = { showMore = false },
        )
    }
    // The bar's own height, once drawn; before that, what it will be.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val navigationRoom = androidx.compose.foundation.layout.WindowInsets.Companion.navigationBars.asPaddingValues().calculateBottomPadding()
    var barHeight by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(BAR_HEIGHT + navigationRoom) }
    Box(Modifier.fillMaxSize()) {
        // Search draws its field at the very top; keep it below the status bar (Home draws behind it on purpose).
        val baseRoute = currentRoute?.substringBefore('?')
        val liveFullNow by com.nuvio.tv.livetv.ui.LiveTvFullscreen.active.collectAsState()
        // Every page sits below the status bar but the few drawn behind it on purpose (routesBehindStatusBar).
        val padTop = !liveFullNow && baseRoute != null && baseRoute.substringBefore('/') !in routesBehindStatusBar
        // Eased, so switching tabs slides the page under/out of the status bar instead of jumping.
        val topInset = androidx.compose.foundation.layout.WindowInsets.Companion.statusBars.asPaddingValues().calculateTopPadding()
        val animTop by androidx.compose.animation.core.animateDpAsState(if (padTop) topInset else 0.dp, androidx.compose.animation.core.tween(300), label = "mobileTopInset")
        // The status bar's room is given here, so pages that add their own (statusBarsPadding) don't add it twice.
        val insets = Modifier.padding(top = animTop).then(
            if (padTop) Modifier.consumeWindowInsets(androidx.compose.foundation.layout.WindowInsets.Companion.statusBars) else Modifier
        )
        Box(Modifier.fillMaxSize().then(insets)) {
            // Each page keeps clear of the bar itself (mobilePage), so it doesn't change size as the bar goes.
            androidx.compose.runtime.CompositionLocalProvider(
                LocalMobileBarRoom provides MobileBarRoom(rootRoutes, if (liveFullNow) 0.dp else barHeight)
            ) {
                AppPages(
                    navController = navController,
                    startDestination = startDestination,
                    hideBuiltInHeaders = hideBuiltInHeaders,
                    discoverIsRoot = com.nuvio.tv.ui.navigation.Screen.Discover.route in rootRoutes,
                )
            }
            // A title's page is drawn behind the clock and scrolls under it: a dark fade keeps the two apart.
            if (baseRoute?.substringBefore('/') == "detail" && !liveFullNow) Box(
                Modifier.fillMaxWidth().height(topInset * 1.6f).background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(com.nuvio.tv.ui.theme.NuvioTheme.colors.Background.let { listOf(it.copy(alpha = 0.9f), it.copy(alpha = 0.7f), it.copy(alpha = 0f)) })
                )
            )
            if (currentRoute != null && currentRoute.substringBefore('?') in routesNeedingBack) {
                Box(
                    Modifier.align(Alignment.TopStart).then(if (padTop) Modifier else Modifier.statusBarsPadding()).padding(8.dp).size(44.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(role = Role.Button) { navController.popBackStack() },
                    contentAlignment = Alignment.Center,
                ) { Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, contentDescription = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.action_back), tint = Color.White) }
            }
        }
        if (!liveFullNow) androidx.compose.animation.AnimatedVisibility(
            visible = currentRoute in rootRoutes,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.fadeIn(com.nuvio.tv.ui.theme.NuvioMotion.mediumTween()),
            exit = androidx.compose.animation.fadeOut(com.nuvio.tv.ui.theme.NuvioMotion.mediumTween()), // With the page it belongs to
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { barHeight = with(density) { it.height.toDp() } }
                    .skinPanel(androidx.compose.ui.graphics.RectangleShape, border = null, kind = SkinPanelKind.IN_PAGE)
                    .navigationBarsPadding(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                val pages = pageItems(items)
                val inBar = barItems(pages, ownOrder)
                val more = morePages(pages, ownOrder)
                inBar.forEach { item ->
                    MobileBarButton(item, selected = selectedDrawerRoute == item.route, onClick = { onSelect(item) })
                }
                if (more.isNotEmpty()) {
                    MobileMoreButton(
                        selected = more.any { it.route == selectedDrawerRoute },
                        onClick = { showMore = true },
                    )
                }
                // The profile picture opens Settings, like the official mobile app.
                val settingsItem = items.firstOrNull { it.route == com.nuvio.tv.ui.navigation.Screen.Settings.route }
                if (settingsItem != null) {
                    MobileProfileButton(
                        profile = activeProfile,
                        label = settingsItem.label,
                        selected = selectedDrawerRoute == settingsItem.route,
                        onClick = { onSelect(settingsItem) },
                    )
                }
            }
        }
    }
}

/** The height of the bar's buttons. */
private val BAR_HEIGHT = 56.dp

@Composable
private fun RowScope.MobileBarButton(item: DrawerItem, selected: Boolean, onClick: () -> Unit) {
    val tint = if (selected) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary
    Column(
        Modifier
            .weight(1f)
            .heightIn(min = BAR_HEIGHT)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val painter = item.icon?.let { rememberVectorPainter(it) } ?: item.iconRes?.let { com.nuvio.tv.ui.util.rememberRawSvgPainter(it) }
        if (painter != null) Icon(painter, contentDescription = item.label, tint = tint)
    }
}

@Composable
private fun RowScope.MobileProfileButton(profile: com.nuvio.tv.domain.model.UserProfile?, label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .heightIn(min = BAR_HEIGHT)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = label } // It opens Settings; the picture alone would say the profile's name
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        com.nuvio.tv.ui.components.ProfileAvatarCircle(
            name = profile?.name ?: "?",
            colorHex = profile?.avatarColorHex ?: "#1E88E5",
            size = 36.dp,
            isSelected = selected,
            avatarImageUrl = profile?.avatarUrl,
        )
    }
}

@Composable
private fun RowScope.MobileMoreButton(selected: Boolean, onClick: () -> Unit) {
    val tint = if (selected) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary
    Column(
        Modifier
            .weight(1f)
            .heightIn(min = BAR_HEIGHT)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Default.Menu, contentDescription = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.mobile_more), tint = tint)
    }
}

/** The full list of pages, opened from the More button. */
@Composable
private fun MobileMoreSheet(pages: List<DrawerItem>, selectedRoute: String?, onSelect: (DrawerItem) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .skinPanel(androidx.compose.foundation.shape.RoundedCornerShape(20.dp), border = null)
                .padding(vertical = 8.dp)
                .androidx_verticalScroll(),
        ) {
            pages.forEach { item ->
                val selected = item.route == selectedRoute
                val tint = if (selected) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(selected = selected, role = Role.Button) { onSelect(item) }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val painter = item.icon?.let { rememberVectorPainter(it) } ?: item.iconRes?.let { com.nuvio.tv.ui.util.rememberRawSvgPainter(it) }
                    if (painter != null) Icon(painter, contentDescription = null, tint = tint, modifier = Modifier.padding(end = 16.dp))
                    Text(item.label, color = tint, fontSize = 17.sp)
                }
            }
        }
    }
}

@Composable
private fun Modifier.androidx_verticalScroll(): Modifier =
    this.verticalScroll(androidx.compose.foundation.rememberScrollState())

/** Pages pushed from a menu that have no back button of their own; the phone floats one over their top-left corner. */
private val routesNeedingBack = setOf(
    "live_tv_settings", "recordings", "tmdb_settings", "theme_settings", "playback_settings", "about",
    "supporters_contributors", "licenses_attributions", "addon_manager", "catalog_order", "plugins", "layout_selection",
    "layout_settings", "account", "manage_profiles", "auth_sign_in", "auth_qr_sign_in", "sync_code_generate",
    "sync_code_claim", "collections", "collection_editor", "trakt", "watch_party", "on_demand",
)

/** Pages that play full screen, sideways on a phone ([MobileMode.hold]). */
internal val routesHoldingLandscape = setOf("player", "live_tv_player", "live_tv_multiview", "sports_multiview")

/**
 * Pages drawn behind the status bar on purpose: Home's hero, a title's backdrop, the players, the profile picker.
 * Every other page sits below it; listing the pages that needed it missed Library, Apps, Settings and more.
 */
private val routesBehindStatusBar = setOf(
    "home", "detail", "player", "live_tv_player", "live_tv_multiview", "sports_multiview", "profile_selection",
)
