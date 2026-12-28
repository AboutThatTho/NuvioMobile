package com.nuvio.tv.ui.screens.player

import android.util.Log
import com.nuvio.tv.core.player.EarlyVideo
import com.nuvio.tv.core.player.SourceHealth
import com.nuvio.tv.core.player.SourceWarmUp
import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.core.player.isStalkerPlaybackAddress
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.flattenInSearchOrder
import com.nuvio.tv.livetv.ondemand.OnDemandStreams
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How often a next episode's pick that isn't there makes way for another while this one still plays. */
private const val NEXT_READY_TRIES = 3
/** How long before the next episode button its search starts: time for the search, the link and the first seconds. */
internal const val NEXT_EPISODE_LEAD_MS = 45_000L
private const val NEXT_READY_TAG = "NextEpisodeReady"

/**
 * Gets the next episode ready while this one plays its last minute: the source [playNextEpisode] will pick from [found],
 * its link, and the first seconds of its video. Then only the switch is left to do.
 */
internal suspend fun PlayerRuntimeController.readyNextEpisode(next: Video, found: List<AddonStreams>, tries: Int = NEXT_READY_TRIES) {
    val settings = playerSettingsDataStore.playerSettings.first()
    if (tries <= 0 || !settings.loadBeforePlay || !SourceWarmUp.playsInNuvio(settings)) return
    // A provider that allows one connection would end what is playing now.
    if (isStalkerPlaybackAddress(currentStreamUrl) || mediaSourceFactory.stalkerMediaPolicy != null ||
        currentStreamBingeGroup == OnDemandStreams.BINGE_GROUP) return
    val addons = streamAddonsFor(next.id)
    val pick = nextEpisodePick(
        found = found, settings = settings, addonNames = addons.map { it.displayName }.toSet(), order = streamSourceOrder(addons),
        watchedAddon = currentAddonName, bingeGroup = currentStreamBingeGroup, nextFilename = nextEpisodeFilename(next)
    ) ?: return
    if (pick.isExternal() || pick.isUsenet() || pick.serverTarget != null || pick.youTubeIdToResolve() != null || SourceHealth.isResting(pick)) return
    suspend fun another() {
        Log.i(NEXT_READY_TAG, "the pick from ${pick.addonName} isn't there")
        SourceHealth.rest(pick)
        readyNextEpisode(next, found, tries - 1)
    }
    when (val warmed = SourceWarmUp.warm(
        context, directDebridResolver, PlayerPlaybackNetworking.playbackHttpClient, pick, next.season, next.episode, early = true
    )) {
        SourceWarmUp.Result.Dead -> another()
        SourceWarmUp.Result.Done -> Log.i(NEXT_READY_TAG, "link of ${pick.addonName} is ready")
        is SourceWarmUp.Result.Ready -> {
            val url = warmed.stream.getStreamUrl() ?: return
            val hints = warmed.stream.behaviorHints
            val season = next.season
            val episode = next.episode
            val show = contentId
            val startMs = if (show == null || season == null || episode == null) 0L else runCatching {
                SourceWarmUp.startOf(watchProgressRepository.getEpisodeProgress(show, season, episode).first())
            }.getOrDefault(0L)
            Log.i(NEXT_READY_TAG, "loading the first seconds from ${pick.addonName}")
            val preparing = nextEpisodePreloadJob
            EarlyVideo.load(context, url, hints?.proxyHeaders?.request, hints?.filename, startMs) {
                // Another video may have been opened since.
                scope.launch { if (nextEpisodePreloadJob === preparing && nextEpisodePreloadTriggered) another() }
            }
        }
    }
}

private fun PlayerRuntimeController.nextEpisodeFilename(next: Video): String? = com.nuvio.tv.core.player.FilenameEpisodeMatcher.buildNextFilename(
    filename = currentFilename.orEmpty(), currentSeason = currentSeason, currentEpisode = currentEpisode ?: 0,
    nextSeason = next.season, nextEpisode = next.episode ?: 0
) ?: currentFilename?.takeIf { it.isNotBlank() }

/**
 * The source [playNextEpisode] picks once every add-on has answered: the same release, then the add-on being watched,
 * then the ordinary pick. Null when it would show the list instead.
 */
internal fun nextEpisodePick(
    found: List<AddonStreams>, settings: PlayerSettings, addonNames: Set<String>, order: List<String>,
    watchedAddon: String?, bingeGroup: String?, nextFilename: String?
): Stream? {
    val sameRelease = settings.streamAutoPlayPreferBingeGroupForNextEpisode
    val manual = settings.streamAutoPlayMode == StreamAutoPlayMode.MANUAL
    if (manual && !settings.streamAutoPlayNextEpisodeEnabled && !sameRelease) return null
    com.nuvio.tv.livetv.ondemand.OnDemandFirst.pick(found, settings)?.let { return it }
    val onlySameRelease = manual && sameRelease &&
        (!settings.streamAutoPlayNextEpisodeEnabled || !settings.streamAutoPlayNextEpisodeFallbackEnabled)
    val watched = watchedAddon?.takeIf { it.isNotBlank() && sameRelease }

    fun streams(from: List<AddonStreams>) = StreamAutoPlaySelector.orderAddonStreams(from, order, firstAddonName = watched).flattenInSearchOrder()
    fun pick(from: List<Stream>, releaseOnly: Boolean) = StreamAutoPlaySelector.selectAutoPlayStream(
        streams = from,
        mode = if (manual) StreamAutoPlayMode.FIRST_STREAM else settings.streamAutoPlayMode,
        regexPattern = if (manual) "" else settings.streamAutoPlayRegex,
        source = if (manual) StreamAutoPlaySource.ALL_SOURCES else settings.streamAutoPlaySource,
        installedAddonNames = addonNames,
        selectedAddons = if (manual) emptySet() else settings.streamAutoPlaySelectedAddons,
        selectedPlugins = if (manual) emptySet() else settings.streamAutoPlaySelectedPlugins,
        preferredBingeGroup = bingeGroup.takeIf { sameRelease },
        preferBingeGroupInSelection = sameRelease,
        bingeGroupOnly = releaseOnly,
        qualityRules = settings.streamQualityRules,
        lowQualityGroups = settings.streamLowQualityGroups
    )
    fun named(from: List<Stream>) = nextFilename?.let { name ->
        from.filter { !it.isExternal() && com.nuvio.tv.core.player.FilenameEpisodeMatcher.matches(it.behaviorHints?.filename, name) }
    }.orEmpty()

    val all = streams(found)
    if (sameRelease && bingeGroup != null) {
        (StreamAutoPlaySelector.selectEarlyBingeGroupMatch(named(all), bingeGroup) ?: pick(all, releaseOnly = true))?.let { return it }
    }
    if (watched != null) {
        val theirs = streams(found.filter { StreamAutoPlaySelector.isFromAddon(it, watched) })
        (named(theirs).firstOrNull() ?: theirs.takeIf { it.isNotEmpty() }?.let { pick(it, onlySameRelease) })?.let { return it }
    }
    return pick(all, onlySameRelease)
}
