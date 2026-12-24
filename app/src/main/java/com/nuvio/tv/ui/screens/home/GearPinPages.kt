package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector
import com.nuvio.tv.NUTUBE_LABEL
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.ButtonAction
import com.nuvio.tv.core.launcher.ButtonKeyEventHandler
import com.nuvio.tv.core.launcher.MappablePage
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.livetv.calendar.SideMenuPages
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.sports.SportsRepository
import com.nuvio.tv.music.MusicLaunch
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first

/** The pages of Nuvio that can be pinned to the gear panel, in the order Settings lists them. [id] is [SideMenuPages]'s. */
internal enum class GearPage(
    private val id: String,
    /** Null for nuTube, whose name isn't translated. */
    @param:StringRes private val labelRes: Int?,
    val action: ButtonAction,
    val icon: ImageVector? = null,
    @param:RawRes val iconRes: Int? = null
) {
    NUTUBE(SideMenuPages.YOUTUBE, null, ButtonAction.OpenPage(MappablePage.NUTUBE), iconRes = R.raw.sidebar_nutube),
    MUSIC(SideMenuPages.MUSIC, R.string.music_nav_label, ButtonAction.OpenPage(MappablePage.MUSIC), Icons.Default.LibraryMusic),
    RADIO(SideMenuPages.RADIO, R.string.radio_nav_label, ButtonAction.OpenPage(MappablePage.MUSIC), Icons.Default.Radio),
    LIVE_TV(SideMenuPages.LIVE_TV, R.string.iptv_settings_live_tv, ButtonAction.OpenTvGuide, Icons.Default.LiveTv),
    SPORTS(SideMenuPages.SPORTS, R.string.button_mapper_page_sports, ButtonAction.OpenPage(MappablePage.SPORTS), Icons.Default.EmojiEvents),
    ON_DEMAND(SideMenuPages.ON_DEMAND, R.string.button_mapper_page_on_demand, ButtonAction.OpenPage(MappablePage.ON_DEMAND), Icons.Default.VideoLibrary),
    RECORDINGS(SideMenuPages.RECORDINGS, R.string.button_mapper_page_recordings, ButtonAction.OpenPage(MappablePage.RECORDINGS), Icons.Default.RadioButtonChecked),
    DOWNLOADS(SideMenuPages.DOWNLOADS, R.string.button_mapper_page_downloads, ButtonAction.OpenPage(MappablePage.DOWNLOADS), Icons.Default.Download),
    LIBRARY(SideMenuPages.LIBRARY, R.string.nav_library, ButtonAction.OpenLibrary, iconRes = R.raw.sidebar_library),
    DISCOVER(SideMenuPages.DISCOVER, R.string.nav_discover, ButtonAction.OpenPage(MappablePage.DISCOVER), Icons.Default.Explore),
    SEARCH(SideMenuPages.SEARCH, R.string.nav_search, ButtonAction.OpenSearch, iconRes = R.raw.sidebar_search),
    CALENDAR(SideMenuPages.CALENDAR, R.string.nav_calendar, ButtonAction.OpenPage(MappablePage.CALENDAR), Icons.Default.CalendarMonth),
    APPS(SideMenuPages.APPS, R.string.apps_title, ButtonAction.OpenPage(MappablePage.APPS), Icons.Default.Apps),
    HOME(SideMenuPages.HOME, R.string.nav_home, ButtonAction.OpenHome, Icons.Default.Home),
    PROFILES("profiles", R.string.settings_profiles, ButtonAction.OpenProfileSwitcher, Icons.Default.People);

    /** What [HomeGearPins] keeps for this page. */
    val pinId = "nuvio:$id"

    fun label(context: Context): String = labelRes?.let(context::getString) ?: NUTUBE_LABEL

    companion object {
        fun of(pinId: String): GearPage? = entries.firstOrNull { it.pinId == pinId }

        /** The pages that aren't switched off. */
        fun available(settings: LiveTvSettings, sportsOn: Boolean, discover: DiscoverLocation): List<GearPage> {
            val hidden = SideMenuPages.hidden(settings.sideMenuHidden)
            return entries.filter { page ->
                when (page) {
                    LIVE_TV -> settings.showInSidebar
                    SPORTS -> sportsOn
                    ON_DEMAND -> settings.onDemandEnabled && settings.onDemandInSidebar
                    RECORDINGS -> settings.showInSidebar && settings.recordingsInSidebar
                    DISCOVER -> discover != DiscoverLocation.OFF
                    // Its menu entry is off until it's asked for, so only Music being off takes it away.
                    RADIO -> MUSIC.id !in hidden
                    else -> page.id !in hidden
                }
            }
        }

        suspend fun available(context: Context): List<GearPage> = gearPinsEntryPoint(context).run {
            available(liveTvPreferences().settings.first(), sportsRepository().settings.value.showInSidebar, layoutPreferences().discoverLocation.first())
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface GearPinsEntryPoint {
    fun liveTvPreferences(): LiveTvPreferences
    fun sportsRepository(): SportsRepository
    fun layoutPreferences(): LayoutPreferenceDataStore
}

private fun gearPinsEntryPoint(context: Context): GearPinsEntryPoint =
    EntryPointAccessors.fromApplication(context.applicationContext, GearPinsEntryPoint::class.java)

/** Opens [page] in Nuvio. */
internal fun openGearPage(context: Context, page: GearPage) {
    if (page == GearPage.RADIO) MusicLaunch.openRadio()
    ButtonKeyEventHandler.fromContext(context)?.actionExecutor?.execute(page.action)
}
