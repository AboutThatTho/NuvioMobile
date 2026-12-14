package com.nuvio.app.features.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.player.dualscreen.DualScreenBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

private const val TAG = "NuvioAiUpscale"

/**
 * AI Upscale: small neural networks, run on the GPU by libmpv as video shaders, sharpen and
 * clean up video below the screen's resolution. Anime4K for animation, FSRCNNX for live-action.
 *
 * Kept light on the battery:
 *  - only when the source is below HD (1080p and up is left alone, at no cost);
 *  - the lighter model by default ("Balanced"), the heavier only on "Quality";
 *  - steps down when the Thor gets warm, the battery is low or Battery Saver is on, and when frames
 *    start dropping; "Plugged in only" upscales only while charging;
 *  - while it's working the top screen asks for 60 Hz (a movie doesn't need 120);
 *  - it always says when it's on, and what it's costing (battery per hour).
 */
internal object AiUpscale {
    enum class Mode(val label: String) {
        Off("Off"),
        Balanced("Balanced"),
        Quality("Quality"),
        PluggedIn("Plugged in only"),
    }

    data class Status(
        /** Upscaling right now. */
        val active: Boolean = false,
        /** "720p → 1080p". */
        val scale: String? = null,
        /** "Anime4K · Fast". */
        val model: String? = null,
        /** Why it's off or lighter right now, if it is. */
        val note: String? = null,
        /** Battery used per hour while upscaling, once measured. */
        val batteryPerHour: Int? = null,
        /** The libmpv player isn't the one playing. */
        val needsLibmpv: Boolean = false,
    )

    private const val PREFS = "nuvio_dual_screen"
    private const val KEY_MODE = "ai_upscale_mode"
    private const val KEY_ACCEPTED = "ai_upscale_accepted"
    private const val TICK_MS = 3_000L

    private val main = Handler(Looper.getMainLooper())
    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null
    private var activity: Activity? = null
    private val views = LinkedHashSet<MpvSurfaceView>()

    private val mutableMode = MutableStateFlow(Mode.Off)
    val mode: StateFlow<Mode> = mutableMode.asStateFlow()
    private val mutableStatus = MutableStateFlow(Status())
    val status: StateFlow<Status> = mutableStatus.asStateFlow()
    /** The one-time note about battery, waiting for "Got it". */
    private val mutableNotice = MutableStateFlow(false)
    val notice: StateFlow<Boolean> = mutableNotice.asStateFlow()

    private var applied: String? = null
    private var level = 0
    private var lastDrops = -1
    private var demotedUntil = 0L
    private var shaderDir: File? = null
    private var batteryStart: Pair<Long, Int>? = null
    private var preferredMode = -1

    fun initialize(context: Context) {
        if (prefs != null) return
        appContext = context.applicationContext
        val loaded = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = loaded
        mutableMode.value = loaded.getString(KEY_MODE, null)?.let { name -> Mode.entries.firstOrNull { it.name == name } } ?: Mode.Off
    }

    fun attachActivity(host: Activity) {
        activity = host
    }

    fun detachActivity(host: Activity) {
        if (activity === host) {
            setLowRefresh(false)
            activity = null
        }
    }

    /** Turning it on the first time shows the battery note; it's on once you've seen it. */
    fun setMode(next: Mode) {
        mutableMode.value = next
        prefs?.edit()?.putString(KEY_MODE, next.name)?.apply()
        if (next != Mode.Off && prefs?.getBoolean(KEY_ACCEPTED, false) != true) mutableNotice.value = true
        tickNow()
    }

    fun cycleMode() = setMode(Mode.entries[(mode.value.ordinal + 1) % Mode.entries.size])

    fun acceptNotice() {
        prefs?.edit()?.putBoolean(KEY_ACCEPTED, true)?.apply()
        mutableNotice.value = false
        tickNow()
    }

    fun declineNotice() {
        mutableNotice.value = false
        setMode(Mode.Off)
    }

    // ------------------------------------------------------------------ the libmpv player

    fun attach(view: MpvSurfaceView) {
        main.post {
            views += view
            applied = null
            tickNow()
        }
    }

    fun detach(view: MpvSurfaceView) {
        main.post {
            views -= view
            if (views.isEmpty()) {
                applied = null
                batteryStart = null
                setLowRefresh(false)
            }
            tickNow()
        }
    }

    private fun tickNow() {
        main.removeCallbacks(tick)
        main.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            try {
                decide()
            } catch (error: Throwable) {
                Log.w(TAG, "Upscale check failed", error)
            }
            if (mode.value != Mode.Off && (views.isNotEmpty() || DualScreenBridge.state.value != null)) main.postDelayed(this, TICK_MS)
        }
    }

    private fun decide() {
        val state = DualScreenBridge.state.value
        val mode = mode.value
        if (mode == Mode.Off || state == null || mutableNotice.value) {
            turnOff(null)
            mutableStatus.value = Status()
            return
        }
        val view = views.singleOrNull()
        if (view == null) {
            turnOff(null)
            // Live TV Multiview runs several players: too heavy to upscale them all.
            mutableStatus.value = Status(
                note = if (views.size > 1) "Off in Multiview" else null,
                needsLibmpv = views.isEmpty() && !state.onLibmpv,
            )
            return
        }
        view.upscaleInfo { info -> main.post { decideWith(view, info, mode) } }
    }

    private fun decideWith(view: MpvSurfaceView, info: MpvSurfaceView.UpscaleInfo, mode: Mode) {
        val state = DualScreenBridge.state.value ?: return
        val context = appContext ?: return
        val battery = batteryOf(context)
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) power?.currentThermalStatus ?: 0 else 0
        val now = SystemClock.elapsedRealtime()

        // Dropping frames: one step lighter for a minute.
        if (lastDrops >= 0 && info.drops - lastDrops > 8) demotedUntil = now + 60_000
        lastDrops = info.drops

        var cap = when (mode) {
            Mode.Off -> 0
            Mode.Balanced -> 1
            Mode.Quality -> 2
            Mode.PluggedIn -> if (battery.charging) 2 else 0
        }
        var note: String? = if (mode == Mode.PluggedIn && !battery.charging) "Waiting for the charger" else null
        if (power?.isPowerSaveMode == true && !battery.charging) { cap = 0; note = "Off while Battery Saver is on" }
        if (!battery.charging && battery.percent in 0..14) { cap = 0; note = "Off: battery below 15%" }
        else if (!battery.charging && battery.percent in 15..24 && cap > 1) { cap = 1; note = "Lighter: battery low" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (thermal >= PowerManager.THERMAL_STATUS_SEVERE) { cap = 0; note = "Off: the Thor is hot" }
            else if (thermal >= PowerManager.THERMAL_STATUS_MODERATE && cap > 1) { cap = 1; note = "Lighter: the Thor is warm" }
        }
        if (now < demotedUntil && cap > 1) { cap = 1; note = "Lighter: keeping playback smooth" }

        // Only below HD: the screen is 1080p, so 1080p and up gains nothing.
        val sourceH = info.height
        val outputH = info.outputHeight.takeIf { it > 0 } ?: 1080
        val needed = sourceH in 1..(outputH * 5 / 6)
        if (sourceH > 0 && !needed) note = "Not needed: ${label(sourceH)} is already sharp on this screen"
        val nextLevel = if (needed) cap else 0

        val anime = state.facts.any { it.equals("Animation", true) || it.equals("Anime", true) }
        val shaders = shadersFor(anime, nextLevel)
        val key = shaders.joinToString(":")
        if (key != applied) {
            val dir = ensureShaders(context)
            view.setUpscaleShaders(if (dir == null) emptyList() else shaders.map { File(dir, it).absolutePath })
            val wasActive = applied?.isNotEmpty() == true
            applied = key
            if (shaders.isNotEmpty() && !wasActive) {
                NuvioToastController.show("AI Upscale on · ${label(sourceH)} → ${label(outputH)} · uses more battery", 4_000L)
                batteryStart = now to battery.percent
            }
            if (shaders.isEmpty()) batteryStart = null
        }
        level = nextLevel
        setLowRefresh(nextLevel > 0)

        val perHour = batteryStart?.let { (since, startPercent) ->
            val hours = (now - since) / 3_600_000.0
            if (hours >= 5.0 / 60 && !battery.charging && battery.percent in 0..100) ((startPercent - battery.percent) / hours).toInt().coerceAtLeast(0) else null
        }
        mutableStatus.value = Status(
            active = nextLevel > 0,
            scale = if (sourceH > 0) "${label(sourceH)} → ${label(outputH)}" else null,
            model = when {
                nextLevel == 0 -> null
                anime -> "Anime4K · " + if (nextLevel >= 2) "Quality" else "Fast"
                else -> "FSRCNNX · " + if (nextLevel >= 2) "Quality" else "Fast"
            },
            note = note,
            batteryPerHour = perHour,
        )
    }

    private fun turnOff(note: String?) {
        if (applied?.isNotEmpty() == true) views.forEach { it.setUpscaleShaders(emptyList()) }
        applied = ""
        level = 0
        batteryStart = null
        setLowRefresh(false)
        if (note != null) mutableStatus.value = Status(note = note)
    }

    /** The networks for each level: Anime4K for animation, FSRCNNX for everything else. */
    private fun shadersFor(anime: Boolean, level: Int): List<String> = when {
        level <= 0 -> emptyList()
        anime && level == 1 -> listOf(
            "Anime4K_Clamp_Highlights.glsl",
            "Anime4K_Restore_CNN_S.glsl",
            "Anime4K_Upscale_CNN_x2_S.glsl",
        )
        anime -> listOf(
            "Anime4K_Clamp_Highlights.glsl",
            "Anime4K_Restore_CNN_M.glsl",
            "Anime4K_Upscale_CNN_x2_M.glsl",
            "Anime4K_AutoDownscalePre_x2.glsl",
            "Anime4K_AutoDownscalePre_x4.glsl",
            "Anime4K_Upscale_CNN_x2_S.glsl",
        )
        level == 1 -> listOf("FSRCNNX_x2_8-0-4-1.glsl")
        else -> listOf("FSRCNNX_x2_16-0-4-1.glsl")
    }

    private fun label(height: Int): String = when {
        height <= 0 -> "?"
        height <= 400 -> "${height}p (SD)"
        else -> "${height}p"
    }

    /** The shaders are files for libmpv: copied out of the app once. */
    private fun ensureShaders(context: Context): File? {
        shaderDir?.let { return it }
        return runCatching {
            val dir = File(context.filesDir, "upscale").apply { mkdirs() }
            context.assets.list("upscale").orEmpty().filter { it.endsWith(".glsl") }.forEach { name ->
                val target = File(dir, name)
                if (!target.exists()) context.assets.open("upscale/$name").use { input -> target.outputStream().use { input.copyTo(it) } }
            }
            dir
        }.onFailure { Log.w(TAG, "Couldn't prepare shaders", it) }.getOrNull()?.also { shaderDir = it }
    }

    private data class Battery(val percent: Int, val charging: Boolean)

    private fun batteryOf(context: Context): Battery {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return Battery(-1, false)
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return Battery(if (level >= 0) level * 100 / scale else -1, charging)
    }

    /** While upscaling, ask the top screen for 60 Hz: video doesn't need 120, and it saves power. */
    private fun setLowRefresh(on: Boolean) {
        val host = activity ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val window = host.window ?: return
        val display = host.windowManager.defaultDisplay
        val current = window.attributes
        val target = if (on) {
            display.supportedModes
                .filter { it.physicalWidth == display.mode.physicalWidth && it.physicalHeight == display.mode.physicalHeight }
                .minByOrNull { kotlin.math.abs(it.refreshRate - 60f) }?.modeId ?: 0
        } else {
            0
        }
        if (target == preferredMode) return
        preferredMode = target
        current.preferredDisplayModeId = target
        window.attributes = current
    }
}
