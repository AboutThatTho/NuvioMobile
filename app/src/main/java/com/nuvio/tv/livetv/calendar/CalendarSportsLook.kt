package com.nuvio.tv.livetv.calendar

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.nuvio.tv.livetv.sports.SportsBackdrop
import com.nuvio.tv.livetv.sports.SportsBackdropPainter
import com.nuvio.tv.livetv.sports.RowCardBody
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Agenda's background, as on My Sports (SportsBackdrop): a game in the highlight glows in its two teams' colours,
 * nothing for anything else (its own picture shows); it changes as you move along the cards, once the highlight rests.
 */
@Composable
internal fun CalendarGlow(e: CalendarEntry?) {
    val painter = remember { SportsBackdropPainter() }
    val theme = NuvioTheme.colors.Secondary to NuvioTheme.colors.SecondaryVariant
    val game = e?.takeIf { it.kind == CalendarKind.GAME && it.teams.size == 2 }
    val colors = game?.let { g ->
        fun side(i: Int, fallback: Color) = g.teams[i].color?.let { Color(it.toInt()).copy(alpha = 1f) } ?: fallback
        side(0, theme.first) to side(1, theme.second)
    }
    // Only a game glows; anything else leaves the page's own background (a theme glow tinted show pictures blue).
    androidx.compose.animation.AnimatedVisibility(
        visible = colors != null,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(450)),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(450))
    ) {
        SportsBackdrop(painter, colors, theme)
    }
}

/** A Calendar game as the Sports page knows it, to draw with My Sports' own card ([CalendarSportsCard]). */
internal class CalendarSportsGame(
    val event: com.nuvio.tv.livetv.sports.SportsEvent,
    val follows: com.nuvio.tv.livetv.sports.SportsFollows,
    val hideScores: Boolean
)

/** The Sports page's copy of [e] (a game it has listed), else null: the card then falls back to Calendar's own. */
@Composable
internal fun rememberCalendarSportsGame(e: CalendarEntry): CalendarSportsGame? {
    val id = e.eventId?.takeIf { e.kind == CalendarKind.GAME } ?: return null
    val context = androidx.compose.ui.platform.LocalContext.current
    val sports = remember {
        runCatching {
            dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, CalendarEntryPoint::class.java).sportsRepository()
        }.getOrNull()
    } ?: return null
    val follows by sports.follows.collectAsState()
    val settings by sports.settings.collectAsState()
    // Looked up again when the game's score or state changes on the Calendar.
    val event = remember(id, e.score, e.live) { sports.eventById(id) } ?: return null
    return CalendarSportsGame(event, follows, settings.hideScores)
}

/** The inside of a game's card, exactly as My Sports draws it (RowCardBody in SportsMyTeams.kt). */
@Composable
internal fun CalendarSportsCard(game: CalendarSportsGame, channel: String?, now: Long, use24h: Boolean, focused: Boolean) {
    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize()) {
        RowCardBody(game.event, game.follows, now, use24h, game.hideScores, channel, playing = false, focused = focused)
    }
}
