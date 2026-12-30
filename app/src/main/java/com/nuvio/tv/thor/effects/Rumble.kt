package com.nuvio.tv.thor.effects

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 4D Rumble on the Thor: the film's sound (explosions, thunder, engines, impacts) felt in the handheld's motors, in
 * time with the picture ([FourDDirector] reads the audio as it is heard, [FourDRenderer] plays it on the motors). Off,
 * light, normal or strong; also short taps for watch-party moments ([tap]).
 */
object Rumble {
    private const val PREFS = "nuvio_thor_effects"
    private val _strength = MutableStateFlow(2)
    /** 0 off, 1 light, 2 normal, 3 strong. */
    val strength: StateFlow<Int> = _strength.asStateFlow()
    private var context: Context? = null
    private var playing = false

    fun init(app: Context) {
        context = app
        _strength.value = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("rumble", 2).coerceIn(0, 3)
    }

    fun setStrength(value: Int) {
        val v = value.coerceIn(0, 3)
        _strength.value = v
        context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putInt("rumble", v)?.apply()
        update()
    }

    /** A player opened or closed. */
    fun playerOpen(open: Boolean) {
        playing = open
        update()
    }

    private fun update() {
        val ctx = context ?: return
        val on = playing && _strength.value > 0
        FourDDirector.setListening(on)
        if (on) FourDRenderer.start(ctx) else FourDRenderer.stop()
    }

    /** A short tap (someone arrived, a reaction): [strong] for a bigger moment. Not while rumble is off. */
    fun tap(strong: Boolean = false) {
        val ctx = context ?: return
        if (_strength.value == 0) return
        runCatching {
            val effect = android.os.VibrationEffect.createWaveform(
                if (strong) longArrayOf(0, 40, 60, 70) else longArrayOf(0, 35),
                if (strong) intArrayOf(0, 200, 0, 255) else intArrayOf(0, 150),
                -1,
            )
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager)?.defaultVibrator?.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator)?.vibrate(effect)
            }
        }
    }
}
