package com.nuvio.tv.livetv.home

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.nuvio.tv.livetv.mui.MuiMatchCard
import com.nuvio.tv.livetv.mui.MuiPartScale
import com.nuvio.tv.livetv.mui.MuiTheme
import com.nuvio.tv.livetv.mui.SportsArtworkPositions
import com.nuvio.tv.livetv.mui.SportsCardDates
import com.nuvio.tv.livetv.sports.SportsWatchGame
import com.nuvio.tv.ui.components.LocalPageCards
import com.nuvio.tv.ui.components.PageCardStyle
import kotlin.math.roundToInt

/** A game in a Sports row on Home: the Sports page's own card ([MuiMatchCard]), as big as the cards of the rows around it. */
@Composable
internal fun HomeSportsCard(
    game: SportsWatchGame,
    width: Dp,
    height: Dp,
    corner: Dp,
    dates: SportsCardDates,
    artwork: SportsArtworkPositions,
    use24h: Boolean,
    hideScores: Boolean,
    playing: Boolean,
    reminded: Boolean,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    val home = LocalDensity.current.density
    MuiTheme {
        MuiPartScale {
            val toCard = home / LocalDensity.current.density // Home's dp, in the card's own
            CompositionLocalProvider(LocalPageCards provides PageCardStyle(width.value.roundToInt(), corner.value.roundToInt(), ownWidth = false)) {
                MuiMatchCard(
                    game.event, dates, use24h, hideScores, game.channels.firstOrNull()?.channel?.name, rowArtwork = artwork,
                    modifier = Modifier.width(width * toCard), moreChannels = (game.channels.size - 1).coerceAtLeast(0),
                    playing = playing, reminded = reminded, height = height * toCard, onLong = onLongClick, onClick = onClick,
                )
            }
        }
    }
}
