package com.nuvio.tv.ui.screens.detail

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.core.player.LinkSweep
import com.nuvio.tv.core.player.SourceHealth
import com.nuvio.tv.core.player.SourceWarmUp
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.R
import com.nuvio.tv.core.debrid.DirectDebridResolver
import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.EarlyVideo
import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamLinkCacheDataStore
import com.nuvio.tv.domain.model.DebridStreamPreferences
import com.nuvio.tv.domain.model.DebridStreamVisualTag
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.repository.StreamRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.livetv.ondemand.OnDemandStreams
import com.nuvio.tv.ui.screens.player.SourceSpeedTest
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Best Match (Search before Play from Nuvio Arc, merged with Play Best): the details page starts the source search for what Play would play, so
 * the sources (and Best quality's pick) are ready when Play is pressed. The search is the shared one the stream
 * screen joins, so nothing is searched twice. Off in settings for addons that grab content when searched.
 * Returns Arc's source line for the page: the source auto-play will pick, shown under the title.
 * While the page stays open it also gets the pick's link ready (see [SourceWarmUp]): opening a title is taken as meaning to watch it, so only here, never on Home, and with
 * Load Before Play the first seconds of the video (see [EarlyVideo]).
 */
@Composable
internal fun SearchBeforePlay(type: String, contentId: String, videoId: String, season: Int?, episode: Int?, title: String, year: String?): State<SourceLine?> {
    val viewModel: SearchBeforePlayViewModel = hiltViewModel()
    LaunchedEffect(type, videoId, season, episode) {
        viewModel.search(type, contentId, videoId, season, episode, title, year)
    }
    DisposableEffect(Unit) { onDispose(EarlyVideo::leave) }
    return viewModel.line.collectAsState()
}

/** The line under the title: still searching, or the source auto-play will pick (its details joined by " · "). */
data class SourceLine(val searching: Boolean, val text: String = "")

/** Arc's source line: a spinner while searching, then a tick and the picked source. */
@Composable
internal fun SourceLineRow(line: SourceLine) {
    Row(if (rememberIsMobileView()) Modifier else Modifier.fillMaxWidth(0.6f), verticalAlignment = Alignment.CenterVertically) {
        if (line.searching) {
            CircularProgressIndicator(Modifier.size(14.dp), color = Color.White.copy(alpha = 0.7f), strokeWidth = 2.dp)
        } else {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NuvioTheme.colors.FocusRing, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (line.searching) stringResource(R.string.detail_finding_best_source) else line.text,
            color = Color.White.copy(alpha = if (line.searching) 0.6f else 0.85f),
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    Spacer(Modifier.height(14.dp))
}

@HiltViewModel
class SearchBeforePlayViewModel @Inject constructor(
    private val streamRepository: StreamRepository,
    private val playerSettingsDataStore: PlayerSettingsDataStore,
    private val directDebridResolver: DirectDebridResolver,
    private val okHttpClient: OkHttpClient,
    private val watchProgressRepository: WatchProgressRepository,
    private val streamLinkCache: StreamLinkCacheDataStore,
    @param:ApplicationContext private val context: Context
) : ViewModel() {
    private var job: Job? = null
    private val _line = MutableStateFlow<SourceLine?>(null)
    internal val line: StateFlow<SourceLine?> = _line

    fun search(type: String, contentId: String, videoId: String, season: Int?, episode: Int?, title: String, year: String?) {
        job?.cancel()
        _line.value = null
        job = viewModelScope.launch {
            val settings = playerSettingsDataStore.playerSettings.first()
            if (!settings.bestMatch) return@launch
            // The line shows the pick auto-play makes; with manual selection it is the Best quality pick (Play Best).
            val pickMode = if (settings.streamAutoPlayMode == StreamAutoPlayMode.MANUAL) StreamAutoPlayMode.QUALITY_RANK else settings.streamAutoPlayMode
            _line.value = SourceLine(searching = true)
            // Play opens the last link again while it is still good (Reuse Last Link), whatever the search finds.
            val early = settings.loadBeforePlay && SourceWarmUp.playsInNuvio(settings)
            val lastLink = if (settings.streamReuseLastLinkEnabled) streamLinkCache.getValid(
                contentKey = "${type.lowercase()}|$videoId", maxAgeMs = settings.streamReuseLastLinkCacheHours * 3_600_000L
            ) else null
            if (early && lastLink != null && lastLink.nzbUrl == null && lastLink.url.isNotBlank()) {
                EarlyVideo.load(context, lastLink.url, lastLink.headers, lastLink.filename, startOf(contentId, season, episode))
            }
            var found: List<AddonStreams> = emptyList()
            // Collecting starts the shared search; it keeps running after this page closes, so Play joins it.
            runCatching {
                val sources = streamRepository.getStreamsFromAllAddons(type = type, videoId = videoId, season = season, episode = episode)
                // Play may pick the provider's copy: then it is named here too, not a source Play won't use.
                (if (OnDemandStreams.autoPlayAllowed) OnDemandStreams.withOnDemand(context, sources, type, videoId, season, episode, title, year) else sources)
                    .collect { result ->
                        if (result !is NetworkResult.Success) return@collect
                        found = result.data
                    }
            }
            settle(found, settings, pickMode, season, episode, early && lastLink == null, DEAD_PICKS_SKIPPED) { startOf(contentId, season, episode) }
        }
    }

    /**
     * Picks from [found], shows the pick and gets it ready. A pick whose server says the video isn't there makes way
     * for the next best that works, however many are dead ([LinkSweep]): Play then takes that one too (see [SourceHealth]).
     */
    private suspend fun settle(
        found: List<AddonStreams>, settings: PlayerSettings, mode: StreamAutoPlayMode, season: Int?, episode: Int?,
        early: Boolean, skips: Int, startMs: suspend () -> Long
    ) {
        val pick = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = found.flatMap { it.streams },
            mode = mode,
            regexPattern = settings.streamAutoPlayRegex,
            source = settings.streamAutoPlaySource,
            installedAddonNames = found.map { it.addonName }.toSet(),
            selectedAddons = settings.streamAutoPlaySelectedAddons,
            selectedPlugins = settings.streamAutoPlaySelectedPlugins,
            qualityRules = settings.streamQualityRules,
            lowQualityGroups = settings.streamLowQualityGroups
        )
        _line.value = pick?.let { SourceLine(searching = false, text = describeSource(it, settings.streamQualityRules)) }
        // The provider's copy is only named: opening it early would take one of the few streams a login allows.
        if (pick?.addonName == OnDemandStreams.GROUP_NAME) return
        // Nothing else is left when even a resting one is picked.
        if (pick == null || SourceHealth.isResting(pick) || skips < 0) return
        suspend fun next() {
            Log.i(BEFORE_PLAY_TAG, "the pick from ${pick.addonName} isn't there")
            SourceHealth.rest(pick)
            _line.value = SourceLine(searching = true)
            val others = withContext(Dispatchers.Default) {
                LinkSweep.pickOrder(found.flatMap { it.streams }, settings.copy(streamAutoPlayMode = mode), found.map { it.addonName }.toSet())
            }
            LinkSweep.firstAlive(others) { SourceSpeedTest.isDead(context, it) }
            // The dead ones rest now, so the selection comes to the working one by itself.
            settle(found, settings, mode, season, episode, early, skips - 1, startMs)
        }
        when (val warmed = SourceWarmUp.warm(context, directDebridResolver, okHttpClient, pick, season, episode, early)) {
            SourceWarmUp.Result.Dead -> next()
            SourceWarmUp.Result.Done -> Unit
            is SourceWarmUp.Result.Ready -> {
                val url = warmed.stream.getStreamUrl() ?: return
                val hints = warmed.stream.behaviorHints
                val searching = job
                EarlyVideo.load(context, url, hints?.proxyHeaders?.request, hints?.filename, startMs()) {
                    // Another title or episode may have been opened since.
                    viewModelScope.launch { if (job === searching) next() }
                }
            }
        }
    }

    override fun onCleared() = EarlyVideo.drop()

    /** Where Play goes on from, as the player works it out. */
    private suspend fun startOf(contentId: String, season: Int?, episode: Int?): Long = runCatching {
        val saved = if (season != null && episode != null) watchProgressRepository.getEpisodeProgress(contentId, season, episode).first()
        else watchProgressRepository.getProgress(contentId).first()
        SourceWarmUp.startOf(saved)
    }.getOrDefault(0L)
}

/** "2160p · HDR10 · HEVC · 18.2 GB · Torrentio": from the same parsing Best quality ranks with. */
internal fun describeSource(stream: Stream, rules: DebridStreamPreferences?): String {
    val facts = rules?.let { runCatching { DirectDebridStreamFilter.factsFor(stream, it) }.getOrNull() }
    return buildList {
        facts?.resolution?.label?.takeIf { it != "Unknown" }?.let(::add)
        facts?.visualTags?.let { addAll(formatVisualTags(it)) }
        facts?.encode?.label?.takeIf { it != "Unknown" }?.let(::add)
        facts?.size?.takeIf { it > 0 }?.let { add("%.1f GB".format(it / 1_000_000_000.0)) }
        stream.addonName.takeIf { it.isNotBlank() }?.let(::add)
    }.joinToString(" · ")
}

private fun formatVisualTags(tags: List<DebridStreamVisualTag>): List<String> {
    val specificHdr = when {
        DebridStreamVisualTag.HDR10_PLUS in tags -> DebridStreamVisualTag.HDR10_PLUS.label
        DebridStreamVisualTag.HDR10 in tags -> DebridStreamVisualTag.HDR10.label
        DebridStreamVisualTag.HLG in tags -> DebridStreamVisualTag.HLG.label
        DebridStreamVisualTag.HDR in tags -> DebridStreamVisualTag.HDR.label
        else -> null
    }
    if (DebridStreamVisualTag.HDR_DV in tags) {
        return listOf(DebridStreamVisualTag.DV.label, specificHdr ?: DebridStreamVisualTag.HDR.label)
    }
    if (specificHdr != null) return listOf(specificHdr)
    val fallback = tags
        .firstOrNull {
            it != DebridStreamVisualTag.HDR_ONLY &&
                it != DebridStreamVisualTag.DV_ONLY &&
                it != DebridStreamVisualTag.UNKNOWN &&
                it != DebridStreamVisualTag.SDR
        }
        ?.let { if (it == DebridStreamVisualTag.DV) "Dolby Vision" else it.label }
    return listOfNotNull(fallback)
}

private const val BEFORE_PLAY_TAG = "SearchBeforePlay"

/** How often one title page looks for a working source anew; each look passes over any number of dead ones. */
private const val DEAD_PICKS_SKIPPED = 3
