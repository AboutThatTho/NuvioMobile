package com.nuvio.tv.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
 * [low]: less tall than a tablet (a TV), so the lyrics are a size smaller.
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
 * Now Playing's two halves. On a TV and a tablet on its side the [artwork] with the song's [name] under it and the
 * [panel] (lyrics, Up Next, Info) are side by side, with the seek bar and the buttons ([details]) along the bottom, under
 * both. An upright phone has a layout of its own ([NowPlayingUpright]); a sideways one is too short for that, so only the
 * artwork stays at the left there. [centered]: the artwork and the name stand in the middle of the height (the clean view).
 */
@Composable
internal fun NowPlayingHalves(
    modifier: Modifier,
    sizes: NowPlayingSizes,
    artwork: @Composable (Modifier) -> Unit,
    name: @Composable (Modifier) -> Unit,
    details: @Composable (Modifier) -> Unit,
    panel: @Composable (Modifier) -> Unit,
    centered: Boolean = false
) {
    val scroll = rememberScrollState()
    if (sizes.scrolls && !centered) Row(modifier, horizontalArrangement = Arrangement.spacedBy(48.dp - LINK_ROOM), verticalAlignment = Alignment.CenterVertically) {
        // A little wider than the artwork: the record peeks out at its side.
        artwork(Modifier.width(sizes.art * 1.07f).fillMaxHeight())
        // What scrolls is cut at its edges: the artist's link starts a little before the rest.
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll).padding(start = LINK_ROOM)) {
            name(Modifier)
            details(Modifier.fillMaxWidth())
            panel(Modifier.fillMaxWidth().height(sizes.panel))
        }
    } else Column(modifier, verticalArrangement = Arrangement.spacedBy(if (sizes.low) 8.dp else 20.dp)) {
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            // The panel's tabs start level with the artwork's top.
            Column(Modifier.weight(0.4f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp, if (centered) Alignment.CenterVertically else Alignment.Top)) {
                artwork(Modifier.weight(1f, fill = false).fillMaxWidth())
                name(Modifier.fillMaxWidth())
            }
            panel(Modifier.weight(0.6f).fillMaxHeight())
        }
        details(Modifier.fillMaxWidth())
    }
}
