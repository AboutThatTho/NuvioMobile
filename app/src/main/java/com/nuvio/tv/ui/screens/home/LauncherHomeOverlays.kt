package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Settings, notifications and TV inputs at the top right of Home, and the panels they open (with the bell hidden, the gear panel holds the notifications).
 * `HomeScreen` makes one call to this from inside its content `Box`; the state lives here, not in `HomeScreen`.
 * Downloads is no longer here: Nuvio One moved it into Library. Home (the Home key, [scrollToTopTrigger]) closes the panels.
 */
@Composable
fun BoxScope.LauncherHomeOverlays(
    scrollToTopTrigger: Int,
    showHomeLoader: Boolean,
    onNavigateToSettings: () -> Unit,
    onOpenMusic: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onOpenWatchParty: (com.nuvio.tv.core.party.ActiveParty) -> Unit = {},
) {
    var showSettingsDrawer by rememberSaveable { mutableStateOf(false) }
    var showNotificationsDrawer by rememberSaveable { mutableStateOf(false) }
    var settingsDrawerInApps by remember { mutableStateOf(false) }
    // A remote button mapped to "Open Apps": the panel opens on its apps list.
    val gearRequested by com.nuvio.tv.core.launcher.GearPanelRequest.pending.collectAsState()
    LaunchedEffect(gearRequested) {
        val opens = gearRequested ?: return@LaunchedEffect
        com.nuvio.tv.core.launcher.GearPanelRequest.consume()
        showNotificationsDrawer = false
        settingsDrawerInApps = opens == com.nuvio.tv.core.launcher.GearPanelRequest.Opens.APPS
        showSettingsDrawer = true
    }

    var handledPanelCloseTrigger by rememberSaveable { mutableStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger != handledPanelCloseTrigger) {
            handledPanelCloseTrigger = scrollToTopTrigger
            showSettingsDrawer = false
            showNotificationsDrawer = false
        }
    }

    if (!showHomeLoader && !com.nuvio.tv.mobile.rememberIsMobileView()) { // No top bar in the mobile view
        HomeTopBarHeader(
            onNotificationsClick = { showNotificationsDrawer = true },
            onSettingsClick = { settingsDrawerInApps = false; showSettingsDrawer = true },
            modifier = Modifier.align(Alignment.TopEnd)
        )
    }
    if (!showHomeLoader) HomeMusicPill(onOpenMusic)
    if (!showHomeLoader && !showSettingsDrawer) WarmGearPins()
    if (showSettingsDrawer) {
        HomeSettingsDrawer(
            onDismiss = { showSettingsDrawer = false; settingsDrawerInApps = false },
            startInApps = settingsDrawerInApps,
            onOpenNuvioSettings = onNavigateToSettings,
            onOpenLibrary = onOpenLibrary,
            onOpenWatchParty = onOpenWatchParty,
            onHome = true
        )
    }
    if (showNotificationsDrawer) {
        NotificationsDrawer(onDismiss = { showNotificationsDrawer = false })
    }
    SetupCompileCover()
}
