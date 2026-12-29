package com.nuvio.tv.core.launcher

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.nuvio.tv.core.runtime.BackgroundJobs
import com.nuvio.tv.livetv.crash.CrashCatcher
import com.nuvio.tv.livetv.data.BackgroundWork
import com.nuvio.tv.livetv.model.LiveTvLoadReport
import com.nuvio.tv.livetv.player.LiveWatching
import com.nuvio.tv.livetv.record.LiveTvRecordingService
import com.nuvio.tv.livetv.record.RecordingSchedulerEntryPoint
import com.nuvio.tv.music.InAppMusic
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * A launcher runs for weeks, so memory that slowly fills up is never given back. When it has grown a lot, the app starts
 * afresh while the TV is in standby, at most once a day, and Android opens the page again when the TV wakes.
 * Never while anything would be lost: a film left open, music, a recording (or one about to start), a download.
 */
object StandbyRestart {
    private const val TAG = "StandbyRestart"
    private const val PREFS = "standby_restart"
    private const val KEY_AT = "at"
    private const val KEY_WHY = "why"
    private const val IN_STANDBY_FOR_MS = 20 * 60_000L
    private const val CHECK_AGAIN_MS = 60 * 60_000L
    private const val STILL_ASLEEP_MS = 60_000L
    private const val ONCE_EVERY_MS = 24 * 60 * 60_000L
    private const val RECORDING_SOON_MS = 30 * 60_000L

    /** Memory at the first standby of this run, with everything already warmed up: what later standbys are compared with. */
    private var firstPssMb = 0L

    private fun prefsOf(app: Context) =
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE) // sync-check: ok: when this TV last started afresh

    /** Called once at app start, on a TV. */
    fun start(context: Context) {
        val app = context.applicationContext
        val prefs = prefsOf(app)
        prefs.getString(KEY_WHY, null)?.let {
            LiveTvLoadReport.add("Started afresh in standby: $it")
            prefs.edit().remove(KEY_WHY).apply()
        }
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            LauncherInFront.screenIsOn.collectLatest { on ->
                if (on) return@collectLatest
                delay(IN_STANDBY_FOR_MS)
                while (true) {
                    if (stillAsleep(app)) check(app)
                    delay(CHECK_AGAIN_MS)
                }
            }
        }
    }

    /** Not a box that slept through the wait and is only now waking up. */
    private suspend fun stillAsleep(app: Context): Boolean {
        val from = SystemClock.elapsedRealtime()
        delay(STILL_ASLEEP_MS)
        return asleep(app) && SystemClock.elapsedRealtime() - from < STILL_ASLEEP_MS * 2
    }

    private fun asleep(app: Context) = app.getSystemService(PowerManager::class.java)?.isInteractive == false

    private fun check(app: Context) {
        val prefs = prefsOf(app)
        if (System.currentTimeMillis() - prefs.getLong(KEY_AT, 0L) in 0 until ONCE_EVERY_MS) return
        Runtime.getRuntime().gc()
        val runtime = Runtime.getRuntime()
        val heapMb = (runtime.totalMemory() - runtime.freeMemory()) shr 20
        val pssMb = Debug.getPss() / 1024
        if (firstPssMb == 0L) firstPssMb = pssMb
        val why = grownTooMuch(heapMb, runtime.maxMemory() shr 20, pssMb, firstPssMb) ?: return
        val busy = inUse(app)
        if (busy != null) {
            Log.i(TAG, "$why, but $busy")
            return
        }
        if (!asleep(app)) return
        prefs.edit().putLong(KEY_AT, System.currentTimeMillis()).putString(KEY_WHY, why).commit()
        CrashCatcher.closingOnPurpose(app)
        // Back in the background straight away, so waking the TV doesn't wait for a cold start.
        val again = PendingIntent.getBroadcast(app, 0, Intent(app, StandbyRestartReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
        app.getSystemService(AlarmManager::class.java)?.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 2_000L, again)
        Process.killProcess(Process.myPid())
    }

    /** What would be lost by starting afresh now, or null when nothing would. */
    private fun inUse(app: Context): String? = when {
        BackgroundWork.nuvioPlaying.value || BackgroundWork.liveHold.value || LiveWatching.active.value != null -> "a video is open"
        InAppMusic.state.value.let { it.isPlaying || it.isBuffering } -> "music is playing"
        !LiveTvRecordingService.canTerminateOnExit() || BackgroundWork.recordingConversionActive.value -> "a recording is being made"
        recordingSoon(app) -> "a recording starts soon"
        ownServiceRunning(app) -> "a download, the VPN or something else is running"
        LauncherIdleCompile.running.value || BackgroundJobs.busy || BackgroundWork.heavyJobs.value > 0 -> "background work is running"
        else -> null
    }

    private fun recordingSoon(app: Context): Boolean {
        val now = System.currentTimeMillis()
        // Not readable counts as soon: a recording is never risked.
        return runCatching {
            val scheduler = EntryPointAccessors.fromApplication(app, RecordingSchedulerEntryPoint::class.java).scheduler()
            scheduler.schedules.value.any { scheduler.startsAt(it) in now - RECORDING_SOON_MS..now + RECORDING_SOON_MS }
        }.getOrDefault(true)
    }

    /** Downloads, music, a party, the VPN and an outside player each keep a service of ours in the foreground. */
    private fun ownServiceRunning(app: Context): Boolean = runCatching {
        @Suppress("DEPRECATION") // Still answers for the app's own services
        app.getSystemService(ActivityManager::class.java).getRunningServices(Int.MAX_VALUE).any { it.foreground && it.uid == Process.myUid() }
    }.getOrDefault(true)

    /** Why memory has grown enough to start afresh, or null: the app's own limit well used, or half as much again as at the first standby. */
    internal fun grownTooMuch(heapMb: Long, heapLimitMb: Long, pssMb: Long, firstPssMb: Long): String? = when {
        heapMb * 100 >= heapLimitMb * 65 -> "the app's memory was at $heapMb of $heapLimitMb MB with nothing going on"
        pssMb - firstPssMb >= 200 && pssMb * 2 >= firstPssMb * 3 -> "memory had grown from $firstPssMb to $pssMb MB"
        else -> null
    }
}

/** Only starts the app's process again after [StandbyRestart]; there is nothing else to do. */
class StandbyRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}
