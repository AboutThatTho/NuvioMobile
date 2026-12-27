package com.nuvio.tv.ui.screens.player

import android.util.Log
import androidx.media3.common.C
import androidx.media3.datasource.HttpDataSource
import com.nuvio.tv.core.player.SourceHealth
import com.nuvio.tv.core.util.findCause
import java.io.IOException

/** One failure can be a hiccup; the player asks again at once. The same answer twice is meant. */
private const val FAILURES_TO_MOVE_ON = 2
private const val QUICK_FAILOVER_TAG = "QuickFailover"

/**
 * Play starts a picked source without checking its link first. When its server then says the video isn't there, or can't be
 * reached, before anything shows, the next one starts right away, instead of after all the player's own retries (15 seconds).
 */
internal fun PlayerRuntimeController.moveOnFromDeadStart(url: String, dataType: Int, failures: Int, error: IOException) {
    if (url != currentStreamUrl || url != autoSelectedSourceUrl || hasRenderedFirstFrame || sourceFallbackJob?.isActive == true) return
    if (!isDeadStart(error, dataType, isHls = currentStreamMimeType?.contains("mpegurl", ignoreCase = true) == true, failures = failures)) return
    val message = error.message ?: error.javaClass.simpleName
    Log.i(QUICK_FAILOVER_TAG, "source didn't start (${error.javaClass.simpleName}), moving on")
    // A link kept from last time is asked for anew first.
    if (tryRefreshExpiredLinkAfterError(message) || tryFallbackToNextSourceAfterError(message)) _exoPlayer?.stop()
}

/** Whether a failed load before the first picture says the source won't play. One missing piece of an HLS video doesn't. */
internal fun isDeadStart(error: IOException, dataType: Int, isHls: Boolean, failures: Int): Boolean {
    if (failures < FAILURES_TO_MOVE_ON) return false
    if (isHls && dataType != C.DATA_TYPE_MANIFEST) return false
    val answer = error.findCause<HttpDataSource.InvalidResponseCodeException>()?.responseCode
    if (answer != null) return SourceHealth.isDeadAnswer(answer)
    return error.findCause<java.net.UnknownHostException>() != null || error.findCause<java.net.ConnectException>() != null
}
