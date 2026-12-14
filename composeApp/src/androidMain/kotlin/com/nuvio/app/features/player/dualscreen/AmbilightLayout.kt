package com.nuvio.app.features.player.dualscreen

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.exp
import kotlin.math.pow

/**
 * The AYN Thor, measured: where the picture is, where the bottom screen is and where each
 * joystick ring sits, in millimetres. Ambilight lights each spot with the part of the picture
 * above it, the way a TV's ambilight takes each LED's colour from the nearest edge of the picture.
 *
 * Published figures: body 150 × 94 mm; top screen 6" 1920×1080 (132.8 × 74.7 mm); bottom
 * screen 3.92" 1240×1080 (75.1 × 65.4 mm), centred. Stick-top layout on the left (left stick
 * high, near the hinge; D-pad below), buttons-top on the right (right stick low, below ABXY).
 *
 * Coordinates: x across from the left edge; y down from the hinge on the lower half. With the lid
 * open the top screen stands above the hinge, so the picture is at negative y.
 */
internal object ThorLayout {
    const val BODY_WIDTH = 150f

    // The picture (top screen), centred.
    const val TOP_WIDTH = 132.8f
    const val TOP_HEIGHT = 74.7f
    const val TOP_LEFT = (BODY_WIDTH - TOP_WIDTH) / 2f
    /** From the picture's bottom edge, down the lid's lower bezel, to the hinge. */
    const val TOP_GAP = 9f

    // The bottom screen, centred.
    const val BOTTOM_WIDTH = 75.1f
    const val BOTTOM_HEIGHT = 65.4f
    const val BOTTOM_LEFT = (BODY_WIDTH - BOTTOM_WIDTH) / 2f
    const val BOTTOM_TOP = 8f

    // Joystick ring centres and radius.
    const val LEFT_STICK_X = 19f
    const val LEFT_STICK_Y = 25f
    const val RIGHT_STICK_X = 131f
    const val RIGHT_STICK_Y = 62f
    const val RING_RADIUS = 10f

    /** One place to light: (x, y) in millimetres. */
    data class Spot(val x: Float, val y: Float)

    /**
     * Weights over a picture grid of [columns] × [rows] cells for [spot], summing to 1. Like a
     * TV's ambilight, each spot takes the stretch of picture straight above it, nearest the
     * bottom edge first; the further the spot is from the picture, the wider and deeper the stretch
     * (the light spreads). Tuned so each ring follows its own side: the left ring takes from about
     * 10% across the picture (it sits at 8%), the right from about 87% (it sits at 92%), and the
     * bottom screen's glow spans 25–75% (it sits under 22–78%).
     */
    fun weights(spot: Spot, columns: Int, rows: Int): FloatArray {
        val w = FloatArray(columns * rows)
        val distance = spot.y + TOP_GAP
        val spread = 6f + 0.15f * distance
        val depth = 10f + 0.3f * distance
        val cellW = TOP_WIDTH / columns
        val cellH = TOP_HEIGHT / rows
        var total = 0f
        for (row in 0 until rows) {
            // How far this row is above the picture's bottom edge.
            val above = (rows - row - 0.5f) * cellH
            val vertical = exp(-above / depth)
            for (column in 0 until columns) {
                val dx = spot.x - (TOP_LEFT + (column + 0.5f) * cellW)
                val value = vertical * exp(-(dx * dx) / (2f * spread * spread))
                w[row * columns + column] = value
                total += value
            }
        }
        if (total > 0f) for (i in w.indices) w[i] /= total
        return w
    }

    /** Spots along the top of the bottom screen, for its glow. */
    fun bottomEdgeSpots(count: Int): List<Spot> = List(count) { i ->
        Spot(BOTTOM_LEFT + (i + 0.5f) * BOTTOM_WIDTH / count, BOTTOM_TOP + 3f)
    }

    /** The bottom screen's left and right sides (the side washes), a little way down. */
    val bottomLeftSpot = Spot(BOTTOM_LEFT + 4f, BOTTOM_TOP + 14f)
    val bottomRightSpot = Spot(BOTTOM_LEFT + BOTTOM_WIDTH - 4f, BOTTOM_TOP + 14f)

    /** Where each ring's two LED halves are: from the setup, or the whole ring when not set up. */
    fun ringSpots(right: Boolean): Pair<Spot, Spot> {
        val cx = if (right) RIGHT_STICK_X else LEFT_STICK_X
        val cy = if (right) RIGHT_STICK_Y else LEFT_STICK_Y
        val side = RingSetup.sideOfLed1(right)
        val (dx, dy) = when (side) {
            RingSide.Top -> 0f to -RING_RADIUS
            RingSide.Bottom -> 0f to RING_RADIUS
            RingSide.Left -> -RING_RADIUS to 0f
            RingSide.Right -> RING_RADIUS to 0f
            RingSide.Whole -> 0f to 0f
        }
        return Spot(cx + dx, cy + dy) to Spot(cx - dx, cy - dy)
    }
}

/** Which way LED 1 of a ring faces (LED 2 is the other half). */
internal enum class RingSide(val label: String) {
    Top("Top half"),
    Bottom("Bottom half"),
    Left("Left half"),
    Right("Right half"),
    Whole("The whole ring"),
}

/**
 * Ring setup: lights LED 1 of each ring red and LED 2 blue, and asks where the red half is, so
 * each half can take the colour of the picture nearest to it.
 */
internal object RingSetup {
    private const val PREFS = "nuvio_dual_screen"
    private var prefs: android.content.SharedPreferences? = null

    data class Step(val right: Boolean)
    private val mutableStep = MutableStateFlow<Step?>(null)
    val step: StateFlow<Step?> = mutableStep.asStateFlow()
    val running: Boolean get() = mutableStep.value != null

    private var left = RingSide.Whole
    private var right = RingSide.Whole
    private val mutableVersion = MutableStateFlow(0)
    /** Changes when the setup is saved, so layouts are worked out again. */
    val version: StateFlow<Int> = mutableVersion.asStateFlow()

    fun initialize(context: Context) {
        if (prefs != null) return
        val loaded = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = loaded
        left = loaded.getString("ring_left_led1", null)?.let { name -> RingSide.entries.firstOrNull { it.name == name } } ?: RingSide.Whole
        right = loaded.getString("ring_right_led1", null)?.let { name -> RingSide.entries.firstOrNull { it.name == name } } ?: RingSide.Whole
    }

    fun sideOfLed1(right: Boolean): RingSide = if (right) this.right else left

    fun isSetUp(): Boolean = left != RingSide.Whole || right != RingSide.Whole

    fun start() {
        mutableStep.value = Step(right = false)
        JoystickLights.showHalves(RED, BLUE, RED, BLUE, force = true)
    }

    fun answer(side: RingSide) {
        val current = mutableStep.value ?: return
        if (!current.right) {
            left = side
            mutableStep.value = Step(right = true)
        } else {
            right = side
            prefs?.edit()?.putString("ring_left_led1", left.name)?.putString("ring_right_led1", right.name)?.apply()
            mutableStep.value = null
            mutableVersion.value++
            JoystickLights.restore()
        }
    }

    fun cancel() {
        mutableStep.value = null
        JoystickLights.restore()
    }

    private const val RED = 0xFFFF0000.toInt()
    private const val BLUE = 0xFF0040FF.toInt()
}

/** Light-correct colour maths: average in linear light, then back to screen values. */
internal object LinearColor {
    /** sRGB 0–255 to linear 0–1. */
    val toLinear = FloatArray(256) { i ->
        val c = i / 255f
        if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }

    /** Linear 0–1 to sRGB 0–255. */
    fun toSrgb(linear: Float): Float {
        val c = linear.coerceIn(0f, 1f)
        val s = if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f
        return s * 255f
    }

    /**
     * For the ring LEDs: they're linear, so screen values would look washed out on them. A
     * gentle curve brings their mid-tones down and keeps colours rich.
     */
    fun forLed(color: Int): Int {
        fun ch(v: Int) = (255f * (v / 255f).pow(1.6f)).toInt().coerceIn(0, 255)
        return android.graphics.Color.rgb(
            ch(android.graphics.Color.red(color)),
            ch(android.graphics.Color.green(color)),
            ch(android.graphics.Color.blue(color)),
        )
    }
}


/**
 * The rings' white balance. RGB LEDs rarely show true white (most lean blue), so every colour on
 * them is a little off. You match them to white on the bottom screen once, and every colour after
 * is corrected the same way.
 */
internal object WhiteBalance {
    private var prefs: android.content.SharedPreferences? = null
    /** -1 cooler … +1 warmer. */
    private val mutableWarmth = MutableStateFlow(0f)
    val warmth: StateFlow<Float> = mutableWarmth.asStateFlow()
    /** -1 greener … +1 pinker. */
    private val mutableTint = MutableStateFlow(0f)
    val tint: StateFlow<Float> = mutableTint.asStateFlow()

    private val mutableCalibrating = MutableStateFlow(false)
    val calibratingFlow: StateFlow<Boolean> = mutableCalibrating.asStateFlow()
    val calibrating: Boolean get() = mutableCalibrating.value

    fun initialize(context: Context) {
        if (prefs != null) return
        val loaded = context.applicationContext.getSharedPreferences("nuvio_dual_screen", Context.MODE_PRIVATE)
        prefs = loaded
        mutableWarmth.value = loaded.getFloat("ring_warmth", 0f)
        mutableTint.value = loaded.getFloat("ring_tint", 0f)
    }

    fun isSet(): Boolean = warmth.value != 0f || tint.value != 0f

    /** Red, green, blue gains (the strongest is 1). */
    fun gains(): FloatArray {
        val w = warmth.value
        val t = tint.value
        var r = 1f - 0.45f * maxOf(0f, -w)
        var g = 1f - 0.45f * maxOf(0f, t)
        var b = 1f - 0.55f * maxOf(0f, w)
        if (t < 0f) {
            r *= 1f - 0.35f * -t
            b *= 1f - 0.35f * -t
        }
        val top = maxOf(r, g, b)
        return floatArrayOf(r / top, g / top, b / top)
    }

    fun start() {
        mutableCalibrating.value = true
        showWhite()
    }

    fun set(warmth: Float, tint: Float) {
        mutableWarmth.value = warmth.coerceIn(-1f, 1f)
        mutableTint.value = tint.coerceIn(-1f, 1f)
        showWhite()
    }

    fun done() {
        prefs?.edit()?.putFloat("ring_warmth", warmth.value)?.putFloat("ring_tint", tint.value)?.apply()
        mutableCalibrating.value = false
        JoystickLights.restore()
    }

    fun reset() = set(0f, 0f)

    private fun showWhite() {
        val white = android.graphics.Color.WHITE
        JoystickLights.showHalves(white, white, white, white, force = true)
    }
}

/**
 * Room-aware rings: the rings follow the top screen's brightness and the room's light (the light
 * sensor), so they never glare in the dark or wash out in daylight.
 */
internal object RoomLight : android.hardware.SensorEventListener {
    @Volatile var scale: Float = 1f
        private set
    private var manager: android.hardware.SensorManager? = null
    private var activity: android.app.Activity? = null
    private var lux = -1f

    fun start(host: android.app.Activity) {
        activity = host
        val sensors = host.getSystemService(Context.SENSOR_SERVICE) as? android.hardware.SensorManager ?: return
        manager = sensors
        sensors.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT)?.let {
            sensors.registerListener(this, it, android.hardware.SensorManager.SENSOR_DELAY_NORMAL)
        }
        update()
    }

    fun stop() {
        manager?.unregisterListener(this)
        manager = null
        activity = null
    }

    override fun onSensorChanged(event: android.hardware.SensorEvent) {
        val value = event.values.firstOrNull() ?: return
        lux = if (lux < 0f) value else lux * 0.8f + value * 0.2f
        update()
    }

    override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) = Unit

    private fun update() {
        val host = activity
        // The top screen's brightness: the window's own, or the system setting.
        val window = host?.window?.attributes?.screenBrightness ?: -1f
        val screen = if (window >= 0f) window else runCatching {
            android.provider.Settings.System.getInt(host?.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
        }.getOrDefault(0.6f)
        val byScreen = 0.35f + 0.65f * screen.coerceIn(0f, 1f)
        val byRoom = when {
            lux < 0f -> 1f
            lux < 3f -> 0.55f
            lux < 30f -> 0.75f
            lux < 300f -> 0.9f
            else -> 1f
        }
        scale = (byScreen * byRoom).coerceIn(0.2f, 1f)
    }
}
