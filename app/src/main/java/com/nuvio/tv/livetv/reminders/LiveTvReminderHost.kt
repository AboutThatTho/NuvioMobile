package com.nuvio.tv.livetv.reminders

import kotlinx.coroutines.flow.first
import com.nuvio.tv.livetv.ui.LiveType
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.Reminder
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.livetv.ui.LiveDialog
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.MenuItem
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.nuvio.tv.livetv.data.pruneReminders
import com.nuvio.tv.livetv.data.removeReminder
import com.nuvio.tv.ui.util.spokenHeading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderEntryPoint {
    fun liveTvPreferences(): LiveTvPreferences
    fun liveTvRepository(): LiveTvRepository
    fun liveTvPlayback(): LiveTvPlaybackController
}

/**
 * Shows "Remind me" messages anywhere in Nuvio: a minute before the show starts, with Watch
 * (switches to the channel, full screen) or Dismiss. Lives next to the app's navigation.
 */
@Composable
fun LiveTvReminderHost(navController: NavController) {
    val context = LocalContext.current
    val entry = remember {
        runCatching { EntryPointAccessors.fromApplication(context.applicationContext, ReminderEntryPoint::class.java) }.getOrNull()
    } ?: return
    val scope = rememberCoroutineScope()
    // A show's page asked for Live TV (Watch live on its next episode).
    LaunchedEffect(Unit) {
        com.nuvio.tv.livetv.calendar.CalendarNav.openLive.collect {
            com.nuvio.tv.livetv.sports.openLiveTvFullscreen(navController)
        }
    }
    var due by remember { mutableStateOf<Reminder?>(null) }
    val shown = remember { HashSet<String>() }
    // When the reminder showing came due (see ReminderAge).
    val dueAt = remember { longArrayOf(0L) }

    LaunchedEffect(Unit) {
        val prefs = entry.liveTvPreferences()
        // Nothing runs while there are no reminders: this page is there for as long as the launcher is.
        prefs.userState.map { it.reminders }.distinctUntilChanged().catch { emit(emptyList()) }.collectLatest { reminders ->
            if (reminders.isEmpty()) return@collectLatest
            // Load channels in the background once there's a reminder, so Watch can tune in.
            entry.liveTvRepository().ensureLoaded(updateCheckDelayMs = 20_000)
            while (true) {
                val now = System.currentTimeMillis()
                runCatching { prefs.pruneReminders(now) }.onFailure { if (it is CancellationException) throw it }
                // It came due while the app was in the background and was never seen: dropped, as
                // its own two minutes would have, rather than shown on the way back.
                val waiting = due
                if (waiting != null && ReminderAge.expired(dueAt[0], now)) {
                    due = null
                    runCatching { prefs.removeReminder(waiting.channelKey, waiting.startMs) }.onFailure { if (it is CancellationException) throw it }
                }
                if (due == null) {
                    due = reminders.firstOrNull { r ->
                        "${r.channelKey}|${r.startMs}" !in shown && now >= r.startMs - 60_000 && now < r.startMs + 10 * 60_000
                    }?.also { shown += "${it.channelKey}|${it.startMs}"; dueAt[0] = now }
                }
                delay(10_000)
            }
        }
    }

    val r = due ?: return
    fun finish() {
        due = null
        scope.launch { entry.liveTvPreferences().removeReminder(r.channelKey, r.startMs) }
    }
    // Goes away by itself after a couple of minutes.
    LaunchedEffect(r) { delay(120_000); if (due == r) finish() }
    fun watch() {
        val channel = entry.liveTvRepository().channels.value.firstOrNull { it.key == r.channelKey }
        finish()
        scope.launch {
            if (channel == null) return@launch
            val prefs = entry.liveTvPreferences()
            val user = prefs.userState.first()
            // Another profile's reminder, for a playlist this profile has switched off: its channels aren't played here.
            if (user.hidesPlaylistOf(channel)) return@launch
            // A locked group's channel asks for its PIN in the guide.
            if (com.nuvio.tv.livetv.ui.channelNeedsPin(channel, prefs.currentSettings(), user)) {
                navController.navigate(Screen.LiveTv.route) { launchSingleTop = true }
                return@launch
            }
            entry.liveTvPlayback().play(channel)
            navController.navigate(Screen.LiveTv.route) {
                popUpTo(navController.graph.startDestinationId) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            navController.navigate(Screen.LiveTvPlayer.route) { launchSingleTop = true }
        }
    }
    val first = remember(r) { FocusRequester() }
    LiveDialog(onDismiss = { finish() }, width = 460.dp) {
        // Counts down to the start, a tick a second.
        val left by produceState(r.startMs - System.currentTimeMillis(), r) {
            while (true) { value = r.startMs - System.currentTimeMillis(); delay(1_000) }
        }
        LiveText(
            if (left > 0) stringResource(R.string.mui7_reminder_soon, android.text.format.DateUtils.formatElapsedTime(left / 1_000 + 1))
            else stringResource(R.string.mui7_reminder_now),
            color = NuvioTheme.colors.Secondary, size = LiveType.Body, weight = FontWeight.SemiBold
        )
        LiveText(r.title, size = LiveType.Large, weight = FontWeight.Bold, maxLines = 2, modifier = Modifier.spokenHeading())
        LiveText(
            "${com.nuvio.tv.livetv.ui.formatClock(r.startMs, com.nuvio.tv.livetv.ui.LiveClock.use24h)} · ${r.channelName}",
            color = NuvioTheme.colors.TextSecondary, size = LiveType.Body
        )
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MenuItem(stringResource(R.string.iptv_rec_watch), Modifier.focusRequester(first)) { watch() }
            MenuItem(stringResource(R.string.web_btn_dismiss)) { finish() }
        }
    }
    LaunchedEffect(r) { delay(80); runCatching { first.requestFocus() } }
}
