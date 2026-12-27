package com.nuvio.tv.core.tvlink

import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** The phones a TV lets in, or the TVs a phone has used, by key. One not used for [FORGET_MS] is forgotten, so an old phone doesn't stay let in. */
internal class KnownDevices(private val prefs: SharedPreferences, private val now: () -> Long = System::currentTimeMillis) {
    /** [address] and [port]: where a TV was last ([TvLinkHost] leaves them out for a phone). */
    @Serializable
    data class Device(val name: String, val used: Long, val address: String = "", val port: Int = 0)

    private var devices: Map<String, Device> = runCatching { Json.decodeFromString(SHAPE, prefs.getString(KEY, null).orEmpty()) }.getOrDefault(emptyMap())
        .filterValues { now() - it.used < FORGET_MS }

    @Synchronized fun all(): Map<String, Device> = devices
    @Synchronized fun name(key: String): String? = devices[key]?.takeIf { now() - it.used < FORGET_MS }?.name

    @Synchronized
    fun remember(key: String, name: String, address: String = "", port: Int = 0) {
        devices = devices + (key to Device(name, now(), address, port))
        prefs.edit().putString(KEY, Json.encodeToString(SHAPE, devices)).apply()
    }

    fun used(key: String) { all()[key]?.let { remember(key, it.name, it.address, it.port) } }

    private companion object {
        const val KEY = "devices"
        const val FORGET_MS = 90 * DAY_MS
        val SHAPE = MapSerializer(String.serializer(), Device.serializer())
    }
}
