package com.nuvio.app.core.lights

import android.content.Context
import android.content.SharedPreferences
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.player.dualscreen.AmbiColors
import com.nuvio.app.features.player.dualscreen.Ambilight
import com.nuvio.app.features.player.dualscreen.DualScreenBridge
import com.nuvio.app.features.player.dualscreen.DualScreenSettings
import com.nuvio.app.features.player.dualscreen.ThorCast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max

private const val TAG = "NuvioLights"

/**
 * Room lights that follow the picture: the colours Ambilight reads from the video (while casting,
 * from the Thor's muted copy that plays in step with the TV) go over the home Wi-Fi to the lights
 * around the TV. Each light has a place: left or right of the TV takes that side of the picture,
 * behind the TV takes the whole picture, and room lights just dim for the film.
 */
internal object SmartLights {
    enum class Kind { Wiz, Tuya }

    enum class Role(val label: String) {
        Behind("Behind TV"),
        Left("Left of TV"),
        Right("Right of TV"),
        Room("Room · dims"),
        Off("Not used"),
    }

    enum class Mode(val label: String) { Casting("While casting"), Always("Whenever a video plays") }

    data class Light(
        val key: String,
        val kind: Kind,
        val name: String,
        val ip: String,
        val role: Role = Role.Off,
        val tuyaKey: String? = null,
        val version: String? = null,
        val dps: Map<String, Int> = emptyMap(),
    ) {
        val reachable: Boolean get() = ip.isNotBlank()
    }

    data class State(
        val enabled: Boolean = false,
        val mode: Mode = Mode.Casting,
        val cinema: Boolean = true,
        /** Lights lag (or lead) the picture by this much, to line them up with the TV. */
        val delayMs: Int = 0,
        val brightness: Float = 1f,
        val lights: List<Light> = emptyList(),
        val region: TuyaCloud.Region = TuyaCloud.Region.WesternAmerica,
        val accessId: String = "",
        val busy: String? = null,
        val message: String? = null,
        val live: Boolean = false,
    )

    private const val PREFS = "nuvio_lights"
    private const val TICK_MS = 100L
    private lateinit var appContext: Context
    private lateinit var prefs: SharedPreferences
    private val thread = HandlerThread("NuvioLights").apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()

    private val mutableOpen = MutableStateFlow(false)
    val open: StateFlow<Boolean> = mutableOpen.asStateFlow()
    fun openScreen() { mutableOpen.value = true }
    fun closeScreen() { mutableOpen.value = false }

    fun initialize(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mutableState.value = State(
            enabled = prefs.getBoolean("enabled", false),
            mode = Mode.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: Mode.Casting,
            cinema = prefs.getBoolean("cinema", true),
            delayMs = prefs.getInt("delay_ms", 0),
            brightness = prefs.getFloat("brightness", 1f),
            lights = loadLights(),
            region = TuyaCloud.Region.entries.firstOrNull { it.name == prefs.getString("region", null) } ?: TuyaCloud.Region.WesternAmerica,
            accessId = prefs.getString("access_id", "").orEmpty(),
        )
        worker.post(tick)
        // Lights change address now and then (the router hands out new ones): look again on start.
        if (mutableState.value.lights.isNotEmpty()) worker.postDelayed({ refreshAddresses(quiet = true) }, 4_000L)
    }

    // ------------------------------------------------------------------ settings

    fun setEnabled(on: Boolean) = save { it.copy(enabled = on) }.also { prefs.edit().putBoolean("enabled", on).apply() }
    fun setMode(mode: Mode) = save { it.copy(mode = mode) }.also { prefs.edit().putString("mode", mode.name).apply() }
    fun setCinema(on: Boolean) = save { it.copy(cinema = on) }.also { prefs.edit().putBoolean("cinema", on).apply() }
    fun setDelay(ms: Int) = save { it.copy(delayMs = ms) }.also { prefs.edit().putInt("delay_ms", ms).apply() }
    fun setBrightness(level: Float) = save { it.copy(brightness = level) }.also { prefs.edit().putFloat("brightness", level).apply() }
    fun setRegion(region: TuyaCloud.Region) = save { it.copy(region = region) }.also { prefs.edit().putString("region", region.name).apply() }

    fun setRole(key: String, role: Role) {
        save { state -> state.copy(lights = state.lights.map { if (it.key == key) it.copy(role = role) else it }) }
        saveLights()
        // A light that changes place starts fresh.
        worker.post { sent.remove(key) }
    }

    fun forget(key: String) {
        save { state -> state.copy(lights = state.lights.filterNot { it.key == key }) }
        saveLights()
        worker.post { links.remove(key)?.close() }
    }

    fun clearMessage() = save { it.copy(message = null) }

    private fun save(change: (State) -> State) { mutableState.update(change) }

    // ------------------------------------------------------------------ finding lights

    /** Looks for WiZ lights on the Wi-Fi (and the addresses of Smart Life lights already added). */
    fun scan() = background("Looking for lights on your Wi-Fi…") {
        val wiz = withMulticast { WizLights.discover() }
        val tuyaSeen = if (mutableState.value.lights.any { it.kind == Kind.Tuya }) withMulticast { TuyaLocal.discover() } else emptyMap()
        val existing = mutableState.value.lights.associateBy { it.key }.toMutableMap()
        for (found in wiz) {
            val key = "wiz:${found.mac}"
            val old = existing[key]
            existing[key] = old?.copy(ip = found.ip) ?: Light(key, Kind.Wiz, "WiZ light ${found.mac.takeLast(4).uppercase()}", found.ip)
        }
        for ((id, seen) in tuyaSeen) {
            val key = "tuya:$id"
            existing[key]?.let { existing[key] = it.copy(ip = seen.ip, version = seen.version) }
        }
        mutableState.update { it.copy(lights = existing.values.toList()) }
        saveLights()
        val newWiz = wiz.count { found -> mutableState.value.lights.none { it.key == "wiz:${found.mac}" && it.role != Role.Off } }
        "Found ${wiz.size} WiZ light${if (wiz.size == 1) "" else "s"}" + (if (tuyaSeen.isNotEmpty()) " and ${tuyaSeen.size} Smart Life light${if (tuyaSeen.size == 1) "" else "s"}" else "") +
            if (wiz.isEmpty() && tuyaSeen.isEmpty()) ". Make sure the Thor is on the same Wi-Fi as the lights." else if (newWiz > 0) ". Pick where each one sits." else "."
    }

    /**
     * Uses the user's Tuya developer project once to list their Smart Life lights and each one's
     * local key, then finds them on the Wi-Fi. The Access Secret isn't kept.
     */
    fun connectTuya(accessId: String, secret: String) = background("Getting your Smart Life lights…") {
        val region = mutableState.value.region
        prefs.edit().putString("access_id", accessId.trim()).apply()
        mutableState.update { it.copy(accessId = accessId.trim()) }
        val devices = TuyaCloud.devices(region, accessId.trim(), secret.trim())
        val lights = devices.filter { device ->
            device.category in setOf("dj", "dd", "fwd", "dc", "xdd", "fsd", "tgq", "tyndj", "sxd", "gyd") ||
                device.dps.keys.any { it.startsWith("colour_data") }
        }
        if (lights.isEmpty()) {
            return@background if (devices.isEmpty()) {
                "No devices in that project yet. Link your Smart Life account under Devices → Link Tuya App Account, then try again."
            } else {
                "Found ${devices.size} Smart Life device${if (devices.size == 1) "" else "s"}, but none that are colour lights."
            }
        }
        val seen = withMulticast { TuyaLocal.discover() }
        val existing = mutableState.value.lights.associateBy { it.key }.toMutableMap()
        for (device in lights) {
            val key = "tuya:${device.id}"
            val local = seen[device.id]
            val old = existing[key]
            existing[key] = Light(
                key = key,
                kind = Kind.Tuya,
                name = device.name,
                ip = local?.ip ?: old?.ip.orEmpty(),
                role = old?.role ?: Role.Off,
                tuyaKey = device.localKey,
                version = local?.version ?: old?.version,
                dps = device.dps,
            )
        }
        mutableState.update { it.copy(lights = existing.values.toList()) }
        saveLights()
        val missing = lights.count { seen[it.id] == null }
        "Added ${lights.size} Smart Life light${if (lights.size == 1) "" else "s"}" +
            if (missing > 0) ". $missing didn't answer on this Wi-Fi yet; tap Scan when the Thor is home." else ". Pick where each one sits."
    }

    private fun refreshAddresses(quiet: Boolean) {
        runCatching {
            val wiz = withMulticast { WizLights.discover(1_500L) }
            val tuya = if (mutableState.value.lights.any { it.kind == Kind.Tuya }) withMulticast { TuyaLocal.discover(6_000L) } else emptyMap()
            mutableState.update { state ->
                state.copy(lights = state.lights.map { light ->
                    when (light.kind) {
                        Kind.Wiz -> wiz.firstOrNull { "wiz:${it.mac}" == light.key }?.let { light.copy(ip = it.ip) } ?: light
                        Kind.Tuya -> tuya[light.key.removePrefix("tuya:")]?.let { light.copy(ip = it.ip, version = it.version) } ?: light
                    }
                })
            }
            saveLights()
        }.onFailure { if (!quiet) Log.w(TAG, "Refresh failed", it) }
    }

    /** Flashes a light so you can tell which one it is. */
    fun blink(key: String) = worker.post {
        val light = mutableState.value.lights.firstOrNull { it.key == key } ?: return@post
        if (!light.reachable) {
            say("${light.name} wasn't found on this Wi-Fi. Tap Scan.")
            return@post
        }
        if (!live) {
            // Remember how it was, to put it back after.
            before[light.key] = when (light.kind) {
                Kind.Wiz -> WizLights.state(light.ip)
                Kind.Tuya -> link(light)?.let { it.query(); Thread.sleep(700); it.lastDps?.toString() }
            }
        }
        runCatching {
            repeat(2) {
                paint(light, 255, 255, 255, 1f)
                Thread.sleep(400)
                paint(light, 40, 40, 255, 0.1f)
                Thread.sleep(400)
            }
            paint(light, 255, 255, 255, 1f)
        }.onFailure { say("Couldn't reach ${light.name}: ${it.message ?: it.javaClass.simpleName}") }
        if (!live) {
            worker.postDelayed({
                restoreOne(light)
                before.remove(light.key)
                if (!live) links.remove(light.key)?.close()
            }, 1_500L)
        }
    }

    private fun background(label: String, job: () -> String) {
        if (mutableState.value.busy != null) return
        mutableState.update { it.copy(busy = label, message = null) }
        worker.post {
            val message = try {
                job()
            } catch (error: TuyaCloud.CloudError) {
                when {
                    error.message.orEmpty().contains("1004") || error.message.orEmpty().contains("sign invalid") -> "Tuya didn't accept those codes. Check the Access ID and Secret on the project's Overview page."
                    error.message.orEmpty().contains("1106") || error.message.orEmpty().contains("permission") ->
                        "Tuya says the project can't see your devices yet. Link your Smart Life account to the project, check the data centre matches your Smart Life region, and that IoT Core is added."
                    else -> "Tuya: ${error.message}"
                }
            } catch (error: Throwable) {
                Log.w(TAG, "Lights job failed", error)
                "Something went wrong: ${error.message ?: error.javaClass.simpleName}"
            }
            mutableState.update { it.copy(busy = null, message = message) }
        }
    }

    private fun <T> withMulticast(block: () -> T): T {
        val wifi = appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = runCatching { wifi.createMulticastLock("NuvioLights").apply { setReferenceCounted(false); acquire() } }.getOrNull()
        try {
            return block()
        } finally {
            runCatching { lock?.release() }
        }
    }

    // ------------------------------------------------------------------ following the picture

    private var live = false
    private var stopPendingSince = 0L
    private val history = ArrayDeque<Pair<Long, AmbiColors>>()
    private val links = HashMap<String, TuyaLocal.Link>()
    private val linkRetryAt = HashMap<String, Long>()
    private val before = HashMap<String, Any?>()
    /** What each light was last sent: (r, g, b, level, when), to skip repeats. */
    private val sent = HashMap<String, FloatArray>()
    private var lastCinema: Boolean? = null
    private var mirrorWasOff = false
    private var lastAmbiColors: Any? = null

    private val tick = object : Runnable {
        override fun run() {
            try {
                step()
            } catch (error: Throwable) {
                Log.w(TAG, "Lights step failed", error)
            }
            worker.postDelayed(this, TICK_MS)
        }
    }

    private fun wanted(): Boolean {
        val state = mutableState.value
        if (!state.enabled || state.lights.none { it.role != Role.Off && it.reachable }) return false
        if (ThorCast.casting()) return true
        val player = DualScreenBridge.state.value ?: return false
        if (player.durationMs <= 0 && player.positionMs <= 0 && !player.isPlaying) return false
        return state.mode == Mode.Always
    }

    private fun step() {
        val now = SystemClock.elapsedRealtime()
        if (wanted()) {
            stopPendingSince = 0L
            if (!live) start()
        } else if (live) {
            // A moment's grace: switching episodes or sources shouldn't flash the room.
            if (stopPendingSince == 0L) stopPendingSince = now
            if (now - stopPendingSince > 4_000L) stop()
            return
        } else {
            return
        }

        val state = mutableState.value
        Ambilight.colors.value?.let { current ->
            if (current !== lastAmbiColors) { lastAmbiColors = current; history.addLast(now to current) }
        }
        while (history.size > 60) history.removeFirst()
        val target = now - state.delayMs
        val colors = history.lastOrNull { it.first <= target }?.second ?: history.firstOrNull()?.second
        val fresh = history.lastOrNull()?.let { now - it.first < 20_000L } == true

        val playing = (if (ThorCast.casting()) ThorCast.tvPlaying() else DualScreenBridge.state.value?.isPlaying) == true
        for (light in state.lights) {
            if (light.role == Role.Off || !light.reachable) continue
            try {
                when (light.role) {
                    Role.Room -> if (state.cinema && lastCinema != playing) {
                        if (playing) warm(light, 0.1f) else warm(light, 0.4f)
                    }
                    else -> when {
                        colors != null && fresh -> follow(light, colorFor(light.role, colors), state.brightness, now)
                        // Casting with no picture on the Thor: take the colour of what's on.
                        ThorCast.casting() -> com.nuvio.app.features.player.dualscreen.CastArtwork.accent.value?.let {
                            follow(light, it, state.brightness * 0.7f, now)
                        }
                    }
                }
            } catch (error: Throwable) {
                Log.d(TAG, "${light.name}: ${error.javaClass.simpleName}")
            }
        }
        lastCinema = playing
    }

    private fun colorFor(role: Role, colors: AmbiColors): Int = when (role) {
        Role.Left -> colors.left
        Role.Right -> colors.right
        else -> average(colors.edge + colors.left + colors.right)
    }

    private fun average(list: List<Int>): Int {
        if (list.isEmpty()) return 0
        // In light, not in numbers: a bright patch counts for what it lights.
        var r = 0.0
        var g = 0.0
        var b = 0.0
        for (c in list) {
            r += lin((c shr 16) and 0xFF)
            g += lin((c shr 8) and 0xFF)
            b += lin(c and 0xFF)
        }
        val n = list.size.toDouble()
        return (0xFF shl 24) or (srgb(r / n) shl 16) or (srgb(g / n) shl 8) or srgb(b / n)
    }

    private fun lin(v: Int): Double = Math.pow(v / 255.0, 2.2)
    private fun srgb(v: Double): Int = (Math.pow(v.coerceIn(0.0, 1.0), 1 / 2.2) * 255).toInt().coerceIn(0, 255)

    private fun follow(light: Light, color: Int, brightness: Float, now: Long) {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        val peak = max(r, max(g, b)).coerceAtLeast(1)
        val level = (peak / 255f * brightness).coerceIn(0.04f, 1f)
        val nr = r * 255 / peak
        val ng = g * 255 / peak
        val nb = b * 255 / peak
        val last = sent[light.key]
        val minGap = if (light.kind == Kind.Tuya && "control_data" !in light.dps) 200L else 100L
        if (last != null) {
            val age = now - last[4].toLong()
            val change = abs(last[0] - nr) + abs(last[1] - ng) + abs(last[2] - nb) + abs(last[3] - level) * 255
            if (age < minGap || (change < 12f && age < 2_000L)) return
        }
        paint(light, nr, ng, nb, level)
        sent[light.key] = floatArrayOf(nr.toFloat(), ng.toFloat(), nb.toFloat(), level, now.toFloat())
    }

    private fun paint(light: Light, r: Int, g: Int, b: Int, level: Float) {
        when (light.kind) {
            Kind.Wiz -> WizLights.color(light.ip, r, g, b, level)
            Kind.Tuya -> {
                val link = link(light) ?: return
                val hsv = FloatArray(3)
                android.graphics.Color.RGBToHSV(r, g, b, hsv)
                val h = hsv[0].toInt().coerceIn(0, 360)
                val s = (hsv[1] * 1000).toInt().coerceIn(0, 1000)
                val v = (level * 1000).toInt().coerceIn(10, 1000)
                val dps = TuyaDps.of(light)
                val update = when {
                    dps.control != null -> mapOf(dps.control.toString() to "1%04x%04x%04x%04x%04x".format(h, s, v, 0, 0))
                    dps.v1 -> mapOf(dps.colour.toString() to "%02x%02x%02x0%03x%02x%02x".format(r * v / 1000, g * v / 1000, b * v / 1000, h, s * 255 / 1000, v * 255 / 1000))
                    else -> mapOf(dps.colour.toString() to "%04x%04x%04x".format(h, s, v))
                }
                link.set(update)
            }
        }
    }

    private fun warm(light: Light, level: Float) {
        when (light.kind) {
            Kind.Wiz -> WizLights.warm(light.ip, level)
            Kind.Tuya -> {
                val link = link(light) ?: return
                val dps = TuyaDps.of(light)
                val bright = if (dps.v1) (level * 255).toInt().coerceIn(25, 255) else (level * 1000).toInt().coerceIn(10, 1000)
                link.set(mapOf(dps.switch.toString() to true, dps.mode.toString() to "white", dps.bright.toString() to bright, dps.temp.toString() to 0))
            }
        }
    }

    private fun link(light: Light): TuyaLocal.Link? {
        val key = light.tuyaKey ?: return null
        links[light.key]?.let { if (!it.broken) return it else { it.close(); links.remove(light.key) } }
        val retryAt = linkRetryAt[light.key] ?: 0L
        if (SystemClock.elapsedRealtime() < retryAt) return null
        return try {
            val link = TuyaLocal.Link(light.key.removePrefix("tuya:"), light.ip, key.toByteArray(), light.version ?: "3.3")
            link.open()
            links[light.key] = link
            val dps = TuyaDps.of(light)
            link.query()
            if (light.role != Role.Room) link.set(mapOf(dps.switch.toString() to true, dps.mode.toString() to "colour"))
            link
        } catch (error: Throwable) {
            Log.i(TAG, "${light.name}: can't connect (${error.message ?: error.javaClass.simpleName})")
            linkRetryAt[light.key] = SystemClock.elapsedRealtime() + 5_000L
            if (error.message == "Wrong local key") say("${light.name}: its key changed (was it reset?). Connect Smart Life again.")
            null
        }
    }

    private fun start() {
        live = true
        history.clear()
        sent.clear()
        lastCinema = null
        Log.i(TAG, "Lights following the picture")
        main.post {
            Ambilight.setExternalDemand(true)
            // While casting, the Thor's muted copy of the video is where the colours come from.
            if (ThorCast.casting() && !DualScreenSettings.isOn(DualScreenSettings.Feature.CastMirror)) {
                mirrorWasOff = true
                DualScreenSettings.setFeature(DualScreenSettings.Feature.CastMirror, true)
            }
        }
        for (light in mutableState.value.lights) {
            if (light.role == Role.Off || !light.reachable) continue
            before[light.key] = when (light.kind) {
                Kind.Wiz -> WizLights.state(light.ip)
                Kind.Tuya -> null
            }
            if (light.kind == Kind.Tuya) link(light)
        }
        // Tuya lights report their state shortly after connecting.
        worker.postDelayed({
            for ((key, link) in links) if (before[key] == null) before[key] = link.lastDps?.toString()
        }, 1_200L)
        mutableState.update { it.copy(live = true) }
        say("Room lights following the picture")
    }

    private fun stop() {
        live = false
        stopPendingSince = 0L
        Log.i(TAG, "Lights back to how they were")
        for (light in mutableState.value.lights) restoreOne(light)
        links.values.forEach { it.close() }
        links.clear()
        before.clear()
        history.clear()
        main.post {
            Ambilight.setExternalDemand(false)
            if (mirrorWasOff) {
                mirrorWasOff = false
                DualScreenSettings.setFeature(DualScreenSettings.Feature.CastMirror, false)
            }
        }
        mutableState.update { it.copy(live = false) }
    }

    private fun restoreOne(light: Light) {
        runCatching {
            when (light.kind) {
                Kind.Wiz -> (before[light.key] as? JSONObject)?.let { WizLights.restore(light.ip, it) }
                Kind.Tuya -> {
                    val saved = (before[light.key] as? String)?.let { JSONObject(it) } ?: return@runCatching
                    val link = link(light) ?: return@runCatching
                    val dps = TuyaDps.of(light)
                    val keys = listOf(dps.switch, dps.mode, dps.bright, dps.temp, dps.colour).map { it.toString() }
                    val restore = keys.filter { saved.has(it) }.associateWith { saved.get(it) }
                    if (restore.isNotEmpty()) link.set(restore)
                }
            }
        }
    }

    private fun say(text: String) = main.post { NuvioToastController.show(text, 3_000L) }

    // ------------------------------------------------------------------ saving

    private fun saveLights() {
        val array = JSONArray()
        for (light in mutableState.value.lights) {
            array.put(
                JSONObject()
                    .put("key", light.key)
                    .put("kind", light.kind.name)
                    .put("name", light.name)
                    .put("ip", light.ip)
                    .put("role", light.role.name)
                    .put("tuyaKey", light.tuyaKey)
                    .put("version", light.version)
                    .put("dps", JSONObject(light.dps)),
            )
        }
        prefs.edit().putString("lights", array.toString()).apply()
    }

    private fun loadLights(): List<Light> = runCatching {
        val array = JSONArray(prefs.getString("lights", "[]"))
        (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            val dps = item.optJSONObject("dps")
            Light(
                key = item.getString("key"),
                kind = Kind.valueOf(item.getString("kind")),
                name = item.getString("name"),
                ip = item.optString("ip"),
                role = Role.entries.firstOrNull { it.name == item.optString("role") } ?: Role.Off,
                tuyaKey = item.optString("tuyaKey").takeIf { it.isNotBlank() && it != "null" },
                version = item.optString("version").takeIf { it.isNotBlank() && it != "null" },
                dps = dps?.keys()?.asSequence()?.associateWith { dps.getInt(it) } ?: emptyMap(),
            )
        }
    }.getOrDefault(emptyList())

    /** A one-line summary for Diagnostics. */
    fun describe(): String {
        val state = mutableState.value
        return "Room lights: ${if (state.enabled) "on" else "off"} · ${state.mode.label} · ${if (live) "LIVE" else "idle"} · " +
            state.lights.joinToString { "${it.name} (${it.kind}, ${it.role.label}, ${if (it.reachable) "on Wi-Fi" else "not found"}${it.version?.let { v -> ", v$v" } ?: ""})" }
                .ifBlank { "no lights" }
    }
}

/** Which data points a Smart Life light uses for each job (from its specification, else the usual numbers). */
private class TuyaDps(val switch: Int, val mode: Int, val bright: Int, val temp: Int, val colour: Int, val control: Int?, val v1: Boolean) {
    companion object {
        fun of(light: SmartLights.Light): TuyaDps {
            val d = light.dps
            val colour = d["colour_data_v2"] ?: d["colour_data"]
            val v1 = colour == 5 || (colour == null && light.version == "3.1")
            return if (v1) {
                TuyaDps(d["switch_led"] ?: 1, d["work_mode"] ?: 2, d["bright_value"] ?: 3, d["temp_value"] ?: 4, colour ?: 5, null, true)
            } else {
                TuyaDps(
                    switch = d["switch_led"] ?: 20,
                    mode = d["work_mode"] ?: 21,
                    bright = d["bright_value_v2"] ?: d["bright_value"] ?: 22,
                    temp = d["temp_value_v2"] ?: d["temp_value"] ?: 23,
                    colour = colour ?: 24,
                    control = d["control_data"],
                    v1 = false,
                )
            }
        }
    }
}
