package com.nuvio.tv.livetv.data

import com.nuvio.tv.livetv.calendar.CalendarPlan
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.model.LiveTvSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

// A page switched off in Settings → Sidebar costs nothing: no updates, downloads or rows on Home. What was saved stays.

/** Whether Sports is on for the profile in use, as it changes. */
internal val LiveTvPreferences.sportsOn: Flow<Boolean>
    get() = combine(sportsSettingsJson, sportsShowInSidebar) { _, _ -> }.map { sportsShowInSidebarNow() }.distinctUntilChanged()

/** Whether [id] (a [SideMenuPages] page) is on. */
internal fun LiveTvSettings.pageOn(id: String): Boolean = id !in SideMenuPages.hidden(sideMenuHidden)

/** Whether the page a Home row comes from is on. Downloads and Recordings are only ever off the menu. */
internal fun HomeLiveRow.pageOn(s: LiveTvSettings, sportsOn: Boolean): Boolean = (s.showInSidebar || isSavedRow) && when (kind) {
    HomeLiveRow.KIND_SPORTS -> sportsOn
    HomeLiveRow.KIND_VOD -> s.onDemandEnabled
    HomeLiveRow.KIND_NUTUBE -> s.pageOn(SideMenuPages.YOUTUBE)
    HomeLiveRow.KIND_MUSIC -> s.pageOn(SideMenuPages.MUSIC) || s.pageOn(SideMenuPages.RADIO)
    else -> true
}

/** With Live TV off: a recording, reminder or Calendar plan already set still needs the channels and the guide. */
internal suspend fun LiveTvRepository.neededForWhatIsSet(): Boolean =
    recordingsSet() || prefs.userState.first().reminders.isNotEmpty() || CalendarPlan.decode(prefs.calendarPlans.first()).isNotEmpty()

/** Whether anything uses the channels and the guide: Live TV, Sports, or something already set. */
internal suspend fun LiveTvRepository.inUse(): Boolean =
    prefs.settings.first().showInSidebar || prefs.sportsShowInSidebarNow() || neededForWhatIsSet()

/** Switched off while the app runs: lets go of the guide in memory. Switched on again: catches up at once. */
internal suspend fun LiveTvRepository.followPageSwitch() {
    combine(prefs.settings.map { it.showInSidebar }.distinctUntilChanged(), prefs.sportsOn) { live, sports -> live || sports }
        .distinctUntilChanged().drop(1).collect { on ->
            if (on) refreshIfStale() else if (!inUse()) releaseOffScreenGuide()
        }
}
