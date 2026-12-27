package com.nuvio.tv.core.player

import android.content.Context
import com.nuvio.tv.core.debrid.DirectDebridPlayableResult
import com.nuvio.tv.core.debrid.DirectDebridResolver
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.WatchProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Gets a source ready before it plays: the pick on a title's page, and the next episode's near the end of this one. */
internal object SourceWarmUp {
    sealed interface Result {
        /** Opened, or nothing to open. */
        data object Done : Result
        /** The server says the video isn't there. */
        data object Dead : Result
        /** Its first seconds can be read. */
        data class Ready(val stream: Stream) : Result
    }

    /** Only ExoPlayer can take the early seconds: not another app, nor the mpv player. */
    fun playsInNuvio(settings: PlayerSettings): Boolean = settings.playerPreference != PlayerPreference.EXTERNAL &&
        settings.internalPlayerEngine != InternalPlayerEngine.MVP_PLAYER

    /** Where the player goes on from with this [saved] progress. */
    fun startOf(saved: WatchProgress?): Long =
        saved?.takeIf { it.isInProgress() && it.position > 0 }?.resolveResumePosition(saved.duration) ?: 0L

    /**
     * Gets [stream]'s link ready, so playing it skips that step: Nuvio's own debrid
     * resolves it (kept in the resolver's cache, which Play uses); an addon link (Torrentio, Comet…) is opened
     * for its first byte, which has the addon and the debrid service turn it into the video link, so Play's
     * own request is answered straight away. A link the source says isn't cached is
     * left alone, so nothing starts downloading to the debrid account.
     * With [early], returns what [EarlyVideo] can read from: only a link that says it is ready or is a plain file on a
     * website, opened there instead.
     */
    suspend fun warm(
        context: Context, resolver: DirectDebridResolver, client: OkHttpClient, stream: Stream, season: Int?, episode: Int?, early: Boolean
    ): Result {
        if (EarlyAutoPlay.saysNotReady(stream)) return Result.Done
        try {
            if (resolver.shouldResolveToPlayableStream(stream)) {
                val resolved = resolver.resolveToPlayableStream(stream, season, episode)
                return (resolved as? DirectDebridPlayableResult.Success)?.stream?.takeIf { early }?.let { Result.Ready(it) } ?: Result.Done
            }
            val url = stream.getStreamUrl()?.takeIf { it.startsWith("http") }?.toHttpUrlOrNull() ?: return Result.Done
            if (url.host == "localhost" || url.host == "127.0.0.1") return Result.Done // The built-in Usenet server
            if (early && (EarlyAutoPlay.isReady(stream) || PlainWebLink.isOne(stream)) &&
                EarlyVideo.wouldLoad(context, url.toString(), stream.behaviorHints?.filename)
            ) return Result.Ready(stream)
            val request = Request.Builder().url(url).header("Range", "bytes=0-0").apply {
                stream.behaviorHints?.proxyHeaders?.request?.forEach { (name, value) -> header(name, value) }
            }.build()
            val answer = withContext(Dispatchers.IO) { client.newCall(request).execute().use { it.code } }
            if (SourceHealth.isDeadAnswer(answer)) return Result.Dead
        } catch (stopped: CancellationException) {
            throw stopped
        } catch (_: Exception) {
            // Play finds out for itself.
        }
        return Result.Done
    }
}
