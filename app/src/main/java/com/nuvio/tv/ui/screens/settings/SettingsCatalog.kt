package com.nuvio.tv.ui.screens.settings

/** A faint line in the rail separates the groups. */
internal enum class SettingsRailGroup {
    YOU,
    APP,
    SYSTEM
}

internal enum class SettingsCategory(val group: SettingsRailGroup) {
    SEARCH(SettingsRailGroup.YOU),
    // Account & Profiles: profiles, sync to other devices, backups and the Nuvio account on one page.
    SHARING(SettingsRailGroup.YOU),
    WATCH_PARTY(SettingsRailGroup.YOU),
    APPEARANCE(SettingsRailGroup.APP),
    LAYOUT(SettingsRailGroup.APP),
    SIDE_MENU(SettingsRailGroup.APP), // Live TV fork
    DEFAULT_LAUNCHER(SettingsRailGroup.APP), // Launcher
    CONTENT_DISCOVERY(SettingsRailGroup.APP),
    PLAYBACK(SettingsRailGroup.APP),
    DOWNLOADS(SettingsRailGroup.APP),
    DISCOVER(SettingsRailGroup.APP), // Discover
    CALENDAR(SettingsRailGroup.APP), // Live TV fork
    LIVE_TV(SettingsRailGroup.APP), // Live TV fork
    SPORTS(SettingsRailGroup.APP), // Live TV fork
    YOUTUBE(SettingsRailGroup.APP),
    MUSIC(SettingsRailGroup.APP),
    ON_DEMAND(SettingsRailGroup.APP), // Live TV fork
    INTEGRATION(SettingsRailGroup.SYSTEM), // Integrations & Tracking
    LAUNCHER_BUTTONS(SettingsRailGroup.SYSTEM), // Launcher
    VPN(SettingsRailGroup.SYSTEM),
    ADVANCED(SettingsRailGroup.SYSTEM),
    ABOUT(SettingsRailGroup.SYSTEM),
    DEBUG(SettingsRailGroup.SYSTEM),
    EXPERIENCE(SettingsRailGroup.SYSTEM)
}

internal fun visibleSettingsCategories(
    isEssentialMode: Boolean,
    isDebugBuild: Boolean,
    isWatchPartyAvailable: Boolean = false
): List<SettingsCategory> = SettingsCategory.entries.filter { category ->
    when (category) {
        SettingsCategory.DISCOVER -> com.nuvio.tv.domain.model.DiscoverFeature.available
        SettingsCategory.WATCH_PARTY -> isWatchPartyAvailable
        SettingsCategory.DEBUG -> isDebugBuild && !isEssentialMode
        SettingsCategory.EXPERIENCE -> false
        else -> true
    }
}

internal fun List<SettingsCategory>.startsNewGroup(index: Int): Boolean =
    index > 0 && this[index - 1].group != this[index].group
