package com.nuvio.tv.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalConfiguration
import com.nuvio.tv.livetv.sports.SportsLaunch
import com.nuvio.tv.livetv.ui.ModernLook
import kotlin.math.abs

/*
 * The redesigned pages (`livetv/mui`) are drawn for a TV's width. A phone held sideways gets them, with its finger
 * doing what the remote does; held upright it keeps the pages made for it (the guide's list, the stacked Sports page,
 * the Calendar's day list, Recordings). Both show the same view model, so turning the phone goes on where it was.
 */

/** Whether the redesigned page is the one to draw: always on a TV, sideways only on a phone. */
@Composable
internal fun redesignedPage(): Boolean {
    val wanted = ModernLook.on && !rememberIsMobileView()
    // Turning moves all the pages to the other layout ([rememberPhonePages]), and moving a redesigned page crashed
    // ("LayoutNode should be attached to an owner"). So only the phone's own page is ever moved: sideways, the
    // redesigned one comes after the move; upright, it goes first and [rememberUprightLayout] follows.
    return if (rememberIsPhoneDevice()) rememberOnLate(wanted) else wanted
}

/** Whether the pages go in the upright phone's layout, with the bottom bar. */
@Composable
internal fun rememberUprightLayout(): Boolean {
    val upright = rememberIsMobileView()
    return if (rememberIsPhoneDevice()) rememberOnLate(upright) else upright
}

/** [on], but it turns on only once what goes with it has been drawn; off is at once. */
@Composable
private fun rememberOnLate(on: Boolean): Boolean {
    var late by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        if (on) repeat(2) { withFrameNanos {} }
        late = on
    }
    return on && late
}

/**
 * Phone: while the screen is turning, the page of the way it was held is laid out once in the new shape, cramped or cut
 * off, before the page for the new way takes over. Nothing is drawn until the page and the screen agree again.
 */
@Composable
internal fun Modifier.hiddenWhileTurning(): Modifier {
    if (!rememberIsPhoneDevice()) return this
    val screen = LocalConfiguration.current
    val madeFor = screen.screenWidthDp * screen.densityDpi / 160f
    // The page for the new way comes a moment after the turn ([rememberOnLate]); the old one isn't shown in between.
    var settled by remember { mutableStateOf(screen.orientation) }
    LaunchedEffect(screen.orientation) {
        if (settled != screen.orientation) repeat(TURN_FRAMES) { withFrameNanos {} }
        settled = screen.orientation
    }
    return drawWithContent { if (settled == screen.orientation && abs(size.width - madeFor) < madeFor * TURNED) drawContent() }
}

/** A turn changes the width by far more than this; a cutout or a system bar by less. */
private const val TURNED = 0.25f
private const val TURN_FRAMES = 5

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
    fun Carry(redesigned: Boolean) {
        val phone = rememberIsPhoneDevice()
        val drawn = remember { booleanArrayOf(redesigned) }
        remember(redesigned) {
            if (drawn[0] != redesigned) {
                drawn[0] = redesigned
                if (phone) open?.let { SportsLaunch.openEvent(it, from) }
            }
            true
        }
    }
}
