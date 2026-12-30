package com.nuvio.tv.youtube

import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.liskovsoft.mediaserviceinterfaces.ServiceManager
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.youtubeapi.formatbuilders.mpdbuilder.YouTubeMPDBuilder
import com.nuvio.sabr.SabrErrors
import com.nuvio.sabr.SabrMediaSource
import com.nuvio.sabr.manifest.SabrManifest
import com.nuvio.sabr.manifest.SabrManifestParser
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Videos YouTube streams by SABR, its own protocol, as it answers its TV app. The stream has no address of its own: what it takes to
 * ask for it is kept here, and the player is given the address of a small local manifest, which holds the video's captions.
 */
@OptIn(UnstableApi::class)
object NuTubeSabr {
    private const val TAG = "NuTubeSabr"
    /** Nothing from the media server for this long is a stall: the stream moves to another of its servers. */
    const val READ_TIMEOUT_MS = 4_000
    /** After a SABR stream failed, videos are asked for as plain streams for this long. */
    internal const val OFF_MS = 30 * 60 * 1000L
    private const val MAX_KEPT = 64

    private class Stream(val info: MediaItemFormatInfo, val hasCaptions: Boolean, val engine: () -> ServiceManager)

    private val streams = ConcurrentHashMap<String, Stream>()
    private val refreshes = Executors.newSingleThreadExecutor { Thread(it, "nutube-sabr").apply { isDaemon = true } }
    @Volatile private var offUntilMs = 0L

    /** Whether [info] has a SABR stream the player can play. Live streams play by HLS or DASH. */
    fun supports(info: MediaItemFormatInfo): Boolean = !info.isUnplayable && SabrManifestParser.parse(info) != null

    /** A SABR stream failed a short while ago: ask for plain streams. */
    fun isOff(nowMs: Long = SystemClock.elapsedRealtime()): Boolean = nowMs < offUntilMs

    fun turnOffForAWhile(nowMs: Long = SystemClock.elapsedRealtime()) {
        offUntilMs = nowMs + OFF_MS
    }

    /** Keeps [info]'s stream and returns the address to play it from. [engine] gets it a new session when YouTube asks for one. */
    fun publish(videoId: String, info: MediaItemFormatInfo, keepCaptionLanguages: Set<String>, engine: () -> ServiceManager): String {
        val captions = runCatching { YouTubeMPDBuilder.buildCaptions(info)?.use { it.readBytes() } }
            .onFailure { Log.w(TAG, "no captions for $videoId", it) }.getOrNull()
        if (streams.size >= MAX_KEPT) streams.clear()
        streams[videoId] = Stream(info, captions != null && !info.subtitles.isNullOrEmpty(), engine)
        return YouTubeMpdServer.publishCaptions(videoId, captions ?: ByteArray(0), info.visitorCookie, keepCaptionLanguages)
    }

    /** The video behind a SABR stream's address, or null for any other address. */
    fun videoIdOf(url: String?): String? = url?.let { Regex("""^http://127\.0\.0\.1:\d+/yt/([^./?]+)\.sabr\.mpd""").find(it)?.groupValues?.get(1) }

    /**
     * What plays [url]: for a SABR stream its picture and sound, with what [others] makes of the address (the captions, and any added
     * subtitles) beside them. [others] alone for any other address, and for a stream no longer kept: that fails, and is looked up again.
     */
    fun source(url: String, item: MediaItem, http: DataSource.Factory, addedSubtitles: Boolean = false, others: () -> MediaSource): MediaSource {
        val videoId = videoIdOf(url) ?: return others()
        val stream = streams[videoId] ?: return others()
        val manifest = SabrManifestParser.parse(stream.info)?.let(YouTubeAudioTracks::tidy) ?: return others()
        manifest.setSessionRefresher { token, callback -> refreshes.execute { callback.onSession(newSession(videoId, stream, token)) } }
        val media = SabrMediaSource(item, manifest, http, SabrErrorPolicy(videoId))
        return if (stream.hasCaptions || addedSubtitles) MergingMediaSource(media, others()) else media
    }

    /** [others], with SABR streams played by their own source. */
    fun inFrontOf(others: MediaSource.Factory, http: DataSource.Factory): MediaSource.Factory = object : MediaSource.Factory by others {
        override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider) = apply { others.setDrmSessionManagerProvider(provider) }
        override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy) = apply { others.setLoadErrorHandlingPolicy(policy) }
        override fun createMediaSource(mediaItem: MediaItem): MediaSource =
            source(mediaItem.localConfiguration?.uri?.toString().orEmpty(), mediaItem, http) { others.createMediaSource(mediaItem) }
    }

    /** YouTube ends a stream's session after some hours, or when it wants the video looked up again. */
    private fun newSession(videoId: String, stream: Stream, token: String?) = runCatching {
        Log.i(TAG, "new session for $videoId")
        val engine = stream.engine()
        LOOKUPS.take(LookupTurn(wanted = true)) {
            engine.beginLookup(false, false)
            engine.reloadPlayerResponse(videoId, token)
            SabrManifestParser.parseSession(engine.mediaItemService.getFormatInfoObserve(videoId).blockingFirst())
        }
    }.onFailure { Log.w(TAG, "no new session for $videoId", it) }.getOrNull()

    /** The HDR formats of [info] (VP9 profile 2, 10-bit AV1), to tell in the log which of YouTube's clients get them. */
    internal fun hdrFormats(info: MediaItemFormatInfo): String = info.adaptiveFormats.orEmpty()
        .filter { isHdr(it.mimeType.orEmpty()) }.joinToString(",") { it.iTag.orEmpty() }.ifEmpty { "none" }

    internal fun isHdr(mimeType: String): Boolean =
        Regex("""codecs="(vp9\.2|vp09\.02|av01\.\d+\.\w+\.10)""").containsMatchIn(mimeType)

    internal fun resetForTest() {
        streams.clear()
        offUntilMs = 0L
    }
}

/**
 * A refused SABR stream stays refused: it isn't asked again, and the player goes on with plain streams once it has played what it had.
 * Those are looked up at once, as they are when a request has failed twice.
 */
@OptIn(UnstableApi::class)
internal class SabrErrorPolicy(private val videoId: String) : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val refused = SabrErrors.isFatal(loadErrorInfo.exception) || loadErrorInfo.exception.mediaHttpStatus() == 403
        if (refused || loadErrorInfo.errorCount == 2) NuTubeStreamRefresh.prepareToLeaveSabr(videoId)
        return if (refused) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
    }

    override fun getFallbackSelectionFor(
        fallbackOptions: LoadErrorHandlingPolicy.FallbackOptions,
        loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo
    ): LoadErrorHandlingPolicy.FallbackSelection? = null
}
