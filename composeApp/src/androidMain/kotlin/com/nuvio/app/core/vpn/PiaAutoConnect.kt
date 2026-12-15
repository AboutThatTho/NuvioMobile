package com.nuvio.app.core.vpn

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.nuvio.app.core.ui.NuvioToastController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

private const val TAG = "NuvioPiaAuto"

/**
 * Turns PIA on and off by itself as the Thor changes networks: always on a Wi-Fi network you
 * named (work, where streams are blocked), never on another (home), and a choice for every other
 * Wi-Fi and for mobile data. It only turns off a connection it turned on itself, unless the
 * network is one you said never to use PIA on.
 */
object PiaAutoConnect {
    enum class Rule { Always, Never }

    enum class Fallback(val label: String) { LeaveAsIs("Leave as is"), UsePia("Use PIA") }

    data class State(
        val enabled: Boolean = false,
        /** Android only shares Wi-Fi names with apps allowed to see location. */
        val canSeeWifiName: Boolean = false,
        val onWifi: Boolean = false,
        /** The Wi-Fi network the Thor is on, when its name can be read. */
        val wifiName: String? = null,
        val rules: Map<String, Rule> = emptyMap(),
        val otherWifi: Fallback = Fallback.LeaveAsIs,
        val mobileData: Fallback = Fallback.LeaveAsIs,
        val lastAction: String? = null,
    )

    private const val PREFS = "nuvio_pia_auto"
    private lateinit var appContext: Context
    private lateinit var prefs: SharedPreferences
    private val main = Handler(Looper.getMainLooper())
    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()
    private var callback: ConnectivityManager.NetworkCallback? = null
    /** Every real (non-VPN) network the Thor has, so PIA's own tunnel doesn't hide a network change. */
    private val networks = LinkedHashMap<Network, NetworkCapabilities>()
    private var lastCapabilities: NetworkCapabilities? = null
    private var waitedForName = false
    /** The network a decision was last made for, so the same network isn't acted on twice. */
    private var decidedFor: String? = null
    private val decide = Runnable { decideNow() }

    fun initialize(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val rules = runCatching {
            val json = JSONObject(prefs.getString("rules", "{}") ?: "{}")
            json.keys().asSequence().associateWith { Rule.valueOf(json.getString(it)) }
        }.getOrDefault(emptyMap())
        mutableState.value = State(
            enabled = prefs.getBoolean("enabled", false),
            canSeeWifiName = hasLocationPermission(),
            rules = rules,
            otherWifi = Fallback.entries.firstOrNull { it.name == prefs.getString("other_wifi", null) } ?: Fallback.LeaveAsIs,
            mobileData = Fallback.entries.firstOrNull { it.name == prefs.getString("mobile_data", null) } ?: Fallback.LeaveAsIs,
        )
        watch()
    }

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean("enabled", on).apply()
        mutableState.value = mutableState.value.copy(enabled = on, lastAction = null)
        decidedFor = null
        if (on) schedule(500L)
    }

    /** Saves a rule for the Wi-Fi network [name] (null clears it), and applies it if that's this network. */
    fun setRule(name: String, rule: Rule?) {
        val rules = mutableState.value.rules.toMutableMap()
        if (rule == null) rules.remove(name) else rules[name] = rule
        prefs.edit().putString("rules", JSONObject(rules.mapValues { it.value.name }).toString()).apply()
        mutableState.value = mutableState.value.copy(rules = rules)
        decidedFor = null
        schedule(300L)
    }

    fun setOtherWifi(fallback: Fallback) {
        prefs.edit().putString("other_wifi", fallback.name).apply()
        mutableState.value = mutableState.value.copy(otherWifi = fallback)
        decidedFor = null
        schedule(300L)
    }

    fun setMobileData(fallback: Fallback) {
        prefs.edit().putString("mobile_data", fallback.name).apply()
        mutableState.value = mutableState.value.copy(mobileData = fallback)
        decidedFor = null
        schedule(300L)
    }

    /** After the location permission was answered: watch again so Wi-Fi names come through. */
    fun permissionChanged() {
        mutableState.value = mutableState.value.copy(canSeeWifiName = hasLocationPermission())
        watch()
    }

    fun hasLocationPermission(): Boolean =
        appContext.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun watch() {
        val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        callback?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
        val listener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { networks[network] = caps; changed() }
                override fun onLost(network: Network) { networks.remove(network); changed() }
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { networks[network] = caps; changed() }
                override fun onLost(network: Network) { networks.remove(network); changed() }
            }
        }
        callback = listener
        networks.clear()
        // A plain request leaves VPNs out, so these are the Wi-Fi and mobile networks underneath.
        val request = android.net.NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { connectivity.registerNetworkCallback(request, listener, main) }
            .onFailure { Log.w(TAG, "Can't watch networks", it) }
    }

    private fun changed() {
        // Wi-Fi wins over mobile data, as Android itself prefers it.
        val caps = networks.values.firstOrNull { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }
            ?: networks.values.firstOrNull { it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) }
            ?: networks.values.firstOrNull()
        lastCapabilities = caps
        waitedForName = false
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val name = if (wifi) wifiName(caps) else null
        mutableState.value = mutableState.value.copy(onWifi = wifi, wifiName = name, canSeeWifiName = hasLocationPermission())
        // Networks settle over a few seconds (sign-in pages, the name arriving late).
        schedule(3_000L)
    }

    private fun wifiName(caps: NetworkCapabilities?): String? {
        val info = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) caps?.transportInfo as? WifiInfo else null)
        @Suppress("DEPRECATION")
        val raw = info?.ssid ?: runCatching {
            (appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager).connectionInfo?.ssid
        }.getOrNull()
        return raw?.removeSurrounding("\"")?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
    }

    private fun schedule(delayMs: Long) {
        main.removeCallbacks(decide)
        main.postDelayed(decide, delayMs)
    }

    private fun decideNow() {
        val state = mutableState.value
        if (!state.enabled || !PiaVpn.ui.value.signedIn) return
        val caps = lastCapabilities ?: return
        // Another VPN app (the PIA app itself, say) already covers everything.
        val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val otherVpn = !PiaVpn.ui.value.active &&
            connectivity.getNetworkCapabilities(connectivity.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        if (otherVpn) return
        val mobile = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        if (!mobile && !wifi) return
        if (wifi && state.wifiName == null && state.rules.isNotEmpty() && hasLocationPermission() && !waitedForName) {
            // The name hasn't come through yet; give it a few more seconds rather than guess.
            waitedForName = true
            schedule(5_000L)
            return
        }
        val key = if (wifi) "wifi:${state.wifiName}" else "mobile"
        if (key == decidedFor) return
        decidedFor = key

        val rule = state.wifiName?.let { state.rules[it] }
        val fallback = if (wifi) state.otherWifi else state.mobileData
        val wantOn = when {
            rule == Rule.Always -> true
            rule == Rule.Never -> false
            fallback == Fallback.UsePia -> true
            else -> null // leave as is
        }
        val place = state.wifiName ?: if (mobile) "mobile data" else "this Wi-Fi"
        val active = PiaVpn.ui.value.active
        when {
            wantOn == true && !active -> {
                Log.i(TAG, "Turning PIA on for $place")
                prefs.edit().putBoolean("auto_started", true).apply()
                PiaVpn.autoConnect()
                say("PIA on · $place")
            }
            wantOn == false && active -> {
                Log.i(TAG, "Turning PIA off for $place (never here)")
                prefs.edit().putBoolean("auto_started", false).apply()
                PiaVpn.disconnect()
                say("PIA off · $place")
            }
            wantOn == null && active && prefs.getBoolean("auto_started", false) -> {
                // Left the network PIA was turned on for.
                Log.i(TAG, "Turning PIA off: left the network it was on for")
                prefs.edit().putBoolean("auto_started", false).apply()
                PiaVpn.disconnect()
                say("PIA off · $place")
            }
        }
    }

    /** A manual Connect or Turn off takes over from auto-connect until the network changes. */
    fun manualChange() {
        if (::prefs.isInitialized) prefs.edit().putBoolean("auto_started", false).apply()
    }

    private fun say(text: String) {
        mutableState.value = mutableState.value.copy(lastAction = text)
        NuvioToastController.show(text, 3_000L)
    }
}
