package com.nuvio.tv.livetv.sports

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The Sports Settings choices that drawing code reads straight away: the match card design, the logo provider and the point spread.
 * The repository copies them from [SportsSettings] whenever those change (see SportsRepository), so every card
 * redraws and the logo resolver re-resolves without restarting anything.
 */
object SportsLookPrefs {
    /** See CardStyle: "gradient", "split", "color_fade", "stacked" or "tiles". */
    var cardDesign: String by mutableStateOf("gradient")
    /** "auto", "tsdb", "footballlogos", "sdv" or "espn". */
    var logoProvider: String by mutableStateOf("auto")
    /** The betting line on games (see [SportsSpreads]). */
    var showSpread: Boolean by mutableStateOf(false)
}
