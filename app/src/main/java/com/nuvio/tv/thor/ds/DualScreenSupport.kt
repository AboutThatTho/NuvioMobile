package com.nuvio.tv.thor.ds

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Second-screen preferences, kept on the device. */
internal object DualScreenSettings {
    private const val PREFS = "nuvio_dual_screen"
    private const val KEY_DIM_DELAY = "dim_delay_seconds"
    private const val KEY_AUTO_TRAILERS = "auto_trailers"
    private const val KEY_PRESET = "preset"
    // Battery saver: how long without a touch or button before the screens go dark (0 = never).
    private val dimChoices = listOf(10, 20, 30, 60, 120, 300, 0)

    private var prefs: SharedPreferences? = null
    private val mutableDimDelaySeconds = MutableStateFlow(20)
    val dimDelaySeconds: StateFlow<Int> = mutableDimDelaySeconds.asStateFlow()

    fun initialize(context: Context) {
        if (prefs != null) return
        val loaded = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = loaded
        mutableDimDelaySeconds.value = loaded.getInt(KEY_DIM_DELAY, 20)
        mutableUiScale.value = loaded.getInt("ui_scale", 1).coerceIn(0, 2)
        DualScreenAppBridge.setAutoTrailers(loaded.getBoolean(KEY_AUTO_TRAILERS, true))
        Feature.entries.forEach { feature ->
            featureFlows.getValue(feature).value = loaded.getBoolean(feature.key, feature.default)
        }
        // Someone who chose Vivid colours before the screen light had its own setting keeps it.
        if (!loaded.contains(Feature.ScreenVivid.key) && loaded.contains(Feature.VividColors.key) && loaded.getBoolean(Feature.VividColors.key, true)) {
            featureFlows.getValue(Feature.ScreenVivid).value = true
            loaded.edit().putBoolean(Feature.ScreenVivid.key, true).apply()
        }
        mutableThunderStrength.value = loaded.getInt("thunder_strength", 2).coerceIn(1, 3)
        publishFeatures()
        mutablePreset.value = loaded.getString(KEY_PRESET, null)?.let { name -> Preset.entries.firstOrNull { it.name == name } }
        mutableNightLook.value = mutablePreset.value == Preset.Night
    }

    fun setAutoTrailers(enabled: Boolean) {
        DualScreenAppBridge.setAutoTrailers(enabled)
        prefs?.edit()?.putBoolean(KEY_AUTO_TRAILERS, enabled)?.apply()
    }

    /** Thor features that are simple on/off switches, saved on the device. */
    enum class Feature(val key: String, val label: String, val default: Boolean) {
        BrowseMode("browse_mode", "Browse mode", false),
        GlowEverywhere("glow_everywhere", "Glow everywhere", true),
        RingEffects("ring_effects", "Ring effects", false),
        Thunder("thunder", "4D Rumble", false),
        // Picture Sync: while casting, the Thor plays a hidden, muted copy for X-Ray, picture lights and 4D Rumble.
        CastMirror("cast_mirror_v2", "Picture Sync", false),
        CastStage("cast_stage", "Remote mode while casting", true),
        ThemeToContent("theme_to_content", "Theme to what's playing", true),
        OnScreenCast("on_screen_cast", "Who's on screen", true),
        AmbientMode("ambient_mode", "Ambient mode", false),
        VividColors("vivid_colors", "Vivid colours", true),
        // The bottom screen's light (Glow, the theater, the remote): Natural unless chosen; the rings keep Vivid colours.
        ScreenVivid("screen_light_vivid", "Vivid screen light", false),
        FourDLighting("fourd_lighting", "4D lighting", true),
        AdaptiveRings("adaptive_rings", "Room-aware rings", true),
        // Thor Link 2.0: while Nuvio TV Thor plays, the Thor closes its own player (one player at a time).
        OnePlayer("one_player", "One player while on the TV", true),
    }

    private val featureFlows = Feature.entries.associateWith { MutableStateFlow(it.default) }

    private val mutableFeatures = MutableStateFlow(Feature.entries.filter { it.default }.toSet())
    /** Every feature that is on, for the UI to watch. */
    val features: StateFlow<Set<Feature>> = mutableFeatures.asStateFlow()

    private fun publishFeatures() {
        mutableFeatures.value = Feature.entries.filter { featureFlows.getValue(it).value }.toSet()
    }

    fun feature(feature: Feature): StateFlow<Boolean> = featureFlows.getValue(feature).asStateFlow()

    fun isOn(feature: Feature): Boolean = featureFlows.getValue(feature).value

    fun setFeature(feature: Feature, on: Boolean) {
        featureFlows.getValue(feature).value = on
        publishFeatures()
        prefs?.edit()?.putBoolean(feature.key, on)?.apply()
    }

    /** 4D Rumble strength: 1 light, 2 medium, 3 strong. */
    private val mutableThunderStrength = MutableStateFlow(2)
    val thunderStrength: StateFlow<Int> = mutableThunderStrength.asStateFlow()

    fun cycleThunderStrength() {
        val next = if (thunderStrength.value >= 3) 1 else thunderStrength.value + 1
        mutableThunderStrength.value = next
        prefs?.edit()?.putInt("thunder_strength", next)?.apply()
    }

    fun thunderStrengthLabel(): String = when (thunderStrength.value) {
        1 -> "Light"
        3 -> "Strong"
        else -> "Medium"
    }

    fun dimLabel(): String = dimDelaySeconds.value.let {
        when {
            it == 0 -> "Never"
            it >= 60 -> "${it / 60} min"
            else -> "$it s"
        }
    }

    fun setDimDelay(seconds: Int) {
        mutableDimDelaySeconds.value = seconds
        prefs?.edit()?.putInt(KEY_DIM_DELAY, seconds)?.apply()
    }

    // ---- Size: how big the bottom screen's text and buttons are (0 Normal, 1 Large, 2 Extra large) ----
    private val mutableUiScale = MutableStateFlow(1)
    val uiScale: StateFlow<Int> = mutableUiScale.asStateFlow()
    fun cycleUiScale() {
        val next = (uiScale.value + 1) % 3
        mutableUiScale.value = next
        prefs?.edit()?.putInt("ui_scale", next)?.apply()
    }
    fun uiScaleLabel(): String = when (uiScale.value) { 0 -> "Normal"; 2 -> "Extra large"; else -> "Large" }
    /** The bottom screen's width in dp for each size: fewer dp across means everything is drawn bigger. */
    fun uiWidthDp(): Float = when (uiScale.value) { 0 -> 460f; 2 -> 350f; else -> 400f }

    // ---- Touch lock: the bottom screen ignores touches (buttons still work) ----
    private val mutableTouchLocked = MutableStateFlow(false)
    val touchLocked: StateFlow<Boolean> = mutableTouchLocked.asStateFlow()
    fun setTouchLocked(locked: Boolean) {
        mutableTouchLocked.value = locked
    }

    // ---- Night look: warm, dimmer bottom screen ----
    private val mutableNightLook = MutableStateFlow(false)
    val nightLook: StateFlow<Boolean> = mutableNightLook.asStateFlow()

    // ---- Presets ----
    enum class Preset(val label: String, val blurb: String) {
        Cinema("Cinema", "Ambilight, glow, rings and 4D Rumble"),
        Night("Night", "Warm, dim screen; no lights or rumble"),
        Battery("Battery saver", "Effects off, quick dimming"),
        Minimal("Minimal", "Bottom screen dark until touched"),
    }
    private val mutablePreset = MutableStateFlow<Preset?>(null)
    val preset: StateFlow<Preset?> = mutablePreset.asStateFlow()

    fun applyPreset(preset: Preset) {
        fun set(feature: Feature, on: Boolean) = setFeature(feature, on)
        when (preset) {
            Preset.Cinema -> {
                Ambilight.setEnabled(true)
                set(Feature.GlowEverywhere, true); set(Feature.RingEffects, true); set(Feature.Thunder, true)
                setDimDelay(5)
            }
            Preset.Night -> {
                Ambilight.setEnabled(false)
                set(Feature.GlowEverywhere, false); set(Feature.RingEffects, false); set(Feature.Thunder, false)
                setDimDelay(10)
            }
            Preset.Battery -> {
                Ambilight.setEnabled(false)
                set(Feature.GlowEverywhere, false); set(Feature.RingEffects, false); set(Feature.Thunder, false)
                set(Feature.BrowseMode, false)
                setDimDelay(5)
            }
            Preset.Minimal -> {
                set(Feature.GlowEverywhere, false); set(Feature.RingEffects, false)
                setDimDelay(2)
            }
        }
        mutableNightLook.value = preset == Preset.Night
        mutablePreset.value = preset
        prefs?.edit()?.putString(KEY_PRESET, preset.name)?.apply()
        DualScreenFeatures.refreshAll()
    }

    fun cycleDimDelay() {
        val current = dimChoices.indexOf(dimDelaySeconds.value)
        val next = dimChoices[(current + 1).mod(dimChoices.size)]
        mutableDimDelaySeconds.value = next
        prefs?.edit()?.putInt(KEY_DIM_DELAY, next)?.apply()
    }
}

/** What the second-screen UI can ask of the main screen and the device. */
internal interface DualScreenHost {
    val cursor: TouchpadCursor
    fun goBack()
    fun setBottomDimmed(dimmed: Boolean)
    fun topBrightness(): Float
    fun setTopBrightness(fraction: Float)
    fun volumeFraction(): Float
    fun setVolumeFraction(fraction: Float)
}

internal class ActivityDualScreenHost(
    private val activity: Activity,
    override val cursor: TouchpadCursor,
    private val bottomWindow: () -> android.view.Window?,
) : DualScreenHost {
    private val audioManager = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    override fun goBack() {
        (activity as? androidx.activity.ComponentActivity)?.onBackPressedDispatcher?.onBackPressed()
    }

    override fun setBottomDimmed(dimmed: Boolean) {
        val window = bottomWindow() ?: return
        runCatching {
            val attributes = window.attributes
            attributes.screenBrightness = if (dimmed) 0.02f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = attributes
        }
    }

    override fun topBrightness(): Float {
        val value = activity.window.attributes.screenBrightness
        if (value >= 0f) return value
        val system = runCatching {
            android.provider.Settings.System.getInt(activity.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        return (system / 255f).coerceIn(0f, 1f)
    }

    override fun setTopBrightness(fraction: Float) {
        val attributes = activity.window.attributes
        attributes.screenBrightness = fraction.coerceIn(0.01f, 1f)
        activity.window.attributes = attributes
    }

    override fun volumeFraction(): Float {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()
    }

    override fun setVolumeFraction(fraction: Float) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = kotlin.math.round(fraction.coerceIn(0f, 1f) * max).toInt()
        runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
    }
}

/**
 * A pointer on the main screen driven from the bottom-screen touchpad, like the touchpad in
 * Samsung's Flex mode panel. Taps and scrolls are delivered to Nuvio's own window only.
 */
internal class TouchpadCursor(private val activity: Activity) {
    private val handler = Handler(Looper.getMainLooper())
    private var view: CursorView? = null
    private var x = -1f
    private var y = -1f
    private var scrollDownTime = 0L
    private var scrollX = 0f
    private var scrollY = 0f
    private val hideRunnable = Runnable { view?.visibility = View.GONE }

    private fun root(): ViewGroup? = activity.window?.decorView as? ViewGroup

    private fun ensureView(): CursorView? {
        view?.let { return it }
        val root = root() ?: return null
        val created = CursorView(activity).apply {
            isClickable = false
            isFocusable = false
            visibility = View.GONE
        }
        val size = (activity.resources.displayMetrics.density * 28).toInt()
        root.addView(created, FrameLayout.LayoutParams(size, size))
        view = created
        return created
    }

    private fun bounds(): Pair<Float, Float> {
        val root = root()
        return (root?.width?.toFloat() ?: 0f) to (root?.height?.toFloat() ?: 0f)
    }

    private fun show() {
        val cursorView = ensureView() ?: return
        val (width, height) = bounds()
        if (x < 0f || y < 0f) {
            x = width / 2f
            y = height / 2f
        }
        cursorView.visibility = View.VISIBLE
        cursorView.bringToFront()
        cursorView.translationX = x - cursorView.width / 2f
        cursorView.translationY = y - cursorView.height / 2f
        handler.removeCallbacks(hideRunnable)
        handler.postDelayed(hideRunnable, 4_000L)
    }

    fun wake() = show()

    fun moveBy(dx: Float, dy: Float) {
        val (width, height) = bounds()
        if (x < 0f || y < 0f) {
            x = width / 2f
            y = height / 2f
        }
        x = (x + dx).coerceIn(0f, (width - 1f).coerceAtLeast(0f))
        y = (y + dy).coerceIn(0f, (height - 1f).coerceAtLeast(0f))
        show()
    }

    fun click() {
        show()
        val downTime = SystemClock.uptimeMillis()
        val clickX = x
        val clickY = y
        view?.pulse()
        inject(MotionEvent.ACTION_DOWN, clickX, clickY, downTime)
        handler.postDelayed({ inject(MotionEvent.ACTION_UP, clickX, clickY, downTime) }, 40L)
    }

    fun beginScroll() {
        show()
        scrollDownTime = SystemClock.uptimeMillis()
        scrollX = x
        scrollY = y
        inject(MotionEvent.ACTION_DOWN, scrollX, scrollY, scrollDownTime)
    }

    fun scrollBy(dx: Float, dy: Float) {
        if (scrollDownTime == 0L) return
        val (width, height) = bounds()
        val nextX = scrollX + dx
        val nextY = scrollY + dy
        if (nextX < 0f || nextY < 0f || nextX > width || nextY > height) {
            // The drag reached the screen edge: lift and start a new one from the pointer.
            endScroll()
            beginScroll()
            return
        }
        scrollX = nextX
        scrollY = nextY
        inject(MotionEvent.ACTION_MOVE, scrollX, scrollY, scrollDownTime)
        show()
    }

    fun endScroll() {
        if (scrollDownTime == 0L) return
        inject(MotionEvent.ACTION_UP, scrollX, scrollY, scrollDownTime)
        scrollDownTime = 0L
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        endScroll()
        view?.let { cursorView -> root()?.removeView(cursorView) }
        view = null
    }

    private fun inject(action: Int, atX: Float, atY: Float, downTime: Long) {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, atX, atY, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        runCatching { activity.dispatchTouchEvent(event) }
        event.recycle()
    }

    private class CursorView(context: Context) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 255, 255, 255) }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 0, 0, 0)
            style = Paint.Style.STROKE
            strokeWidth = context.resources.displayMetrics.density * 2f
        }
        private var pulsing = false

        fun pulse() {
            pulsing = true
            invalidate()
            postDelayed({
                pulsing = false
                invalidate()
            }, 150L)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val radius = width / 2f * (if (pulsing) 0.6f else 0.42f)
            canvas.drawCircle(width / 2f, height / 2f, radius, fill)
            canvas.drawCircle(width / 2f, height / 2f, radius, ring)
        }
    }
}
