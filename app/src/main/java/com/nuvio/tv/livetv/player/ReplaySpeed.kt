package com.nuvio.tv.livetv.player

/** Catch-up or a recording was given to the player ([replay]), or a live channel, which goes back to normal speed. */
internal fun LiveTvPlaybackController.applyReplaySpeed(replay: Boolean) {
    val p = _player ?: return
    if (replay) {
        replaySpeedOn = true
        p.setPlaybackSpeed(replaySpeed)
    } else if (replaySpeedOn) {
        replaySpeedOn = false
        p.setPlaybackSpeed(1f)
        // The buffer took the replay's speed for one you picked for the channel, and would leave the channel alone.
        adaptiveBuffer.sourceChanged(newChannel = true)
    }
}
