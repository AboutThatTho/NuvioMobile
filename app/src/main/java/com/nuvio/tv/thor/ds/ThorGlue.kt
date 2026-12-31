package com.nuvio.tv.thor.ds

import android.content.Context
import android.view.KeyEvent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.livetv.ui.preview
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.navigation.openParty
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.ui.screens.player.PlayerUiState
import com.nuvio.tv.ui.screens.player.PlaybackTimelineState
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/*
 * Where the second screen (ported from the old Nuvio Thor app) meets Nuvio Launcher: what plays (the film player and
 * Live TV) published to [DualScreenBridge], the app's navigation for the home screen's shortcuts, Continue watching
 * and the theme.
 */

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ThorDsDeps {
    fun liveTvRepository(): com.nuvio.tv.livetv.data.LiveTvRepository
    fun liveTvPreferences(): com.nuvio.tv.livetv.data.LiveTvPreferences
    fun livePlayback(): com.nuvio.tv.livetv.player.LiveTvPlaybackController
    fun watchProgress(): com.nuvio.tv.domain.repository.WatchProgressRepository
    fun partyRepository(): com.nuvio.tv.core.party.PartyRepository
}

/** The old Thor app's look: its dark surfaces with a warm gold accent. */
private val ThorAccent = Color(0xFFFFC94A)

@Composable
internal fun ThorDsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(primary = ThorAccent, onPrimary = Color.Black), content = content)
}

internal object ThorData {
    private var app: Context? = null
    private var activity: WeakReference<android.app.Activity>? = null

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
    }

    fun setActivity(host: android.app.Activity) {
        activity = WeakReference(host)
    }

    fun deps(): ThorDsDeps? = app?.let { runCatching { EntryPointAccessors.fromApplication(it, ThorDsDeps::class.java) }.getOrNull() }

    /** Back, as the remote's Back button would press it. */
    fun back() {
        val host = activity?.get() ?: return
        host.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        host.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
    }

    fun continueItems(): Flow<List<ContinueItem>> {
        val repo = deps()?.watchProgress() ?: return emptyFlow()
        return repo.continueWatching.map { list ->
            list.take(12).map { p ->
                val fraction = p.progressPercent?.div(100f) ?: if (p.duration > 0) p.position.toFloat() / p.duration else 0f
                ContinueItem(
                    key = p.contentId + "/" + p.videoId,
                    title = p.name,
                    subtitle = if (p.season != null && p.episode != null) {
                        "S${p.season} · E${p.episode}" + (p.episodeTitle?.let { " · $it" } ?: "")
                    } else "",
                    image = p.backdrop ?: p.poster,
                    progressFraction = fraction.coerceIn(0f, 1f),
                    contentId = p.contentId,
                    contentType = p.contentType,
                    videoId = p.videoId,
                )
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ the film player

internal object PlayerBridge {
    private var job: Job? = null
    private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

    fun attach(vm: PlayerViewModel) {
        job?.cancel()
        job = vm.viewModelScope.launch {
            combine(vm.uiState, vm.controller.playbackTimeline) { ui, time -> stateOf(ui, time) }
                .collect { DualScreenBridge.publish(vm, it, actionsFor(vm)) }
        }
    }

    fun detach(vm: PlayerViewModel) {
        DualScreenBridge.clear(vm)
    }

    private fun stateOf(ui: PlayerUiState, time: PlaybackTimelineState): DualScreenPlayerState {
        val series = ui.currentSeason != null && ui.currentEpisode != null
        val skip = ui.activeSkipInterval?.takeIf { !ui.skipIntervalDismissed }
        val remaining = time.duration - time.currentPosition
        val next = ui.nextEpisode?.takeIf { ui.postPlayMode != null || (time.duration > 0 && remaining in 1..150_000) }
        return DualScreenPlayerState(
            title = ui.contentName ?: ui.title,
            episodeLabel = if (series) "S${ui.currentSeason} · E${ui.currentEpisode}" + (ui.currentEpisodeTitle ?: ui.title.takeIf { ui.contentName != null })?.let { " · $it" }.orEmpty() else ui.releaseYear,
            artworkUrl = ui.backdrop,
            positionMs = time.currentPosition,
            durationMs = time.duration,
            bufferedMs = time.bufferedPosition,
            isPlaying = ui.isPlaying,
            isLoading = ui.isBuffering && !ui.isPlaying,
            isEnded = ui.playbackEnded,
            playbackSpeed = ui.playbackSpeed,
            audioTracks = ui.audioTracks.map { t ->
                DualScreenTrack(
                    key = t.index.toString(),
                    label = t.name.ifBlank { t.language ?: "Track ${t.index + 1}" },
                    detail = listOfNotNull(t.language, t.codec?.uppercase(), t.channelCount?.let { "${it}ch" }).joinToString(" · ").ifBlank { null },
                    selected = t.index == ui.selectedAudioTrackIndex || t.isSelected,
                    language = t.language,
                )
            },
            subtitleTracks = ui.subtitleTracks.map { t ->
                DualScreenTrack(
                    key = t.index.toString(),
                    label = t.name.ifBlank { t.language ?: "Subtitles ${t.index + 1}" },
                    detail = listOfNotNull(t.language, if (t.isForced) "Forced" else null).joinToString(" · ").ifBlank { null },
                    selected = t.index == ui.selectedSubtitleTrackIndex,
                    language = t.language,
                )
            },
            subtitlesOff = ui.selectedSubtitleTrackIndex < 0 && ui.selectedAddonSubtitle == null,
            skipLabel = skip?.let { "Skip " + skipName(it.type) },
            nextEpisodeLabel = next?.let { "Next · E${it.episode} ${it.title}" },
            hasEpisodes = series,
            hasSources = true,
            hasChapters = ui.chapters.isNotEmpty(),
            resizeModeLabel = ui.aspectMode.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() },
            subtitleDelayMs = ui.subtitleDelayMs,
            topPanelOpen = ui.showEpisodesPanel || ui.showSourcesPanel || ui.showSubtitleOverlay || ui.showAudioOverlay ||
                ui.showMoreDialog || ui.showSpeedDialog || ui.showChaptersPanel || ui.showPartyPanel || ui.showSubtitleStylePanel,
            overview = ui.description,
            facts = listOfNotNull(ui.releaseYear, ui.currentStreamName),
            cast = ui.castMembers.map { DualScreenPerson(it.name, it.character, it.photo) },
            logoUrl = ui.logo,
            backdropUrl = ui.backdrop,
            kind = if (series) "series" else "movie",
            seasonNumber = ui.currentSeason,
            episodeNumber = ui.currentEpisode,
            episodes = ui.episodesAll.mapNotNull { v ->
                DualScreenEpisode(v.id, v.season ?: return@mapNotNull null, v.episode ?: return@mapNotNull null, v.title, v.thumbnail, v.runtime)
            },
            markers = listOfNotNull(skip?.let { DualScreenMarker((it.startTime * 1000).toLong(), (it.endTime * 1000).toLong(), it.type) }),
            metaId = ui.contentId,
            metaType = ui.contentType,
            videoId = ui.currentVideoId,
            sourceName = ui.currentStreamName,
        )
    }

    private fun skipName(type: String): String = when {
        type.contains("recap") -> "recap"
        type.contains("outro") || type.contains("ed") || type.contains("credits") -> "credits"
        else -> "intro"
    }

    private fun actionsFor(vm: PlayerViewModel) = object : DualScreenPlayerActions {
        override fun togglePlayback() = vm.onEvent(PlayerEvent.OnPlayPause)
        override fun seekBy(offsetMs: Long) = vm.onEvent(PlayerEvent.OnSeekBy(offsetMs))
        override fun seekTo(positionMs: Long) = vm.onEvent(PlayerEvent.OnSeekTo(positionMs))
        override fun selectAudio(key: String) { key.toIntOrNull()?.let { vm.onEvent(PlayerEvent.OnSelectAudioTrack(it)) } }
        override fun selectSubtitle(key: String?) {
            val index = key?.toIntOrNull()
            vm.onEvent(if (index == null) PlayerEvent.OnDisableSubtitles else PlayerEvent.OnSelectSubtitleTrack(index))
        }
        override fun skip() = vm.onEvent(PlayerEvent.OnSkipIntro)
        override fun playNextEpisode() = vm.onEvent(PlayerEvent.OnPlayNextEpisode)
        override fun cycleSpeed() {
            val now = vm.uiState.value.playbackSpeed
            val next = speeds.firstOrNull { it > now + 0.01f } ?: speeds.first()
            vm.onEvent(PlayerEvent.OnSetPlaybackSpeed(next))
        }
        override fun cycleResizeMode() = vm.onEvent(PlayerEvent.OnToggleAspectRatio)
        override fun openEpisodes() = vm.onEvent(PlayerEvent.OnShowEpisodesPanel)
        override fun openSources() = vm.onEvent(PlayerEvent.OnShowSourcesPanel)
        override fun openChapters() = vm.onEvent(PlayerEvent.OnShowChaptersPanel)
        override fun exitPlayer() = ThorData.back()
        override fun nudgeSubtitleDelay(deltaMs: Int) = vm.onEvent(PlayerEvent.OnAdjustSubtitleDelay(deltaMs))
        override fun switchLiveChannel(key: String) = Unit
        override fun openPartyPanel() = vm.onEvent(PlayerEvent.OnShowPartyPanel)
        override fun playEpisode(videoId: String) {
            // Like picking it in the player's own list: auto-play finds a source when it's on, else its sources show up top.
            val video = vm.uiState.value.episodesAll.firstOrNull { it.id == videoId } ?: return
            openEpisodes()
            vm.onEvent(PlayerEvent.OnEpisodeSelected(video))
        }
    }
}

// ------------------------------------------------------------------------------------------------ Live TV

internal object LiveBridge {
    private var job: Job? = null
    private var owner: LiveTvViewModel? = null

    fun attach(vm: LiveTvViewModel) {
        owner = vm
        LiveShim.follow(vm, vm.viewModelScope)
        job?.cancel()
        job = vm.viewModelScope.launch {
            combine(vm.playbackState, vm.uiState, vm.programs, vm.now) { playback, ui, programs, now ->
                val key = playback.channelKey ?: return@combine null
                val channels = ui.allRows?.channels ?: ui.allVisibleChannels
                val channel = channels.firstOrNull { it.key == key }
                val (on, _) = DualScreenLiveTv.nowAndNext(programs[key], now)
                DualScreenPlayerState(
                    title = channel?.let { "${it.number}  ${it.name}" } ?: "Live TV",
                    episodeLabel = playback.catchupTitle ?: on?.title,
                    logoUrl = channel?.logo,
                    positionMs = on?.let { now - it.startMs } ?: 0L,
                    durationMs = on?.let { it.stopMs - it.startMs } ?: 0L,
                    isPlaying = playback.isPlaying,
                    isLoading = playback.isBuffering,
                    liveChannelKey = key,
                    overview = on?.description,
                    kind = "live",
                )
            }.collect { state ->
                // The film player, when open, has the remote; Live TV gets it otherwise.
                if (com.nuvio.tv.thor.ThorHub.player.value != null) return@collect
                if (state == null) DualScreenBridge.clear(vm) else DualScreenBridge.publish(vm, state, actionsFor(vm))
            }
        }
    }

    fun detach(vm: LiveTvViewModel) {
        if (owner !== vm) return
        owner = null
        job?.cancel()
        job = null
        LiveShim.stop()
        DualScreenBridge.clear(vm)
    }

    private fun channel(vm: LiveTvViewModel, key: String): LiveChannel? {
        val ui = vm.uiState.value
        return (ui.allRows?.channels ?: ui.allVisibleChannels).firstOrNull { it.key == key }
    }

    private fun actionsFor(vm: LiveTvViewModel) = object : DualScreenPlayerActions {
        override fun togglePlayback() = vm.playback.togglePause()
        override fun seekBy(offsetMs: Long) = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun selectAudio(key: String) = Unit
        override fun selectSubtitle(key: String?) = Unit
        override fun skip() = Unit
        override fun playNextEpisode() = Unit
        override fun cycleSpeed() = Unit
        override fun cycleResizeMode() = Unit
        override fun openEpisodes() = Unit
        override fun openSources() = Unit
        override fun openChapters() = Unit
        override fun exitPlayer() = ThorData.back()
        override fun nudgeSubtitleDelay(deltaMs: Int) = Unit
        override fun switchLiveChannel(key: String) { channel(vm, key)?.let { vm.preview(it) } }
    }
}

// ------------------------------------------------------------------------------------------------ navigation

/** The app's navigation, for the bottom screen's shortcuts. NuvioNavHost calls it (one line). */
@Composable
fun ThorNav(nav: NavHostController) {
    DisposableEffect(nav) {
        val navigator = object : DualScreenAppNavigator {
            fun go(route: String) {
                runCatching {
                    nav.navigate(route) {
                        launchSingleTop = true
                        popUpTo(Screen.Home.route) { inclusive = route == Screen.Home.route }
                    }
                }
            }

            override fun openSection(section: DualScreenSection) {
                when (section) {
                    DualScreenSection.Home -> go(Screen.Home.route)
                    DualScreenSection.Search -> go(Screen.Search.route)
                    DualScreenSection.Library -> go(Screen.Library.route)
                    DualScreenSection.Settings -> go(Screen.Settings.route)
                    DualScreenSection.LiveTv -> go(Screen.LiveTv.route)
                    DualScreenSection.Dose -> go(com.nuvio.tv.thor.ThorRoutes.DOSE)
                    DualScreenSection.Anime -> go(com.nuvio.tv.thor.ThorRoutes.ANIME)
                    DualScreenSection.Radio -> Unit
                }
            }

            override fun resume(item: ContinueItem) {
                runCatching { nav.navigate(Screen.Detail.createRoute(item.contentId, item.contentType, playOnLoad = true)) }
            }

            override fun checkForUpdates() = go(Screen.Settings.route)

            override fun playLiveChannel(key: String) {
                val deps = ThorData.deps() ?: return
                val channel = deps.liveTvRepository().channels.value.firstOrNull { it.key == key } ?: return
                deps.livePlayback().play(channel)
                runCatching { nav.navigate(Screen.LiveTvPlayer.route) { launchSingleTop = true } }
            }

            override fun openParty() {
                val party = ThorData.deps()?.partyRepository()?.state?.value?.party ?: return
                runCatching { nav.openParty(party) }
            }

            override fun openDetails(type: String, id: String, title: String) {
                runCatching { nav.navigate(Screen.Detail.createRoute(id, type)) }
            }
        }
        DualScreenAppBridge.register(navigator)
        onDispose { DualScreenAppBridge.unregister(navigator) }
    }
}
