package com.nuvio.app.features.player

import co.touchlab.kermit.Logger
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.debrid.DirectDebridPlayableResult
import com.nuvio.app.features.debrid.DirectDebridPlaybackResolver
import com.nuvio.app.features.streams.StreamAutoPlayMode
import com.nuvio.app.features.thor.DubMode
import com.nuvio.app.features.thor.DubPreference
import com.nuvio.app.features.usenet.UsenetPlayback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val dubLog = Logger.withTag("PlayerDubPreference")
private const val DUB_MAX_ATTEMPTS = 3

/**
 * Prefer English dub, after a source has loaded: switch to its English audio track, or (depending
 * on the setting) say there isn't one, ask, or try another source. Runs once per source.
 */
internal fun PlayerScreenRuntime.checkDubPreference() {
    val mode = DubPreference.mode.value
    if (mode == DubMode.Off || isLiveTv) return
    if (playbackSnapshot.isLoading) return
    val tracks = audioTracks
    if (tracks.isEmpty()) return
    val key = activeSourceUrl.takeIf { it.isNotBlank() } ?: return
    if (DubPreference.checkedKey == key) return
    DubPreference.checkedKey = key
    val videoId = activeVideoId
    if (DubPreference.triedForVideo != videoId) {
        DubPreference.triedForVideo = videoId
        DubPreference.triedKeys.clear()
        DubPreference.attempts = 0
    }

    val englishIndex = tracks.indexOfFirst(DubPreference::isEnglish)
    if (englishIndex >= 0) {
        val track = tracks[englishIndex]
        if (!track.isSelected && !isUserExplicitAudioSelection) {
            playerController?.selectAudioTrack(englishIndex)
            selectedAudioIndex = englishIndex
        }
        val why = DubPreference.pickReason?.let { " · picked a $it" }.orEmpty()
        DubPreference.report("English audio track found: ${track.label}$why", english = true)
        return
    }

    val unknown = tracks.all(DubPreference::isUnknown)
    val languages = tracks.mapNotNull { it.label.takeIf(String::isNotBlank) }.distinct().take(3).joinToString(", ")
    val message = if (unknown) {
        "This source doesn't say what language its audio is"
    } else {
        "No English audio on this source ($languages)"
    }
    when (mode) {
        DubMode.Prefer -> {
            DubPreference.report(message, english = false)
            NuvioToastController.show(message)
        }
        DubMode.Strict -> {
            if (unknown) {
                DubPreference.report("$message · playing it anyway", english = null)
            } else if (!tryNextSourceForDub()) {
                DubPreference.report("$message, and no other source to try", english = false)
                NuvioToastController.show("No source with English audio found")
            } else {
                DubPreference.report("$message · trying another source…", english = false)
                NuvioToastController.show("No English audio here · trying another source")
            }
        }
        DubMode.Ask -> {
            playerController?.pause()
            DubPreference.report(message, english = if (unknown) null else false)
            DubPreference.ask(
                DubPreference.Question(
                    message = message,
                    onKeep = { playerController?.play() },
                    onTryAnother = {
                        if (!tryNextSourceForDub()) {
                            NuvioToastController.show("No other source to try")
                            playerController?.play()
                        }
                    },
                ),
            )
        }
        DubMode.Off -> Unit
    }
}

/** Plays the next untried source, favouring labeled English dubs. False when there's nothing to try. */
internal fun PlayerScreenRuntime.tryNextSourceForDub(): Boolean {
    if (DubPreference.attempts >= DUB_MAX_ATTEMPTS) return false
    val videoId = activeVideoId ?: return false
    val failedUrl = activeSourceUrl
    activeStream?.playerSourceIdentityKey()?.let(DubPreference.triedKeys::add)
    val failedInfoHash = activeStream?.p2pInfoHash ?: currentStreamInfoHash
    val failedAddonId = activeProviderAddonId
    val season = activeSeasonNumber
    val episode = activeEpisodeNumber
    // Pick automatically even when sources are normally chosen by hand.
    val settings = playerSettingsUiState.let {
        if (it.streamAutoPlayMode == StreamAutoPlayMode.MANUAL) it.copy(streamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM) else it
    }
    DubPreference.attempts++

    scope.launch {
        try {
            PlayerStreamsRepository.loadSources(
                type = contentType ?: parentMetaType,
                parentMetaId = parentMetaId,
                videoId = videoId,
                season = season,
                episode = episode,
            )
            var polls = 0
            while (true) {
                val state = PlayerStreamsRepository.sourceState.value
                val next = nextSourceFallbackCandidate(
                    streams = state.groups.flatMap { it.streams },
                    settings = settings,
                    triedKeys = DubPreference.triedKeys,
                    failedAddonId = failedAddonId,
                    failedInfoHash = failedInfoHash,
                )
                if (next == null) {
                    val searchDone = state.emptyStateReason != null || (!state.isAnyLoading && state.groups.isNotEmpty())
                    if (searchDone || polls >= 30) break
                    delay(500)
                    polls++
                    continue
                }
                next.playerSourceIdentityKey()?.let(DubPreference.triedKeys::add)
                if (next.stalkerStream != null) continue
                val playable = if (next.needsUsenetPreparation) {
                    try {
                        UsenetPlayback.prepare(next, season, episode)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                } else {
                    when (val resolved = DirectDebridPlaybackResolver.resolveToPlayableStream(next, season, episode)) {
                        is DirectDebridPlayableResult.Success -> resolved.stream
                        else -> null
                    }
                }
                val url = playable?.playableDirectUrl
                if (playable == null || url.isNullOrBlank() || url == failedUrl) continue
                dubLog.i { "No English audio; trying ${playable.streamLabel} from ${playable.addonName}" }
                DubPreference.pickReason = if (DubPreference.score(playable) > 0) "source labeled as an English dub" else null
                playReplacementSource(playable, url, videoId)
                return@launch
            }
            NuvioToastController.show("No other source with English audio found")
            playerController?.play()
        } finally {
            PlayerStreamsRepository.stopSourcesLoading()
        }
    }
    return true
}
