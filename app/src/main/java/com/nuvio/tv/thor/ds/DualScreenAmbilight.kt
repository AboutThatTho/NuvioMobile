package com.nuvio.tv.thor.ds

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
    /** Each joystick ring's two LED halves (LED 1, LED 2), as screen colours. */
    val ringLeft: Pair<Int, Int> = left to left,
    val ringRight: Pair<Int, Int> = right to right,
    /** 4D lighting: 0 calm, up to 1 on a hit or flash (the glow swells with it). */
    val pulse: Float = 0f,
)

/**
 * Ambilight: samples what's on the main screen a few times a second while a video plays, so
 * the second screen can glow with it and the joystick lights can match it.
 */
internal object Ambilight {
    private const val PREFS = "nuvio_dual_screen"
    private const val KEY_ENABLED = "ambilight_enabled"
    private const val SAMPLE_MS = 120L
    private const val VIDEO_SAMPLE_MS = 40L
    // A finer grid than before (48 x 27): each light's stretch of picture is placed more precisely.
    private const val SAMPLE_WIDTH = 64
    private const val SAMPLE_HEIGHT = 36
    private const val EDGE_COLUMNS = 8
    private const val SMOOTHING = 0.35f

    private val handler = Handler(Looper.getMainLooper())
    private var prefs: SharedPreferences? = null
    private var activity: Activity? = null
    private var active = false
    private var running = false
    private var bitmap: Bitmap? = null
    private var smoothed: FloatArray? = null

    private val mutableAmbientStrip = MutableStateFlow<Bitmap?>(null)
    /** Ambient mode: the picture's bottom strip, mirrored (shown blurred on the bottom screen). */
    val ambientStrip: StateFlow<Bitmap?> = mutableAmbientStrip.asStateFlow()

    private val mutableEnabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = mutableEnabled.asStateFlow()

    private val mutableScreenLight = MutableStateFlow<ScreenSample?>(null)
    /** The film's light for the bottom screen (Glow, the theater, the remote): one sample per frame, see ScreenLight. */
    val screenLight: StateFlow<ScreenSample?> = mutableScreenLight.asStateFlow()
    private val cutGate = ScreenCutGate()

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

    /** Light test strip: the last samples (zone colours, luminance, coverage, source, frame time) to the clipboard. */
    fun copyLightLog() {
        val host = activity ?: return
        runCatching {
            val clip = host.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clip.setPrimaryClip(android.content.ClipData.newPlainText("Nuvio Thor light log", ScreenLightDebug.text()))
            android.widget.Toast.makeText(host, "Light log copied", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    /** The watch-party theater is on screen: it wants the picture's bottom strip for its projector light. */
    @Volatile var theaterOpen = false

    /** Glow everywhere: follow the main screen in menus and trailers too, not only videos. */
    fun setGlowEverywhere(on: Boolean) {
        glowEverywhere = on
        refresh()
    }

    fun initialize(context: Context) {
        if (prefs != null) return
        val loaded = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = loaded
        mutableEnabled.value = loaded.getBoolean(KEY_ENABLED, true)
    }

    fun toggle() = setEnabled(!enabled.value)

    fun setEnabled(on: Boolean) {
        mutableEnabled.value = on
        prefs?.edit()?.putBoolean(KEY_ENABLED, on)?.apply()
        if (on) JoystickLights.prepare() else JoystickLights.restore()
        if (!on) mutableStatus.value = "Off"
        refresh()
        DualScreenFeatures.refreshAll()
    }

    fun attach(host: Activity) {
        activity = host
        RoomLight.start(host)
        refresh()
    }

    fun detach(host: Activity) {
        if (activity !== host) return
        activity = null
        RoomLight.stop()
        refresh()
    }

    /** Sampling runs only while a video plays and Ambilight is on. */
    /** Room lights want the picture's colours even with Ambilight itself switched off. */
    private var externalDemand = false
    fun setExternalDemand(on: Boolean) {
        externalDemand = on
        refresh()
    }

    fun setVideoActive(playing: Boolean) {
        active = playing
        refresh()
    }

    private fun refresh() {
        val ambientMode = DualScreenSettings.isOn(DualScreenSettings.Feature.AmbientMode)
        val shouldRun = activity != null && (((enabled.value || externalDemand) && active) || glowEverywhere || (ambientMode && active))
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
            mutableScreenLight.value = null
            if (enabled.value) mutableStatus.value = "Waiting for a video"
            if (!RingEffects.running && !RadioRings.running) JoystickLights.restore()
        }
    }

    private val sampleRunnable = Runnable { sample() }

    /** A picture from elsewhere (the TV, over the Thor Link): treated like the Thor's own video. */
    fun feedExternal(frame: Bitmap) {
        val ambientMode = DualScreenSettings.isOn(DualScreenSettings.Feature.AmbientMode)
        if (!(enabled.value || externalDemand || ambientMode || glowEverywhere)) return
        if (running) return // the Thor's own player is being read (Picture Sync)
        externalUntil = android.os.SystemClock.elapsedRealtime() + 1_500L
        process(frame, "the TV (Thor Link)", 1)
    }

    private var externalUntil = 0L

    /** The TV stopped sending pictures: let the lights go back to normal. */
    fun clearExternal() {
        if (running) return
        mutableColors.value = null
        mutableScreenLight.value = null
        mutableAmbientStrip.value = null
        if (!RingEffects.running && !RadioRings.running) JoystickLights.restore()
    }

    private fun scheduleNext() {
        // Menus change slowly; videos get the full rate.
        // A video: about 25 times a second, so the lights keep up with the picture. Menus: slower.
        if (running) handler.postDelayed(sampleRunnable, if (active || extraWindows.isNotEmpty()) VIDEO_SAMPLE_MS else SAMPLE_MS * 2)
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

    // Black bars (letterbox / pillarbox), in sample cells: top, bottom, left, right.
    private var bars = IntArray(4)
    private var barsCandidate = IntArray(4)
    private var barsVotes = 0
    private var weightsKey: String? = null
    private var weights: List<FloatArray> = emptyList()

    /** Finds black bars that stay put (a dark scene isn't mistaken for them). */
    private fun updateBars(pixels: IntArray, width: Int, height: Int) {
        fun dark(pixel: Int) = maxOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) <= 16
        // A bar may carry subtitles or a channel logo: a row counts as bar when nearly all of it is black.
        fun rowDark(y: Int) = (0 until width).count { dark(pixels[y * width + it]) } >= width * 0.9f
        fun columnDark(x: Int) = (0 until height).count { dark(pixels[it * width + x]) } >= height * 0.9f
        var top = 0
        while (top < height / 3 && rowDark(top)) top++
        if (top >= height / 3) return // nearly all black: a fade, not bars
        var bottom = 0
        while (bottom < height / 3 && rowDark(height - 1 - bottom)) bottom++
        var left = 0
        while (left < width / 3 && columnDark(left)) left++
        var right = 0
        while (right < width / 3 && columnDark(width - 1 - right)) right++
        // Real bars come in matching pairs.
        val vertical = if (kotlin.math.abs(top - bottom) <= 2) minOf(top, bottom) else 0
        val horizontal = if (kotlin.math.abs(left - right) <= 2) minOf(left, right) else 0
        val found = intArrayOf(vertical, vertical, horizontal, horizontal)
        if (found.contentEquals(barsCandidate)) barsVotes++ else {
            barsCandidate = found
            barsVotes = 1
        }
        // As Hyperion's border detector: picture showing where a bar was proves the bar gone (quick); more black
        // must hold for a second first, or a dark scene would read as bars and the lights would jump.
        val growing = found.indices.any { found[it] > bars[it] }
        if (barsVotes >= if (growing) 25 else 3) bars = found
    }

    /** Where each colour is used: the bottom screen's top edge, its sides, and each ring's halves. */
    private fun spots(): List<ThorLayout.Spot> {
        val (l1, l2) = ThorLayout.ringSpots(right = false)
        val (r1, r2) = ThorLayout.ringSpots(right = true)
        return ThorLayout.bottomEdgeSpots(EDGE_COLUMNS) + listOf(ThorLayout.bottomLeftSpot, ThorLayout.bottomRightSpot, l1, l2, r1, r2)
    }

    private fun process(frame: Bitmap, source: String, surfaces: Int) {
        val startedAt = android.os.SystemClock.uptimeMillis()
        val width = frame.width
        val height = frame.height
        val pixels = IntArray(width * height)
        frame.getPixels(pixels, 0, width, 0, 0, width, height)

        // The picture without its black bars, stretched over the whole screen (as a TV's ambilight does).
        updateBars(pixels, width, height)
        val top = bars[0]
        val left = bars[2]
        val columns = (width - bars[2] - bars[3]).coerceAtLeast(4)
        val rows = (height - bars[0] - bars[1]).coerceAtLeast(4)
        val key = "$columns×$rows·${RingSetup.version.value}"
        if (key != weightsKey) {
            weights = spots().map { ThorLayout.weights(it, columns, rows) }
            weightsKey = key
        }

        // Each spot's colour: the picture weighted by how near each part is, as light, with the
        // colour that dominates the area taking the lead (Vivid), and subtitles / logos left out.
        val analysis = AmbilightAnalysis.read(pixels, width, top, left, columns, rows)
        val vivid = DualScreenSettings.isOn(DualScreenSettings.Feature.VividColors)
        val raw = FloatArray(weights.size * 3)
        for ((index, w) in weights.withIndex()) AmbilightAnalysis.spot(analysis, w, vivid, raw, index * 3)
        publishScreenLight(analysis, source, startedAt)

        // Ambient mode: the strip of picture under the bottom screen, for its blurred continuation.
        if (DualScreenSettings.isOn(DualScreenSettings.Feature.AmbientMode)) {
            mutableAmbientStrip.value = AmbilightAnalysis.ambientStrip(pixels, width, top, left, columns, rows)
        }

        // A sudden jump in brightness (explosion, muzzle flash, lightning) is evidence for 4D Rumble.
        var luma = 0f
        for (pixel in pixels) {
            luma += 0.299f * ((pixel shr 16) and 0xFF) + 0.587f * ((pixel shr 8) and 0xFF) + 0.114f * (pixel and 0xFF)
        }
        luma /= pixels.size.coerceAtLeast(1)
        if (luma - lastLuma > 45f && luma > 90f) FourDDirector.onScreenFlash()
        lastLuma = luma

        // Timing: jump with a scene cut; quick in action, gentle in calm scenes.
        val previous = smoothed?.takeIf { it.size == raw.size }
        // Dark scenes move slower (HyperHDR's anti-flicker for the backlight), and between cuts no light may jump
        // more than a step per frame (inertia), so noise and compression flicker don't reach the rings.
        val darkScene = luma < 45f
        val follow = when {
            analysis.cut > 38f -> 1f
            else -> (0.22f + (analysis.motion / 30f).coerceIn(0f, 1f) * 0.4f) * if (darkScene) 0.55f else 1f
        }
        val maxStep = if (analysis.cut > 38f) 255f else if (darkScene) 10f else 26f
        val next = if (previous == null) raw else FloatArray(raw.size) {
            val step = ((raw[it] - previous[it]) * follow).coerceIn(-maxStep, maxStep)
            previous[it] + step
        }
        smoothed = next

        fun color(slot: Int): Int = boost(next[slot * 3], next[slot * 3 + 1], next[slot * 3 + 2], vivid)

        // 4D lighting: hits, explosions and flashes from the 4D engine light the rings up.
        val pulse = if (DualScreenSettings.isOn(DualScreenSettings.Feature.FourDLighting)) FourDLighting.level() else 0f
        val colors = AmbiColors(
            edge = List(EDGE_COLUMNS) { color(it) },
            left = color(EDGE_COLUMNS),
            right = color(EDGE_COLUMNS + 1),
            ringLeft = color(EDGE_COLUMNS + 2) to color(EDGE_COLUMNS + 3),
            ringRight = color(EDGE_COLUMNS + 4) to color(EDGE_COLUMNS + 5),
            pulse = pulse,
        )
        mutableColors.value = colors
        // With Ring effects on, they decide what the rings show (using these colors).
        // Glow everywhere alone lights only the bottom screen; the rings need Ambilight on.
        if (!RingEffects.running && !RadioRings.running && enabled.value) {
            JoystickLights.showHalves(
                FourDLighting.apply(LinearColor.forLed(colors.ringLeft.first), pulse),
                FourDLighting.apply(LinearColor.forLed(colors.ringLeft.second), pulse),
                FourDLighting.apply(LinearColor.forLed(colors.ringRight.first), pulse),
                FourDLighting.apply(LinearColor.forLed(colors.ringRight.second), pulse),
            )
        }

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
            val barsNote = when {
                bars[0] > 0 -> " · letterbox ignored"
                bars[2] > 0 -> " · pillarbox ignored"
                else -> ""
            }
            mutableStatus.value = "Reading $source$barsNote · #%06X".format(colors.edge[colors.edge.size / 2] and 0xFFFFFF)
        }
    }

    /**
     * The screen light from this frame's analysis: the three rows next to the hinge in 16 zones, subtitles and logos
     * left out, the walls from their own spots. Natural unless Vivid screen light is on (applied here, once).
     */
    private fun publishScreenLight(a: AmbilightAnalysis.Frame, source: String, startedAt: Long) {
        val coverage = FloatArray(ScreenLight.ZONES)
        val zones = ScreenLight.zones(a.r, a.g, a.b, a.mask, a.columns, a.rows, coverage = coverage)
        val left = weights.getOrNull(EDGE_COLUMNS)?.let { ScreenLight.side(a.r, a.g, a.b, a.mask, it) } ?: floatArrayOf(0f, 0f, 0f)
        val right = weights.getOrNull(EDGE_COLUMNS + 1)?.let { ScreenLight.side(a.r, a.g, a.b, a.mask, it) } ?: floatArrayOf(0f, 0f, 0f)
        if (DualScreenSettings.isOn(DualScreenSettings.Feature.ScreenVivid)) {
            for (i in 0 until ScreenLight.ZONES) ScreenLight.vivid(zones, i * 3)
            ScreenLight.vivid(left); ScreenLight.vivid(right)
        }
        val now = android.os.SystemClock.uptimeMillis()
        val sample = ScreenSample(zones, coverage, left, right, now, cutGate.check(zones, a.cut), source, (now - startedAt).toFloat())
        mutableScreenLight.value = sample
        ScreenLightDebug.record(sample)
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
    private fun boost(r: Float, g: Float, b: Float, vivid: Boolean): Int {
        val hsv = FloatArray(3)
        Color.RGBToHSV(r.toInt().coerceIn(0, 255), g.toInt().coerceIn(0, 255), b.toInt().coerceIn(0, 255), hsv)
        if (hsv[2] < 0.06f) return Color.BLACK
        // Vivid: richer colours. Natural: as the picture has them.
        hsv[1] = (hsv[1] * if (vivid) 1.35f else 1.05f).coerceAtMost(1f)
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
    private const val MIN_GAP_MS = 60L

    private val writer = Executors.newSingleThreadExecutor { Thread(it, "NuvioJoystickLights").apply { isDaemon = true } }
    @Volatile private var service: android.os.IBinder? = null
    @Volatile private var checked = false
    @Volatile private var brightness = 255
    @Volatile private var savedLeft: Int? = null
    @Volatile private var savedRight: Int? = null
    @Volatile private var savedOff = false
    @Volatile private var pending: List<Int>? = null
    @Volatile private var lastWrite = 0L
    @Volatile private var lastSent: List<Int>? = null

    private val mutableReport = MutableStateFlow("Not checked yet")
    val report: StateFlow<String> = mutableReport.asStateFlow()

    /** Finds the firmware service and remembers the user's own light settings to put back later. */
    fun prepare() {
        writer.execute { connect() }
    }

    fun show(left: Int, right: Int) = showHalves(left, left, right, right)

    /** Until this time (uptime ms) only forced colours show: a watch-party flash in progress. */
    @Volatile var holdUntil = 0L

    /** Each ring's two LED halves: left LED 1 and 2, right LED 1 and 2. */
    fun showHalves(left1: Int, left2: Int, right1: Int, right2: Int, force: Boolean = false) {
        // While the ring setup shows its red / blue halves, nothing else may change them.
        if ((RingSetup.running || WhiteBalance.calibrating || android.os.SystemClock.uptimeMillis() < holdUntil) && !force) return
        pending = listOf(left1, left2, right1, right2)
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
                savedOff -> send(listOf(Color.BLACK, Color.BLACK, Color.BLACK, Color.BLACK), adjust = false)
                left != null && right != null -> send(listOf(left, left, right, right), adjust = false)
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
        send(next)
    }

    /**
     * [colors]: left LED 1, left LED 2, right LED 1, right LED 2. With [adjust], the rings' white
     * balance and the room / screen brightness are applied (not when putting your own colour back).
     */
    private fun send(colors: List<Int>, adjust: Boolean = true) {
        val gains = if (adjust && !RingSetup.running) WhiteBalance.gains() else floatArrayOf(1f, 1f, 1f)
        val room = if (adjust && !RingSetup.running && !WhiteBalance.calibrating &&
            DualScreenSettings.isOn(DualScreenSettings.Feature.AdaptiveRings)) RoomLight.scale else 1f
        val command = buildString(240) {
            for ((index, node) in listOf(LEFT_NODE, LEFT_NODE, RIGHT_NODE, RIGHT_NODE).withIndex()) {
                val color = colors[index]
                fun level(channel: Int, gain: Float) = (channel * gain * room * brightness / 255f).toInt().coerceIn(0, 255)
                val r = level(Color.red(color), gains[0])
                val g = level(Color.green(color), gains[1])
                val b = level(Color.blue(color), gains[2])
                val led = index % 2 + 1
                run {
                    if (isNotEmpty()) append(" && ")
                    append("echo ").append(led).append('-').append(r).append(':').append(g).append(':').append(b)
                        .append(":255 > ").append(node)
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
