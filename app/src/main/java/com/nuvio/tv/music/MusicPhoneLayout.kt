package com.nuvio.tv.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.mobile.rememberIsPhoneDevice

/** The sizes Now Playing uses for the screen it is on. */
internal class NowPlayingSizes(val art: Dp, val sidePadding: Dp, val panel: Dp)

@Composable
internal fun rememberNowPlayingSizes(): NowPlayingSizes = when {
    rememberIsMobileView() -> NowPlayingSizes(art = 260.dp, sidePadding = 20.dp, panel = 300.dp)
    rememberIsPhoneDevice() -> NowPlayingSizes(art = 220.dp, sidePadding = 32.dp, panel = 160.dp)
    else -> NowPlayingSizes(art = 300.dp, sidePadding = 40.dp, panel = 160.dp)
}

/**
 * Now Playing's two halves: side by side on a TV, one above the other and scrolling on an upright phone. A sideways
 * phone keeps them side by side, but it's too short for the song's half, so that scrolls.
 */
@Composable
internal fun NowPlayingHalves(
    modifier: Modifier,
    artwork: @Composable (Modifier) -> Unit,
    details: @Composable (Modifier) -> Unit,
) {
    if (rememberIsMobileView()) {
        Column(modifier.verticalScroll(rememberScrollState())) {
            artwork(Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
            details(Modifier.fillMaxWidth())
        }
    } else {
        val phone = rememberIsPhoneDevice()
        val scroll = rememberScrollState()
        Row(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(36.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            artwork(Modifier.weight(0.92f).fillMaxHeight())
            val side = Modifier.weight(1.08f).fillMaxHeight()
            details(if (phone) side.verticalScroll(scroll) else side)
        }
    }
}
