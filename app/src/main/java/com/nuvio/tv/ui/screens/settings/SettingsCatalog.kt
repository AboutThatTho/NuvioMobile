package com.nuvio.tv.ui.screens.settings

internal enum class SettingsRailGroup {
    YOU,
    LOOK,
    WATCH,
    EXTRAS,
    SERVICES,
    SYSTEM
}

internal enum class SettingsCategory(val group: SettingsRailGroup) {
    SEARCH(SettingsRailGroup.YOU),
    ACCOUNT(SettingsRailGroup.YOU),
    // Profiles & Sync: Nuvio's profiles, sync to other devices and backups on one page.
    SHARING(SettingsRailGroup.YOU),
    PROFILES(SettingsRailGroup.YOU),
    WATCH_PARTY(SettingsRailGroup.YOU),
    APPEARANCE(SettingsRailGroup.LOOK),
    LAYOUT(SettingsRailGroup.LOOK),
    SIDE_MENU(SettingsRailGroup.LOOK), // Live TV fork
    CONTENT_DISCOVERY(SettingsRailGroup.WATCH),
    SCOUT(SettingsRailGroup.WATCH),
    PLAYBACK(SettingsRailGroup.WATCH),
    // The side menu's pages in its default order (SideMenuPages.DEFAULT_ORDER), then the VPN.
    CALENDAR(SettingsRailGroup.EXTRAS), // Live TV fork
    LIVE_TV(SettingsRailGroup.EXTRAS), // Live TV fork
    SPORTS(SettingsRailGroup.EXTRAS), // Live TV fork
    ON_DEMAND(SettingsRailGroup.EXTRAS), // Live TV fork
    DOWNLOADS(SettingsRailGroup.EXTRAS),
    YOUTUBE(SettingsRailGroup.EXTRAS),
    MUSIC(SettingsRailGroup.EXTRAS),
    VPN(SettingsRailGroup.EXTRAS),
    INTEGRATION(SettingsRailGroup.SERVICES),
    TRACKING(SettingsRailGroup.SERVICES),
    DEFAULT_LAUNCHER(SettingsRailGroup.SYSTEM), // Launcher
    LAUNCHER_BUTTONS(SettingsRailGroup.SYSTEM), // Launcher
    ADVANCED(SettingsRailGroup.SYSTEM),
    ABOUT(SettingsRailGroup.SYSTEM),
    DEBUG(SettingsRailGroup.SYSTEM),
    EXPERIENCE(SettingsRailGroup.SYSTEM)
}

internal fun visibleSettingsCategories(
    isPrimaryProfile: Boolean,
    isEssentialMode: Boolean,
    isDebugBuild: Boolean,
    isWatchPartyAvailable: Boolean = false
): List<SettingsCategory> = SettingsCategory.entries.filter { category ->
    when (category) {
        SettingsCategory.ACCOUNT -> isPrimaryProfile
        // Manage Profiles lives on Profiles & Sync now.
        SettingsCategory.PROFILES -> false
        SettingsCategory.SCOUT -> com.nuvio.tv.domain.model.ScoutFeature.available
        SettingsCategory.WATCH_PARTY -> isWatchPartyAvailable
        SettingsCategory.DEBUG -> isDebugBuild && !isEssentialMode
        SettingsCategory.EXPERIENCE -> false
        else -> true
    }
}

internal fun List<SettingsCategory>.startsNewGroup(index: Int): Boolean =
    index > 0 && this[index - 1].group != this[index].group
