package com.nuvio.tv.quest

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sqrt

/** The film's deep bass, left and right, held back until it is heard: it is what shakes the seats and the controllers. */
object QuestBass {
    private class Level(val at: Long, val left: Float, val right: Float)

    private val waiting = ArrayDeque<Level>()

    /** The player hands sound over about this long before it is heard. The Comfort page can move it. */
    @Volatile var delayMs: Long = 280
    @Volatile private var lastAt = 0L

    internal fun add(left: Float, right: Float, aheadMs: Long) = synchronized(waiting) {
        waiting.addLast(Level(SystemClock.uptimeMillis() + delayMs + aheadMs, left, right))
        while (waiting.size > 400) waiting.removeFirst()
    }

    internal fun clear() = synchronized(waiting) { waiting.clear() }

    internal fun publish() {
        val now = SystemClock.uptimeMillis()
        var due: Level? = null
        synchronized(waiting) { while (waiting.isNotEmpty() && waiting.first().at <= now) due = waiting.removeFirst() }
        val level = due
        if (level != null) {
            lastAt = now
            QuestNative.bass(level.left, level.right)
        } else if (lastAt != 0L && now - lastAt > 250) { // Paused or silent
            lastAt = 0L
            QuestNative.bass(0f, 0f)
        }
    }
}

/** Listens to the sound on its way out, without changing it. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class QuestBassProcessor : BaseAudioProcessor() {
    private var channels = 2
    private var rate = 48_000
    private var float = false
    private var k = 0f
    private val low = FloatArray(4)
    private var sumLeft = 0f
    private var sumRight = 0f
    private var count = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (!QuestVr.on) return AudioProcessor.AudioFormat.NOT_SET
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) return AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val frame = channels * if (float) 4 else 2
        val window = rate / 90
        var p = inputBuffer.position()
        val end = inputBuffer.limit()
        var frames = 0L
        while (p + frame <= end) {
            val left = sample(inputBuffer, p, 0)
            var right = if (channels > 1) sample(inputBuffer, p, 1) else left
            var l = left
            if (channels >= 6) { // The film's own low-frequency channel, and the voices in the middle left out
                val lfe = sample(inputBuffer, p, 3) * 1.4f
                l += lfe
                right += lfe
            }
            low[0] += (l - low[0]) * k; low[1] += (low[0] - low[1]) * k
            low[2] += (right - low[2]) * k; low[3] += (low[2] - low[3]) * k
            sumLeft += low[1] * low[1]
            sumRight += low[3] * low[3]
            frames++
            if (++count >= window) {
                QuestBass.add(sqrt(sumLeft / count), sqrt(sumRight / count), frames * 1000 / rate)
                sumLeft = 0f; sumRight = 0f; count = 0
            }
            p += frame
        }
        out.put(inputBuffer)
        out.flip()
    }

    private fun sample(b: ByteBuffer, at: Int, channel: Int): Float =
        if (float) b.getFloat(at + channel * 4) else b.getShort(at + channel * 2) / 32768f

    override fun onFlush() {
        channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        rate = inputAudioFormat.sampleRate.coerceAtLeast(8_000)
        float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        k = 1f - exp(-2.0 * PI * 110.0 / rate).toFloat()
        low.fill(0f)
        sumLeft = 0f; sumRight = 0f; count = 0
        QuestBass.clear()
    }
}
