package com.nuvio.tv.ui.screens.player

/** Whether the player moved on to another episode since it opened on [initialSeason] / [initialEpisode]. */
internal fun playerEpisodeChangedInPlace(
    initialSeason: Int?,
    initialEpisode: Int?,
    currentSeason: Int?,
    currentEpisode: Int?
): Boolean = (currentSeason != null || currentEpisode != null) &&
    (currentSeason != initialSeason || currentEpisode != initialEpisode)

/**
 * Whether Back from a playback error opens the streams of the episode now playing, rather than the
 * Stream screen below the player, which lists the episode playback started with.
 */
internal fun playerErrorBackOpensCurrentEpisodeStreams(
    currentVideoId: String?,
    episodeChangedInPlace: Boolean
): Boolean = episodeChangedInPlace && !currentVideoId.isNullOrBlank()
