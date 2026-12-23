package com.nuvio.tv.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.mobile.rememberIsPhoneDevice

/** The sizes Now Playing uses for the screen it is on. [scrolls]: the screen is too short, so its details scroll. */
internal class NowPlayingSizes(val art: Dp, val sidePadding: Dp, val panel: Dp, val scrolls: Boolean)

@Composable
internal fun rememberNowPlayingSizes(): NowPlayingSizes = when {
    rememberIsMobileView() -> NowPlayingSizes(art = 260.dp, sidePadding = 20.dp, panel = 300.dp, scrolls = true)
    rememberIsPhoneDevice() -> NowPlayingSizes(art = 220.dp, sidePadding = 32.dp, panel = 160.dp, scrolls = true)
    else -> NowPlayingSizes(art = 300.dp, sidePadding = 40.dp, panel = 160.dp, scrolls = false)
}

/**
 * Now Playing's two halves: side by side as one group in the middle of a TV, one above the other and scrolling on an
 * upright phone. A sideways phone keeps them side by side, but it's too short for the song's half, so that scrolls.
 */
@Composable
internal fun NowPlayingHalves(
    modifier: Modifier,
    sizes: NowPlayingSizes,
    artwork: @Composable (Modifier) -> Unit,
    details: @Composable (Modifier) -> Unit,
) {
    val scroll = rememberScrollState()
    if (rememberIsMobileView()) {
        Column(modifier.verticalScroll(scroll)) {
            artwork(Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
            details(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(48.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // A little wider than the artwork: the record peeks out at its side.
            artwork(Modifier.width(sizes.art * 1.07f).fillMaxHeight())
            val side = Modifier.widthIn(max = 560.dp).weight(1f, fill = false).fillMaxHeight()
            details(if (sizes.scrolls) side.verticalScroll(scroll) else side)
        }
    }
}
