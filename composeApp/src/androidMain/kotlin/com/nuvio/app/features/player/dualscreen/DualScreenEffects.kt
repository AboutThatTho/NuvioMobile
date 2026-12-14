package com.nuvio.app.features.player.dualscreen

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.audiofx.Visualizer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.InputDevice
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/** Turns the Thor features on and off and starts or stops what they need. */
internal object DualScreenFeatures {
    const val AUDIO_PERMISSION_REQUEST = 7111

    private var activity: Activity? = null

    fun attach(host: Activity) {
        activity = host
        refreshAll()
    }

    fun detach(host: Activity) {
        if (activity !== host) return
        activity = null
        Thunder.stop()
        RingEffects.refresh()
    }

    fun toggle(feature: DualScreenSettings.Feature) {
        val on = !DualScreenSettings.isOn(feature)
        DualScreenSettings.setFeature(feature, on)
        refreshAll()
    }

    /** Called when playback starts or stops, a feature changes, or a permission is answered. */
    fun refreshAll() {
        Ambilight.setGlowEverywhere(DualScreenSettings.isOn(DualScreenSettings.Feature.GlowEverywhere))
        RingEffects.refresh()
        activity?.let { Thunder.refresh(it) }
    }

    /** Only the basic (libmpv) rumble needs this; the cinema engine hears the player directly. */
    fun requestAudioPermissionIfNeeded() {
        val host = activity ?: return
        if (ContextCompat.checkSelfPermission(host, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(host, arrayOf(Manifest.permission.RECORD_AUDIO), AUDIO_PERMISSION_REQUEST)
        }
    }
}

/**
 * Joystick ring effects while something plays: the rings travel through colors as the episode
 * goes on (or follow Ambilight when it's on), breathe slowly while paused, and flash twice when
 * Skip intro or the next episode comes up.
 */
internal object RingEffects {
    private const val FRAME_MS = 60L
    private const val BREATH_MS = 3_200.0
    private const val FLASH_MS = 900L

    private val handler = Handler(Looper.getMainLooper())
    @Volatile
    var running = false
        private set
    private var flashUntil = 0L
    private var lastSkip: String? = null
    private var lastNext: String? = null

    fun refresh() {
        val want = DualScreenSettings.isOn(DualScreenSettings.Feature.RingEffects) && DualScreenBridge.state.value != null
        if (want && !running) {
            running = true
            lastSkip = null
            lastNext = null
            handler.post(frame)
        } else if (!want && running) {
            running = false
            handler.removeCallbacks(frame)
            if (!Ambilight.isSampling()) JoystickLights.restore()
        }
    }

    private val frame = object : Runnable {
        override fun run() {
            if (!running) return
            val state = DualScreenBridge.state.value
            if (state == null) {
                refresh()
                return
            }
            val now = SystemClock.uptimeMillis()
            if ((state.skipLabel != null && lastSkip == null) || (state.nextEpisodeLabel != null && lastNext == null)) {
                flashUntil = now + FLASH_MS
            }
            lastSkip = state.skipLabel
            lastNext = state.nextEpisodeLabel

            val ambient = if (Ambilight.enabled.value) Ambilight.colors.value else null
            val fraction = if (state.durationMs > 0L) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
            var left = ambient?.ringLeft?.first ?: journeyColor(fraction)
            var right = ambient?.ringRight?.first ?: journeyColor(fraction)
            // Playing with Ambilight: each ring half takes the colour nearest to it.
            if (ambient != null && now >= flashUntil && state.isPlaying) {
                JoystickLights.showHalves(
                    LinearColor.forLed(ambient.ringLeft.first),
                    LinearColor.forLed(ambient.ringLeft.second),
                    LinearColor.forLed(ambient.ringRight.first),
                    LinearColor.forLed(ambient.ringRight.second),
                )
                handler.postDelayed(this, FRAME_MS)
                return
            }

            if (now < flashUntil) {
                // Two quick white flashes.
                val phase = ((FLASH_MS - (flashUntil - now)) / 150L) % 2L
                if (phase == 0L) {
                    left = Color.WHITE
                    right = Color.WHITE
                }
            } else if (!state.isPlaying && !state.isLoading) {
                val wave = 0.5 + 0.5 * sin(2 * PI * (now % BREATH_MS.toLong()) / BREATH_MS)
                val level = (0.12 + 0.88 * wave).toFloat()
                left = scale(left, level)
                right = scale(right, level)
            }
            JoystickLights.show(left, right)
            handler.postDelayed(this, FRAME_MS)
        }
    }

    /** Cyan at the start of an episode, through blue and violet, to warm orange near the end. */
    private fun journeyColor(fraction: Float): Int {
        val hue = (190f + 200f * fraction) % 360f
        return Color.HSVToColor(floatArrayOf(hue, 0.85f, 1f))
    }

    private fun scale(color: Int, level: Float): Int = Color.rgb(
        (Color.red(color) * level).toInt(),
        (Color.green(color) * level).toInt(),
        (Color.blue(color) * level).toInt(),
    )
}

/**
 * 4D Rumble. With the ExoPlayer engine it runs the cinema engine ([FourDDirector] and
 * [FourDRenderer]). With libmpv, whose audio it can't hear directly, it falls back to [BasicRumble].
 */
internal object Thunder {
    private val main = Handler(Looper.getMainLooper())
    private var context: Context? = null
    private var running = false
    private var basic = false
    private var startedAtMs = 0L

    private val mutableStatus = MutableStateFlow("Off")
    val status: StateFlow<String> = mutableStatus.asStateFlow()

    fun refresh(host: Context) {
        context = host.applicationContext
        val playing = DualScreenBridge.state.value != null
        // 4D lighting reads the same engine, so it listens for either.
        FourDDirector.setListening(playing && (DualScreenSettings.isOn(DualScreenSettings.Feature.Thunder) || lightingWantsEngine()))
        val want = DualScreenSettings.isOn(DualScreenSettings.Feature.Thunder) && playing
        if (!want) {
            stop()
            mutableStatus.value = if (DualScreenSettings.isOn(DualScreenSettings.Feature.Thunder)) "Waiting for a video" else "Off"
            return
        }
        if (running) {
            if (basic) BasicRumble.refresh(host)
            return
        }
        running = true
        basic = false
        startedAtMs = SystemClock.elapsedRealtime()
        FourDDirector.setListening(true)
        FourDRenderer.start(host)?.let { problem ->
            mutableStatus.value = problem
            return
        }
        main.removeCallbacks(statusTick)
        main.post(statusTick)
    }

    fun stop() {
        main.removeCallbacks(statusTick)
        if (running) {
            if (!lightingWantsEngine()) FourDDirector.setListening(false)
            FourDRenderer.stop()
            BasicRumble.stop()
        }
        running = false
        basic = false
    }

    private fun lightingWantsEngine(): Boolean =
        DualScreenSettings.isOn(DualScreenSettings.Feature.FourDLighting) && Ambilight.enabled.value &&
            DualScreenBridge.state.value != null

    private val statusTick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = SystemClock.elapsedRealtime()
            val heardRecently = now - FourDDirector.lastAudioWallMs < 3_000
            val playing = DualScreenBridge.state.value?.isPlaying == true
            if (!basic && !heardRecently && playing && now - startedAtMs > 5_000) {
                // No audio reached the cinema engine: this is libmpv. Use the basic listener.
                basic = true
                FourDRenderer.stop()
                FourDDirector.setListening(false)
                DualScreenFeatures.requestAudioPermissionIfNeeded()
                context?.let { BasicRumble.refresh(it) }
            }
            mutableStatus.value = if (basic) {
                "Basic mode (libmpv player): ${BasicRumble.status.value}. Switch to ExoPlayer for the full 4D engine."
            } else {
                val s = FourDDirector.status.value
                buildString {
                    append("Cinema engine · ").append(s.source)
                    append(" · ").append(FourDRenderer.motorDescription())
                    s.lastCue?.let { append(" · last: ").append(it) }
                    append("\n").append(s.cues).append(" felt, ").append(s.skipped).append(" held back")
                    append(" · dialogue ").append((s.dialogue * 100).toInt()).append("%")
                    append(" · music ").append((s.music * 100).toInt()).append("%")
                }
            }
            main.postDelayed(this, 500)
        }
    }
}

internal object BasicRumble {
    private const val BASS_TOP_HZ = 150f
    private const val GAP_MS = 140L

    private var visualizer: Visualizer? = null
    private var vibrator: Vibrator? = null
    private var average = 0f
    private var lastRumble = 0L

    private val mutableStatus = MutableStateFlow("Off")
    val status: StateFlow<String> = mutableStatus.asStateFlow()

    fun refresh(context: Context) {
        val want = DualScreenSettings.isOn(DualScreenSettings.Feature.Thunder) && DualScreenBridge.state.value != null
        if (!want) {
            stop()
            mutableStatus.value = "Off"
            return
        }
        if (visualizer != null) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            mutableStatus.value = "Needs the audio permission (turn 4D Rumble off and on to be asked again)"
            return
        }
        vibrator = findVibrator(context)
        if (vibrator?.hasVibrator() != true) {
            mutableStatus.value = "No rumble motor found"
            return
        }
        visualizer = try {
            Visualizer(0).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
                setDataCaptureListener(listener, Visualizer.getMaxCaptureRate(), false, true)
                enabled = true
            }
        } catch (error: Throwable) {
            mutableStatus.value = "Can't listen to the audio here (${error.javaClass.simpleName})"
            null
        }
        if (visualizer != null) mutableStatus.value = "Listening"
    }

    fun stop() {
        visualizer?.let { runCatching { it.enabled = false; it.release() } }
        visualizer = null
        average = 0f
    }

    private val listener = object : Visualizer.OnDataCaptureListener {
        override fun onWaveFormDataCapture(visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int) = Unit

        override fun onFftDataCapture(visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int) {
            fft ?: return
            val state = DualScreenBridge.state.value ?: return
            if (!state.isPlaying) return
            // samplingRate is in milliHertz; bin k covers k * rate / captureSize.
            val binHz = (samplingRate / 1000f) / fft.size
            val topBin = (BASS_TOP_HZ / binHz).toInt().coerceIn(1, fft.size / 2 - 1)
            var energy = 0f
            for (bin in 1..topBin) {
                energy += hypot(fft[2 * bin].toFloat(), fft[2 * bin + 1].toFloat())
            }
            energy /= topBin
            average = if (average == 0f) energy else average * 0.94f + energy * 0.06f

            val strength = DualScreenSettings.thunderStrength.value
            val threshold = when (strength) {
                1 -> 1.9f
                3 -> 1.35f
                else -> 1.6f
            }
            val now = SystemClock.uptimeMillis()
            if (energy > 6f && energy > average * threshold && now - lastRumble > GAP_MS) {
                lastRumble = now
                val punch = ((energy / average.coerceAtLeast(1f)) - 1f).coerceIn(0f, 2f) / 2f
                val amplitude = ((60 + 195 * punch) * (0.55f + 0.225f * strength)).toInt().coerceIn(1, 255)
                val duration = (35 + 70 * punch).toLong()
                rumble(duration, amplitude)
                mutableStatus.value = "Listening · last hit ${(punch * 100).toInt()}%"
            }
        }
    }

    private fun rumble(durationMs: Long, amplitude: Int) {
        val motor = vibrator ?: return
        val effect = if (motor.hasAmplitudeControl()) {
            VibrationEffect.createOneShot(durationMs, amplitude)
        } else {
            VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        runCatching { motor.vibrate(effect) }
    }

    /** The controller's rumble motors when Android exposes them, otherwise the device's. */
    private fun findVibrator(context: Context): Vibrator? {
        for (id in InputDevice.getDeviceIds()) {
            val device = InputDevice.getDevice(id) ?: continue
            if (device.sources and InputDevice.SOURCE_GAMEPAD != InputDevice.SOURCE_GAMEPAD) continue
            val padVibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                device.vibratorManager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                device.vibrator
            }
            if (padVibrator.hasVibrator()) return padVibrator
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }
}


/**
 * 4D lighting: the 4D engine's hits, booms and bursts (and flashes Ambilight sees on screen) light
 * the joystick rings up and swell the bottom screen's glow, in step with the sound.
 */
internal object FourDLighting {
    /** 0 calm … 1 at the peak of a hit or a flash, right now. */
    fun level(): Float {
        val flash = if (FourDDirector.recentFlash()) 1f else 0f
        val nowUs = FourDClock.nowUs() ?: return flash
        val frame = nowUs.floorDiv(10_000L)
        val hit = maxOf(FourDDirector.amplitudeAt(frame), FourDDirector.amplitudeAt(frame + 1))
        return maxOf(hit, flash).coerceIn(0f, 1f)
    }

    /** A ring colour lit by [pulse]: brighter, and toward white at the top of a hit. */
    fun apply(color: Int, pulse: Float): Int {
        if (pulse <= 0.02f) return color
        val toWhite = (pulse - 0.5f).coerceAtLeast(0f) * 0.9f
        val gain = 1f + pulse * 0.8f
        fun ch(v: Int) = ((v * gain) * (1 - toWhite) + 255f * toWhite).toInt().coerceIn(0, 255)
        return Color.rgb(ch(Color.red(color)), ch(Color.green(color)), ch(Color.blue(color)))
    }
}
