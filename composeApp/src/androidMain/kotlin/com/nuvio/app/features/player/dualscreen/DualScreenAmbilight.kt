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

    /** What the sampler is doing, shown under More so problems can be reported. */
    private val mutableStatus = MutableStateFlow("Off")
    val status: StateFlow<String> = mutableStatus.asStateFlow()

    /** Which of the video surfaces on screen is being read; moves on when one only gives black. */
    private var surfaceChoice = 0
    private var blackFrames = 0
    private var glowEverywhere = false
    private var lastLuma = 0f

    /** Extra windows to sample, newest first (the full-screen trailer window), with their roots. */
    private val extraWindows = ArrayList<Pair<View, android.view.Window?>>()

    fun addWindow(root: View, window: android.view.Window?) {
        extraWindows.removeAll { it.first === root }
        extraWindows.add(0, root to window)
    }

    fun removeWindow(root: View) {
        extraWindows.removeAll { it.first === root }
    }

    fun isSampling(): Boolean = running

    /** Glow everywhere: follow the main screen in menus and trailers too, not only videos. */
    fun setGlowEverywhere(on: Boolean) {
        glowEverywhere = on
        refresh()
    }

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
        if (!on) mutableStatus.value = "Off"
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
        val shouldRun = activity != null && ((enabled.value && active) || glowEverywhere)
        if (shouldRun && !running) {
            running = true
            surfaceChoice = 0
            blackFrames = 0
            mutableStatus.value = "Starting"
            handler.post(sampleRunnable)
        } else if (!shouldRun && running) {
            running = false
            handler.removeCallbacks(sampleRunnable)
            smoothed = null
            mutableColors.value = null
            if (enabled.value) mutableStatus.value = "Waiting for a video"
            if (!RingEffects.running) JoystickLights.restore()
        }
    }

    private val sampleRunnable = Runnable { sample() }

    private fun scheduleNext() {
        // Menus change slowly; videos get the full rate.
        if (running) handler.postDelayed(sampleRunnable, if (active || extraWindows.isNotEmpty()) SAMPLE_MS else SAMPLE_MS * 2)
    }

    private fun sample() {
        if (!running) return
        val host = activity ?: return scheduleNext()
        val target = bitmap ?: Bitmap.createBitmap(SAMPLE_WIDTH, SAMPLE_HEIGHT, Bitmap.Config.ARGB_8888).also { bitmap = it }
        val candidates = extraWindows.flatMap { videoSurfaces(it.first) } + videoSurfaces(host.window?.decorView)
        val video = if (candidates.isEmpty()) null else candidates[surfaceChoice.mod(candidates.size)]
        val label = video?.let { "${it.javaClass.simpleName} ${it.width}×${it.height}" }
        try {
            when (video) {
                is TextureView -> {
                    video.getBitmap(target)
                    process(target, label.orEmpty(), candidates.size)
                    scheduleNext()
                }
                is SurfaceView -> {
                    if (video.holder.surface?.isValid == true) {
                        PixelCopy.request(video, target, { result ->
                            if (result == PixelCopy.SUCCESS) {
                                process(target, label.orEmpty(), candidates.size)
                            } else {
                                mutableStatus.value = "Can't read the video picture (${copyError(result)}) from $label"
                                surfaceChoice++
                            }
                            scheduleNext()
                        }, handler)
                    } else {
                        scheduleNext()
                    }
                }
                else -> {
                    val window = extraWindows.firstOrNull()?.second ?: host.window
                    if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        PixelCopy.request(window, target, { result ->
                            if (result == PixelCopy.SUCCESS) process(target, if (active) "whole screen (no video surface found)" else "the main screen", 0)
                            scheduleNext()
                        }, handler)
                    } else {
                        scheduleNext()
                    }
                }
            }
        } catch (error: RuntimeException) {
            mutableStatus.value = "Capture error: ${error.javaClass.simpleName}"
            surfaceChoice++
            scheduleNext()
        }
    }

    /**
     * A full-size frame of the video (for "who's on screen"), at [width] pixels wide. Main thread;
     * [callback] gets null when the picture can't be read.
     */
    fun captureVideo(width: Int, callback: (Bitmap?) -> Unit) {
        val host = activity ?: return callback(null)
        val candidates = extraWindows.flatMap { videoSurfaces(it.first) } + videoSurfaces(host.window?.decorView)
        val video = if (candidates.isEmpty()) null else candidates[surfaceChoice.mod(candidates.size)]
        if (video == null || video.width <= 0 || video.height <= 0) return callback(null)
        val height = (width.toLong() * video.height / video.width).toInt().coerceAtLeast(2)
        val target = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            when (video) {
                is TextureView -> callback(video.getBitmap(target))
                is SurfaceView -> if (video.holder.surface?.isValid == true) {
                    PixelCopy.request(video, target, { result -> callback(if (result == PixelCopy.SUCCESS) target else null) }, handler)
                } else {
                    callback(null)
                }
                else -> callback(null)
            }
        } catch (_: RuntimeException) {
            callback(null)
        }
    }

    private fun copyError(result: Int): String = when (result) {
        PixelCopy.ERROR_SOURCE_NO_DATA -> "no picture yet"
        PixelCopy.ERROR_SOURCE_INVALID -> "surface gone"
        PixelCopy.ERROR_TIMEOUT -> "timed out"
        PixelCopy.ERROR_DESTINATION_INVALID -> "bad target"
        else -> "error $result"
    }

    /**
     * Video surfaces covering a good part of the screen, the likeliest first. Subtitle layers
     * (full-size but transparent) are left out; they would read as black.
     */
    private fun videoSurfaces(root: View?): List<View> {
        root ?: return emptyList()
        val rootArea = (root.width.toLong() * root.height).coerceAtLeast(1L)
        val found = ArrayList<View>()
        fun walk(view: View) {
            if (!view.isShown) return
            if (view is SurfaceView || view is TextureView) {
                val name = view.javaClass.name.lowercase()
                val area = view.width.toLong() * view.height
                if (area * 4 >= rootArea && !name.contains("subtitle") && !name.contains(".ass") && !name.contains("libass")) {
                    found += view
                }
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) walk(view.getChildAt(index))
            }
        }
        walk(root)
        // Plain platform surfaces (what video players draw to) before custom subclasses, then biggest.
        return found.sortedWith(
            compareBy<View>({ if (it.javaClass == SurfaceView::class.java || it.javaClass == TextureView::class.java) 0 else 1 })
                .thenByDescending { it.width.toLong() * it.height },
        )
    }

    private fun process(frame: Bitmap, source: String, surfaces: Int) {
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

        // A sudden jump in brightness (explosion, muzzle flash, lightning) is evidence for 4D Rumble.
        var luma = 0f
        for (pixel in pixels) {
            luma += 0.299f * ((pixel shr 16) and 0xFF) + 0.587f * ((pixel shr 8) and 0xFF) + 0.114f * (pixel and 0xFF)
        }
        luma /= pixels.size.coerceAtLeast(1)
        if (luma - lastLuma > 45f && luma > 90f) FourDDirector.onScreenFlash()
        lastLuma = luma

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
        // With Ring effects on, they decide what the rings show (using these colors).
        // Glow everywhere alone lights only the bottom screen; the rings need Ambilight on.
        if (!RingEffects.running && enabled.value) JoystickLights.show(colors.left, colors.right)

        val brightest = raw.maxOrNull() ?: 0f
        if (brightest < 3f) {
            // Only black: likely the wrong layer. Try the next surface after a moment.
            blackFrames++
            if (blackFrames >= 8 && surfaces > 1) {
                surfaceChoice++
                blackFrames = 0
            }
            mutableStatus.value = "Reading $source · picture is black"
        } else {
            blackFrames = 0
            mutableStatus.value = "Reading $source · #%06X".format(colors.edge[colors.edge.size / 2] and 0xFFFFFF)
        }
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
 * The AYN Thor's joystick rings. The firmware's own LED driver files are
 * /sys/class/sn3112l/led/brightness (left) and /sys/class/sn3112r/led/brightness (right), written
 * as "1-R:G:B:255" and "2-R:G:B:255"; only the firmware's privileged service ("PServerBinder",
 * also used by AYN's dual-screen assistant) may write them. This sends it exactly those writes
 * and nothing else. Approach as in BrianJr03/command-panel (GPL-3.0).
 */
internal object JoystickLights {
    private const val LEFT_NODE = "/sys/class/sn3112l/led/brightness"
    private const val RIGHT_NODE = "/sys/class/sn3112r/led/brightness"
    private const val PICKER_KEY = "joystick_led_light_picker_color"
    private const val BRIGHTNESS_KEY = "led_light_brightness_percent"
    private const val ENABLED_KEY = "joystick_light_enabled"
    private const val MIN_GAP_MS = 90L

    private val writer = Executors.newSingleThreadExecutor { Thread(it, "NuvioJoystickLights").apply { isDaemon = true } }
    @Volatile private var service: android.os.IBinder? = null
    @Volatile private var checked = false
    @Volatile private var brightness = 255
    @Volatile private var savedLeft: Int? = null
    @Volatile private var savedRight: Int? = null
    @Volatile private var savedOff = false
    @Volatile private var pending: Pair<Int, Int>? = null
    @Volatile private var lastWrite = 0L
    @Volatile private var lastSent: Pair<Int, Int>? = null

    private val mutableReport = MutableStateFlow("Not checked yet")
    val report: StateFlow<String> = mutableReport.asStateFlow()

    /** Finds the firmware service and remembers the user's own light settings to put back later. */
    fun prepare() {
        writer.execute { connect() }
    }

    fun show(left: Int, right: Int) {
        pending = left to right
        writer.execute { flush() }
    }

    /** Puts the user's own joystick light color back. */
    fun restore() {
        pending = null
        writer.execute {
            if (service == null || lastSent == null) return@execute
            lastSent = null
            val left = savedLeft
            val right = savedRight
            when {
                savedOff -> send(Color.BLACK, Color.BLACK)
                left != null && right != null -> send(left, right)
            }
        }
    }

    private fun connect() {
        if (checked && service?.isBinderAlive == true) return
        checked = true
        exemptHiddenApis()
        service = try {
            val manager = Class.forName("android.os.ServiceManager")
            manager.getMethod("getService", String::class.java).invoke(null, "PServerBinder") as? android.os.IBinder
        } catch (error: Throwable) {
            null
        }
        if (service == null) {
            mutableReport.value = "Not available: this firmware doesn't offer AYN's light service to apps"
            return
        }
        // The user's own settings, to dim the same way and to put back afterwards.
        exec("settings get system $BRIGHTNESS_KEY", wait = true)?.trim()?.toFloatOrNull()?.let { value ->
            val fraction = if (value > 1f) value / 100f else value
            brightness = (fraction.coerceIn(0.05f, 1f) * 255).toInt()
        }
        exec("settings get system $PICKER_KEY", wait = true)?.trim()?.split(',')?.let { parts ->
            if (parts.size == 2) {
                savedLeft = parseColor(parts[0])
                savedRight = parseColor(parts[1])
            }
        }
        savedOff = exec("settings get system $ENABLED_KEY", wait = true)?.trim() == "0"
        mutableReport.value = "Connected (AYN light service) · brightness ${brightness * 100 / 255}%"
    }

    private fun flush() {
        val next = pending ?: return
        if (service == null) connect()
        if (service == null) return
        val now = android.os.SystemClock.uptimeMillis()
        if (next == lastSent) return
        if (now - lastWrite < MIN_GAP_MS) {
            // Too soon: the newest color goes out on the next sample.
            return
        }
        lastWrite = now
        lastSent = next
        send(next.first, next.second)
    }

    private fun send(left: Int, right: Int) {
        val command = buildString(200) {
            for (node in listOf(LEFT_NODE to left, RIGHT_NODE to right)) {
                val color = node.second
                val r = Color.red(color) * brightness / 255
                val g = Color.green(color) * brightness / 255
                val b = Color.blue(color) * brightness / 255
                for (led in 1..2) {
                    if (isNotEmpty()) append(" && ")
                    append("echo ").append(led).append('-').append(r).append(':').append(g).append(':').append(b)
                        .append(":255 > ").append(node.first)
                }
            }
        }
        if (exec(command, wait = false) == null) {
            mutableReport.value = "Lost the connection to AYN's light service"
            service = null
        }
    }

    /** Runs a command through the firmware service; only the fixed light writes above are ever sent. */
    private fun exec(command: String, wait: Boolean): String? {
        val binder = service ?: return null
        val data = android.os.Parcel.obtain()
        val reply = android.os.Parcel.obtain()
        return try {
            data.writeStringArray(arrayOf(command, if (wait) "1" else "0"))
            binder.transact(0, data, reply, 0)
            reply.createByteArray()?.let { String(it, Charsets.UTF_8) } ?: ""
        } catch (error: Throwable) {
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun parseColor(token: String): Int? {
        val text = token.trim()
        if (!text.startsWith('#')) return null
        return runCatching { text.substring(1).toLong(16).toInt() }.getOrNull()
    }

    /** Lets this app look up the firmware service, which Android otherwise hides from apps. */
    private fun exemptHiddenApis() {
        runCatching {
            val forName = Class::class.java.getDeclaredMethod("forName", String::class.java)
            val getDeclaredMethod = Class::class.java.getDeclaredMethod(
                "getDeclaredMethod",
                String::class.java,
                arrayOf<Class<*>>()::class.java,
            )
            val runtimeClass = forName.invoke(null, "dalvik.system.VMRuntime") as Class<*>
            val getRuntime = getDeclaredMethod.invoke(runtimeClass, "getRuntime", arrayOfNulls<Class<*>>(0)) as java.lang.reflect.Method
            val setExemptions = getDeclaredMethod.invoke(
                runtimeClass,
                "setHiddenApiExemptions",
                arrayOf<Class<*>>(Array<String>::class.java),
            ) as java.lang.reflect.Method
            setExemptions.invoke(getRuntime.invoke(null), arrayOf("L"))
        }
    }
}
