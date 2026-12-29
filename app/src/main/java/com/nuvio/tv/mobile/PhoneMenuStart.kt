package com.nuvio.tv.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.core.apps.AppOrder
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.launcher.launcherApps
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.sync.LiveTvCloudSync
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** On a phone, gives a profile that is new here its own menu once the synced one has arrived ([PhoneOwnMenu]). */
@Composable
internal fun PhoneMenuStart(sync: LiveTvCloudSync?) {
    if (!rememberIsPhoneDevice()) return
    val context = LocalContext.current
    LaunchedEffect(sync) {
        val entry = EntryPointAccessors.fromApplication(context.applicationContext, CalendarEntryPoint::class.java)
        watchNewMenus(
            entry.liveTvPreferences(), entry.layoutPreferences(), launcherApps(context).pinned,
            synced = sync?.state?.map { it.lastSyncMs > 0 } ?: flowOf(false),
        )
    }
}

/** Keeps [PhoneOwnMenu.shown] up to date, and starts the own menu when setups have [synced]. */
internal suspend fun watchNewMenus(prefs: LiveTvPreferences, layout: LayoutPreferenceDataStore, pinned: Flow<List<String>>, synced: Flow<Boolean>) {
    val menu = combine(prefs.settings, prefs.sportsShowInSidebar, layout.discoverLocation, pinned) { s, _, discover, apps ->
        OwnMenu(discover = discover.name, pinned = AppOrder.encode(apps)).from(s)
    }
    combine(menu, prefs.activeProfileId, synced.distinctUntilChanged(), PhoneOwnMenu.state, PhoneOwnMenu.following) { now, profile, arrived, own, following ->
        Triple(now, profile, arrived).takeIf { profile !in own && profile !in following }
    }.distinctUntilChanged().collectLatest { new ->
        if (new == null) return@collectLatest
        val (now, profile, arrived) = new
        delay(SETTLE_MS) // After a switch of profile, all of it is the new one's
        val whole = now.copy(sports = prefs.sportsShowInSidebarNow())
        PhoneOwnMenu.shown = profile to whole
        if (!arrived) return@collectLatest
        delay(ARRIVE_MS)
        PhoneOwnMenu.startNew(profile, whole)
    }
}

private const val SETTLE_MS = 300L

/** What a sync brings is written in several steps; each change starts this again. */
private const val ARRIVE_MS = 3_000L
