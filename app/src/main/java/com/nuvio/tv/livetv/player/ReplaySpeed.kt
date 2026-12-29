package com.nuvio.tv.livetv.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue

/** The speed last picked for catch-up and recordings in the Live TV player, kept on this TV. A live channel has none. */
internal object ReplaySpeed {
    private const val PREFS = "livetv_replay_speed"
    private const val KEY = "speed"

    var speed by mutableFloatStateOf(1f)
        private set

    fun load(context: Context) { speed = prefs(context).getFloat(KEY, 1f) }

    /** [value] was picked while catch-up or a recording plays. */
    fun pick(playback: LiveTvPlaybackController, value: Float) {
        prefs(playback.context).edit().putFloat(KEY, value).apply()
        playback.applyReplaySpeed(replay = true)
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Catch-up or a recording was given to the player ([replay]), or a live channel, which goes back to normal speed. */
internal fun LiveTvPlaybackController.applyReplaySpeed(replay: Boolean) {
    val p = _player ?: return
    if (replay) {
        ReplaySpeed.load(context)
        replaySpeedOn = true
        p.setPlaybackSpeed(ReplaySpeed.speed)
    } else if (replaySpeedOn) {
        replaySpeedOn = false
        p.setPlaybackSpeed(1f)
        // The buffer took the replay's speed for one you picked for the channel, and would leave the channel alone.
        adaptiveBuffer.sourceChanged(newChannel = true)
    }
}
