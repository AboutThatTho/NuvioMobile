package com.nuvio.tv.livetv.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import kotlinx.coroutines.CompletableDeferred
import java.io.IOException
import java.io.InterruptedIOException

/**
 * A channel's stream opened before it is watched: downloaded, never decoded. When it is picked the player reads on from
 * this very connection ([take]), so the provider sees one stream, not two.
 */
@UnstableApi
internal class AheadStream(val source: HttpDataSource, private val spec: DataSpec, maxBytes: Int) {
    private val monitor = Object()
    private val window = TsAheadWindow(maxBytes)
    private var pumping = true
    private var taken = false
    private var closed = false
    private var problem: IOException? = null
    private var first: ByteArray? = null
    private var firstAt = 0
    private var shut = false

    /** The connection is closed. */
    val gone = CompletableDeferred<Unit>()

    /** Connected or on its way there: the player can go on with it. */
    val alive: Boolean get() = synchronized(monitor) { pumping && !taken && !closed }

    val isTaken: Boolean get() = synchronized(monitor) { taken }

    fun start() = Thread(::pump, "ChannelAhead").apply { isDaemon = true }.start()

    internal fun pump() {
        try {
            if (synchronized(monitor) { closed }) return
            source.open(spec)
            val buffer = ByteArray(32 * 1024)
            while (synchronized(monitor) { !taken && !closed }) {
                val n = source.read(buffer, 0, buffer.size)
                if (n < 0) throw IOException("The stream ended")
                synchronized(monitor) { if (first == null) window.add(buffer, n) else first = checkNotNull(first) + buffer.copyOf(n); monitor.notifyAll() }
            }
        } catch (failure: Exception) {
            synchronized(monitor) { problem = failure as? IOException ?: IOException(failure) }
        } finally {
            val drop = synchronized(monitor) { pumping = false; monitor.notifyAll(); closed || !taken }
            if (drop) shut()
        }
    }

    /** The player takes the stream over, waiting for a picture to start with; false when none comes. */
    fun take(): Boolean = synchronized(monitor) {
        val until = System.nanoTime() + WAIT_MS * 1_000_000
        while (pumping && !taken && !closed && !window.ready) {
            val left = (until - System.nanoTime()) / 1_000_000
            if (left <= 0) break
            pause(left)
        }
        if (!pumping || taken || closed || !window.ready) return false
        first = window.take()
        taken = true
        true
    }

    fun read(target: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        synchronized(monitor) {
            while (true) {
                if (closed) throw InterruptedIOException("Closed")
                val kept = first
                if (kept != null && firstAt < kept.size) {
                    val n = minOf(length, kept.size - firstAt)
                    kept.copyInto(target, offset, firstAt, firstAt + n)
                    firstAt += n
                    return n
                }
                if (!pumping) { problem?.let { throw it }; first = null; break }
                pause(0)
            }
        }
        return source.read(target, offset, length)
    }

    private fun pause(ms: Long) {
        try { monitor.wait(ms) } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("Interrupted")
        }
    }

    /** Closes the connection: here, or by the download itself at its next bytes. */
    fun close() {
        val here = synchronized(monitor) {
            if (closed) return
            closed = true
            monitor.notifyAll()
            !pumping
        }
        if (here) shut()
    }

    private fun shut() {
        synchronized(monitor) { if (shut) return; shut = true }
        try { source.close() } catch (_: IOException) { } finally { gone.complete(Unit) }
    }

    private companion object { const val WAIT_MS = 6_000L }
}
