package com.nuvio.tv.ui.navigation

import androidx.navigation.NavHostController
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge

/** Opens Search with [words] typed: a cast member without a page of their own. */
internal fun NavHostController.searchFor(words: String) {
    LiveTvSearchBridge.origin.value = LiveTvSearchBridge.HOME
    LiveTvSearchBridge.pending.value = words
    navigate(Screen.Search.route) { launchSingleTop = true }
}
