package com.nuvio.app.features.player.dualscreen

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Bridge between the running player screen and a second display (for example the bottom
 * screen of an AYN Thor). The player publishes what it is playing and the actions it accepts;
 * the platform shows a remote on the other display that reads [state] and calls [actions].
 */
data class DualScreenTrack(
    val key: String,
    val label: String,
    val detail: String? = null,
    val selected: Boolean = false,
    /** For subtitles from add-ons: where the file is, so a TV can be given it too. */
    val url: String? = null,
    val language: String? = null,
)

/** A part of the video to mark on a timeline (intro, recap, credits), in milliseconds. */
data class DualScreenMarker(val startMs: Long, val endMs: Long, val kind: String)

data class DualScreenPerson(
    val name: String,
    val role: String? = null,
    val photoUrl: String? = null,
)

data class DualScreenPlayerState(
    val title: String,
    val episodeLabel: String? = null,
    val artworkUrl: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = true,
    val isEnded: Boolean = false,
    val playbackSpeed: Float = 1f,
    val audioTracks: List<DualScreenTrack> = emptyList(),
    val subtitleTracks: List<DualScreenTrack> = emptyList(),
    val subtitlesOff: Boolean = true,
    val skipLabel: String? = null,
    val nextEpisodeLabel: String? = null,
    val hasEpisodes: Boolean = false,
    val hasSources: Boolean = false,
    val hasChapters: Boolean = false,
    val resizeModeLabel: String = "",
    val subtitleDelayMs: Int = 0,
    /** A panel or dialog is open on the main screen; controller buttons are left to it. */
    val topPanelOpen: Boolean = false,
    /** Info panel, like an X-Ray view: what this is and who's in it. */
    val overview: String? = null,
    val facts: List<String> = emptyList(),
    val cast: List<DualScreenPerson> = emptyList(),
    val upNext: String? = null,
    /** The Live TV channel on screen, or null when this isn't Live TV. */
    val liveChannelKey: String? = null,
    /** What casting to a TV would hand over: the stream's address and what might stop a TV playing it. */
    val castUrl: String? = null,
    val castNeedsHeaders: Boolean = false,
    val castSeparateAudio: Boolean = false,
    /** Playing on libmpv (AI Upscale runs there). */
    val onLibmpv: Boolean = false,
    /** libmpv can take over this stream (offered by AI Upscale). */
    val canSwitchToLibmpv: Boolean = false,
    /** The request headers the stream needs (for AI Dub's reading ahead). */
    val streamHeaders: Map<String, String> = emptyMap(),
    /** The language of the audio track playing, when known. */
    val audioLanguage: String? = null,
    /** Artwork for themed screens: the title's logo, its wide background, and this episode's still. */
    val logoUrl: String? = null,
    val backdropUrl: String? = null,
    val stillUrl: String? = null,
    /** "movie", "series", "anime" or "live": what the remote puts first. */
    val kind: String = "movie",
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    /** The show's episodes, for picking one from the remote. */
    val episodes: List<DualScreenEpisode> = emptyList(),
    /** Intro / recap / credits parts, for the remote's timeline. */
    val markers: List<DualScreenMarker> = emptyList(),
    /** What this is, for handing it to another Nuvio (the TV app): the title's id and type, this episode's id. */
    val metaId: String? = null,
    val metaType: String? = null,
    val videoId: String? = null,
    val posterUrl: String? = null,
    val sourceName: String? = null,
)

data class DualScreenEpisode(
    val videoId: String,
    val season: Int,
    val episode: Int,
    val title: String,
    val thumbnail: String? = null,
    val runtimeMin: Int? = null,
)

interface DualScreenPlayerActions {
    fun togglePlayback()
    fun seekBy(offsetMs: Long)
    fun seekTo(positionMs: Long)
    fun selectAudio(key: String)

    /** Selects a subtitle by its track key, or turns subtitles off when [key] is null. */
    fun selectSubtitle(key: String?)
    fun skip()
    fun playNextEpisode()
    /** Plays one of [DualScreenPlayerState.episodes] (its source is picked automatically). */
    fun playEpisode(videoId: String) {}
    fun cycleSpeed()
    fun cycleResizeMode()
    fun openEpisodes()
    fun openSources()
    fun openChapters()
    fun exitPlayer()

    /** Moves subtitles later (positive) or earlier (negative) by [deltaMs]. */
    fun nudgeSubtitleDelay(deltaMs: Int)

    /** Changes to another Live TV channel in place, keeping the player open. */
    fun switchLiveChannel(key: String)

    /**
     * What's playing, as a launch that can reopen it here later (the Thor Link take-back): the same
     * source, episode and settings, with the current position.
     */
    fun handoffLaunch(): com.nuvio.app.features.player.PlayerLaunch? = null

    /** Local playback controls used while the picture is cast to a TV. */
    fun setLocalMuted(muted: Boolean) {}
    fun setLocalPlaying(playing: Boolean) {}
    fun seekLocal(positionMs: Long) {}
    fun setLocalSpeed(speed: Float) {}
    /** Hands playback to libmpv, keeping the position. */
    fun switchToLibmpv() {}
    /** Hands playback to ExoPlayer, keeping the position (AI Dub mixes there). */
    fun switchToExoPlayer() {}
}

object DualScreenBridge {
    private val mutableState = MutableStateFlow<DualScreenPlayerState?>(null)
    val state: StateFlow<DualScreenPlayerState?> = mutableState.asStateFlow()

    var actions: DualScreenPlayerActions? = null
        private set

    private var owner: Any? = null

    fun publish(owner: Any, state: DualScreenPlayerState, actions: DualScreenPlayerActions) {
        this.owner = owner
        this.actions = actions
        mutableState.value = state
    }

    fun clear(owner: Any) {
        if (this.owner !== owner) return
        this.owner = null
        actions = null
        mutableState.value = null
    }
}

/** Main app sections the second screen can jump to when nothing is playing. */
enum class DualScreenSection {
    Home,
    Search,
    Library,
    LiveTv,
    Radio,
    Dose,
    Anime,
    Settings,
}

/** Lets the second screen drive the main app; registered by the app's root screen. */
interface DualScreenAppNavigator {
    fun openSection(section: DualScreenSection)
    fun resume(item: com.nuvio.app.features.watchprogress.ContinueWatchingItem)
    fun checkForUpdates()

    /** Opens a Live TV channel from anywhere in the app. */
    fun playLiveChannel(key: String)

    /** Opens a title's page. */
    fun openDetails(type: String, id: String, title: String)

    /** Starts a title's source search (My Channels and Up Next), in place of the player if one is open. */
    fun openStreams(launch: com.nuvio.app.features.streams.StreamLaunch)

    /** Opens the player straight on a source (taking a movie back from the TV). */
    fun openPlayer(launch: com.nuvio.app.features.player.PlayerLaunch) {}
}

/** A title whose page is open on the main screen. */
data class OpenTitle(val type: String, val id: String, val name: String, val poster: String?)

object DualScreenAppBridge {
    var navigator: DualScreenAppNavigator? = null
        private set

    private val mutableOpenTitle = MutableStateFlow<OpenTitle?>(null)
    val openTitle: StateFlow<OpenTitle?> = mutableOpenTitle.asStateFlow()
    fun setOpenTitle(title: OpenTitle) {
        mutableOpenTitle.value = title
    }
    fun clearOpenTitle(title: OpenTitle) {
        if (mutableOpenTitle.value == title) mutableOpenTitle.value = null
    }

    /** A second screen is showing Nuvio right now (set by the platform). */
    private val mutableSecondScreenActive = MutableStateFlow(false)
    val secondScreenActive: StateFlow<Boolean> = mutableSecondScreenActive.asStateFlow()
    fun setSecondScreenActive(active: Boolean) {
        mutableSecondScreenActive.value = active
    }

    /** Last touch or button press on the main screen (uptime ms), for idle features. */
    private val mutableLastMainInteraction = MutableStateFlow(0L)
    val lastMainInteraction: StateFlow<Long> = mutableLastMainInteraction.asStateFlow()
    fun markMainInteraction(uptimeMs: Long) {
        mutableLastMainInteraction.value = uptimeMs
    }

    /** Play a title's trailer full screen after a few idle seconds on its page. */
    private val mutableAutoTrailers = MutableStateFlow(true)
    val autoTrailers: StateFlow<Boolean> = mutableAutoTrailers.asStateFlow()
    fun setAutoTrailers(enabled: Boolean) {
        mutableAutoTrailers.value = enabled
    }

    private val mutableUpdateAvailable = MutableStateFlow(false)
    val updateAvailable: StateFlow<Boolean> = mutableUpdateAvailable.asStateFlow()

    fun setUpdateAvailable(available: Boolean) {
        mutableUpdateAvailable.value = available
    }

    fun register(navigator: DualScreenAppNavigator) {
        this.navigator = navigator
    }

    fun unregister(navigator: DualScreenAppNavigator) {
        if (this.navigator === navigator) this.navigator = null
    }
}

/** A title's page while its trailer plays full screen on the main screen. */
data class DualScreenDetailState(
    val title: String,
    val logoUrl: String? = null,
    val backgroundUrl: String? = null,
    val overview: String? = null,
    val facts: List<String> = emptyList(),
    val playLabel: String = "Play",
    val trailerPlaying: Boolean = true,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
)

interface DualScreenDetailActions {
    fun play()
    fun toggleTrailer()
    fun closeTrailer()
}

object DualScreenDetailBridge {
    private val mutableState = MutableStateFlow<DualScreenDetailState?>(null)
    val state: StateFlow<DualScreenDetailState?> = mutableState.asStateFlow()
    var actions: DualScreenDetailActions? = null
        private set
    private var owner: Any? = null

    fun publish(owner: Any, state: DualScreenDetailState, actions: DualScreenDetailActions) {
        this.owner = owner
        this.actions = actions
        mutableState.value = state
    }

    fun clear(owner: Any) {
        if (this.owner !== owner) return
        this.owner = null
        actions = null
        mutableState.value = null
    }
}

/** The search screen while it's on the main screen, so a second screen can type into it. */
object DualScreenSearchBridge {
    /** The query, or null when search isn't showing. */
    private val mutableQuery = MutableStateFlow<String?>(null)
    val query: StateFlow<String?> = mutableQuery.asStateFlow()
    private var setter: ((String) -> Unit)? = null
    private var owner: Any? = null

    fun publish(owner: Any, query: String, onQueryChange: (String) -> Unit) {
        this.owner = owner
        setter = onQueryChange
        mutableQuery.value = query
    }

    fun clear(owner: Any) {
        if (this.owner !== owner) return
        this.owner = null
        setter = null
        mutableQuery.value = null
    }

    fun setQuery(text: String) {
        setter?.invoke(text)
    }
}
