package com.nuvio.tv.youtube

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Channel pictures for nuTube's video cards. YouTube's feeds don't include them, so they are collected where they do
 * appear (your subscribed channels, channel cards, a video's details in the player) and kept on the device, by
 * channel id and by channel name (feed cards often carry only the name). A card whose channel isn't known yet shows
 * the channel's first letter instead.
 */
object YouTubeChannelAvatars {
    private const val PREFS = "nutube_channel_avatars"
    private const val KEY_WARMED = "warmed_at"
    private const val MAX = 600
    /** Subscribed channels are read again at most this often. */
    private const val WARM_EVERY_MS = 24 * 60 * 60 * 1000L

    private val _all = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Every known picture, by channel id and by lower-case name. Cards watch it, so one learned later appears. */
    val all: StateFlow<Map<String, String>> = _all.asStateFlow()
    @Volatile private var loaded = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Reads the saved pictures once per process. Cheap; call from anywhere. */
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val saved = prefs(context).all.filterKeys { it != KEY_WARMED }.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }
        _all.update { saved.toMap() + it }
    }

    /** The picture for a card's channel, if known. */
    fun find(all: Map<String, String>, channelId: String?, name: String?): String? =
        channelId?.let { all[it] } ?: name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let { all[it] }

    /** Learns [url] as the picture of the channel with [channelId] and/or [name]. */
    fun record(context: Context, channelId: String?, name: String?, url: String?) {
        val picture = url?.takeIf { it.isNotBlank() } ?: return
        val keys = listOfNotNull(channelId?.takeIf { it.isNotBlank() }, name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() })
        if (keys.isEmpty() || keys.all { _all.value[it] == picture }) return
        _all.update { current -> (if (current.size > MAX) emptyMap() else current) + keys.associateWith { picture } }
        val edit = prefs(context).edit()
        if (_all.value.size <= keys.size) edit.clear()
        keys.forEach { edit.putString(it, picture) }
        edit.apply()
    }

    /** Whether the subscribed channels should be read again for their pictures (once a day). */
    fun shouldWarm(context: Context): Boolean =
        System.currentTimeMillis() - prefs(context).getLong(KEY_WARMED, 0L) > WARM_EVERY_MS

    fun markWarmed(context: Context) {
        prefs(context).edit().putLong(KEY_WARMED, System.currentTimeMillis()).apply()
    }
}
