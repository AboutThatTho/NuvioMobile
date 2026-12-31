package com.nuvio.tv.thor.ds

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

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
    /** The theater fills the bottom screen (with its controls, or as cinema view). */
    val on: kotlinx.coroutines.flow.StateFlow<Boolean> = mutableOn
    private val mutableDocked = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** The theater with its reactions and buttons below (else cinema view: the room alone). */
    val docked: kotlinx.coroutines.flow.StateFlow<Boolean> = mutableDocked
    private val mutableGlow = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** Glow instead of the theater: the picture carrying on below the top screen, as a TV's ambilight on the wall. */
    val glow: kotlinx.coroutines.flow.StateFlow<Boolean> = mutableGlow
    /** Cinema view's buttons, brought back by a tap or A (uptime ms; 0 hidden). */
    val reveal = kotlinx.coroutines.flow.MutableStateFlow(0L)

    /** Cinema view: the room alone, the whole screen. */
    fun open() { mutableDocked.value = false; mutableOn.value = true }
    /** The watch party's theater, with its controls. */
    fun openTheater() { mutableDocked.value = true; mutableGlow.value = false; mutableOn.value = true }
    fun close() { mutableOn.value = false; com.nuvio.tv.thor.theater.TheaterUi.reset() }
    fun toggleGlow() { mutableGlow.value = !mutableGlow.value }
    fun showControls() { reveal.value = android.os.SystemClock.uptimeMillis() }
}

/** Cinema view's Glow: nothing on screen but the light of the film, spilling down from the top screen. */
@androidx.compose.runtime.Composable
internal fun CinemaGlow(onTap: () -> Unit) {
    val colors by Ambilight.colors.collectAsState()
    val strip by Ambilight.ambientStrip.collectAsState()
    androidx.compose.runtime.DisposableEffect(Unit) {
        Ambilight.theaterOpen = true
        onDispose { Ambilight.theaterOpen = false }
    }
    androidx.compose.foundation.layout.Box(
        androidx.compose.ui.Modifier.fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black)
            .ambilightGlow(colors)
            .pointerInput(Unit) { detectTapGestures { onTap() } },
    ) {
        strip?.let { AmbientPicture(it) }
    }
}
