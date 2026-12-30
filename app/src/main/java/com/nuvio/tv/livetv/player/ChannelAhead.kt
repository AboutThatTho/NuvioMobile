package com.nuvio.tv.livetv.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.ui.screens.settings.MemoryBudget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "Fast channel changes": while you flip through channels, the next ones are already coming in, unseen, for half a
 * minute. Only on streams the plan has free, and never beside a recording: that gets the connection first.
 */
@UnstableApi
internal object ChannelAhead {
    /** The streams a channel's account has free now, with [playing] counted. [account] tells accounts apart. */
    data class Room(val account: Any, val free: Int)

    /** How many channels to keep ready (the setting): 0 is off. */
    @Volatile var howMany = 0
    /** Asks a channel's provider for its [Room]; null when it doesn't say (then nothing is opened). */
    @Volatile var room: suspend (channel: LiveChannel, playing: LiveChannel) -> Room? = { _, _ -> null }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val streams = LinkedHashMap<String, AheadStream>()
    private var closing: Job? = null
    private var job: Job? = null
    private var recordings = 0

    /**
     * [current] was just picked by going up or down. [step] gives the channel that many further the same way
     * (-1: back again).
     */
    fun flipped(player: LiveTvPlaybackController, current: LiveChannel, step: (Int) -> LiveChannel?) {
        synchronized(this) { job?.cancel(); job = null }
        if (howMany == 0 || player.rewindAlways || metered(player.context)) { letGo(); return }
        val started = player.scope.launch {
            withTimeoutOrNull(START_MS) { player.state.first { it.channelKey == current.key && it.isPlaying } } ?: return@launch
            // The provider needs a moment to notice that the last channel closed.
            delay(SETTLED_MS)
            player.directRelease?.join()
            synchronized(this@ChannelAhead) { closing }?.join()
            if (player.aheadLink(current) == null) return@launch
            val wanted = listOf(1, -1).mapNotNull(step).distinctBy { it.key }.filter { it.key != current.key }.take(howMany)
            choose(wanted, { player.aheadLink(it) != null }) { channel ->
                // Now and then an answer gets lost: asked once more.
                (room(channel, current) ?: run { delay(ASK_AGAIN_MS); room(channel, current) }).also { log("free streams: ${it?.free ?: "not known"}") }
            }.forEach { channel ->
                if (player.state.value.channelKey != current.key) return@launch
                val (url, mime) = player.aheadLink(channel) ?: return@forEach
                open(url, player.aheadHttp(channel, url, mime))
            }
            // Let go when it's been long enough, or when the channel being watched needs the internet for itself.
            val left = withTimeoutOrNull(KEEP_MS) { player.state.first { it.channelKey != current.key || it.isBuffering } }
            if (left == null || left.channelKey == current.key) letGo()
        }
        synchronized(this) { job = started }
    }

    /** Which of [wanted] fit in what their accounts have free, the first ones first. */
    internal suspend fun choose(wanted: List<LiveChannel>, playable: (LiveChannel) -> Boolean, room: suspend (LiveChannel) -> Room?): List<LiveChannel> {
        val used = HashMap<Any, Int>()
        return wanted.filter { channel ->
            if (!playable(channel)) return@filter false
            val has = room(channel) ?: return@filter false
            val taken = used[has.account] ?: 0
            (taken < has.free).also { if (it) used[has.account] = taken + 1 }
        }
    }

    @Synchronized internal fun open(url: String, http: HttpDataSource.Factory?) {
        if (http == null || recordings > 0 || url in streams) return
        val stream = AheadStream(http.createDataSource(), DataSpec(Uri.parse(url)), if (MemoryBudget.isLowRamTier) 6 * MB else 16 * MB)
        streams[url] = stream
        stream.start()
        log("opened one, ${streams.size} open")
        // Whatever else happens, one nobody came for doesn't stay open.
        scope.launch { delay(LONGEST_MS); synchronized(this@ChannelAhead) { if (streams[url] === stream) drop(listOf(url)) } }
    }

    /** [url] is about to play. True when its stream is here to go on with; every other one is let go. */
    @Synchronized fun tuned(url: String): Boolean {
        val here = streams[url]?.alive == true
        drop(streams.keys.filter { it != url || !here })
        return here
    }

    /** Closes everything opened ahead. */
    @Synchronized fun letGo() {
        job?.cancel()
        job = null
        drop(streams.keys.toList())
    }

    /** [other] and the streams being closed here, to wait for before the next one opens; null when there is nothing to wait for. */
    @Synchronized fun closingWith(other: Job?): Job? {
        val both = listOfNotNull(other?.takeIf { it.isActive }, closing?.takeIf { it.isActive })
        return if (both.size < 2) both.firstOrNull() else scope.launch { both.joinAll() }
    }

    /** A recording is about to connect: it gets the stream. */
    suspend fun recordingStarts() {
        synchronized(this) { recordings++; letGo(); closing }?.join()
    }

    @Synchronized fun recordingEnded() { recordings = (recordings - 1).coerceAtLeast(0) }

    private fun drop(urls: List<String>) {
        val old = urls.mapNotNull(streams::remove)
        if (old.isEmpty()) return
        log("closed ${old.size}")
        val before = closing
        closing = scope.launch {
            old.forEach { it.close() }
            before?.join()
            // A stream that stands still notices late; the next channel doesn't wait for that.
            withTimeoutOrNull(CLOSE_MS) { old.forEach { it.gone.await() } }
            delay(LIVE_PROVIDER_SETTLE_MS)
        }
    }

    private fun take(url: String): AheadStream? {
        val stream = synchronized(this) { streams.remove(url) } ?: return null
        val taken = try { stream.take() } finally { if (!stream.isTaken) stream.close() }
        log(if (taken) "taken over" else "gave nothing to go on with")
        return stream.takeIf { taken }
    }

    private fun log(what: String) { android.util.Log.i("NuvioLiveTune", "ahead: $what") }

    /** [http], going on with a stream opened ahead where there is one for the link. */
    fun over(http: HttpDataSource.Factory): HttpDataSource.Factory = object : HttpDataSource.Factory {
        override fun setDefaultRequestProperties(defaultRequestProperties: Map<String, String>): HttpDataSource.Factory {
            http.setDefaultRequestProperties(defaultRequestProperties)
            return this
        }

        override fun createDataSource(): HttpDataSource {
            val network = http.createDataSource()
            return object : HttpDataSource by network {
                private var ahead: AheadStream? = null

                override fun open(dataSpec: DataSpec): Long {
                    val stream = if (dataSpec.position == 0L) take(dataSpec.uri.toString()) else null
                    ahead = stream
                    return if (stream == null) network.open(dataSpec) else androidx.media3.common.C.LENGTH_UNSET.toLong()
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                    ahead?.read(buffer, offset, length) ?: network.read(buffer, offset, length)

                override fun getUri(): Uri? = (ahead?.source ?: network).uri
                override fun getResponseHeaders(): Map<String, List<String>> = (ahead?.source ?: network).responseHeaders
                override fun getResponseCode(): Int = (ahead?.source ?: network).responseCode
                override fun close() { ahead?.also { ahead = null }?.close() ?: network.close() }
            }
        }
    }

    private fun metered(context: Context): Boolean =
        (context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.isActiveNetworkMetered == true

    private const val MB = 1024 * 1024
    private const val START_MS = 15_000L
    private const val SETTLED_MS = 1_000L
    private const val KEEP_MS = 30_000L
    private const val ASK_AGAIN_MS = 1_000L
    private const val LONGEST_MS = 40_000L
    private const val CLOSE_MS = 1_000L
}

/** The link [channel] would play from straight from its provider, and its kind; null when it can't be opened ahead. */
@UnstableApi
internal fun LiveTvPlaybackController.aheadLink(channel: LiveChannel): Pair<String, String?>? {
    if (channel.stalkerRef != null) return null
    val source = LiveStreamFormats.HlsFallback(channel.key, channel.url).source
    return (source.url to source.mimeType).takeIf { fastTsCandidate(channel, source.url, source.mimeType) }
}

/** The very connection settings the player would use for [url]. */
@UnstableApi
internal fun LiveTvPlaybackController.aheadHttp(channel: LiveChannel, url: String, mime: String?): HttpDataSource.Factory? {
    var http: HttpDataSource.Factory? = null
    com.nuvio.tv.livetv.multiview.LiveTvMediaSourceBuilder(
        forcedMime = mime, bufferSize = bufferSize, observeCaptions = false, continuousTs = true,
        trackProgressiveHttp = { factory -> factory.also { http = it } },
    ).build(url, channel.headers, isLive = true)
    return http
}
