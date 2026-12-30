package com.nuvio.tv.livetv.record

import android.util.Log
import com.nuvio.tv.livetv.data.BackgroundWork
import com.nuvio.tv.livetv.model.LiveTvLoadReport
import com.nuvio.tv.livetv.player.LiveWatching
import java.io.File
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "LiveTvRecorder"

/** Why a check is paused, in plain words for the app's log. */
private fun LiveTvRecorder.scanBusyReason(): String = when {
    recordings.value.any { it.isRecording && !it.fromOtherTv } -> "a recording is under way"
    LiveWatching.active.value != null -> "live TV is playing"
    else -> "something is playing"
}

/** Why a check under way was called off, in plain words for the app's log. */
private fun LiveTvRecorder.scanStopReason(rec: LiveTvRecording): String {
    val now = recordings.value.firstOrNull { it.id == rec.id }
    return when {
        !settings.detectCommercials -> "commercial detection was turned off"
        _move.value != null -> "recordings are being moved"
        now == null -> "the recording left the recordings list"
        !now.commercialScanPending -> "the recording is no longer waiting for a check"
        now.status != RecordingStatus.DONE -> "the recording is no longer marked finished (${now.status.name.lowercase()})"
        now.dir != rec.dir -> "the recording's folder changed"
        now.startedAtMs != rec.startedAtMs -> "the recording's details changed"
        else -> "the app stopped it"
    }
}

/** A finished recording still waiting for its commercial check. */
internal fun queuedForScan(rec: LiveTvRecording): Boolean =
    rec.commercialScanPending && rec.status == RecordingStatus.DONE && !rec.fromOtherTv

/** Checks finished recordings for commercials, one at a time, whenever nothing plays or records. */
internal fun LiveTvRecorder.launchCommercialScans() {
    // Something playing or recording here: a commercial check under way pauses where it is
    // (and carries on from there afterwards) rather than starting over.
    val scanBusy = combine(recordings, BackgroundWork.nuvioPlaying, LiveWatching.active,
        BackgroundWork.recordingConversionActive) { list, playing, live, converting ->
        playing || live != null || converting || list.any { it.isRecording && !it.fromOtherTv }
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, true)
    scope.launch {
        // A check cut off by the app closing (or being shut down) leaves its scratch behind.
        RecordingCommercialDetector.leftover(appContext)?.let { (title, done) ->
            LiveTvLoadReport.add("Commercial check: \"$title\" was cut off when the app last closed" +
                (done?.let { " (at ${(it * 100).toInt()}%)" } ?: "") + "; it starts again from the beginning")
        }
        combine(recordings, prefs.settings.map { it.detectCommercials }.distinctUntilChanged(),
            scanBusy, move) { list, enabled, busy, moving ->
            // A move can take the folder away, so it's the one thing that stops a check.
            if (!enabled || moving != null) null
            else list.firstOrNull { it.id == RecordingCommercials.scanning.value && queuedForScan(it) }
                ?: if (busy) null else {
                    val pending = list.asReversed().filter(::queuedForScan)
                    pending.firstOrNull { !recordingFiles.isBusy(File(it.dir)) } ?: pending.firstOrNull()
                }
        }.distinctUntilChanged { a, b -> a?.id == b?.id && a?.dir == b?.dir && a?.startedAtMs == b?.startedAtMs }
            .collectLatest { rec ->
                if (rec != null) try {
                    scanRecording(rec, scanBusy)
                } finally {
                    stopServiceIfIdle()
                }
            }
    }
}

private suspend fun LiveTvRecorder.scanRecording(rec: LiveTvRecording, busy: StateFlow<Boolean>): Unit = coroutineScope {
    val dir = File(rec.dir)
    // Let joins, uploads and rapid channel changes settle before occupying a decoder.
    delay(1500)
    while (recordingFiles.isBusy(dir)) delay(2000)
    var edl = rec.detectedCommercials
    // -1 until a try finishes: every try failing shows "Couldn't check" on the recording.
    var found = -1
    RecordingCommercials.scanProgress.value = CommercialScanProgress.LearningLogo()
    RecordingCommercials.scanning.value = rec.id
    // Keep the app awake for the check whenever it's going (again, after a pause).
    val began = android.os.SystemClock.elapsedRealtime()
    fun pct() = when (val progress = RecordingCommercials.scanProgress.value) {
        is CommercialScanProgress.LearningLogo -> "logo analysis (${progress.seconds} s checked)"
        CommercialScanProgress.RestartAfterLowMemory -> "restart after low memory"
        is CommercialScanProgress.Scanning -> "${(progress.fraction * 100).toInt()}%"
    }
    fun took() = ((android.os.SystemClock.elapsedRealtime() - began) / 1000).let { if (it >= 60) "${it / 60} min ${it % 60} s" else "$it s" }
    LiveTvLoadReport.add("Commercial check: started \"${rec.title}\" (${(rec.durationSec / 60).toInt()} min, " +
        "${RecordingCommercialDetector.threads(appContext)} threads)")
    val awake = launch {
        var first = true
        busy.collect { paused ->
            RecordingCommercials.scanPaused.value = paused
            if (!first || paused) LiveTvLoadReport.add(
                if (paused) "Commercial check: paused at ${pct()} (${scanBusyReason()})"
                else "Commercial check: carrying on from ${pct()}")
            first = false
            if (!paused) LiveTvRecordingService.start(appContext, scanning = true)
        }
    }
    try {
        var attempt = 1
        while (attempt <= 3) {
            busy.first { !it }
            try {
                val durationMs = (rec.durationSec * 1000).toLong()
                val sidecar = commercialSidecarBreaks(appContext, dir, durationMs)
                found = if (sidecar == null) {
                    edl = RecordingCommercialDetector.scan(appContext, rec, busy) { RecordingCommercials.scanProgress.value = it }
                    RecordingCommercials.playbackBreaks(playlistFile(rec), edl, durationMs).size
                } else sidecar.size
                LiveTvLoadReport.add("Commercial check: finished \"${rec.title}\" in ${took()}: " +
                    if (found > 0) "$found commercial break${if (found == 1) "" else "s"}" else "no commercial breaks found")
                break
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                LiveTvLoadReport.add("Commercial check: stopped at ${pct()} after ${took()} (${scanStopReason(rec)}); it starts again from the beginning")
                throw cancelled
            } catch (dropped: RecordingCommercialDetector.Dropped) {
                // Not a failed try: it starts again once nothing is playing.
                Log.i(TAG, "Commercial scan dropped while paused to free memory")
                LiveTvLoadReport.add("Commercial check: dropped at ${pct()} because ${RecordingCommercialDetector.plainReason(dropped)}; it starts again from the beginning")
                RecordingCommercials.scanProgress.value = CommercialScanProgress.RestartAfterLowMemory
            } catch (e: Exception) {
                Log.w(TAG, "Commercial scan attempt $attempt failed", e)
                LiveTvLoadReport.add("Commercial check: try $attempt of 3 failed at ${pct()} after ${took()} because " +
                    RecordingCommercialDetector.plainReason(e) +
                    if (attempt < 3) "; trying again from the beginning in ${30 * attempt} s" else "; giving up (shows Couldn't check)")
                RecordingCommercials.scanProgress.value = CommercialScanProgress.LearningLogo()
                if (attempt < 3) delay(30_000L * attempt)
                attempt++
            }
        }
    } finally {
        awake.cancel()
        if (RecordingCommercials.scanning.value == rec.id) {
            RecordingCommercials.scanning.value = null
            RecordingCommercials.scanPaused.value = false
            RecordingCommercials.scanProgress.value = CommercialScanProgress.LearningLogo()
        }
    }
    currentCoroutineContext().ensureActive()
    synchronized(this@scanRecording) {
        val current = recordings.value.firstOrNull { it.id == rec.id && it.dir == rec.dir &&
            it.startedAtMs == rec.startedAtMs && queuedForScan(it) } ?: return@coroutineScope
        if (_move.value != null) return@coroutineScope
        val completed = current.copy(commercialScanPending = false, detectedCommercials = edl,
            commercialBreakCount = if (found >= 0) found else current.commercialBreakCount,
            commercialScanFailed = found < 0)
        val saved = dir.isDirectory && save(completed)
        update(completed)
        optimizationWorker.changed()
        if (!saved) Log.w(TAG, "Couldn't persist commercial markers for ${rec.id}")
        if (saved && NetworkFolderStore.isNetworkDir(dir)) recordingFiles.track(dir)
    }
}
