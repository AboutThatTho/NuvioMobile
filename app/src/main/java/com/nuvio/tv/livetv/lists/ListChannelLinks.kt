package com.nuvio.tv.livetv.lists

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.nuvio.tv.R
import com.nuvio.tv.core.debrid.DebridMagnetBuilder
import com.nuvio.tv.core.debrid.DebridProviders
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.EarlyAutoPlay
import com.nuvio.tv.core.player.PlainWebLink
import com.nuvio.tv.core.player.SourceHealth
import com.nuvio.tv.core.player.SourceWarmUp
import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.core.player.StreamQualityRank
import com.nuvio.tv.data.local.AudioLanguageOption
import com.nuvio.tv.data.local.BadStreamLinks
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamDebridCacheState
import com.nuvio.tv.ui.screens.player.resolveDeviceAudioLanguages
import com.nuvio.tv.ui.screens.player.resolvePreferredAudioLanguages
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/** What a programme plays from: a link, or ([torrent]) a peer-to-peer stream the torrent engine plays. */
internal class ChannelLink(val url: String?, val headers: Map<String, String>, val source: Stream?, val torrent: Stream? = null)

/**
 * Finds what a list channel's programme plays from, and keeps what it found for a while: the channel starts on the first
 * good link instead of waiting for the slowest add-on, has the others at hand when that one fails, gets the next
 * programme's link ready before it starts, and doesn't search again when the viewer flips back.
 */
internal class ListChannelLinks(
    private val scope: CoroutineScope,
    private val app: () -> Context?,
    private val deps: () -> ListChannelsEntryPoint,
    private val store: () -> ListChannelStore?,
    private val tell: (Int, String) -> Unit,
) {
    private class Found(val slot: ListSlot) {
        val since = SystemClock.elapsedRealtime()
        val streams = MutableStateFlow<List<Stream>>(emptyList())
        val searched = MutableStateFlow(false)
        val lock = Mutex()
        /** Sources that failed or couldn't be made ready. */
        val tried: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val uncached: MutableSet<Stream> = ConcurrentHashMap.newKeySet()
        @Volatile var link: ChannelLink? = null
        var search: Job? = null
    }

    private val found = ConcurrentHashMap<String, Found>()
    /** Torrents Torbox was asked to fetch, by programme: the source and Torbox's number for it. */
    private val fetching = ConcurrentHashMap<String, Pair<Stream, Int>>()

    private fun keyOf(slot: ListSlot) = "${slot.itemType}|${slot.videoId}"

    fun clear() {
        found.values.forEach { it.search?.cancel() }
        found.clear()
        fetching.clear()
    }

    /** The programme's link when it is already known. */
    fun known(slot: ListSlot): ChannelLink? = found[keyOf(slot)]?.takeIf(::fresh)?.link

    /** What to play for [slot], or null when nothing is ready. What Torbox can fetch for it is asked for then ([isComing]). */
    suspend fun find(slot: ListSlot): ChannelLink? {
        val entry = entry(slot)
        try {
            return entry.lock.withLock {
                entry.link ?: pick(entry).also { if (it == null) found.remove(keyOf(slot), entry) else entry.link = it }
            }
        } catch (left: CancellationException) {
            // Moved on to another channel before anything was found: its search stops too.
            if (entry.link == null) {
                entry.search?.cancel()
                found.remove(keyOf(slot), entry)
            }
            throw left
        }
    }

    /** The link of a programme that starts soon, opened once so that dead ones are left out before it is needed. */
    suspend fun getReady(slot: ListSlot) {
        repeat(MAX_TRIES) {
            val link = find(slot) ?: return
            val source = link.source ?: return
            val d = deps()
            val answer = SourceWarmUp.warm(app() ?: return, d.directDebridResolver(), d.okHttpClient(), source, slot.season, slot.episode, early = false)
            if (answer != SourceWarmUp.Result.Dead) return
            failed(slot, dead = true)
        }
    }

    /** Nothing can play [slot] yet and Torbox has it: it is asked to start. */
    suspend fun fetchAhead(slot: ListSlot) {
        val streams = all(slot)
        if (streams.isEmpty()) return
        val instant = streams.any { isDirectLink(it) || it.isDirectDebrid() || it.debridCacheStatus?.state == StreamDebridCacheState.CACHED }
        if (!instant) startFetching(slot, streams, emptyList())
    }

    fun isComing(slot: ListSlot): Boolean = fetching.containsKey(keyOf(slot))

    /** Waits a while for what Torbox is fetching for [slot]. Only when nothing else on the channel can play. */
    suspend fun awaitFetched(slot: ListSlot): ChannelLink? {
        val (source, torrentId) = fetching[keyOf(slot)] ?: return null
        val authorization = "Bearer " + deps().debridSettings().settings.first().torboxApiKey.trim()
        tell(R.string.live_tv_list_torbox_wait, slot.title)
        val ready = withTimeoutOrNull(FETCH_WAIT_MS) {
            while (true) {
                val info = try {
                    deps().torboxApi().getTorrent(authorization, torrentId, true).body()?.data
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    null
                }
                if (info?.downloadFinished == true || info?.downloadPresent == true) break
                delay(FETCH_POLL_MS)
            }
            true
        } ?: return null
        if (!ready) return null
        val playable = deps().directDebridResolver().resolveToPlayableStream(source, slot.season, slot.episode)
        val link = (playable as? DirectDebridPlayableResult.Success)?.stream?.toLink(source) ?: return null
        fetching.remove(keyOf(slot))
        entry(slot).link = link
        return link
    }

    /** The next source for [slot] after the one playing failed, or null when none is left. [dead]: the server says it isn't there. */
    suspend fun next(slot: ListSlot, dead: Boolean): ChannelLink? {
        failed(slot, dead)
        val entry = found[keyOf(slot)] ?: return null
        return entry.lock.withLock { prepared(entry, allowHeavy = false) ?: afterSearch(entry) ?: prepared(entry, allowHeavy = true) }
            ?.also { entry.link = it }
    }

    private fun failed(slot: ListSlot, dead: Boolean) {
        val entry = found[keyOf(slot)] ?: return
        entry.link?.source?.let {
            entry.tried += BadStreamLinks.identityKeys(it)
            if (dead) SourceHealth.rest(it)
        }
        entry.link = null
    }

    /** Searches again next time, and gives every source another chance. */
    fun forget(slot: ListSlot) {
        found.remove(keyOf(slot))?.search?.cancel()
    }

    /** The viewer chose another source for [slot]: it is the one to come back to. */
    fun chosen(slot: ListSlot, url: String, headers: Map<String, String>) {
        val entry = entry(slot)
        if (entry.link?.url != url) entry.link = ChannelLink(url, headers, entry.streams.value.firstOrNull { it.getStreamUrl() == url })
    }

    /** [slot] plays: the show's next episode comes from the same release if it can. */
    fun started(slot: ListSlot) {
        if (slot.episode == null) return
        val group = found[keyOf(slot)]?.link?.source?.behaviorHints?.bingeGroup?.takeIf { it.isNotBlank() } ?: return
        store()?.saveRelease(slot.itemId, group)
    }

    /** Every source for [slot], once all add-ons answered. */
    suspend fun all(slot: ListSlot): List<Stream> {
        val entry = entry(slot)
        entry.searched.first { it }
        return entry.streams.value.also { if (it.isEmpty()) found.remove(keyOf(slot), entry) }
    }

    private fun fresh(entry: Found) = SystemClock.elapsedRealtime() - entry.since < KEEP_MS

    private fun entry(slot: ListSlot): Found {
        found.values.filterNot(::fresh).forEach { found.remove(keyOf(it.slot), it) }
        if (found.size >= KEEP_COUNT) found.values.minByOrNull { it.since }?.let { found.remove(keyOf(it.slot), it) }
        return found.computeIfAbsent(keyOf(slot)) {
            Found(slot).also { entry -> entry.search = scope.launch { search(entry) } }
        }
    }

    private suspend fun search(entry: Found) {
        val slot = entry.slot
        try {
            withTimeoutOrNull(SEARCH_MS) {
                deps().streamRepository().getStreamsFromAllAddons(slot.itemType, slot.videoId, slot.season, slot.episode).collect { result ->
                    if (result is NetworkResult.Success) {
                        entry.streams.value = result.data.flatMap { it.streams }
                            .filter { it.serverTarget == null && it.youTubeIdToResolve() == null && !it.isExternal() }
                    }
                }
            }
        } finally {
            entry.searched.value = true
        }
    }

    /**
     * In order: plain links and what the viewer's debrid service has; a heavy one of those; and a peer-to-peer torrent, if
     * the viewer turned that on. With none, Torbox is asked to fetch one, if they allow it.
     */
    private suspend fun pick(entry: Found): ChannelLink? {
        awaitGood(entry)
        prepared(entry, allowHeavy = false)?.let { return it }
        afterSearch(entry)?.let { return it }
        // Only now, with nothing light to play, a heavy one (it may still stall on a small box).
        prepared(entry, allowHeavy = true)?.let { return it }
        startFetching(entry.slot, entry.streams.value, entry.uncached)
        return peerToPeer(entry.streams.value)
    }

    /** Add-ons that were still searching may have something the first ones didn't. */
    private suspend fun afterSearch(entry: Found): ChannelLink? {
        if (entry.searched.value) return null
        entry.searched.first { it }
        return prepared(entry, allowHeavy = false)
    }

    /** Waits until a good link is there; for the slowest add-on only when nothing good comes before it. */
    private suspend fun awaitGood(entry: Found) {
        val settings = deps().playerSettings().playerSettings.first()
        val installed = installedNames()
        val wanted = wantedLanguages(settings)
        val release = releaseOf(entry.slot)
        var waited = 0L
        var looked: List<Stream>? = null
        while (!entry.searched.value) {
            delay(LOOK_EVERY_MS)
            val streams = entry.streams.value
            if (streams.isEmpty()) continue
            waited += LOOK_EVERY_MS
            val patient = waited < PATIENCE_MS
            if (waited < EarlyAutoPlay.HEAD_START_MS || (streams === looked && patient)) continue
            looked = streams
            val ready = streams.filter { isReady(it) && !isHeavy(it) && !SourceHealth.isResting(it) }
            if (ready.isEmpty()) continue
            if (!patient) return
            val places = ListChannelAudio.places(streams, entry.slot.title, wanted)
            val best = streams.indices.filter { places[it] == ListChannelAudio.BEST }.map(streams::get).filter { it in ready }
            val pick = choose(best, settings, installed, release) ?: continue
            if (release == null || pick.behaviorHints?.bingeGroup == release) return
        }
    }

    private suspend fun prepared(entry: Found, allowHeavy: Boolean): ChannelLink? {
        val slot = entry.slot
        val resolver = deps().directDebridResolver()
        val candidates = entry.streams.value.filter { stream ->
            stream.debridCacheStatus?.state != StreamDebridCacheState.NOT_CACHED && !EarlyAutoPlay.saysNotReady(stream) &&
                (allowHeavy || !isHeavy(stream)) && BadStreamLinks.identityKeys(stream).none { it in entry.tried } &&
                (isDirectLink(stream) || resolver.shouldResolveToPlayableStream(stream))
        }
        if (candidates.isEmpty()) return null
        for (stream in inOrder(slot, SourceHealth.rested(candidates)).take(MAX_TRIES)) {
            val playable = try {
                resolver.resolveToPlayableStream(stream, slot.season, slot.episode)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Log.w(TAG, "Could not prepare a stream for ${slot.title}", error)
                null
            }
            (playable as? DirectDebridPlayableResult.Success)?.stream?.toLink(stream)?.let { return it }
            entry.tried += BadStreamLinks.identityKeys(stream)
            if (playable is DirectDebridPlayableResult.NotCached) entry.uncached += stream
        }
        return null
    }

    /**
     * The viewer's language first; in it, the release the show played from last, or what auto-play would take. Then the
     * others, those known to be ready first, since a miss costs a round trip.
     */
    private suspend fun inOrder(slot: ListSlot, streams: List<Stream>): List<Stream> {
        val settings = deps().playerSettings().playerSettings.first()
        val places = ListChannelAudio.places(streams, slot.title, wantedLanguages(settings))
        val placeOf = java.util.IdentityHashMap<Stream, Int>().apply { streams.forEachIndexed { i, stream -> put(stream, places[i]) } }
        val best = places.min()
        val first = choose(streams.filter { placeOf[it] == best }, settings, installedNames(), releaseOf(slot))
        val ranked = if (settings.streamAutoPlayMode == StreamAutoPlayMode.QUALITY_RANK) {
            StreamQualityRank.rank(streams, settings.streamQualityRules, settings.streamLowQualityGroups)
        } else {
            streams.sortedByDescending(::downloadScore)
        }
        val rest = ranked.filter { it !== first }.sortedWith(compareBy({ placeOf[it] ?: ListChannelAudio.OTHER }, { if (isReady(it)) 0 else 1 }))
        return listOfNotNull(first) + rest
    }

    private fun choose(streams: List<Stream>, settings: PlayerSettings, installed: Set<String>, release: String?): Stream? =
        StreamAutoPlaySelector.selectAutoPlayStream(
            streams = streams,
            // A channel cannot ask which stream to play: manual picking falls back to the first one.
            mode = settings.streamAutoPlayMode.takeIf { it != StreamAutoPlayMode.MANUAL } ?: StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = settings.streamAutoPlayRegex,
            source = settings.streamAutoPlaySource,
            installedAddonNames = installed,
            selectedAddons = settings.streamAutoPlaySelectedAddons,
            selectedPlugins = settings.streamAutoPlaySelectedPlugins,
            preferredBingeGroup = release,
            preferBingeGroupInSelection = release != null,
            qualityRules = settings.streamQualityRules,
            lowQualityGroups = settings.streamLowQualityGroups,
        )

    private suspend fun installedNames() = deps().addonRepository().getInstalledAddons().first().map { it.displayName }.toSet()

    private fun releaseOf(slot: ListSlot): String? = if (slot.episode == null) null else store()?.release(slot.itemId)

    /** Preferred Audio Language. "Original" has no preference here: what a title's own language is isn't known. */
    private fun wantedLanguages(settings: PlayerSettings): List<String> =
        if (settings.preferredAudioLanguage == AudioLanguageOption.ORIGINAL) emptyList()
        else resolvePreferredAudioLanguages(settings.preferredAudioLanguage, settings.secondaryPreferredAudioLanguage, resolveDeviceAudioLanguages())

    /** Asks Torbox to fetch the best torrent it doesn't have yet. Nothing when it isn't their service or they turned this off. */
    private suspend fun startFetching(slot: ListSlot, streams: List<Stream>, uncached: Collection<Stream>) {
        if (isComing(slot) || !ListChannelSettings.torboxDownloads(app() ?: return)) return
        val d = deps()
        val settings = d.debridSettings().settings.first()
        val key = settings.torboxApiKey.trim()
        if (settings.activeResolverProviderId != DebridProviders.TORBOX_ID || key.isEmpty()) return
        val best = (uncached + streams.filter { it.debridCacheStatus?.state == StreamDebridCacheState.NOT_CACHED })
            .filter { it.getStreamUrl() == null && DebridMagnetBuilder.fromStream(it) != null }
            .maxByOrNull(::downloadScore) ?: return
        val magnet = DebridMagnetBuilder.fromStream(best) ?: return
        try {
            val created = d.torboxApi().createTorrent("Bearer $key", magnet.textPart(), "false".textPart(), "false".textPart())
            created.body()?.takeIf { created.isSuccessful && it.success != false }?.data?.resolvedTorrentId()?.let { fetching[keyOf(slot)] = best to it }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Log.w(TAG, "Torbox would not take ${slot.title}", error)
        }
    }

    /** A torrent the player downloads itself, when the viewer allowed peer-to-peer. */
    private suspend fun peerToPeer(streams: List<Stream>): ChannelLink? {
        if (!deps().torrentSettings().settings.first().p2pEnabled) return null
        return streams.filter { it.getStreamUrl() == null && it.isTorrent() && it.getEffectiveInfoHash() != null }
            .maxByOrNull(::downloadScore)
            ?.let { ChannelLink(null, emptyMap(), it, torrent = it) }
    }

    private fun Stream.toLink(source: Stream): ChannelLink? =
        getStreamUrl()?.let { ChannelLink(it, behaviorHints?.proxyHeaders?.request.orEmpty(), source) }

    private fun isReady(stream: Stream): Boolean =
        EarlyAutoPlay.isReady(stream) || (PlainWebLink.isOne(stream) && !EarlyAutoPlay.saysNotReady(stream))

    private fun isDirectLink(stream: Stream): Boolean {
        val url = stream.getStreamUrl() ?: return false
        return (url.startsWith("http://", true) || url.startsWith("https://", true)) && !stream.isTorrent()
    }

    private fun String.textPart(): RequestBody = toRequestBody("text/plain".toMediaType())

    internal companion object {
        private const val TAG = "ListChannels"
        private const val SEARCH_MS = 25_000L
        private const val LOOK_EVERY_MS = 200L
        /** How long a ready link waits for a better one: the same release, or one in the viewer's language. */
        private const val PATIENCE_MS = 5_000L
        private const val MAX_TRIES = 5
        private const val KEEP_MS = 2 * 60 * 60_000L
        private const val KEEP_COUNT = 12
        /** How long tuning in waits for Torbox when nothing else can play. */
        private const val FETCH_WAIT_MS = 60_000L
        private const val FETCH_POLL_MS = 3_000L
        private const val MAX_LIGHT_BYTES = 10_000_000_000L
        private val HEAVY_MARKERS = Regex("""4320|2160|8k|\b4k\b|uhd|remux|dolby.?vision|\bdv\b|hdr10|\bhdr\b""")
        private val SIZE_GB = Regex("""(\d+(?:[.,]\d+)?)\s?gb""")

        private fun textOf(stream: Stream) =
            listOfNotNull(stream.name, stream.title, stream.description, stream.behaviorHints?.filename).joinToString(" ").lowercase()

        /**
         * 4K/8K, remuxes, Dolby Vision and files over 10 GB: too much for many TV boxes' decoders and memory, and a channel
         * joins a title part-way and must start fast. They are used only when nothing lighter exists.
         */
        fun isHeavy(stream: Stream): Boolean {
            val text = textOf(stream)
            if (HEAVY_MARKERS.containsMatchIn(text)) return true
            if ((stream.behaviorHints?.videoSize ?: 0L) > MAX_LIGHT_BYTES) return true
            val gb = SIZE_GB.findAll(text).mapNotNull { it.groupValues[1].replace(',', '.').toDoubleOrNull() }.maxOrNull() ?: 0.0
            return gb * 1_000_000_000.0 > MAX_LIGHT_BYTES
        }

        /** Smaller downloads first: 1080p, then 720p; 4K and remuxes take long to fetch. */
        private fun downloadScore(stream: Stream): Int {
            val text = textOf(stream)
            return when {
                isHeavy(stream) -> 0
                "1080" in text -> 4
                "720" in text -> 3
                else -> 2
            }
        }
    }
}
