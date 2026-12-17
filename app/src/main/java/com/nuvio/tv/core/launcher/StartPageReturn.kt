package com.nuvio.tv.core.launcher

import android.content.Context
import android.os.SystemClock
import androidx.navigation.NavHostController
import com.nuvio.tv.livetv.startup.StartPage
import com.nuvio.tv.ui.navigation.Screen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Fork: "Open the App On" for a launcher that is never closed. Its page used to be used only when the
 * app started, which a launcher hardly ever does. Now it is also where you land:
 * - after switching profile (the profile you pick opens on its own page), and
 * - the first time the launcher shows after the TV was off (asleep), whatever was on screen before, and
 * - when the launcher brings itself up (after boot, or when the Home button takeover reconnects).
 *
 * Pressing Home still goes to Home, as before.
 */
internal object StartPageReturn {
    /** A Home request arriving this soon after landing on the start page came with the wake-up itself. */
    private const val WAKE_HOME_GRACE_MS = 3_000L

    private val wakePending = MutableStateFlow(false)
    private val screenIsOn = MutableStateFlow(true)

    /** True from the screen going off until the launcher has opened the start page again. */
    val pending: StateFlow<Boolean> = wakePending

    /** Whether the screen is on (the start page is opened once it is, not while the TV is asleep). */
    val screenOn: StateFlow<Boolean> = screenIsOn

    @Volatile private var landedAtMs = 0L

    /** On a start the launcher makes itself (the Home takeover, after boot): open the start page, not Home. */
    const val EXTRA_START_PAGE = "com.nuvio.tv.extra.START_PAGE"

    /** From [LauncherHost], for an intent carrying [EXTRA_START_PAGE]. */
    fun startedByLauncher() {
        wakePending.value = true
    }

    /** From [LauncherInFront]'s screen receiver. */
    fun screenChanged(on: Boolean) {
        if (!on) wakePending.value = true
        screenIsOn.value = on
    }

    /** Takes the wake-up if one is waiting; true if the caller should open the start page. */
    fun takeWake(): Boolean {
        if (!wakePending.compareAndSet(true, false)) return false
        landedAtMs = SystemClock.elapsedRealtime()
        return true
    }

    /** A Home request that is really part of the wake-up just handled (the TV sends Home as it wakes). */
    fun partOfWake(): Boolean = SystemClock.elapsedRealtime() - landedAtMs < WAKE_HOME_GRACE_MS

    /** The page the profile in use opens on: its "Open the App On" choice, or Home. */
    fun route(context: Context, profileId: Int): String =
        StartPage.cachedRoute(context, profileId) ?: Screen.Home.route

    /** Goes to [route] as the only page (Back opens the menu there, as when the app starts on it). */
    fun open(navController: NavHostController, route: String) {
        if (navController.currentDestination?.route == route) return
        runCatching {
            navController.navigate(route) {
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }
}
