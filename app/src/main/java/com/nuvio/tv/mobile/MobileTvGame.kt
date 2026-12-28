package com.nuvio.tv.mobile

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.livetv.mui.MuiPartScale
import com.nuvio.tv.livetv.mui.MuiTheme
import com.nuvio.tv.livetv.sports.GameDetails
import com.nuvio.tv.livetv.sports.GameScoreColumn
import com.nuvio.tv.livetv.sports.GameTabBody
import com.nuvio.tv.livetv.sports.Sport
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsEntryPoint
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.SportsEventCodec
import com.nuvio.tv.livetv.sports.SportsSettings
import com.nuvio.tv.livetv.sports.gamePanelTabs
import com.nuvio.tv.livetv.sports.heldExtras
import com.nuvio.tv.livetv.sports.rememberGameDetails
import com.nuvio.tv.livetv.sports.scoringPlays
import com.nuvio.tv.ui.components.NuvioSubTab
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.EntryPointAccessors

/** The game on the TV: its score, and under it the same tabs as the game panel there (events, stats, line-ups, the table). */
@Composable
internal fun ColumnScope.TvGamePage(tv: PhoneTvState, send: (PhoneSays) -> Unit, details: @Composable (SportsEvent, Long) -> GameDetails) {
    val on = tv.now.game ?: return
    val game = remember(on.event) { SportsEventCodec.decode(on.event)?.firstOrNull() } ?: return
    val sport = SportsCatalog.league(game.leagueId)?.sport ?: Sport.OTHER
    val about = details(game, on.delayMs)
    MuiTheme {
        TvPageParts(
            head = {
                GameScoreColumn(game, game.ordered(sport), hideScores = false, now = System.currentTimeMillis(), use24h = false, sport, Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg).padding(bottom = NuvioTheme.spacing.md), nameLines = 2)
                TvTransport(tv, send)
            }
        ) {
            val tabs = gamePanelTabs(game, about, SportsSettings(hideScores = false), live = null)
            var chosen by remember(game.id) { mutableStateOf("") }
            val shown = tabs.firstOrNull { it.key == chosen } ?: tabs.firstOrNull()
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
                Arrangement.spacedBy(NuvioTheme.spacing.sm), Alignment.CenterVertically
            ) { tabs.forEach { tab -> NuvioSubTab(tab.label, selected = tab == shown, onClick = { chosen = tab.key }, lift = false) } }
            // As big as on this phone's own Sports pages.
            key(shown?.key) {
                MuiPartScale { GameTabBody(shown, loading = about.extras == null, padding = PaddingValues(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.lg)) }
            }
        }
    }
}

/** Looked up by the phone itself, held back as long as the TV holds its scores back. */
@Composable
internal fun rememberTvGameDetails(game: SportsEvent, delayMs: Long): GameDetails {
    val context = LocalContext.current
    val repo = remember { EntryPointAccessors.fromApplication(context.applicationContext, SportsEntryPoint::class.java).sportsRepository() }
    return rememberGameDetails(game, { repo.heldExtras(it, delayMs) }, { repo.scoringPlays(it, delayMs) })
}
