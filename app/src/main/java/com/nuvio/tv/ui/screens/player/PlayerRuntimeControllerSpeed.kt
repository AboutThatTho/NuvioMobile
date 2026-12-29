package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.music.InAppMusic
import com.nuvio.tv.music.MusicVideoSession
import com.nuvio.tv.youtube.YouTubeSettings
import kotlinx.coroutines.flow.update

/*
 * The speed last picked, used for whatever plays next. nuTube, Music (its music videos too) and everything else this
 * player shows each keep their own.
 */

/** Before the player starts: the remembered speed, or the watch party's. Live always starts at normal speed. */
internal suspend fun PlayerRuntimeController.loadRememberedSpeed() {
    val speed = when {
        _uiState.value.isLive -> 1f
        isPartySynced && party.playback.value != null -> partyBaseRate()
        MusicVideoSession.owns(nuTubeVideoId()) -> InAppMusic.speed
        nuTubeVideoId() != null -> YouTubeSettings.playbackSpeed(context)
        else -> trackPreferenceDataStore.loadPlaybackSpeed()
    }
    _uiState.update { it.copy(playbackSpeed = speed) }
}

/** [speed] was picked. On a live stream it counts for that stream only. */
internal suspend fun PlayerRuntimeController.rememberSpeed(speed: Float) {
    when {
        _uiState.value.isLive -> Unit
        MusicVideoSession.owns(nuTubeVideoId()) -> InAppMusic.setSpeed(speed)
        nuTubeVideoId() != null -> YouTubeSettings.setPlaybackSpeed(context, speed)
        else -> trackPreferenceDataStore.savePlaybackSpeed(speed)
    }
}

/** The stream turned out to be live: faster would only run into its end and stop to load, over and over. */
internal fun PlayerRuntimeController.normalSpeedForLive() {
    if (_uiState.value.playbackSpeed == 1f) return
    _uiState.update { it.copy(playbackSpeed = 1f) }
    setPlaybackSpeedInternal(1f)
}
