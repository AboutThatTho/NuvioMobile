package com.nuvio.tv.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import com.nuvio.tv.livetv.sports.SportsLaunch
import com.nuvio.tv.livetv.ui.ModernLook

/*
 * The redesigned pages (`livetv/mui`) are drawn for a TV's width. A phone held sideways gets them, with its finger
 * doing what the remote does; held upright it keeps the pages made for it (the guide's list, the stacked Sports page,
 * the Calendar's day list, Recordings). Both show the same view model, so turning the phone goes on where it was.
 */

/** Whether the redesigned page is the one to draw: always on a TV, sideways only on a phone. */
@Composable
internal fun redesignedPage(): Boolean = ModernLook.on && !rememberIsMobileView()

/** Smaller than this and the redesign's text and buttons are too small for a phone. */
private const val SIDEWAYS_MIN = 0.72f
private const val UPRIGHT = 0.88f

/**
 * How big the redesign is drawn on a phone; null on a TV, which fits the whole design. Fitted to its height too, as
 * on a TV, a sideways phone's text was about half its size: only the width counts there, and the pages scroll.
 */
@Composable
internal fun mobileMuiFactor(widthDp: Float, designWidthDp: Float): Float? = when {
    !rememberIsPhoneDevice() -> null
    rememberIsMobileView() -> UPRIGHT
    else -> (widthDp / designWidthDp).coerceIn(SIDEWAYS_MIN, 1f)
}

/** The game open on the Sports page, for the other of its two layouts when the phone is turned. */
internal object MobileSportsTurn {
    private var open: String? = null
    private var from: SportsLaunch.Origin? = null

    /** Each layout says which game it has open; leaving the page forgets it. */
    @Composable
    fun Opened(eventId: String?, origin: SportsLaunch.Origin?) {
        if (!rememberIsPhoneDevice()) return
        SideEffect {
            open = eventId
            from = origin
        }
    }

    /** Call where the layout is picked: after a turn, the page about to be drawn opens on that game. */
    @Composable
    fun Carry() {
        val upright = rememberIsMobileView()
        val drawn = remember { booleanArrayOf(upright) }
        remember(upright) {
            if (drawn[0] != upright) {
                drawn[0] = upright
                open?.let { SportsLaunch.openEvent(it, from) }
            }
            true
        }
    }
}
