package com.nuvio.tv.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.tv.mobile.rememberIsCompact
import com.nuvio.tv.mobile.rememberIsPhoneDevice

/**
 * The sizes Now Playing uses for the screen it is on (but for an upright phone's, [NowPlayingUpright]). [scrolls]: the screen is too short, so its details scroll.
 * [low]: less tall than a tablet (a TV), so the song's name and its buttons share a row, which leaves the artwork and the lyrics more height.
 */
internal class NowPlayingSizes(val art: Dp, val sidePadding: Dp, val panel: Dp, val scrolls: Boolean, val low: Boolean = false)

/** A phone on its side is never this tall, so there is room for the lyrics over the song. */
private const val TABLET_HEIGHT_DP = 600

@Composable
internal fun rememberNowPlayingSizes(): NowPlayingSizes = when {
    rememberIsPhoneDevice() && !rememberIsCompact() && LocalConfiguration.current.screenHeightDp >= TABLET_HEIGHT_DP ->
        NowPlayingSizes(art = 440.dp, sidePadding = 40.dp, panel = 0.dp, scrolls = false)
    rememberIsCompact() -> NowPlayingSizes(art = 220.dp, sidePadding = 32.dp, panel = 280.dp, scrolls = true)
    else -> NowPlayingSizes(art = 300.dp, sidePadding = 40.dp, panel = 0.dp, scrolls = false, low = true)
}

/**
 * Now Playing's two halves. On a TV and a tablet on its side the [artwork] and the [panel] (lyrics, Up Next) are side by
 * side, with the song and its buttons ([details]) along the bottom, under both. An upright phone has a layout of its own
 * ([NowPlayingUpright]); a sideways one is too short for that, so only the artwork stays at the left there.
 */
@Composable
internal fun NowPlayingHalves(
    modifier: Modifier,
    sizes: NowPlayingSizes,
    artwork: @Composable (Modifier) -> Unit,
    details: @Composable (Modifier) -> Unit,
    panel: @Composable (Modifier) -> Unit,
) {
    val scroll = rememberScrollState()
    val under = Modifier.fillMaxWidth().height(sizes.panel)
    when {
        sizes.scrolls -> Row(modifier, horizontalArrangement = Arrangement.spacedBy(48.dp - LINK_ROOM), verticalAlignment = Alignment.CenterVertically) {
            // A little wider than the artwork: the record peeks out at its side.
            artwork(Modifier.width(sizes.art * 1.07f).fillMaxHeight())
            // What scrolls is cut at its edges: the artist's link starts a little before the rest.
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll).padding(start = LINK_ROOM)) {
                details(Modifier.fillMaxWidth())
                panel(under)
            }
        }
        else -> Column(modifier, verticalArrangement = Arrangement.spacedBy(if (sizes.low) 8.dp else 20.dp)) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // The artwork sits midway between the top bar and the song, and the lyrics' tabs start level with it.
                val top = ((maxHeight - sizes.art) / 2).coerceAtLeast(0.dp)
                Row(Modifier.fillMaxSize().padding(top = top), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
                    artwork(Modifier.weight(0.4f).fillMaxHeight())
                    panel(Modifier.weight(0.6f).fillMaxHeight())
                }
            }
            details(Modifier.fillMaxWidth())
        }
    }
}
