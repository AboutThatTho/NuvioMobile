package com.nuvio.app.features.dub

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val TAG = "NuvioDubVoice"

/** Where the main player is, from its published position, smoothed between updates. */
internal object DubClock {
    @Volatile private var positionUs = Long.MIN_VALUE
    @Volatile private var wallNs = 0L
    @Volatile var playing = false
        private set
    @Volatile private var speed = 1f

    fun update(positionMs: Long, isPlaying: Boolean, playbackSpeed: Float) {
        val reported = positionMs * 1_000L
        val now = SystemClock.elapsedRealtimeNanos()
        val predicted = nowUs()
        speed = if (playbackSpeed > 0f) playbackSpeed else 1f
        // Positions arrive a few times a second; keep the running clock unless it has drifted.
        if (predicted == null || !isPlaying || !playing || abs(predicted - reported) > 160_000L) {
            positionUs = reported
            wallNs = now
        }
        playing = isPlaying
    }

    fun nowUs(): Long? {
        val position = positionUs
        if (position == Long.MIN_VALUE) return null
        if (!playing) return position
        val elapsedUs = (SystemClock.elapsedRealtimeNanos() - wallNs) / 1_000L
        return position + (min(elapsedUs, 1_500_000L) * speed).toLong()
    }

    fun reset() {
        positionUs = Long.MIN_VALUE
        playing = false
    }
}

/**
 * Plays the dub for the libmpv player, which can't take it into its own audio: a separate audio
 * output that follows the player's clock, turning the original down (through mpv) while each
 * English line plays.
 */
internal object DubVoicePlayer {
    private const val RATE = 24_000
    private const val BLOCK = RATE / 50 // 20 ms
    private const val AHEAD_US = 160_000L
    private const val RESYNC_US = 150_000L
    /** A first guess at the output's delay; the timestamps correct it. */
    private const val START_LATENCY_US = 80_000L
    /** How much the original is turned down under an English line (libmpv turns everything down). */
    private const val DUCK = 0.32f

    @Volatile private var engaged = false
    private var thread: Thread? = null
    /** Set by the libmpv player: turns its sound down (1 = normal). */
    @Volatile var duckSink: ((Float) -> Unit)? = null

    fun engage(on: Boolean) {
        if (on == engaged) return
        engaged = on
        if (on) {
            thread = Thread({ run() }, "NuvioDubVoice").apply { priority = Thread.MAX_PRIORITY; start() }
        } else {
            thread?.interrupt()
            thread = null
            duckSink?.invoke(1f)
        }
    }

    private fun run() {
        val minBuffer = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
                .setBufferSizeInBytes(max(minBuffer, RATE / 5 * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (error: Throwable) {
            Log.w(TAG, "No audio output for the dub", error)
            return
        }
        val block = FloatArray(BLOCK)
        val stamp = AudioTimestamp()
        // Media time of the first frame written since the last (re)start.
        var baseUs = Long.MIN_VALUE
        var written = 0L
        var lastDuck = 1f
        try {
            while (engaged && !Thread.currentThread().isInterrupted) {
                val now = DubClock.nowUs()
                if (now == null || !DubClock.playing) {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        track.pause()
                        track.flush()
                    }
                    baseUs = Long.MIN_VALUE
                    if (lastDuck != 1f) { duckSink?.invoke(1f); lastDuck = 1f }
                    Thread.sleep(30)
                    continue
                }
                // Where in the media the frame being heard right now is.
                val heardUs = if (baseUs != Long.MIN_VALUE && track.getTimestamp(stamp)) {
                    val sinceNs = System.nanoTime() - stamp.nanoTime
                    baseUs + (stamp.framePosition * 1_000_000L / RATE) + sinceNs / 1_000L
                } else null
                if (baseUs == Long.MIN_VALUE || (heardUs != null && abs(heardUs - now) > RESYNC_US)) {
                    // (Re)start in step with the player.
                    track.pause()
                    track.flush()
                    baseUs = now + START_LATENCY_US
                    written = 0L
                    track.play()
                } else if (heardUs != null && abs(heardUs - now) > 20_000L) {
                    // Small drift: re-aim what's written next (a few ms of the dub skip or repeat).
                    baseUs -= heardUs - now
                }
                // Keep about AHEAD_US of dub queued.
                val queuedUs = baseUs + written * 1_000_000L / RATE - now
                if (queuedUs < AHEAD_US + 40_000L) {
                    val blockStartUs = baseUs + written * 1_000_000L / RATE
                    render(block, blockStartUs)
                    track.write(block, 0, block.size, AudioTrack.WRITE_BLOCKING)
                    written += block.size
                } else {
                    Thread.sleep(8)
                }
                // Turn the original down a little before each line (its own output is behind too),
                // in small steps so it glides.
                val target = if (DubTimeline.suppressed) 1f else if (inLine(now + 60_000L)) DUCK else 1f
                if (target != lastDuck) {
                    lastDuck = if (target < lastDuck) max(target, lastDuck - 0.22f) else min(target, lastDuck + 0.12f)
                    duckSink?.invoke(lastDuck)
                }
            }
        } catch (_: InterruptedException) {
            // stopped
        } finally {
            runCatching { track.pause(); track.flush(); track.release() }
            duckSink?.invoke(1f)
        }
    }

    private fun inLine(t: Long): Boolean = DubTimeline.lines.any { t >= it.startUs - 60_000L && t <= it.duckEndUs + 60_000L }

    private fun render(block: FloatArray, startUs: Long) {
        block.fill(0f)
        if (DubTimeline.suppressed) return
        val endUs = startUs + block.size * 1_000_000L / RATE
        for (line in DubTimeline.lines) {
            if (line.dubEndUs < startUs || line.startUs > endUs) continue
            for (i in block.indices) {
                val t = startUs + i * 1_000_000L / RATE
                if (t < line.startUs || t >= line.dubEndUs) continue
                val position = (t - line.startUs) * line.sampleRate / 1_000_000.0
                val index = position.toInt()
                if (index + 1 >= line.samples.size) continue
                val f = (position - index).toFloat()
                val sample = line.samples[index] + (line.samples[index + 1] - line.samples[index]) * f
                val edge = (min(t - line.startUs, line.dubEndUs - t) / 8_000f).coerceIn(0f, 1f)
                block[i] = (block[i] + sample * line.gain * edge).coerceIn(-1f, 1f)
            }
        }
    }
}
