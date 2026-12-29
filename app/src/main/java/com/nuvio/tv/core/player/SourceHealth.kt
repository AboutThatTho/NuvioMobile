package com.nuvio.tv.core.player

import android.os.SystemClock
import androidx.media3.datasource.HttpDataSource
import com.nuvio.tv.core.util.findCause
import com.nuvio.tv.data.local.BadStreamLinks
import com.nuvio.tv.domain.model.Stream
import java.net.ConnectException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/**
 * Sources that turned out dead or kept stopping a short while ago. They rest: Best quality, Best Match and the other
 * automatic picks take another one while there is one. Not a mark: the list still shows them, and it is forgotten
 * after [REST_MS] or when Nuvio closes, since a busy server is often fine again later.
 */
object SourceHealth {
    internal const val REST_MS = 2 * 60 * 60_000L

    /** What a source said when it was asked for the start of its video, and how long it rests for that. */
    enum class Answer(val restMs: Long) {
        PLAYS(0L),
        /** Slow, busy, or turned this one request down: another goes first now, and it gets a new chance soon. */
        NOT_NOW(5 * 60_000L),
        GONE(REST_MS)
    }

    private val restingUntil = ConcurrentHashMap<String, Long>()

    /** For tests. */
    internal var now: () -> Long = { SystemClock.elapsedRealtime() }

    fun rest(stream: Stream, answer: Answer = Answer.GONE) {
        if (answer != Answer.PLAYS) rest(BadStreamLinks.identityKeys(stream), answer.restMs)
    }

    /** Never cuts a longer rest short. */
    fun rest(keys: Collection<String>, ms: Long = REST_MS) {
        val until = now() + ms
        keys.forEach { if (it.isNotBlank()) restingUntil[it] = maxOf(until, restingUntil[it] ?: 0L) }
    }

    fun isResting(stream: Stream): Boolean {
        if (restingUntil.isEmpty()) return false
        val time = now()
        return BadStreamLinks.identityKeys(stream).any { (restingUntil[it] ?: 0L) > time }
    }

    /** [streams] without the resting ones, or all of them when nothing else is left. */
    fun rested(streams: List<Stream>): List<Stream> =
        if (restingUntil.isEmpty()) streams else streams.filterNot(::isResting).ifEmpty { streams }

    /** The server's answer says the video isn't there, whoever asks: not found, gone, or the server itself is broken. */
    fun isDeadAnswer(code: Int): Boolean = code == 404 || code == 410 || code == 451 || code in 500..599

    /** What a failed try says: gone when the server says so or doesn't exist, otherwise only not now. */
    fun answerOf(error: Throwable): Answer {
        val code = error.findCause<HttpDataSource.InvalidResponseCodeException>()?.responseCode
        val gone = if (code != null) isDeadAnswer(code)
            else error.findCause<UnknownHostException>() != null || error.findCause<ConnectException>() != null
        return if (gone) Answer.GONE else Answer.NOT_NOW
    }

    internal fun clear() = restingUntil.clear()
}
