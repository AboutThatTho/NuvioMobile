package com.nuvio.tv.ui.screens.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R

/** The speeds every player offers: movies and shows, nuTube, Shorts, Music, catch-up and recordings. */
val PLAYBACK_SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** A playback speed's name in a menu: "Normal", or "1.75x". */
@Composable
fun playbackSpeedLabel(speed: Float): String =
    if (speed == 1f) stringResource(R.string.player_speed_normal) else "${speed}x"
