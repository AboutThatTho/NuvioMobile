package com.nuvio.tv.ui.screens.player

import android.os.Debug
import android.os.SystemClock
import com.nuvio.tv.livetv.model.LiveTvLoadReport
import java.util.Locale

/** When the video playing now was started, and what sort of link it is, for its line in the report. */
internal class PlaybackReportStart {
    var kind = ""
    /** 0 once its line is written. */
    var atElapsedMs = 0L
}

/** Notes when this video was started, for the start-up times and its line in the report. */
internal fun PlayerRuntimeController.markPlayerStart() {
    playerInitializationStartedAtMs = System.currentTimeMillis()
    reportStart.kind = when {
        nuTubeVideoId() != null -> "nuTube"
        com.nuvio.tv.core.player.isStalkerPlaybackAddress(currentStreamUrl) -> "IPTV"
        isTorrentStream -> "torrent"
        com.nuvio.tv.core.usenet.UsenetSidecar.isSessionUrl(currentStreamUrl) -> "Usenet"
        isServerStream -> "media server"
        else -> "link"
    }
    reportStart.atElapsedMs = SystemClock.elapsedRealtime()
}

/**
 * One line about the video that ends here, in the report people send us. Everything in it was counted already, so it costs
 * nothing while the video plays. People post the report publicly: no title, address or add-on name.
 */
internal fun PlayerRuntimeController.writePlaybackReportLine() {
    val began = reportStart.atElapsedMs
    if (began == 0L) return
    reportStart.atElapsedMs = 0L
    val now = SystemClock.elapsedRealtime()
    val mpv = isUsingMpvEngine()
    val waitingNow = if (rebufferStartedAtMs > 0L) now - rebufferStartedAtMs else 0L
    val app = Runtime.getRuntime()
    val line = playbackReportLine(
        kind = reportStart.kind,
        player = if (mpv) "MPV" else "ExoPlayer",
        video = if (mpv || currentVideoTrackWidth <= 0) null
            else listOfNotNull("${currentVideoTrackWidth}x$currentVideoTrackHeight", currentVideoTrackMimeType, currentVideoDecoderName).joinToString(" "),
        openMs = now - began,
        shown = hasRenderedFirstFrame,
        waits = if (mpv) null else rebufferCount,
        waitedMs = rebufferTotalMs + waitingNow,
        droppedFrames = if (mpv) mpvView?.droppedFrames() else playbackAnalyticsDiagnostics.droppedFrames,
        soundGaps = if (mpv) null else playbackAnalyticsDiagnostics.audioUnderrunCount,
        error = lastPlaybackIssueError?.errorCodeName,
        memory = "app ${(app.totalMemory() - app.freeMemory()) shr 20} of ${app.maxMemory() shr 20} MB, " +
            "pictures and video ${Debug.getNativeHeapAllocatedSize() shr 20} MB"
    ) ?: return
    LiveTvLoadReport.add(line)
}

/** Null for one closed before it could have shown anything. */
internal fun playbackReportLine(
    kind: String, player: String, video: String?, openMs: Long, shown: Boolean, waits: Int?, waitedMs: Long,
    droppedFrames: Int?, soundGaps: Int?, error: String?, memory: String
): String? {
    if (!shown && error == null && openMs < NOT_STARTED_MS) return null
    return listOfNotNull(
        "$kind in $player", video,
        if (openMs < 120_000) "open ${openMs / 1000} s" else "open ${openMs / 60_000} min",
        "never showed a picture".takeIf { !shown },
        waits?.let { "$it stops to load (skips count), %.1f s together".format(Locale.US, waitedMs / 1000.0) },
        droppedFrames?.let { "$it frames dropped" },
        soundGaps?.takeIf { it > 0 }?.let { "$it sound gaps" },
        error, memory
    ).joinToString(", ", prefix = "Playback: ")
}

private const val NOT_STARTED_MS = 5_000L
