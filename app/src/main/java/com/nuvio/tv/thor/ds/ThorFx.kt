package com.nuvio.tv.thor.ds

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Short moments for the watch-party theater: the joystick rings flash a colour, the motors tap. */
internal object ThorFx {
    private val handler = Handler(Looper.getMainLooper())

    /** The rings show [color] for [ms], then go back to the picture (or the user's own colour). */
    fun flash(color: Int, ms: Long = 450L) {
        if (!Ambilight.enabled.value && !DualScreenSettings.isOn(DualScreenSettings.Feature.RingEffects)) return
        JoystickLights.holdUntil = SystemClock.uptimeMillis() + ms
        JoystickLights.showHalves(color, color, color, color, force = true)
        handler.postDelayed({
            if (SystemClock.uptimeMillis() >= JoystickLights.holdUntil && Ambilight.colors.value == null && !RingEffects.running) {
                JoystickLights.restore()
            }
        }, ms + 40)
    }

    /** A tap on the motors ([strong]: someone arrived); not while 4D Rumble is off. */
    fun tap(context: Context, strong: Boolean = false) {
        if (!DualScreenSettings.isOn(DualScreenSettings.Feature.Thunder)) return
        runCatching {
            val effect = VibrationEffect.createWaveform(
                if (strong) longArrayOf(0, 40, 60, 70) else longArrayOf(0, 35),
                if (strong) intArrayOf(0, 200, 0, 255) else intArrayOf(0, 150),
                -1,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator?.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.vibrate(effect)
            }
        }
    }
}

/**
 * Cinema view: the bottom screen shows only the theater, nothing else on it (B or Exit leave). Opened from the remote's
 * header, the Theater tab and the home screen.
 */
internal object CinemaView {
    private val mutableOn = kotlinx.coroutines.flow.MutableStateFlow(false)
    val on: kotlinx.coroutines.flow.StateFlow<Boolean> = mutableOn

    fun open() { mutableOn.value = true }
    fun close() { mutableOn.value = false }
}
