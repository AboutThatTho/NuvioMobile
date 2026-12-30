package com.nuvio.tv.thor.effects

import android.graphics.Color
import java.util.concurrent.Executors

/**
 * The AYN Thor's joystick rings (from the old Nuvio Thor app). The firmware's own LED driver files are
 * /sys/class/sn3112l/led/brightness (left) and /sys/class/sn3112r/led/brightness (right), written as "1-R:G:B:255" and
 * "2-R:G:B:255"; only the firmware's privileged service ("PServerBinder", also used by AYN's dual-screen assistant)
 * may write them. This sends it exactly those writes and reads the user's own light settings, nothing else.
 * Approach as in BrianJr03/command-panel (GPL-3.0).
 */
internal object JoystickLights {
    private const val LEFT_NODE = "/sys/class/sn3112l/led/brightness"
    private const val RIGHT_NODE = "/sys/class/sn3112r/led/brightness"
    private const val PICKER_KEY = "joystick_led_light_picker_color"
    private const val BRIGHTNESS_KEY = "led_light_brightness_percent"
    private const val ENABLED_KEY = "joystick_light_enabled"
    private const val MIN_GAP_MS = 50L

    private val writer = Executors.newSingleThreadExecutor { Thread(it, "NuvioThorLights").apply { isDaemon = true } }
    @Volatile private var service: android.os.IBinder? = null
    @Volatile private var checked = false
    @Volatile private var brightness = 255
    @Volatile private var savedLeft: Int? = null
    @Volatile private var savedRight: Int? = null
    @Volatile private var savedOff = false
    @Volatile private var pending: List<Int>? = null
    @Volatile private var lastWrite = 0L
    @Volatile private var lastSent: List<Int>? = null

    /** True once the firmware's light service answered (false on other devices). */
    @Volatile var available = false
        private set

    fun prepare() = writer.execute { connect() }

    fun show(left: Int, right: Int) = showHalves(left, left, right, right)

    /** Each ring's two LED halves: left LED 1 and 2, right LED 1 and 2. */
    fun showHalves(left1: Int, left2: Int, right1: Int, right2: Int) {
        pending = listOf(left1, left2, right1, right2)
        writer.execute { flush() }
    }

    /** Puts the user's own joystick light colour back. */
    fun restore() {
        pending = null
        writer.execute {
            if (service == null || lastSent == null) return@execute
            lastSent = null
            val left = savedLeft
            val right = savedRight
            when {
                savedOff -> send(listOf(Color.BLACK, Color.BLACK, Color.BLACK, Color.BLACK))
                left != null && right != null -> send(listOf(left, left, right, right))
            }
        }
    }

    private fun connect() {
        if (checked && service?.isBinderAlive == true) return
        checked = true
        exemptHiddenApis()
        service = runCatching {
            val manager = Class.forName("android.os.ServiceManager")
            manager.getMethod("getService", String::class.java).invoke(null, "PServerBinder") as? android.os.IBinder
        }.getOrNull()
        available = service != null
        if (service == null) return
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
    }

    private fun flush() {
        val next = pending ?: return
        if (service == null) connect()
        if (service == null) return
        val now = android.os.SystemClock.uptimeMillis()
        if (next == lastSent || now - lastWrite < MIN_GAP_MS) return
        lastWrite = now
        lastSent = next
        send(next, scale = true)
    }

    private fun send(colors: List<Int>, scale: Boolean = false) {
        val command = buildString(240) {
            for ((index, node) in listOf(LEFT_NODE, LEFT_NODE, RIGHT_NODE, RIGHT_NODE).withIndex()) {
                val color = colors[index]
                fun level(channel: Int) = (if (scale) channel * brightness / 255 else channel).coerceIn(0, 255)
                if (isNotEmpty()) append(" && ")
                append("echo ").append(index % 2 + 1).append('-').append(level(Color.red(color))).append(':')
                    .append(level(Color.green(color))).append(':').append(level(Color.blue(color))).append(":255 > ").append(node)
            }
        }
        if (exec(command, wait = false) == null) service = null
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
            val getDeclaredMethod = Class::class.java.getDeclaredMethod("getDeclaredMethod", String::class.java, arrayOf<Class<*>>()::class.java)
            val runtimeClass = forName.invoke(null, "dalvik.system.VMRuntime") as Class<*>
            val getRuntime = getDeclaredMethod.invoke(runtimeClass, "getRuntime", arrayOfNulls<Class<*>>(0)) as java.lang.reflect.Method
            val setExemptions = getDeclaredMethod.invoke(runtimeClass, "setHiddenApiExemptions", arrayOf<Class<*>>(Array<String>::class.java)) as java.lang.reflect.Method
            setExemptions.invoke(getRuntime.invoke(null), arrayOf("L"))
        }
    }
}
