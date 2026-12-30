package com.nuvio.tv.youtube

import android.util.Log
import com.nuvio.tv.R
import androidx.lifecycle.viewModelScope
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.nuvio.tv.youtube.YouTubeViewModel.Companion.LOOKUP_BUDGET_MS
import com.nuvio.tv.youtube.YouTubeViewModel.Companion.LOOKUP_TIMEOUT_MS
import com.nuvio.tv.youtube.YouTubeViewModel.Companion.MAX_CACHED
import com.nuvio.tv.youtube.YouTubeViewModel.Companion.MAX_CLIENT_SWITCHES
import com.nuvio.tv.youtube.YouTubeViewModel.Companion.TAG
import com.nuvio.tv.youtube.YouTubeViewModel.Companion.WATCHED_PERCENT

internal fun YouTubeViewModel.toItems(g: MediaGroup, forceShorts: Boolean = false): List<YtItem> = itemsOf(g.mediaItems.orEmpty(), forceShorts)
/** Cards for [items]; with [forceShorts] each is a Short, also where YouTube's answer doesn't mark it as one. */
internal fun YouTubeViewModel.itemsOf(items: List<MediaItem>, forceShorts: Boolean = false): List<YtItem> = items
    .filter { allowed(it, forceShorts) }
    .mapNotNull { i -> toItem(i)?.let { if (forceShorts && it.kind == YtKind.VIDEO) it.copy(isShorts = true) else it } }
    // The engine can list a playlist twice (for example, once from the account and once from a
    // local group); keep the first card for each id.
    .distinctBy { it.uniqueKey() }
/** Whether your filters in Settings let [i] through. Channels and playlists always do. */
internal fun YouTubeViewModel.allowed(i: MediaItem, askedForShorts: Boolean = false): Boolean {
    // Marked "Not interested" on this TV (YouTubeNotInterested.kt): off whatever the filters say.
    i.videoId?.let { if (YouTubeNotInterested.contains(context, it)) return false }
    if (!filtersOn) return true
    if (i.type == MediaItem.TYPE_CHANNEL || i.type == MediaItem.TYPE_PLAYLIST) return true
    if (i.isShorts && !askedForShorts && YouTubeSettings.hideShorts(context)) return false
    // The Sports shelves come with Shorts in them; they aren't sports fixtures.
    if (i.isShorts && !askedForShorts && _state.value.tab == YtTab.SPORTS) return false
    if (i.isUpcoming && YouTubeSettings.hideUpcoming(context)) return false
    if (hiddenWords.isNotEmpty()) {
        val text = "${i.title.orEmpty()} ${i.author.orEmpty()}".lowercase()
        if (hiddenWords.any { it in text }) return false
    }
    if (channelBlockOn && i.channelId != null && i.channelId in hiddenChannelIds) return false
    if (YouTubeSettings.hideWatched(context)) {
        val watched = maxOf(i.percentWatched, YouTubeProgress.localPercent(context, i.videoId))
        if (watched >= WATCHED_PERCENT) return false
    }
    return true
}
internal fun YouTubeViewModel.toItem(i: MediaItem): YtItem? {
    val kind = when {
        i.type == MediaItem.TYPE_CHANNEL -> YtKind.CHANNEL
        i.type == MediaItem.TYPE_PLAYLIST -> YtKind.PLAYLIST
        // A subscribed channel in the Channels list: no video, opened through its reload key.
        i.videoId == null && i.reloadPageKey != null -> YtKind.CHANNEL
        else -> YtKind.VIDEO
    }
    if (kind == YtKind.VIDEO && i.videoId == null) return null
    // Auto-generated mixes ("RD…" ids) can't be loaded by the engine, so they aren't shown at all.
    if (kind == YtKind.PLAYLIST && i.playlistId?.startsWith("RD") == true) return null
    val base = YtItem(
        kind = kind,
        videoId = i.videoId,
        title = i.title.orEmpty(),
        author = i.author,
        meta = i.secondTitle?.toString()?.takeIf { it.isNotBlank() && it != i.author },
        postTime = i.productionDate?.takeIf { it.isNotBlank() && it != i.title },
        thumbnail = i.cardImageUrl,
        badge = i.badgeText,
        isLive = i.isLive,
        isShorts = i.isShorts,
        channelId = i.channelId,
        percentWatched = i.percentWatched.coerceIn(0, 100),
        source = i
    )
    return deArrowCached(base)
}

// ---- playback ----
/** Every lookup of a video's streams goes through it. */
internal val LOOKUPS = LookupLine()

/**
 * Looks up the stream details for [videoId]; slow (several requests), so call off the main thread. [turn] says whether the
 * viewer waits for it, and when it is no longer needed (the card it was warming lost focus).
 * [plain] is for a player that can't play SABR ([NuTubeSabr]).
 */
internal fun YouTubeViewModel.resolveBlocking(
    videoId: String,
    title: String,
    thumbnail: String?,
    plain: Boolean = false,
    turn: LookupTurn = LookupTurn(wanted = true)
): YtPlayable = LOOKUPS.take(turn) {
    val tvSound = YouTubeSettings.audioPreference(context) != YouTubeSettings.AUDIO_AUTO
    val withoutTv = startsWithoutTv(plain, tvSound, service.isWarmedUp())
    resolveLocked(videoId, title, thumbnail, plain || withoutTv || NuTubeSabr.isOff(), turn)
        .copy(stopgap = withoutTv).also { if (withoutTv) warmUpLater() }
}

/**
 * Whether a lookup that could ask the TV client asks for plain streams instead, as it isn't [warmedUp]: VISIONOS answers those without
 * a token, so the first video doesn't wait for one. Not when 5.1 or Dolby sound is preferred ([tvSound]): only the TV clients have it.
 */
internal fun startsWithoutTv(plain: Boolean, tvSound: Boolean, warmedUp: Boolean): Boolean = !plain && !tvSound && !warmedUp

/** Gets the TV client ready for the next video, once this one has had time to start: BotGuard, which makes the token, needs the main thread. */
private fun YouTubeViewModel.warmUpLater() {
    if (tvWarmUp?.isActive == true) return
    tvWarmUp = viewModelScope.launch(Dispatchers.IO) {
        delay(WARM_UP_AFTER_MS)
        runCatching { service.warmUpCacheIfNeeded() }
        // When the token can't be made, lookups don't start this over at once.
        delay(WARM_UP_AGAIN_MS)
    }
}
private const val WARM_UP_AFTER_MS = 10_000L
private const val WARM_UP_AGAIN_MS = 5 * 60_000L

/** The qualities [target] can be downloaded in, best first. */
internal suspend fun YouTubeViewModel.downloadChoices(target: YtDownloadTarget): List<YtDownloadChoice> = downloadChoices(target.videoId)

internal suspend fun YouTubeViewModel.downloadChoices(videoId: String): List<YtDownloadChoice> =
    kotlinx.coroutines.withContext(Dispatchers.IO) {
        val turn = LookupTurn(wanted = true)
        val info = LOOKUPS.take(turn) { formatInfo(videoId, plain = true, turn) }
        if (info.isLive) error(text(R.string.nutube_dl_err_live))
        youTubeDownloadChoices(info.adaptiveFormats.orEmpty(), info.clientInfo?.userAgent.orEmpty(), videoId, info.clientInfo?.clientName.orEmpty())
            .ifEmpty { error(text(R.string.nutube_dl_err_none)) }
    }

/** The first answer with streams this app can play, asking as each of the engine's clients in turn. */
private fun YouTubeViewModel.formatInfo(videoId: String, plain: Boolean, turn: LookupTurn): MediaItemFormatInfo {
    val preferTvSurroundClient = YouTubeSettings.audioPreference(context) != YouTubeSettings.AUDIO_AUTO
    // As SmartTube: the client that worked last, at first TV, whose SABR streams the main player plays. A player that needs
    // plain streams starts with VISIONOS, which returns plain DASH quickly but not YouTube's TV 5.1 Dolby formats (E-AC-3 /
    // AC-3 / AAC 5.1); when the user explicitly prefers 5.1 or Dolby audio, the TV clients go first, then VISIONOS.
    service.beginLookup(plain, preferTvSurroundClient)
    val startedAt = android.os.SystemClock.elapsedRealtime()
    val deadline = startedAt + LOOKUP_BUDGET_MS
    fun since() = android.os.SystemClock.elapsedRealtime() - startedAt
    fun remainingMs() = (deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
    // The engine's blocking call has no timeout of its own. A stuck client used to leave the
    // spinner up for minutes; give each lookup a limit and keep the whole switch loop bounded.
    fun nextInfo(): MediaItemFormatInfo {
        LOOKUPS.check(turn)
        val remaining = remainingMs()
        if (remaining <= 0L) error(text(R.string.nutube_lookup_timeout))
        try {
            return service.mediaItemService.getFormatInfoObserve(videoId)
                .firstUnlessStopped(LOOKUPS, turn, minOf(LOOKUP_TIMEOUT_MS, remaining))
        } catch (e: Throwable) {
            // Left running, it would hold up the next lookup inside the engine
            service.stopLookup(videoId)
            throw e
        }
    }
    var info = try {
        nextInfo()
    } catch (e: Throwable) {
        if (!e.isLookupTimeout()) throw e
        Log.w(TAG, "first lookup $videoId timed out after ${since()}ms; switching client", e)
        if (remainingMs() <= 0L) error(text(R.string.nutube_lookup_timeout))
        service.switchNextClientNow()
        try {
            nextInfo()
        } catch (e2: Throwable) {
            if (e2.isLookupTimeout()) {
                Log.w(TAG, "lookup $videoId still timed out after ${since()}ms", e2)
                error(text(R.string.nutube_lookup_timeout))
            }
            throw e2
        }
    }
    Log.i(TAG, "first lookup $videoId client=${info.clientInfo?.clientName} at ${since()}ms")
    // Step through the engine's other clients until one returns streams this player can play.
    var attempts = 0
    val maxSwitches = if (preferTvSurroundClient) 3 else MAX_CLIENT_SWITCHES
    while (!playable(info, plain) && attempts++ < maxSwitches) {
        Log.i(TAG, "client ${info.clientInfo?.clientName} gave no streams to play " +
            "(sabr=${info.containsSabrFormats()} unplayable=${info.isUnplayable}); switching")
        service.switchNextClientNow()
        info = try {
            nextInfo()
        } catch (e: Throwable) {
            if (e.isLookupTimeout()) {
                Log.w(TAG, "lookup $videoId timed out after ${since()}ms", e)
                error(text(R.string.nutube_lookup_timeout))
            }
            throw e
        }
        Log.i(TAG, "lookup with client=${info.clientInfo?.clientName} at ${since()}ms")
    }
    // If TV surround clients couldn't deliver a playable stream, fall back to the default VISIONOS client.
    if (preferTvSurroundClient && !playable(info, plain) && remainingMs() > 0L) {
        Log.i(TAG, "TV surround clients gave no streams to play for $videoId; falling back to default client")
        service.beginLookup(true, false)
        info = try {
            nextInfo()
        } catch (e: Throwable) {
            if (e.isLookupTimeout()) {
                Log.w(TAG, "fallback lookup $videoId timed out after ${since()}ms", e)
                error(text(R.string.nutube_lookup_timeout))
            }
            throw e
        }
    }
    if (info.isUnplayable) error(friendlyReason(info.playabilityReason))
    return info
}

private fun YouTubeViewModel.resolveLocked(
    videoId: String,
    title: String,
    thumbnail: String?,
    plain: Boolean,
    turn: LookupTurn
): YtPlayable {
    val startedAt = android.os.SystemClock.elapsedRealtime()
    fun since() = android.os.SystemClock.elapsedRealtime() - startedAt
    val info = formatInfo(videoId, plain, turn)
    if (!info.isLive) runCatching { info.createStoryboard() }.getOrNull()?.let { YouTubeStoryboards.put(videoId, it) }
    Log.i(TAG, "formats video=$videoId dash=${info.containsDashFormats()} " +
        "sabr=${info.containsSabrFormats()} hls=${info.containsHlsUrl()} " +
        "adaptive=${info.adaptiveFormats?.size} urlFormats=${info.urlFormats?.size ?: 0} " +
        "hdr=${NuTubeSabr.hdrFormats(info)} live=${info.isLive} client=${info.clientInfo?.clientName}")
    Log.i(TAG, "live sources video=$videoId hls=${info.hlsManifestUrl != null} " +
        "dashManifest=${!info.dashManifestUrl.isNullOrBlank()} urlFormats=${info.urlFormats?.size ?: 0}")
    // YouTube VODs play through ExoPlayer, which can use the generated DASH manifest for
    // quality switching and seeking, or YouTube's SABR stream. Live streams use HLS.
    val url = if (info.isLive) {
        info.hlsManifestUrl
            ?: dashUrl(videoId, info)
            ?: info.dashManifestUrl
            ?: info.urlFormats?.firstOrNull()?.url
    } else {
        dashUrl(videoId, info).takeIf { plain || plainPlayable(info) }
            ?: sabrUrl(videoId, info).takeIf { !plain }
            ?: dashUrl(videoId, info)
            ?: info.hlsManifestUrl
            ?: info.dashManifestUrl
            ?: info.urlFormats?.firstOrNull()?.url
    } ?: error(text(R.string.nutube_no_stream))
    Log.i(TAG, "ready $videoId after ${since()}ms")
    NuTubeStreamRefresh.noteClient(videoId, info.clientInfo?.clientName)
    // Stream URLs are tied to the client that asked for them, so the player has to present
    // the same user-agent.
    val headers = info.clientInfo?.userAgent?.takeIf { it.isNotBlank() }
        ?.let { mapOf("User-Agent" to it) }.orEmpty()
    return YtPlayable(
        url,
        title,
        thumbnail,
        videoId,
        headers,
        isLive = info.isLive
    )
}
/** What a lookup of [id] is kept under: a player that can't play SABR has links of its own. */
internal fun lookupKey(id: String, plain: Boolean): String = if (plain) "$id/plain" else id
internal fun YtItem.lookupKey(id: String): String = lookupKey(id, plain = needsPlainStreams)
/** A live stream plays by HLS or DASH, and the Shorts player keeps plain streams. */
private val YtItem.needsPlainStreams: Boolean get() = isLive || isShorts
/** A lookup that was started, and its place in the line. */
internal class StreamLookup(val turn: LookupTurn, val result: Deferred<Result<YtPlayable>>)
/** One lookup per video at a time: hovering a card and then pressing OK share the same request. [wanted]: the viewer waits for it. */
internal fun YouTubeViewModel.lookup(video: YtItem, wanted: Boolean = false): Deferred<Result<YtPlayable>> {
    val id = video.videoId ?: return CompletableDeferred(Result.failure(IllegalStateException("Not a video")))
    return lookupById(id, video.title, video.thumbnail, video.needsPlainStreams, wanted)
}
/** Whether nothing needs looking up ahead for [key]. A stopgap is looked up again once the TV client is ready; pressed before that, it plays. */
internal fun YouTubeViewModel.hasLinks(key: String): Boolean = resolved[key]?.let { isGoodAhead(it) { service.isWarmedUp() } } == true
internal fun isGoodAhead(found: YtPlayable, warmedUp: () -> Boolean): Boolean = found.isFresh && !(found.stopgap && warmedUp())
internal fun YouTubeViewModel.lookupById(id: String, title: String, thumbnail: String?, plain: Boolean = false, wanted: Boolean = false): Deferred<Result<YtPlayable>> {
    val prefVersion = YouTubeSettings.audioPreferenceVersion
    if (resolvedAudioPrefVersion != prefVersion) {
        resolved.clear()
        resolvedAudioPrefVersion = prefVersion
    }
    val key = lookupKey(id, plain)
    resolved[key]?.takeIf { if (wanted) it.isFresh else hasLinks(key) }?.let { return CompletableDeferred(Result.success(it)) }
    // A cancelled one still ending isn't shared: whoever asks now would get its cancellation
    val lookup = checkNotNull(inflight.compute(key) { _, running ->
        running?.takeUnless { it.result.isCancelled } ?: newLookup(key, id, title, thumbnail, plain)
    })
    if (wanted) LOOKUPS.want(lookup.turn)
    lookup.result.start()
    return lookup.result
}
private fun YouTubeViewModel.newLookup(key: String, id: String, title: String, thumbnail: String?, plain: Boolean): StreamLookup {
    lateinit var lookup: StreamLookup
    val turn = LookupTurn { lookup.result.isCancelled }
    val result = viewModelScope.async(Dispatchers.IO, CoroutineStart.LAZY) {
        runCatching { resolveBlocking(id, title, thumbnail, plain, turn) }.also { r ->
            r.getOrNull()?.let {
                if (resolved.size >= MAX_CACHED) resolved.clear()
                resolved[key] = it
            }
            inflight.remove(key, lookup)
        }
    }
    lookup = StreamLookup(turn, result)
    return lookup
}
