package com.nuvio.tv.thor.effects

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The picture's light, read from the video on the top screen many times a second: the colours at its left and right
 * edges, its overall colour and brightness, and a pulse on sudden flashes. The joystick rings show the edges
 * ([JoystickLights]); the bottom screen's watch-party theater lights its room and its characters with the rest.
 *
 * Runs while the app's window is in front ([attach] / [detach], from [com.nuvio.tv.thor.ThorDevice]); reads only while
 * a video surface is on screen.
 */
object Ambilight {
    /** The light of one moment of the picture. Colours are ARGB ints; [brightness] and [pulse] 0..1. */
    data class Light(val left: Int, val right: Int, val average: Int, val brightness: Float, val pulse: Float)

    private const val PREFS = "nuvio_thor_effects"
    private const val W = 48
    private const val H = 27
    private const val EDGE = 8
    private const val VIDEO_MS = 40L
    private const val IDLE_MS = 600L
    private const val SMOOTH = 0.35f

    private val handler = Handler(Looper.getMainLooper())
    private var activity: Activity? = null
    private var bitmap: Bitmap? = null
    private var smoothed: FloatArray? = null
    private var lastLuma = 0f
    private var running = false
    private var showing = false

    private val _light = MutableStateFlow<Light?>(null)
    /** The picture's light now; null while no video plays. */
    val light: StateFlow<Light?> = _light.asStateFlow()

    private val _rings = MutableStateFlow(true)
    /** The joystick rings follow the picture (Ambilight); on unless turned off. */
    val rings: StateFlow<Boolean> = _rings.asStateFlow()

    fun setRings(context: Context, on: Boolean) {
        _rings.value = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("rings", on).apply()
        if (!on) JoystickLights.restore()
    }

    fun attach(host: Activity) {
        activity = host
        _rings.value = host.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("rings", true)
        JoystickLights.prepare()
        if (!running) {
            running = true
            handler.post(tick)
        }
    }

    fun detach(host: Activity) {
        if (activity !== host) return
        running = false
        handler.removeCallbacks(tick)
        activity = null
        stopShowing()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            sample()
        }
    }

    private fun next(ms: Long) { if (running) handler.postDelayed(tick, ms) }

    private fun stopShowing() {
        if (_light.value != null) _light.value = null
        smoothed = null
        if (showing) { showing = false; JoystickLights.restore() }
    }

    private fun sample() {
        val host = activity ?: return
        val video = videoSurfaces(host.window?.decorView).firstOrNull()
        if (video == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            stopShowing()
            return next(IDLE_MS)
        }
        val target = bitmap ?: Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { bitmap = it }
        try {
            when (video) {
                is TextureView -> { video.getBitmap(target); process(target); next(VIDEO_MS) }
                is SurfaceView -> if (video.holder.surface?.isValid == true) {
                    PixelCopy.request(video, target, { result ->
                        if (result == PixelCopy.SUCCESS) process(target)
                        next(VIDEO_MS)
                    }, handler)
                } else next(IDLE_MS)
                else -> next(IDLE_MS)
            }
        } catch (_: RuntimeException) {
            next(IDLE_MS)
        }
    }

    /** The edges, the whole and a flash, smoothed so the lights glide instead of flicker. */
    private fun process(frame: Bitmap) {
        val px = IntArray(W * H)
        frame.getPixels(px, 0, W, 0, 0, W, H)
        // Black bars carry no light: rows that are all but black are left out.
        val rows = (0 until H).filter { y -> (0 until W).any { x -> luma(px[y * W + x]) > 0.05f } }.ifEmpty { (0 until H).toList() }
        fun average(columns: IntRange): FloatArray {
            var r = 0f; var g = 0f; var b = 0f; var n = 0
            for (y in rows) for (x in columns) { val c = px[y * W + x]; r += Color.red(c); g += Color.green(c); b += Color.blue(c); n++ }
            return floatArrayOf(r / n, g / n, b / n)
        }
        val now = average(0 until EDGE) + average(W - EDGE until W) + average(0 until W)
        val prev = smoothed
        val s = if (prev == null) now else FloatArray(now.size) { i -> prev[i] + (now[i] - prev[i]) * SMOOTH }
        smoothed = s
        fun color(i: Int) = Color.rgb(s[i].toInt(), s[i + 1].toInt(), s[i + 2].toInt())
        val luma = (0.2126f * now[6] + 0.7152f * now[7] + 0.0722f * now[8]) / 255f
        val pulse = ((luma - lastLuma) * 4f).coerceIn(0f, 1f)
        if (luma - lastLuma > 0.18f && luma > 0.35f) FourDDirector.onScreenFlash()
        lastLuma = lastLuma + (luma - lastLuma) * 0.25f
        val light = Light(color(0), color(3), color(6), luma, pulse)
        _light.value = light
        val flashing = android.os.SystemClock.uptimeMillis() < flashUntil
        if (flashing) {
            showing = true
            JoystickLights.show(flashColor, flashColor)
        } else if (_rings.value) {
            showing = true
            JoystickLights.show(vivid(light.left), vivid(light.right))
        } else if (showing) {
            showing = false
            JoystickLights.restore()
        }
    }

    @Volatile private var flashUntil = 0L
    @Volatile private var flashColor = Color.WHITE

    /**
     * The joystick rings flash [color] for [ms] (a watch-party reaction, someone arriving), then go back to the picture.
     * Shown even with nothing playing; not while the rings are set to the user's own colour.
     */
    fun flash(color: Int, ms: Long = 450L) {
        if (!_rings.value) return
        flashColor = color
        flashUntil = android.os.SystemClock.uptimeMillis() + ms
        JoystickLights.show(color, color)
        handler.postDelayed({
            if (android.os.SystemClock.uptimeMillis() >= flashUntil && _light.value == null) JoystickLights.restore()
        }, ms + 30)
    }

    private fun luma(c: Int) = (0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)) / 255f

    /** LEDs look washed out with screen colours as they are: more saturation, a floor so dark scenes still glow. */
    private fun vivid(c: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[1] = (hsv[1] * 1.35f).coerceAtMost(1f)
        hsv[2] = (hsv[2] * 1.15f).coerceIn(0.06f, 1f)
        return Color.HSVToColor(hsv)
    }

    /** Video surfaces covering a good part of the screen, the likeliest first; subtitle layers left out. */
    private fun videoSurfaces(root: View?): List<View> {
        root ?: return emptyList()
        val rootArea = (root.width.toLong() * root.height).coerceAtLeast(1L)
        val found = ArrayList<View>()
        fun walk(view: View) {
            if (!view.isShown) return
            if (view is SurfaceView || view is TextureView) {
                val name = view.javaClass.name.lowercase()
                if (view.width.toLong() * view.height * 4 >= rootArea && !name.contains("subtitle") && !name.contains(".ass") && !name.contains("libass")) found += view
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(root)
        return found.sortedWith(
            compareBy<View>({ if (it.javaClass == SurfaceView::class.java || it.javaClass == TextureView::class.java) 0 else 1 })
                .thenByDescending { it.width.toLong() * it.height },
        )
    }
}
