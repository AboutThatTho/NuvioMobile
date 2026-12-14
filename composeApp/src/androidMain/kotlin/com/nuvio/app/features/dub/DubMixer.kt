package com.nuvio.app.features.dub

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/** One dubbed line: where the original line is, and the English voice to play over it. */
internal class DubLine(
    /** The original line, in media time (µs): its voice is turned down here. */
    val startUs: Long,
    val endUs: Long,
    /** The English line (mono), starting at [startUs]. */
    val samples: FloatArray,
    val sampleRate: Int,
    val gain: Float,
    val speaker: Int,
    val text: String,
) {
    val dubEndUs: Long = startUs + samples.size * 1_000_000L / sampleRate
    val duckEndUs: Long = max(endUs, dubEndUs)
}

/** The dubbed lines for what's playing, shared between the dubbing engine and the mixer. */
internal object DubTimeline {
    @Volatile var lines: List<DubLine> = emptyList()
        private set
    /** Mixing is on (a dub session runs for this video). */
    @Volatile var active = false
    /** Opening and ending songs: leave the original alone. */
    @Volatile var suppressed = false
    /** How strongly the original voices are turned down under the dub (0..1). */
    @Volatile var duckDepth = 0.88f

    @Synchronized
    fun add(line: DubLine) {
        val next = ArrayList<DubLine>(lines.size + 1)
        next.addAll(lines)
        next += line
        next.sortBy { it.startUs }
        lines = next
    }

    /** Lets go of lines long past, keeping memory flat. */
    @Synchronized
    fun dropBefore(us: Long) {
        if (lines.isNotEmpty() && lines.first().duckEndUs < us) lines = lines.filter { it.duckEndUs >= us }
    }

    @Synchronized
    fun clear() {
        lines = emptyList()
    }
}

/**
 * In ExoPlayer's audio output: turns the original dialogue down while an English line plays and
 * mixes the English voice in, sample-accurately at the line's media time (so it follows pauses,
 * seeks and speed changes). Stereo: the voice band of the centre (mid) is lowered, so music and
 * effects stay. 5.1 and up: the centre channel, where dialogue lives, takes the dub.
 */
internal class DubMixer(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var channels = 0
    private var sampleRate = 0
    private var float = false
    private var offsetUs = 0L
    private var pendingIn: ByteBuffer? = null
    private var pendingOut: ByteBuffer? = null
    private var scratch: ByteBuffer? = null
    private val highPass = DubBiquad()
    private val lowPass = DubBiquad()
    private var duck = 0f
    private var idle = true
    private val clock = com.nuvio.app.features.audiosync.PcmTimestampTracker()

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        val pcm = inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW &&
            (inputFormat.pcmEncoding == C.ENCODING_PCM_16BIT || inputFormat.pcmEncoding == C.ENCODING_PCM_FLOAT) &&
            inputFormat.channelCount in 1..8 && inputFormat.sampleRate > 0
        channels = if (pcm) inputFormat.channelCount else 0
        sampleRate = if (pcm) inputFormat.sampleRate else 0
        float = inputFormat.pcmEncoding == C.ENCODING_PCM_FLOAT
        if (pcm) {
            highPass.highPass(sampleRate, 220.0)
            lowPass.lowPass(sampleRate, 4200.0)
        }
        pendingIn = null
        pendingOut = null
        clock.reset()
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        offsetUs = outputStreamOffsetUs
        clock.reset()
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // The same buffer again (the output was full): it must get exactly what it got before,
        // the same processed copy or the untouched original. The sink refuses anything else.
        val out = pendingOut
        if (buffer === pendingIn) {
            return if (out != null) forward(buffer, out, presentationTimeUs, encodedAccessUnitCount) else passThrough(buffer, presentationTimeUs, encodedAccessUnitCount)
        }
        pendingIn = null
        pendingOut = null
        if (channels == 0 || !buffer.hasRemaining()) return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        val bytesPerFrame = channels * (if (float) 4 else 2)
        val frames = buffer.remaining() / bytesPerFrame
        // Several decoded buffers can share one timestamp (laced Opus): count the samples instead.
        val startUs = if (frames > 0) clock.resolve(presentationTimeUs - offsetUs, frames, sampleRate) else presentationTimeUs - offsetUs
        if (!DubTimeline.active) return passThrough(buffer, presentationTimeUs, encodedAccessUnitCount)
        val processed = try {
            process(buffer, startUs)
        } catch (_: Throwable) {
            null
        } ?: return passThrough(buffer, presentationTimeUs, encodedAccessUnitCount)
        pendingIn = buffer
        pendingOut = processed
        return forward(buffer, processed, presentationTimeUs, encodedAccessUnitCount)
    }

    private fun passThrough(buffer: ByteBuffer, presentationTimeUs: Long, count: Int): Boolean {
        val done = super.handleBuffer(buffer, presentationTimeUs, count)
        pendingIn = if (done) null else buffer
        pendingOut = null
        return done
    }

    private fun forward(original: ByteBuffer, processed: ByteBuffer, presentationTimeUs: Long, count: Int): Boolean {
        val before = processed.position()
        val done = super.handleBuffer(processed, presentationTimeUs, count)
        val used = processed.position() - before
        original.position(min(original.limit(), original.position() + used))
        if (done) {
            original.position(original.limit())
            pendingIn = null
            pendingOut = null
        }
        return done
    }

    /** A processed copy of [input] (from its position), or null when nothing needs changing. */
    private fun process(input: ByteBuffer, startUs: Long): ByteBuffer? {
        val bytesPerFrame = channels * (if (float) 4 else 2)
        val frames = input.remaining() / bytesPerFrame
        if (frames <= 0) return null
        val endUs = startUs + frames * 1_000_000L / sampleRate
        val lines = DubTimeline.lines
        val near = lines.filter { it.startUs - RAMP_US <= endUs && it.duckEndUs + RAMP_US >= startUs }
        // Nothing to mix and the voice band already back to normal: leave the audio untouched.
        if ((near.isEmpty() || DubTimeline.suppressed) && duck < 0.001f) {
            idle = true
            return null
        }
        if (idle) {
            // Coming back from untouched audio: start the voice-band filters fresh.
            highPass.reset()
            lowPass.reset()
            idle = false
        }

        val size = input.remaining()
        val target = scratch?.takeIf { it.capacity() >= size } ?: ByteBuffer.allocateDirect(max(size, 64 * 1024)).order(ByteOrder.nativeOrder()).also { scratch = it }
        // A fresh buffer each time: the previous one may still be in the sink's hands.
        val outBuffer = if (target === pendingOut) ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()) else target
        outBuffer.clear()
        val source = input.duplicate().order(ByteOrder.nativeOrder())
        val depth = DubTimeline.duckDepth
        val usPerFrame = 1_000_000.0 / sampleRate
        val frameValues = FloatArray(channels)
        for (frame in 0 until frames) {
            for (c in 0 until channels) frameValues[c] = if (float) source.float else source.short / 32768f
            val t = startUs + (frame * usPerFrame).toLong()
            var wanted = 0f
            var voice = 0f
            if (!DubTimeline.suppressed) {
                for (line in near) {
                    wanted = max(wanted, envelope(t, line.startUs, line.duckEndUs))
                    if (t >= line.startUs && t < line.dubEndUs) {
                        val position = (t - line.startUs) * line.sampleRate / 1_000_000.0
                        val index = position.toInt()
                        if (index + 1 < line.samples.size) {
                            val f = (position - index).toFloat()
                            val sample = line.samples[index] + (line.samples[index + 1] - line.samples[index]) * f
                            // 8 ms fades at the edges of each line, so nothing clicks.
                            val edge = min(t - line.startUs, line.dubEndUs - t) / 8_000f
                            voice += sample * line.gain * edge.coerceIn(0f, 1f)
                        }
                    }
                }
            }
            // Smooth the duck so it glides rather than switches.
            duck += (wanted - duck) * (if (wanted > duck) 0.004f else 0.0015f)
            val cut = duck * depth
            when {
                channels >= 3 -> {
                    // Front centre carries the dialogue.
                    frameValues[2] = frameValues[2] * (1f - cut) + voice
                }
                channels == 2 -> {
                    val mid = (frameValues[0] + frameValues[1]) * 0.5f
                    val side = (frameValues[0] - frameValues[1]) * 0.5f
                    val band = lowPass.process(highPass.process(mid))
                    val newMid = mid - band * cut + voice * 0.9f
                    frameValues[0] = newMid + side
                    frameValues[1] = newMid - side
                }
                else -> {
                    val band = lowPass.process(highPass.process(frameValues[0]))
                    frameValues[0] = frameValues[0] - band * cut + voice
                }
            }
            for (c in 0 until channels) {
                val v = frameValues[c].coerceIn(-1f, 1f)
                if (float) outBuffer.putFloat(v) else outBuffer.putShort((v * 32767f).toInt().toShort())
            }
        }
        outBuffer.flip()
        return outBuffer
    }

    /** 1 inside the line, ramping over [RAMP_US] either side. */
    private fun envelope(t: Long, start: Long, end: Long): Float = when {
        t in start..end -> 1f
        t < start -> (1f - (start - t).toFloat() / RAMP_US).coerceAtLeast(0f)
        else -> (1f - (t - end).toFloat() / RAMP_US).coerceAtLeast(0f)
    }

    override fun flush() {
        pendingIn = null
        pendingOut = null
        clock.reset()
        highPass.reset()
        lowPass.reset()
        duck = 0f
        super.flush()
    }

    override fun reset() {
        pendingIn = null
        pendingOut = null
        clock.reset()
        super.reset()
    }

    private companion object {
        const val RAMP_US = 120_000L
    }
}
