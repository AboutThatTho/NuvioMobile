package com.nuvio.tv.livetv.ondemand

import com.nuvio.tv.core.player.LowQualityGroups
import com.nuvio.tv.core.player.SourceHealth
import com.nuvio.tv.core.player.StreamQualityRank
import com.nuvio.tv.data.local.BadStreamLinks
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.setStreamAutoPlayFallbackOnFailure
import com.nuvio.tv.data.local.setStreamAutoPlayMode
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.DebridStreamPreferences
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.livetv.model.LiveTvSettings
import kotlinx.coroutines.flow.first

/**
 * "Play From On Demand First" (Settings > Live TV > Integration): Play starts the provider's copy of a movie or episode,
 * and picks among the other sources as usual when there is none or it fails. While it is on, the settings it stands for
 * (On Demand in Streams, its tab's place, Let Auto-Play Pick On Demand) are taken as on.
 */
object OnDemandFirst {
    /** Kept up to date from the settings (OnDemandRepository). */
    @Volatile
    var on: Boolean = false

    /** The other sources wait this long for the provider's answer, so a quick one can't be picked before it. */
    const val LOOK_UP_MS = 4_000L

    /** The provider's copy to play out of [streams]: the best by [rules] with Best quality. Null when off or there is none. */
    fun pick(streams: List<Stream>, mode: StreamAutoPlayMode, rules: DebridStreamPreferences?, lowQuality: LowQualityGroups): Stream? {
        if (!on || mode == StreamAutoPlayMode.MANUAL) return null
        val copies = streams.filter {
            it.addonName == OnDemandStreams.GROUP_NAME && it.url != null && !BadStreamLinks.isBad(it) && !SourceHealth.isResting(it)
        }
        return if (mode == StreamAutoPlayMode.QUALITY_RANK) StreamQualityRank.rank(copies, rules, lowQuality).firstOrNull() else copies.firstOrNull()
    }

    fun pick(found: List<AddonStreams>, settings: PlayerSettings): Stream? =
        pick(found.flatMap { it.streams }, settings.streamAutoPlayMode, settings.streamQualityRules, settings.streamLowQualityGroups)

    /** Switched on: Play has to pick by itself for there to be a backup, so Manual becomes Best quality. */
    suspend fun letPlayPick(settings: PlayerSettingsDataStore) {
        if (settings.playerSettings.first().streamAutoPlayMode != StreamAutoPlayMode.MANUAL) return
        settings.setStreamAutoPlayMode(StreamAutoPlayMode.QUALITY_RANK)
        settings.setStreamAutoPlayFallbackOnFailure(true)
    }
}

/** The provider's copies are offered with a title's sources. */
internal val LiveTvSettings.offersOnDemand: Boolean get() = onDemandEnabled && (onDemandInStreams || onDemandFirst)

/** Where the On Demand tab goes in the source list: FIRST, AFTER_FIRST or LAST. */
internal val LiveTvSettings.onDemandTab: String get() = if (onDemandFirst) "FIRST" else onDemandStreamsPosition
