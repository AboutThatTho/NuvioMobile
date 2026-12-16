package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import com.nuvio.app.features.player.dualscreen.DualScreenBridge
import com.nuvio.app.features.player.dualscreen.DualScreenEpisode
import com.nuvio.app.features.player.dualscreen.DualScreenMarker
import com.nuvio.app.features.player.dualscreen.DualScreenPlayerActions
import com.nuvio.app.features.player.dualscreen.DualScreenPerson
import com.nuvio.app.features.player.dualscreen.DualScreenPlayerState
import com.nuvio.app.features.player.dualscreen.DualScreenTrack
import com.nuvio.app.features.player.skip.SkipInterval
import com.nuvio.app.features.player.skip.internalSkipAction
import com.nuvio.app.features.player.skip.segmentCategory

private const val AUDIO_KEY_PREFIX = "audio:"
private const val BUILT_IN_SUBTITLE_KEY_PREFIX = "sub:"
private const val ADDON_SUBTITLE_KEY_PREFIX = "addon:"

// ---------------------------------------------------------------------------------------------
// Selection actions shared by the on-screen modals and the second-screen remote.
// ---------------------------------------------------------------------------------------------

internal fun PlayerScreenRuntime.selectAudioTrackFromUi(index: Int) {
    if (serverAudioTracks.isNotEmpty()) {
        selectServerAudioTrack(index)
    } else {
        selectedAudioIndex = index
        persistAudioPreference(audioTracks.firstOrNull { it.index == index })
        playerController?.selectAudioTrack(index)
    }
}

internal fun PlayerScreenRuntime.selectBuiltInSubtitleFromUi(index: Int) {
    if (serverSubtitleTracks.isNotEmpty() && index >= 0) {
        selectServerSubtitleTrack(index)
    } else {
        val wasCustom = useCustomSubtitles
        isUserExplicitSubtitleSelection = true
        preferredSubtitleSelectionApplied = true
        selectedSubtitleIndex = index
        selectedAddonSubtitleId = null
        useCustomSubtitles = false
        persistInternalSubtitlePreference(subtitleTracks.firstOrNull { it.index == index })
        if (wasCustom) {
            playerController?.clearExternalSubtitleAndSelect(index)
        } else {
            playerController?.selectSubtitleTrack(index)
        }
        if (hasBurnedInServerSubtitle) clearServerSubtitleTrack()
    }
}

internal fun PlayerScreenRuntime.selectAddonSubtitleFromUi(addon: AddonSubtitle) {
    isUserExplicitSubtitleSelection = true
    selectedAddonSubtitleId = addon.selectionKey
    selectedSubtitleIndex = -1
    useCustomSubtitles = true
    preferredSubtitleSelectionApplied = true
    persistAddonSubtitlePreference(addon)
    attachSelectedAddonSubtitleWithAutoSync(addon.url) // AutoSync hook
    if (hasBurnedInServerSubtitle) clearServerSubtitleTrack()
}

internal fun PlayerScreenRuntime.skipIntervalFromUi(interval: SkipInterval) {
    interval.internalSkipAction(skipIntervals, playbackSnapshot.durationMs)?.let { action ->
        val durationMs = playbackSnapshot.durationMs
        val requestedMs = if (durationMs > 0L) action.targetMs.coerceAtMost(durationMs - 1) else action.targetMs
        val seekMs = if (isPartyControlLocked) ownSeekTarget(requestedMs) else requestedMs
        if (seekMs != null) {
            playerController?.seekTo(seekMs)
            scheduleProgressSyncAfterSeek()
            publishPartyPlayback(positionMs = seekMs)
            skipIntervalDismissed = true
        }
    }
}

internal fun PlayerScreenRuntime.seekToFromTimeline(positionMs: Long) {
    val targetMs = if (isPartyControlLocked) ownSeekTarget(positionMs) else positionMs
    if (targetMs == null) {
        isScrubbingTimeline = false
        scrubbingPositionMs = null
    } else {
        finishTimelineScrub(targetMs)
        playerController?.seekTo(targetMs)
        scheduleProgressSyncAfterSeek()
        publishPartyPlayback(positionMs = targetMs)
    }
}

// ---------------------------------------------------------------------------------------------
// Publishing the player to a second display.
// ---------------------------------------------------------------------------------------------

@Composable
internal fun PlayerScreenRuntime.PublishDualScreenState() {
    val runtime = this
    val owner = remember { Any() }
    val actions = remember(runtime) { runtime.dualScreenActions() }
    val state = buildDualScreenState()

    SideEffect {
        DualScreenBridge.publish(owner, state, actions)
    }
    DisposableEffect(owner) {
        onDispose { DualScreenBridge.clear(owner) }
    }
}

private fun PlayerScreenRuntime.buildDualScreenState(): DualScreenPlayerState {
    val snapshot = playbackSnapshot
    val season = activeSeasonNumber
    val episode = activeEpisodeNumber
    val episodeLabel = if (season != null && episode != null) {
        buildString {
            append("S").append(season).append(" · E").append(episode)
            activeEpisodeTitle?.takeIf { it.isNotBlank() }?.let { append("  ").append(it) }
        }
    } else {
        null
    }

    val audioSource = serverAudioTracks.ifEmpty { audioTracks }
    val selectedAudio = serverAudioTracks.firstOrNull { it.isSelected }?.index ?: selectedAudioIndex
    val audio = audioSource.map { track ->
        DualScreenTrack(
            key = AUDIO_KEY_PREFIX + track.index,
            label = track.label.ifBlank { track.language ?: "Track ${track.index + 1}" },
            detail = track.language?.takeIf { it.isNotBlank() && !track.label.contains(it, ignoreCase = true) },
            selected = track.index == selectedAudio,
            language = track.language?.takeIf { it.isNotBlank() },
        )
    }

    val builtInSource = serverSubtitleTracks.ifEmpty { subtitleTracks }
    val selectedBuiltIn = if (serverSubtitleTracks.isEmpty()) {
        selectedSubtitleIndex
    } else {
        serverSubtitleTracks.firstOrNull { it.isSelected }?.index ?: -1
    }
    val addonSelectedId = selectedAddonSubtitleId
    val builtIn = builtInSource.map { track ->
        DualScreenTrack(
            key = BUILT_IN_SUBTITLE_KEY_PREFIX + track.index,
            label = track.label.ifBlank { track.language ?: "Subtitle ${track.index + 1}" },
            detail = listOfNotNull(
                "Built-in",
                track.language?.takeIf { it.isNotBlank() && !track.label.contains(it, ignoreCase = true) },
                "Forced".takeIf { track.isForced },
            ).joinToString(" · "),
            selected = addonSelectedId == null && track.index == selectedBuiltIn,
            language = track.language?.takeIf { it.isNotBlank() },
        )
    }
    val addon = visibleAddonSubtitles.map { sub ->
        DualScreenTrack(
            key = ADDON_SUBTITLE_KEY_PREFIX + sub.selectionKey,
            label = (sub.label ?: sub.title ?: sub.display).ifBlank { sub.language },
            detail = listOfNotNull(sub.addonName, sub.language.takeIf { it.isNotBlank() })
                .joinToString(" · ")
                .ifBlank { null },
            selected = sub.matchesSelection(addonSelectedId),
            url = sub.url.takeIf { it.startsWith("http") },
            language = sub.language.takeIf { it.isNotBlank() },
        )
    }
    val subtitles = builtIn + addon

    val skip = activeSkipInterval?.takeIf { !skipIntervalDismissed }
    val skipLabel = skip?.let {
        when (segmentCategory(it.type)) {
            "opening" -> "Skip intro"
            "ending" -> "Skip credits"
            "recap" -> "Skip recap"
            else -> "Skip"
        }
    }

    val next = nextEpisodeInfo
    val nextLabel = if (
        next?.hasAired == true && !nextEpisodeAutoPlaySearching && nextEpisodeAutoPlayCountdown == null
    ) {
        "Next: S${next.season} · E${next.episode}"
    } else {
        null
    }

    val meta = playerMeta
    val currentEpisode = if (season != null && episode != null) {
        (playerMetaVideos.ifEmpty { meta?.videos.orEmpty() })
            .firstOrNull { it.season == season && it.episode == episode }
    } else {
        null
    }
    val overview = currentEpisode?.overview?.takeIf { it.isNotBlank() }
        ?: activePauseDescription?.takeIf { it.isNotBlank() }
        ?: meta?.description?.takeIf { it.isNotBlank() }
    val facts = buildList {
        meta?.releaseInfo?.takeIf { it.isNotBlank() }?.let(::add)
        (currentEpisode?.runtime?.let { "$it min" } ?: meta?.runtime?.takeIf { it.isNotBlank() })?.let(::add)
        meta?.imdbRating?.takeIf { it.isNotBlank() }?.let { add("IMDb $it") }
        meta?.ageRating?.takeIf { it.isNotBlank() }?.let(::add)
        addAll(meta?.genres.orEmpty().take(3))
    }
    val cast = meta?.cast.orEmpty().take(12).map { person ->
        DualScreenPerson(name = person.name, role = person.role, photoUrl = person.photo)
    }
    val upNext = next?.let { info ->
        "S${info.season} · E${info.episode}" + info.title.takeIf { it.isNotBlank() }?.let { "  $it" }.orEmpty()
    }

    return DualScreenPlayerState(
        title = title,
        episodeLabel = episodeLabel,
        artworkUrl = args.background ?: args.episodeThumbnail ?: poster,
        positionMs = scrubbingPositionMs ?: snapshot.positionMs,
        durationMs = snapshot.durationMs,
        bufferedMs = snapshot.bufferedPositionMs,
        isPlaying = snapshot.isPlaying,
        isLoading = snapshot.isLoading,
        isEnded = snapshot.isEnded,
        playbackSpeed = snapshot.playbackSpeed,
        audioTracks = audio,
        subtitleTracks = subtitles,
        subtitlesOff = subtitles.none { it.selected },
        skipLabel = skipLabel,
        nextEpisodeLabel = com.nuvio.app.features.thor.MyChannels.upNextLabel() ?: nextLabel,
        hasEpisodes = isSeries,
        hasSources = activeVideoId != null,
        hasChapters = chapters.isNotEmpty(),
        resizeModeLabel = when (resizeMode) {
            PlayerResizeMode.Fit -> resizeModeFitLabel
            PlayerResizeMode.Fill -> resizeModeFillLabel
            PlayerResizeMode.Zoom -> resizeModeZoomLabel
        }.ifBlank { resizeMode.name },
        subtitleDelayMs = subtitleDelayMs,
        topPanelOpen = showAudioModal || showSubtitleModal || showSourcesPanel || showEpisodesPanel ||
            showChaptersPanel || showVideoSettingsModal || showStreamInfo || showPartyPanel ||
            showSubmitIntroModal || showSwitchEngineConfirm,
        overview = overview,
        facts = facts,
        cast = cast,
        upNext = upNext,
        liveChannelKey = if (isLiveTv) activeVideoId else null,
        castUrl = (playerControllerSourceUrl ?: p2pResolvedSourceUrl ?: activeSourceUrl).takeIf { it.isNotBlank() },
        castNeedsHeaders = activeSourceHeaders.isNotEmpty(),
        castSeparateAudio = !activeSourceAudioUrl.isNullOrBlank(),
        onLibmpv = playerController?.playbackEngine == AndroidPlaybackEngine.Libmpv,
        canSwitchToLibmpv = playerController?.playbackEngine == AndroidPlaybackEngine.ExoPlayer && !clearKeyHlsNeedsExoPlayer,
        streamHeaders = activeSourceHeaders,
        audioLanguage = audioSource.firstOrNull { it.index == selectedAudio }?.language,
        logoUrl = meta?.logo?.takeIf { it.isNotBlank() },
        backdropUrl = (meta?.background ?: args.background)?.takeIf { it.isNotBlank() },
        stillUrl = currentEpisode?.thumbnail?.takeIf { it.isNotBlank() } ?: args.episodeThumbnail,
        kind = when {
            isLiveTv -> "live"
            meta?.genres.orEmpty().any { it.equals("Anime", true) } ||
                (meta?.genres.orEmpty().any { it.equals("Animation", true) } && meta?.language?.startsWith("ja", true) == true) ||
                (meta?.type ?: "").equals("anime", true) -> "anime"
            isSeries -> "series"
            else -> "movie"
        },
        seasonNumber = season,
        episodeNumber = episode,
        metaId = args.parentMetaId.takeIf { it.isNotBlank() },
        metaType = args.parentMetaType.takeIf { it.isNotBlank() },
        videoId = activeVideoId,
        posterUrl = args.poster,
        sourceName = args.providerName.takeIf { it.isNotBlank() },
        markers = skipIntervals.map { interval ->
            DualScreenMarker(
                startMs = (interval.startTime * 1000).toLong(),
                endMs = (interval.endTime * 1000).toLong(),
                kind = segmentCategory(interval.type) ?: "other",
            )
        },
        episodes = if (isSeries) {
            (playerMetaVideos.ifEmpty { meta?.videos.orEmpty() }).mapNotNull { video ->
                val s = video.season ?: return@mapNotNull null
                val e = video.episode ?: return@mapNotNull null
                DualScreenEpisode(video.id, s, e, video.title, video.thumbnail, video.runtime)
            }
        } else {
            emptyList()
        },
    )
}

private fun PlayerScreenRuntime.dualScreenActions(): DualScreenPlayerActions {
    val runtime = this
    return object : DualScreenPlayerActions {
        override fun togglePlayback() = runtime.togglePlayback()

        override fun seekBy(offsetMs: Long) = runtime.seekBy(offsetMs)

        override fun seekTo(positionMs: Long) = runtime.seekToFromTimeline(positionMs.coerceAtLeast(0L))

        override fun selectAudio(key: String) {
            val index = key.removePrefix(AUDIO_KEY_PREFIX).toIntOrNull() ?: return
            runtime.selectAudioTrackFromUi(index)
        }

        override fun selectSubtitle(key: String?) {
            when {
                key == null -> runtime.selectBuiltInSubtitleFromUi(-1)
                key.startsWith(BUILT_IN_SUBTITLE_KEY_PREFIX) -> {
                    val index = key.removePrefix(BUILT_IN_SUBTITLE_KEY_PREFIX).toIntOrNull() ?: return
                    runtime.selectBuiltInSubtitleFromUi(index)
                }
                key.startsWith(ADDON_SUBTITLE_KEY_PREFIX) -> {
                    val selectionKey = key.removePrefix(ADDON_SUBTITLE_KEY_PREFIX)
                    val addon = runtime.visibleAddonSubtitles.firstOrNull { it.selectionKey == selectionKey }
                        ?: return
                    runtime.selectAddonSubtitleFromUi(addon)
                }
            }
        }

        override fun skip() {
            runtime.activeSkipInterval?.let { runtime.skipIntervalFromUi(it) }
        }

        override fun playNextEpisode() {
            if (!runtime.partyBlocksControl()) runtime.playNextEpisode()
        }

        override fun playEpisode(videoId: String) {
            if (!runtime.partyBlocksControl()) runtime.playChosenEpisode(videoId)
        }

        override fun cycleSpeed() = runtime.cyclePlaybackSpeed()

        override fun cycleResizeMode() = runtime.cycleResizeMode()

        override fun openEpisodes() {
            if (runtime.isSeries) runtime.openEpisodesPanel()
        }

        override fun openSources() {
            if (runtime.activeVideoId != null) runtime.openSourcesPanel()
        }

        override fun openChapters() {
            if (runtime.chapters.isNotEmpty()) runtime.openChaptersPanel()
        }

        override fun exitPlayer() {
            runtime.flushWatchProgress()
            runtime.args.onBack()
        }

        override fun switchLiveChannel(key: String) {
            val channel = com.nuvio.app.features.livetv.ui.LiveTvViewState.list.value.visible.firstOrNull { it.key == key }
                ?: com.nuvio.app.features.livetv.data.LiveTvRepository.displayChannels.value.firstOrNull { it.key == key }
                ?: return
            val now = com.nuvio.app.features.livetv.model.LiveTvClock.nowMs()
            val nowTitle = com.nuvio.app.features.livetv.data.LiveTvRepository.programs.value[key]
                ?.firstOrNull { it.startMs <= now && it.stopMs > now }?.title
            runtime.switchLiveChannel(channel, nowTitle)
        }

        override fun nudgeSubtitleDelay(deltaMs: Int) {
            val next = (runtime.subtitleDelayMs + deltaMs).coerceIn(SUBTITLE_DELAY_MIN_MS, SUBTITLE_DELAY_MAX_MS)
            runtime.setSubtitleDelay(next)
        }

        override fun handoffLaunch(): PlayerLaunch? {
            val stored = runtime.args.launchId?.let { PlayerLaunchStore.get(it) } ?: return null
            return runtime.currentLaunch(stored)
        }

        override fun setLocalMuted(muted: Boolean) {
            runtime.playerController?.setMuted(muted)
        }

        override fun setLocalPlaying(playing: Boolean) {
            val controller = runtime.playerController ?: return
            if (playing) controller.play() else controller.pause()
        }

        override fun seekLocal(positionMs: Long) {
            runtime.playerController?.seekTo(positionMs.coerceAtLeast(0L))
        }

        override fun setLocalSpeed(speed: Float) {
            runtime.playerController?.setPlaybackSpeed(speed)
        }

        override fun switchToExoPlayer() {
            if (runtime.playerController?.playbackEngine?.switchTarget == AndroidPlaybackEngine.ExoPlayer) runtime.switchPlaybackEngine()
        }

        override fun switchToLibmpv() {
            if (runtime.playerController?.playbackEngine?.switchTarget == AndroidPlaybackEngine.Libmpv) runtime.switchPlaybackEngine()
        }
    }
}
