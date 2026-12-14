package com.nuvio.app.features.player.dualscreen

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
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
import java.io.File
import java.util.concurrent.Executors

/** Colors taken from the main screen: across its bottom edge, and its left and right sides. */
internal data class AmbiColors(
    val edge: List<Int>,
    val left: Int,
    val right: Int,
)

/**
 * Ambilight: samples what's on the main screen a few times a second while a video plays, so
 * the second screen can glow with it and the joystick lights can match it.
 */
internal object Ambilight {
    private const val PREFS = "nuvio_dual_screen"
    private const val KEY_ENABLED = "ambilight_enabled"
    private const val SAMPLE_MS = 120L
    private const val SAMPLE_WIDTH = 32
    private const val SAMPLE_HEIGHT = 18
    private const val EDGE_COLUMNS = 8
    private const val SMOOTHING = 0.35f

    private val handler = Handler(Looper.getMainLooper())
    private var prefs: SharedPreferences? = null
    private var activity: Activity? = null
    private var active = false
    private var running = false
    private var bitmap: Bitmap? = null
    private var smoothed: FloatArray? = null

    private val mutableEnabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = mutableEnabled.asStateFlow()

    private val mutableColors = MutableStateFlow<AmbiColors?>(null)
    val colors: StateFlow<AmbiColors?> = mutableColors.asStateFlow()

    fun initialize(context: Context) {
        if (prefs != null) return
        val loaded = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = loaded
        mutableEnabled.value = loaded.getBoolean(KEY_ENABLED, false)
    }

    fun toggle() = setEnabled(!enabled.value)

    fun setEnabled(on: Boolean) {
        mutableEnabled.value = on
        prefs?.edit()?.putBoolean(KEY_ENABLED, on)?.apply()
        if (on) JoystickLights.prepare() else JoystickLights.restore()
        refresh()
    }

    fun attach(host: Activity) {
        activity = host
        refresh()
    }

    fun detach(host: Activity) {
        if (activity !== host) return
        activity = null
        refresh()
    }

    /** Sampling runs only while a video plays and Ambilight is on. */
    fun setVideoActive(playing: Boolean) {
        active = playing
        refresh()
    }

    private fun refresh() {
        val shouldRun = enabled.value && active && activity != null
        if (shouldRun && !running) {
            running = true
            handler.post(sampleRunnable)
        } else if (!shouldRun && running) {
            running = false
            handler.removeCallbacks(sampleRunnable)
            smoothed = null
            mutableColors.value = null
            JoystickLights.restore()
        }
    }

    private val sampleRunnable = Runnable { sample() }

    private fun scheduleNext() {
        if (running) handler.postDelayed(sampleRunnable, SAMPLE_MS)
    }

    private fun sample() {
        if (!running) return
        val host = activity ?: return scheduleNext()
        val target = bitmap ?: Bitmap.createBitmap(SAMPLE_WIDTH, SAMPLE_HEIGHT, Bitmap.Config.ARGB_8888).also { bitmap = it }
        val video = findVideoView(host.window?.decorView)
        try {
            when (video) {
                is TextureView -> {
                    video.getBitmap(target)
                    process(target)
                    scheduleNext()
                }
                is SurfaceView -> {
                    if (video.holder.surface?.isValid == true) {
                        PixelCopy.request(video, target, { result ->
                            if (result == PixelCopy.SUCCESS) process(target)
                            scheduleNext()
                        }, handler)
                    } else {
                        scheduleNext()
                    }
                }
                else -> {
                    val window = host.window
                    if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        PixelCopy.request(window, target, { result ->
                            if (result == PixelCopy.SUCCESS) process(target)
                            scheduleNext()
                        }, handler)
                    } else {
                        scheduleNext()
                    }
                }
            }
        } catch (_: RuntimeException) {
            scheduleNext()
        }
    }

    /** The biggest visible video surface, if it covers a good part of the screen. */
    private fun findVideoView(root: View?): View? {
        root ?: return null
        val rootArea = (root.width.toLong() * root.height).coerceAtLeast(1L)
        var best: View? = null
        var bestArea = 0L
        fun walk(view: View) {
            if (!view.isShown) return
            if (view is SurfaceView || view is TextureView) {
                val area = view.width.toLong() * view.height
                if (area > bestArea) {
                    best = view
                    bestArea = area
                }
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) walk(view.getChildAt(index))
            }
        }
        walk(root)
        return best?.takeIf { bestArea * 4 >= rootArea }
    }

    private fun process(frame: Bitmap) {
        val width = frame.width
        val height = frame.height
        val pixels = IntArray(width * height)
        frame.getPixels(pixels, 0, width, 0, 0, width, height)

        // Values: EDGE_COLUMNS edge colors, then left, then right; each as r, g, b.
        val raw = FloatArray((EDGE_COLUMNS + 2) * 3)
        val edgeTop = (height * 0.55f).toInt()
        for (column in 0 until EDGE_COLUMNS) {
            val x0 = column * width / EDGE_COLUMNS
            val x1 = (column + 1) * width / EDGE_COLUMNS
            average(pixels, width, x0, x1, edgeTop, height, raw, column * 3)
        }
        val side = (width * 0.3f).toInt()
        average(pixels, width, 0, side, 0, height, raw, EDGE_COLUMNS * 3)
        average(pixels, width, width - side, width, 0, height, raw, (EDGE_COLUMNS + 1) * 3)

        val previous = smoothed
        val next = if (previous == null) raw else FloatArray(raw.size) { previous[it] + (raw[it] - previous[it]) * SMOOTHING }
        smoothed = next

        fun color(slot: Int): Int = boost(next[slot * 3], next[slot * 3 + 1], next[slot * 3 + 2])
        val colors = AmbiColors(
            edge = List(EDGE_COLUMNS) { color(it) },
            left = color(EDGE_COLUMNS),
            right = color(EDGE_COLUMNS + 1),
        )
        mutableColors.value = colors
        JoystickLights.show(colors.left, colors.right)
    }

    private fun average(pixels: IntArray, width: Int, x0: Int, x1: Int, y0: Int, y1: Int, out: FloatArray, at: Int) {
        var r = 0f
        var g = 0f
        var b = 0f
        var count = 0
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val pixel = pixels[y * width + x]
                r += Color.red(pixel)
                g += Color.green(pixel)
                b += Color.blue(pixel)
                count++
            }
        }
        if (count == 0) return
        out[at] = r / count
        out[at + 1] = g / count
        out[at + 2] = b / count
    }

    /** Richer, brighter color for light; very dark scenes stay dark. */
    private fun boost(r: Float, g: Float, b: Float): Int {
        val hsv = FloatArray(3)
        Color.RGBToHSV(r.toInt().coerceIn(0, 255), g.toInt().coerceIn(0, 255), b.toInt().coerceIn(0, 255), hsv)
        if (hsv[2] < 0.06f) return Color.BLACK
        hsv[1] = (hsv[1] * 1.35f).coerceAtMost(1f)
        hsv[2] = (0.3f + hsv[2] * 0.85f).coerceAtMost(1f)
        return Color.HSVToColor(hsv)
    }
}

/**
 * The joystick light rings. AYN doesn't publish a way for apps to set them, so this looks for
 * LED controls the system lets apps write to and uses what it finds; [report] says what that was.
 */
internal object JoystickLights {
    private enum class Side { LEFT, RIGHT, BOTH }

    private class Led(val dir: File, val multi: Boolean, val side: Side, val channel: Int)

    private val writer = Executors.newSingleThreadExecutor { Thread(it, "NuvioJoystickLights").apply { isDaemon = true } }
    private var leds: List<Led>? = null
    private val original = HashMap<String, String>()
    private var lastLeft = -1
    private var lastRight = -1

    private val mutableReport = MutableStateFlow("Not checked yet")
    val report: StateFlow<String> = mutableReport.asStateFlow()

    fun prepare() {
        writer.execute {
            if (leds == null) leds = discover()
        }
    }

    fun show(left: Int, right: Int) {
        if (left == lastLeft && right == lastRight) return
        lastLeft = left
        lastRight = right
        writer.execute {
            val found = leds ?: discover().also { leds = it }
            for (led in found) {
                val color = when (led.side) {
                    Side.LEFT -> left
                    Side.RIGHT -> right
                    Side.BOTH -> mix(left, right)
                }
                if (led.multi) {
                    write(led.dir, "multi_intensity", "${Color.red(color)} ${Color.green(color)} ${Color.blue(color)}")
                    val max = read(led.dir, "max_brightness")?.toIntOrNull() ?: 255
                    write(led.dir, "brightness", max.toString())
                } else {
                    val value = when (led.channel) {
                        0 -> Color.red(color)
                        1 -> Color.green(color)
                        else -> Color.blue(color)
                    }
                    val max = read(led.dir, "max_brightness")?.toIntOrNull() ?: 255
                    write(led.dir, "brightness", (value * max / 255).toString())
                }
            }
        }
    }

    /** Puts the lights back how they were before Ambilight. */
    fun restore() {
        lastLeft = -1
        lastRight = -1
        writer.execute {
            original.forEach { (path, value) -> runCatching { File(path).writeText(value) } }
        }
    }

    private fun discover(): List<Led> {
        val root = File("/sys/class/leds")
        val entries = root.listFiles()?.sortedBy { it.name }.orEmpty()
        val skip = listOf("backlight", "lcd", "flash", "torch", "charging", "vibrator", "mmc", "wlan", "bt", "keyboard-backlight")
        val found = ArrayList<Led>()
        val seen = ArrayList<String>()
        for (dir in entries) {
            val name = dir.name.lowercase()
            if (skip.any { name.contains(it) }) continue
            seen += dir.name
            val side = when {
                Regex("(^|[^a-z])(l|left)([^a-z]|$)").containsMatchIn(name) -> Side.LEFT
                Regex("(^|[^a-z])(r|right)([^a-z]|$)").containsMatchIn(name) && channelOf(name) == null -> Side.RIGHT
                else -> Side.BOTH
            }
            val multi = File(dir, "multi_intensity")
            if (multi.exists() && canWrite(dir, "multi_intensity")) {
                found += Led(dir, multi = true, side = side, channel = -1)
                continue
            }
            val channel = channelOf(name) ?: continue
            if (canWrite(dir, "brightness")) found += Led(dir, multi = false, side = side, channel = channel)
        }
        mutableReport.value = when {
            found.isNotEmpty() -> "Controlling ${found.size} light control" + (if (found.size == 1) "" else "s") +
                ": " + found.joinToString { it.dir.name }
            entries.isEmpty() -> "Lights aren't visible to apps on this firmware"
            else -> "Lights aren't open to apps on this firmware. Seen: " + seen.joinToString().ifBlank { "nothing" }
        }
        return found
    }

    /** 0 red, 1 green, 2 blue, from names like "l:red", "left_g" or "rgb_b". */
    private fun channelOf(name: String): Int? {
        val tokens = name.split(':', '_', '-', '.')
        return when {
            tokens.any { it == "red" } || tokens.lastOrNull() == "r" && tokens.size > 1 -> 0
            tokens.any { it == "green" } || tokens.lastOrNull() == "g" -> 1
            tokens.any { it == "blue" } || tokens.lastOrNull() == "b" -> 2
            else -> null
        }
    }

    private fun canWrite(dir: File, file: String): Boolean {
        val target = File(dir, file)
        if (!target.canWrite()) return false
        val current = read(dir, file) ?: return false
        original.putIfAbsent(target.path, current)
        return runCatching { target.writeText(current) }.isSuccess
    }

    private fun read(dir: File, file: String): String? = runCatching { File(dir, file).readText().trim() }.getOrNull()

    private fun write(dir: File, file: String, value: String) {
        val target = File(dir, file)
        if (!original.containsKey(target.path)) read(dir, file)?.let { original[target.path] = it }
        runCatching { target.writeText(value) }
    }

    private fun mix(a: Int, b: Int): Int = Color.rgb(
        (Color.red(a) + Color.red(b)) / 2,
        (Color.green(a) + Color.green(b)) / 2,
        (Color.blue(a) + Color.blue(b)) / 2,
    )
}
