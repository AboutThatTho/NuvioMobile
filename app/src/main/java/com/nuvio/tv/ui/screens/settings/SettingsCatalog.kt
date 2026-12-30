package com.nuvio.tv.ui.screens.settings

/** A faint line in the rail separates the groups. */
internal enum class SettingsRailGroup {
    /** You, and how the app looks. */
    PERSONAL,
    /** Where things come from and how they play. */
    SOURCES,
    /** The app's own pages. */
    PAGES,
    SYSTEM
}

internal enum class SettingsCategory(val group: SettingsRailGroup) {
    SEARCH(SettingsRailGroup.PERSONAL),
    // Account & Profiles: profiles, sync to other devices, backups and the Nuvio account on one page.
    SHARING(SettingsRailGroup.PERSONAL),
    WATCH_PARTY(SettingsRailGroup.PERSONAL),
    APPEARANCE(SettingsRailGroup.PERSONAL),
    LAYOUT(SettingsRailGroup.PERSONAL),
    NOTIFICATIONS(SettingsRailGroup.PERSONAL), // Phones and tablets only
    SIDE_MENU(SettingsRailGroup.PERSONAL), // Live TV fork
    DEFAULT_LAUNCHER(SettingsRailGroup.PERSONAL), // Launcher
    CONTENT_DISCOVERY(SettingsRailGroup.SOURCES),
    INTEGRATION(SettingsRailGroup.SOURCES), // Integrations, with Tracking first
    PLAYBACK(SettingsRailGroup.SOURCES), // Downloads is one of its sections
    DISCOVER(SettingsRailGroup.PAGES), // Discover
    LIVE_TV(SettingsRailGroup.PAGES), // Live TV fork
    SPORTS(SettingsRailGroup.PAGES), // Live TV fork
    YOUTUBE(SettingsRailGroup.PAGES),
    MUSIC(SettingsRailGroup.PAGES),
    ON_DEMAND(SettingsRailGroup.PAGES), // Live TV fork
    CALENDAR(SettingsRailGroup.PAGES), // Live TV fork
    NUVITAR(SettingsRailGroup.PAGES), // Nuvio Launcher Thor: your Nuvitar, Screen Cred and badges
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
    isWatchPartyAvailable: Boolean = false,
    isPhone: Boolean = false
): List<SettingsCategory> = SettingsCategory.entries.filter { category ->
    when (category) {
        SettingsCategory.DISCOVER -> com.nuvio.tv.domain.model.DiscoverFeature.available
        SettingsCategory.WATCH_PARTY -> isWatchPartyAvailable
        SettingsCategory.NOTIFICATIONS -> isPhone
        SettingsCategory.DEBUG -> isDebugBuild && !isEssentialMode
        SettingsCategory.EXPERIENCE -> false
        else -> true
    }
}

internal fun List<SettingsCategory>.startsNewGroup(index: Int): Boolean =
    index > 0 && this[index - 1].group != this[index].group
