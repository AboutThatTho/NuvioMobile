@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.app.features.player.dualscreen

import android.content.Context
import android.os.Build
import android.os.CombinedVibration
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.InputDevice
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * 4D Rumble
 * =========
 * 4DX and D-BOX films are scored by hand: haptic designers (mostly from sound-design backgrounds)
 * go through a film frame by frame and place each motion cue, keep the seat still under dialogue,
 * and save the big moves for the moments that matter ("if the seats move the entire two hours,
 * that's not using 4D well"). Research on automatic haptics (Immersion's LFE-to-haptics work,
 * McGill's context-aware home-theatre authoring, Stanford's diegetic-sound separation) shows the
 * pieces that make it feel right: drive from the low-frequency effects channel, ignore narration and
 * background music, and scale to the content rather than to absolute loudness.
 *
 * This engine plays the part of the haptic designer, live, a few hundred milliseconds ahead of
 * what you hear:
 *  - It listens to the decoded audio before it reaches the speaker (with exact media timestamps),
 *    so it can look ahead, decide what a sound is, and place the cue exactly on the frame.
 *  - In 5.1 / 7.1 audio it reads the LFE channel, the one the film's mixers reserve for what should
 *    be felt. In stereo it uses the deep bass of the mix, minus the dialogue band.
 *  - Each candidate is classified: a hit (punch, crash, gunshot), a boom (explosion with a long
 *    tail), a burst (gunfire), or a sustained rumble (earthquake, engine, spaceship pass).
 *  - Restraint rules decide whether it is felt: dialogue raises the bar, rhythmic music raises it a
 *    lot (bass notes and kick drums are not impacts), quiet bass with no transient is ignored, and a
 *    fatigue budget stops a long action scene from buzzing the whole time.
 *  - Strength is relative to the film's own biggest moments, so the climax hits hardest.
 *  - Subtitle sound descriptions ([explosion], [thunder rumbling], ♪) and Ambilight flashes on
 *    screen are used as extra evidence when they are there.
 * The result is a haptic track rendered on the controller's motors, synced to the picture.
 */

/** The media clock of the audio actually being heard, read from the audio output. */
internal object FourDClock {
    @Volatile private var positionUs = Long.MIN_VALUE
    @Volatile private var wallNs = 0L
    @Volatile var playing = false
    @Volatile var speed = 1f

    fun update(position: Long) {
        positionUs = position
        wallNs = System.nanoTime()
    }

    fun reset() {
        positionUs = Long.MIN_VALUE
    }

    /** Where playback is now, on the same timeline as the analysed audio; null when unknown. */
    fun nowUs(): Long? {
        val position = positionUs
        if (position == Long.MIN_VALUE) return null
        if (!playing) return position
        val elapsedUs = (System.nanoTime() - wallNs) / 1_000
        // Positions are refreshed every few ms while playing; don't extrapolate across a stall.
        return position + (min(elapsedUs, 250_000L) * speed).toLong()
    }
}

/** Sits in ExoPlayer's audio output and hands the decoded audio to [FourDDirector]. */
internal class FourDAudioTap(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var format: Format? = null
    private var offsetUs = 0L
    private var pending: ByteBuffer? = null

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        format = inputFormat.takeIf {
            it.sampleMimeType == MimeTypes.AUDIO_RAW &&
                (it.pcmEncoding == C.ENCODING_PCM_16BIT || it.pcmEncoding == C.ENCODING_PCM_FLOAT) &&
                it.channelCount > 0 && it.sampleRate > 0
        }
        pending = null
        FourDDirector.onFormat(format?.channelCount ?: 0, format?.sampleRate ?: 0)
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        offsetUs = outputStreamOffsetUs
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val current = format
        if (current != null && buffer !== pending && FourDDirector.listening) {
            pending = buffer
            try {
                FourDDirector.analyze(buffer, current.channelCount, current.sampleRate, current.pcmEncoding == C.ENCODING_PCM_FLOAT, presentationTimeUs - offsetUs)
            } catch (_: Throwable) {
                // Never let haptics disturb playback.
            }
        }
        val consumed = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (consumed) pending = null
        return consumed
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val position = super.getCurrentPositionUs(sourceEnded)
        if (position != AudioSink.CURRENT_POSITION_NOT_SET) FourDClock.update(position - offsetUs)
        return position
    }

    override fun play() {
        FourDClock.playing = true
        super.play()
    }

    override fun pause() {
        FourDClock.playing = false
        super.pause()
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        FourDClock.speed = playbackParameters.speed
        super.setPlaybackParameters(playbackParameters)
    }

    override fun flush() {
        pending = null
        FourDClock.reset()
        FourDDirector.onSeek()
        super.flush()
    }

    override fun reset() {
        pending = null
        FourDClock.playing = false
        FourDClock.reset()
        super.reset()
    }
}

/** A second-order filter section (RBJ cookbook). */
private class Biquad {
    private var b0 = 1f; private var b1 = 0f; private var b2 = 0f; private var a1 = 0f; private var a2 = 0f
    private var z1 = 0f; private var z2 = 0f

    fun lowPass(sampleRate: Int, hz: Double, q: Double = 0.707) = design(sampleRate, hz, q, 0)
    fun highPass(sampleRate: Int, hz: Double, q: Double = 0.707) = design(sampleRate, hz, q, 1)
    fun bandPass(sampleRate: Int, hz: Double, q: Double) = design(sampleRate, hz, q, 2)

    private fun design(sampleRate: Int, hz: Double, q: Double, kind: Int): Biquad {
        val w = 2 * PI * hz / sampleRate
        val alpha = sin(w) / (2 * q)
        val c = cos(w)
        val a0 = 1 + alpha
        when (kind) {
            0 -> { b0 = ((1 - c) / 2 / a0).toFloat(); b1 = ((1 - c) / a0).toFloat(); b2 = b0 }
            1 -> { b0 = ((1 + c) / 2 / a0).toFloat(); b1 = (-(1 + c) / a0).toFloat(); b2 = b0 }
            else -> { b0 = (alpha / a0).toFloat(); b1 = 0f; b2 = (-alpha / a0).toFloat() }
        }
        a1 = (-2 * c / a0).toFloat()
        a2 = ((1 - alpha) / a0).toFloat()
        z1 = 0f; z2 = 0f
        return this
    }

    fun process(x: Float): Float {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }
}

/**
 * The haptic designer. Runs on the audio thread, writes a haptic amplitude track (one value per
 * 10 ms of media time) that [FourDRenderer] plays back in sync with the picture.
 */
internal object FourDDirector {
    private const val FRAME_US = 10_000L
    private const val TRACK = 2048 // 20 s of track
    private const val FLOOR_DB = -70f

    @Volatile var listening = false
        private set
    @Volatile var lastAudioWallMs = 0L
        private set

    // The haptic track, keyed by 10 ms media frame.
    private val trackFrame = LongArray(TRACK) { Long.MIN_VALUE }
    private val trackAmp = FloatArray(TRACK)

    fun amplitudeAt(frame: Long): Float {
        val slot = Math.floorMod(frame, TRACK.toLong()).toInt()
        return if (trackFrame[slot] == frame) trackAmp[slot] else 0f
    }

    private fun write(frame: Long, amp: Float) {
        val slot = Math.floorMod(frame, TRACK.toLong()).toInt()
        if (trackFrame[slot] != frame) {
            trackFrame[slot] = frame
            trackAmp[slot] = amp
        } else {
            trackAmp[slot] = max(trackAmp[slot], amp)
        }
    }

    // ---- What the engine is doing, for the bottom screen ----
    data class Status(
        val source: String = "Waiting for audio",
        val dialogue: Float = 0f,
        val music: Float = 0f,
        val lastCue: String? = null,
        val cues: Int = 0,
        val skipped: Int = 0,
    )
    private val mutableStatus = MutableStateFlow(Status())
    val status: StateFlow<Status> = mutableStatus.asStateFlow()
    private var statusWallMs = 0L

    fun setListening(on: Boolean) {
        listening = on
        if (!on) clearTrack()
    }

    // ---- Audio layout and filters ----
    private var channels = 0
    private var sampleRate = 0
    private var lfeIndex = -1
    private var centerIndex = -1
    private var felt = Biquad(); private var felt2 = Biquad()
    private var speech = Biquad()
    private var high = Biquad()

    fun onFormat(channelCount: Int, rate: Int) {
        channels = channelCount
        sampleRate = rate
        // Android / ExoPlayer order: FL FR FC LFE BL BR (SL SR).
        lfeIndex = if (channelCount >= 6) 3 else -1
        centerIndex = if (channelCount >= 3) 2 else -1
        if (rate > 0) {
            val feltHz = if (lfeIndex >= 0) 120.0 else 90.0
            felt = Biquad().lowPass(rate, feltHz)
            felt2 = Biquad().lowPass(rate, feltHz)
            speech = Biquad().bandPass(rate, 1_000.0, 0.6)
            high = Biquad().highPass(rate, 2_500.0)
        }
        resetAnalysis()
    }

    fun onSeek() = resetAnalysis()

    // ---- Per-frame accumulators ----
    private var frameIndex = Long.MIN_VALUE
    private var accFelt = 0.0; private var accSpeech = 0.0; private var accFull = 0.0; private var accHigh = 0.0
    private var accCenter = 0.0; private var accFront = 0.0; private var accCount = 0

    // ---- Context, in dB ----
    private var feltBase = -60f     // ambient bass level (~8 s)
    private var fullBase = -40f     // scene loudness (~20 s)
    private var feltFast = FLOOR_DB
    private var feltSlow = FLOOR_DB
    private var highSlow = FLOOR_DB
    private var prevFull = FLOOR_DB
    private var dialogue = 0f
    private var music = 0f
    private val onsetEnv = FloatArray(600) // 6 s of onset strength for rhythm detection
    private var onsetPos = 0
    private var framesSinceRhythm = 0

    // Recent frames, for looking back when a cue is confirmed.
    private val histFrame = LongArray(64) { Long.MIN_VALUE }
    private val histFelt = FloatArray(64)

    // ---- Cue state ----
    private class Candidate(val start: Long, var peakDb: Float, val highRise: Float, val decideAt: Long)
    private var candidate: Candidate? = null
    private var hitStart = Long.MIN_VALUE
    private var hitPeakDb = 0f
    private var hitIntensity = 0f
    private var hitEnd = Long.MIN_VALUE
    private val recentHits = ArrayDeque<Long>()
    private var rumbleFrames = 0
    private var rumbleLevel = 0f
    private var rumbleOnFor = 0
    // Fatigue budget: how many of the last 20 s had any vibration.
    private val activeWindow = BooleanArray(2000)
    private var activePos = 0
    private var activeCount = 0
    // The film's own scale: excess (dB over threshold) of its biggest recent moments.
    private var sceneMaxExcess = 12f
    private var cues = 0
    private var skipped = 0
    private var lastCue: String? = null

    // ---- Hints from outside the audio ----
    @Volatile private var effectHintUntil = 0L
    @Volatile private var musicHintUntil = 0L
    @Volatile private var flashWallMs = 0L

    private val effectWords = Regex(
        "explo|blast|boom|bang|thunder|rumbl|crash|smash|gunshot|gunfire|shots? fire|gun cocks|impact|thud|slam|punch|" +
            "earthquake|quak|engine|roar|growl|crumbl|collaps|shatter|tremor|whoosh|stomp|thump|pound",
        RegexOption.IGNORE_CASE,
    )
    private val musicWords = Regex("♪|♫|music|singing|song|humming", RegexOption.IGNORE_CASE)
    private val bracketed = Regex("[\\[(][^\\])]{2,60}[\\])]")

    /** Subtitle lines on screen; sound descriptions ([explosion], (engine roars), ♪) are hints. */
    fun onSubtitleText(lines: List<String>) {
        if (!listening || lines.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        for (line in lines) {
            if (line.contains('♪') || line.contains('♫')) musicHintUntil = now + 3_000
            for (match in bracketed.findAll(line)) {
                val text = match.value
                if (effectWords.containsMatchIn(text)) effectHintUntil = now + 2_500
                else if (musicWords.containsMatchIn(text)) musicHintUntil = now + 4_000
            }
        }
    }

    /** Ambilight saw a sudden flash on screen (explosion, muzzle flash, lightning). */
    fun onScreenFlash() {
        flashWallMs = SystemClock.elapsedRealtime()
    }

    fun recentFlash(): Boolean = SystemClock.elapsedRealtime() - flashWallMs < 300

    private fun resetAnalysis() {
        frameIndex = Long.MIN_VALUE
        accFelt = 0.0; accSpeech = 0.0; accFull = 0.0; accHigh = 0.0; accCenter = 0.0; accFront = 0.0; accCount = 0
        feltFast = FLOOR_DB; feltSlow = FLOOR_DB; highSlow = FLOOR_DB; prevFull = FLOOR_DB
        candidate = null
        hitEnd = Long.MIN_VALUE
        rumbleFrames = 0; rumbleLevel = 0f; rumbleOnFor = 0
        recentHits.clear()
        clearTrack()
    }

    private fun clearTrack() {
        java.util.Arrays.fill(trackFrame, Long.MIN_VALUE)
    }

    fun analyze(buffer: ByteBuffer, channelCount: Int, rate: Int, isFloat: Boolean, mediaTimeUs: Long) {
        if (channelCount != channels || rate != sampleRate) onFormat(channelCount, rate)
        val data = buffer.duplicate().order(ByteOrder.nativeOrder())
        val bytes = if (isFloat) 4 else 2
        val frames = data.remaining() / (bytes * channelCount)
        if (frames <= 0 || rate <= 0) return
        lastAudioWallMs = SystemClock.elapsedRealtime()
        val start = data.position()
        val usPerSample = 1_000_000.0 / rate
        for (i in 0 until frames) {
            val base = start + i * channelCount * bytes
            fun sample(c: Int): Float = if (isFloat) data.getFloat(base + c * bytes) else data.getShort(base + c * bytes) / 32_768f
            val left = sample(0)
            val right = if (channelCount > 1) sample(1) else left
            val center = if (centerIndex >= 0) sample(centerIndex) else 0f
            // What is felt: the LFE channel when the mix has one, else the deep bass of everything but dialogue.
            val feltIn = if (lfeIndex >= 0) {
                sample(lfeIndex)
            } else {
                var sum = left + right
                for (c in 3 until channelCount) sum += sample(c)
                sum / max(2, channelCount - (if (centerIndex >= 0) 1 else 0))
            }
            val mix = if (centerIndex >= 0) (left + right) * 0.35f + center * 0.5f else (left + right) * 0.5f
            val f = felt2.process(felt.process(feltIn))
            val sp = speech.process(if (centerIndex >= 0) center else mix)
            val hi = high.process(mix)

            val frame = ((mediaTimeUs + (i * usPerSample).toLong()).floorDiv(FRAME_US))
            if (frame != frameIndex) {
                if (frameIndex != Long.MIN_VALUE && accCount > 0) {
                    // A jump (seek, gap) restarts the frame-to-frame features.
                    if (frame < frameIndex || frame - frameIndex > 20) {
                        feltFast = FLOOR_DB; feltSlow = FLOOR_DB; candidate = null
                    }
                    finishFrame(frameIndex)
                }
                frameIndex = frame
                accFelt = 0.0; accSpeech = 0.0; accFull = 0.0; accHigh = 0.0; accCenter = 0.0; accFront = 0.0; accCount = 0
            }
            accFelt += (f * f).toDouble()
            accSpeech += (sp * sp).toDouble()
            accFull += (mix * mix).toDouble()
            accHigh += (hi * hi).toDouble()
            accCenter += (center * center).toDouble()
            accFront += ((left * left + right * right) * 0.5f).toDouble()
            accCount++
        }
    }

    private fun db(sumSquares: Double, count: Int): Float {
        if (count <= 0 || sumSquares <= 0.0) return FLOOR_DB
        return max(FLOOR_DB, (10 * log10(sumSquares / count)).toFloat())
    }

    private fun follow(current: Float, target: Float, ms: Float): Float = current + (target - current) * (1f - exp(-10f / ms))

    private fun finishFrame(frame: Long) {
        val feltDb = db(accFelt, accCount)
        val speechDb = db(accSpeech, accCount)
        val fullDb = db(accFull, accCount)
        val highDb = db(accHigh, accCount)

        // ---- Context ----
        if (fullDb > -60f) fullBase = follow(fullBase, fullDb, 20_000f)
        // The ambient bass level follows down fast and up slowly, so a long boom doesn't become "normal".
        feltBase = if (feltDb < feltBase) follow(feltBase, feltDb, 1_500f) else follow(feltBase, feltDb, 8_000f)
        val feltRiseFast = feltDb > feltFast
        feltFast = if (feltRiseFast) follow(feltFast, feltDb, 5f) else follow(feltFast, feltDb, 60f)
        feltSlow = follow(feltSlow, feltDb, 500f)
        val highRise = highDb - highSlow
        highSlow = follow(highSlow, highDb, 400f)

        // Dialogue: speech-band energy that dominates the mix (in 5.1, a busy centre channel).
        val speechLike = if (centerIndex >= 0) {
            val centerDb = db(accCenter, accCount)
            val frontDb = db(accFront, accCount)
            centerDb > fullBase - 14f && centerDb - frontDb > -3f && speechDb > fullDb - 9f
        } else {
            speechDb > fullDb - 4f && fullDb > fullBase - 14f
        }
        dialogue = if (speechLike) follow(dialogue, 1f, 120f) else follow(dialogue, 0f, 700f)

        // Music: regular onsets (60–200 BPM) over the last 6 s.
        val onset = max(0f, fullDb - prevFull)
        prevFull = fullDb
        onsetEnv[onsetPos] = onset
        onsetPos = (onsetPos + 1) % onsetEnv.size
        if (++framesSinceRhythm >= 50) {
            framesSinceRhythm = 0
            music = follow(music, rhythmStrength(), 1_500f)
        }
        val now = SystemClock.elapsedRealtime()
        val musicHint = now < musicHintUntil
        val effectHint = now < effectHintUntil
        val musicness = if (musicHint) max(music, 0.8f) else music

        val slot = (frame and 63).toInt()
        histFrame[slot] = frame
        histFelt[slot] = feltDb

        // ---- Fatigue budget over the last 20 s ----
        val busy = activeCount / activeWindow.size.toFloat()
        val fatigue = ((busy - 0.25f) / 0.25f).coerceIn(0f, 1f)

        val strength = DualScreenSettings.thunderStrength.value
        val strengthOffset = when (strength) { 1 -> 3f; 3 -> -3f; else -> 0f }

        // ---- The bar a moment has to clear to be felt ----
        var threshold = 11f + strengthOffset
        threshold += 7f * dialogue
        if (musicness > 0.45f) threshold += 12f * musicness
        threshold += 8f * fatigue
        if (lfeIndex >= 0) threshold -= 3f   // the mixers put it there to be felt
        if (effectHint) threshold -= 6f
        val absoluteFloor = if (lfeIndex >= 0) -48f else -42f

        // ---- Onsets: a sharp rise of the felt band ----
        val rise = feltFast - feltSlow
        if (candidate == null && feltRiseFast && rise > 7f && feltDb > absoluteFloor && feltDb - feltBase > 5f &&
            frame - lastHitFrame() > 10
        ) {
            val lead = leadFrames(frame)
            val decide = (lead - 4).coerceIn(2, 12)
            candidate = Candidate(frame, feltDb, highRise, frame + decide)
        }
        candidate?.let { c ->
            c.peakDb = max(c.peakDb, feltDb)
            if (frame >= c.decideAt) {
                candidate = null
                // Bass with no broadband transient is a note, not an impact (unless the mix says LFE).
                val transient = c.highRise > 6f || lfeIndex >= 0 || effectHint
                val excess = c.peakDb - feltBase - (if (transient) 0f else 5f)
                if (excess >= threshold) {
                    startHit(c.start, c.peakDb, excess - threshold, frame)
                } else {
                    skipped++
                }
            }
        }

        // ---- Sustained rumble: deep bass well above ambient for a while, not dialogue or music ----
        val rumbleExcess = feltDb - feltBase
        val rumbleOk = rumbleExcess > 7f && feltDb > absoluteFloor && musicness < 0.45f && dialogue < 0.6f
        rumbleFrames = if (rumbleOk) rumbleFrames + 1 else max(0, rumbleFrames - 2)
        val rumbleTarget = if (rumbleFrames > 40) ((rumbleExcess - 7f) / 15f).coerceIn(0.15f, 0.55f) else 0f
        rumbleLevel = if (rumbleTarget > rumbleLevel) follow(rumbleLevel, rumbleTarget, 300f) else follow(rumbleLevel, rumbleTarget, 400f)
        if (rumbleLevel > 0.05f) rumbleOnFor++ else rumbleOnFor = 0
        // Long rumbles settle to a background texture instead of buzzing at full.
        val rumbleAmp = rumbleLevel * (if (rumbleOnFor > 500) 0.45f else 1f) * (1f - 0.5f * fatigue)
        if (rumbleOnFor == 41) noteCue("Rumble")

        // ---- Hit tail: follow the sound's own decay (a punch is short, an explosion rolls on) ----
        var hitAmp = 0f
        if (frame in hitStart..hitEnd) {
            val sinceStart = frame - hitStart
            val decay = (feltDb - hitPeakDb).coerceAtMost(0f)
            hitAmp = if (sinceStart < 4) hitIntensity else hitIntensity * 10f.pow(decay / 20f)
            if (decay < -18f || sinceStart > 150) {
                if (sinceStart > 45) noteCue("Boom")
                hitEnd = frame - 1
                hitAmp = 0f
            }
        }

        val amp = max(hitAmp, rumbleAmp) * (1f - 0.3f * fatigue)
        if (amp > 0.01f) write(frame, amp)

        // Budget bookkeeping
        val active = amp > 0.05f
        if (activeWindow[activePos]) activeCount--
        activeWindow[activePos] = active
        if (active) activeCount++
        activePos = (activePos + 1) % activeWindow.size

        // The scene's scale slowly forgets old peaks (about 3 minutes).
        sceneMaxExcess = max(8f, sceneMaxExcess - 0.0004f)

        if (now - statusWallMs > 400) {
            statusWallMs = now
            mutableStatus.value = Status(
                source = when {
                    lfeIndex >= 0 -> "${channels}ch · LFE"
                    centerIndex >= 0 -> "${channels}ch · bass"
                    else -> "Stereo · bass"
                },
                dialogue = dialogue,
                music = musicness,
                lastCue = lastCue,
                cues = cues,
                skipped = skipped,
            )
        }
    }

    private fun lastHitFrame(): Long = recentHits.lastOrNull() ?: Long.MIN_VALUE / 2

    /** How far ahead of the speaker this frame is, in frames (the look-ahead we have). */
    private fun leadFrames(frame: Long): Int {
        val now = FourDClock.nowUs() ?: return 12
        return ((frame * FRAME_US - now) / FRAME_US).toInt()
    }

    private fun startHit(start: Long, peakDb: Float, overDb: Float, decidedAt: Long) {
        sceneMaxExcess = max(sceneMaxExcess, overDb)
        // Relative to this film's biggest moments, so the climax hits hardest.
        var intensity = (0.35f + 0.65f * (overDb / sceneMaxExcess)).coerceIn(0.3f, 1f)
        // Rapid fire: each shot in a burst is shorter and a little softer.
        while (recentHits.isNotEmpty() && start - recentHits.first() > 100) recentHits.removeFirst()
        recentHits.addLast(start)
        val burst = recentHits.size >= 3
        if (burst) intensity *= 0.8f
        hitStart = start
        hitPeakDb = peakDb
        hitIntensity = intensity
        hitEnd = start + if (burst) 6 else 150
        // Write the frames we already passed while deciding, so the cue lands on the frame.
        for (frame in start..decidedAt) {
            val slot = (frame and 63).toInt()
            if (histFrame[slot] != frame) continue
            val since = frame - start
            val amp = if (since < 4) intensity else intensity * 10f.pow((histFelt[slot] - peakDb).coerceAtMost(0f) / 20f)
            write(frame, amp)
        }
        noteCue(if (burst) "Burst" else "Hit")
    }

    private fun noteCue(kind: String) {
        cues++
        lastCue = kind
    }

    /** Strength of a steady beat in the onset history, 0–1. */
    private fun rhythmStrength(): Float {
        val n = onsetEnv.size
        var energy = 0.0
        var mean = 0.0
        for (v in onsetEnv) mean += v
        mean /= n
        for (v in onsetEnv) energy += (v - mean) * (v - mean)
        if (energy < 1e-3) return 0f
        var best = 0.0
        for (lag in 30..100) {
            var sum = 0.0
            for (i in 0 until n - lag) {
                val a = onsetEnv[(onsetPos + i) % n] - mean
                val b = onsetEnv[(onsetPos + i + lag) % n] - mean
                sum += a * b
            }
            best = max(best, sum / energy)
        }
        // Normalized autocorrelation; steady music sits around 0.3–0.6, effects and speech below 0.15.
        return ((best - 0.12) / 0.3).coerceIn(0.0, 1.0).toFloat()
    }
}

/**
 * Plays the haptic track on the controller's motors, reading it at the media time being heard.
 * Re-sends a short waveform every 60 ms, each covering the next 120 ms of the track.
 */
internal object FourDRenderer {
    private const val TICK_MS = 60L
    private const val STEP_MS = 20L
    private const val STEPS = 6

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var manager: VibratorManager? = null
    private var vibrator: Vibrator? = null
    private var amplitudeControl = true
    private var wasActive = false

    fun start(context: Context): String? {
        if (thread != null) return null
        if (!findMotors(context)) return "No rumble motor found"
        val newThread = HandlerThread("4d-rumble").also { it.start() }
        thread = newThread
        handler = Handler(newThread.looper).also { it.post(tick) }
        return null
    }

    fun stop() {
        handler?.removeCallbacksAndMessages(null)
        thread?.quitSafely()
        thread = null
        handler = null
        if (wasActive) cancel()
        wasActive = false
    }

    private val tick = object : Runnable {
        override fun run() {
            val h = handler ?: return
            try {
                render()
            } catch (_: Throwable) {
            }
            h.postDelayed(this, TICK_MS)
        }
    }

    private fun render() {
        val now = FourDClock.nowUs()
        if (now == null || !FourDClock.playing) {
            if (wasActive) cancel()
            wasActive = false
            return
        }
        val strength = when (DualScreenSettings.thunderStrength.value) { 1 -> 0.65f; 3 -> 1f; else -> 0.82f }
        val flashBoost = if (FourDDirector.recentFlash()) 1.2f else 1f
        val amps = IntArray(STEPS)
        var any = false
        for (step in 0 until STEPS) {
            val us = now + step * STEP_MS * 1_000L
            val frame = us.floorDiv(10_000L)
            // Peak of the two 10 ms frames this step covers.
            val a = max(FourDDirector.amplitudeAt(frame), FourDDirector.amplitudeAt(frame + 1)) * strength * flashBoost
            amps[step] = if (a < 0.03f) 0 else (45 + 210 * a.coerceAtMost(1f)).toInt().coerceIn(1, 255)
            if (amps[step] > 0) any = true
        }
        if (!any) {
            if (wasActive) cancel()
            wasActive = false
            return
        }
        wasActive = true
        val timings = LongArray(STEPS) { STEP_MS }
        val effect = if (amplitudeControl) {
            VibrationEffect.createWaveform(timings, amps, -1)
        } else {
            // On/off motors: pulse density stands in for strength.
            val onOff = IntArray(STEPS) { i -> if (amps[i] > 160 || (amps[i] > 0 && i % 2 == 0)) 255 else 0 }
            VibrationEffect.createWaveform(timings, onOff, -1)
        }
        vibrate(effect)
    }

    private fun vibrate(effect: VibrationEffect) {
        val m = manager
        if (m != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            m.vibrate(CombinedVibration.createParallel(effect))
        } else {
            vibrator?.vibrate(effect)
        }
    }

    private fun cancel() {
        runCatching {
            val m = manager
            if (m != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) m.cancel() else vibrator?.cancel()
        }
    }

    /** The controller's motors when Android exposes them as a gamepad, otherwise the device's. */
    private fun findMotors(context: Context): Boolean {
        manager = null
        vibrator = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            for (id in InputDevice.getDeviceIds()) {
                val device = InputDevice.getDevice(id) ?: continue
                if (device.sources and InputDevice.SOURCE_GAMEPAD != InputDevice.SOURCE_GAMEPAD) continue
                val padManager = device.vibratorManager
                if (padManager.vibratorIds.isNotEmpty()) {
                    manager = padManager
                    amplitudeControl = padManager.defaultVibrator.hasAmplitudeControl()
                    return true
                }
            }
            val system = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            if (system != null && system.defaultVibrator.hasVibrator()) {
                manager = system
                amplitudeControl = system.defaultVibrator.hasAmplitudeControl()
                return true
            }
            return false
        }
        @Suppress("DEPRECATION")
        val legacy = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        if (legacy?.hasVibrator() != true) return false
        vibrator = legacy
        amplitudeControl = legacy.hasAmplitudeControl()
        return true
    }

    fun motorDescription(): String = when {
        manager == null && vibrator == null -> "no motor"
        amplitudeControl -> "variable-strength motor"
        else -> "on/off motor"
    }
}
