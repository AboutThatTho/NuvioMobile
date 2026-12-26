package com.nuvio.tv.alerts

import android.content.Context
import androidx.annotation.StringRes
import com.nuvio.tv.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** What a phone or tablet can be told about. [key] names the saved choice and Android's notification channel. */
enum class AlertKind(
    val key: String,
    @StringRes val title: Int,
    @StringRes val detail: Int,
    /** On once notifications are on, until it's switched off. */
    val usual: Boolean,
    /** Worth interrupting for: it is about something happening now. */
    val urgent: Boolean,
    /** Nuvio shows it itself while it is open. */
    val shownInApp: Boolean
) {
    EPISODES("episodes", R.string.iptv_rec_new_episodes, R.string.alerts_episodes_sub, usual = true, urgent = false, shownInApp = false),
    VIDEOS("videos", R.string.alerts_videos, R.string.alerts_videos_sub, usual = true, urgent = false, shownInApp = false),
    REMINDERS("reminders", R.string.iptv_settings_reminders, R.string.alerts_reminders_sub, usual = true, urgent = true, shownInApp = true),
    SCORES("scores", R.string.sportsui_score_alerts, R.string.alerts_scores_sub, usual = false, urgent = true, shownInApp = true),
    RECORDINGS("recordings", R.string.alerts_recordings, R.string.alerts_recordings_sub, usual = true, urgent = false, shownInApp = true)
}

/** Settings › Notifications. [on] and [since] are this device's own; the rest is the same on all the person's phones and tablets. */
data class AlertSettings(
    val on: Boolean = false,
    /** When it was switched on: nothing older than that is news. */
    val since: Long = 0L,
    val kinds: Set<AlertKind> = AlertKind.entries.filterTo(HashSet()) { it.usual },
    val quiet: Boolean = false,
    /** The hours (0 to 23) quiet starts and ends. */
    val quietFrom: Int = 22,
    val quietTo: Int = 7,
    /** nuTube channels to hear about, id to name; empty: every channel subscribed to. */
    val channels: Map<String, String> = emptyMap()
) {
    fun wants(kind: AlertKind): Boolean = on && kind in kinds

    fun isQuiet(hour: Int): Boolean = quiet && when {
        quietFrom == quietTo -> false
        quietFrom < quietTo -> hour in quietFrom until quietTo
        else -> hour >= quietFrom || hour < quietTo
    }

    /** Whether a video by this channel is wanted. YouTube's lists don't always give the channel's id. */
    fun wantsChannel(id: String?, name: String?): Boolean =
        channels.isEmpty() || id in channels || (name != null && channels.values.any { it.equals(name, ignoreCase = true) })
}

/**
 * Where [AlertSettings] are kept: whether this device tells anything in [prefs], and what to tell about in [choices],
 * one key each, which Setup Sync carries to the person's other phones and tablets.
 */
object AlertStore {
    internal const val CHOICES = "phone_alert_choices"
    private const val ON = "on"
    private const val SINCE = "since"
    private const val QUIET = "quiet"
    private const val FROM = "quiet_from"
    private const val TO = "quiet_to"
    private const val CHANNELS = "channels"
    private val flow = MutableStateFlow<AlertSettings?>(null)

    internal fun prefs(context: Context) = context.applicationContext.getSharedPreferences("phone_alerts", Context.MODE_PRIVATE)
    private fun choices(context: Context) = context.applicationContext.getSharedPreferences(CHOICES, Context.MODE_PRIVATE)

    fun now(context: Context): AlertSettings = flow.value ?: synchronized(this) {
        flow.value ?: read(context).also { flow.value = it }
    }

    fun settings(context: Context): StateFlow<AlertSettings?> {
        now(context)
        return flow.asStateFlow()
    }

    fun update(context: Context, change: (AlertSettings) -> AlertSettings): AlertSettings = synchronized(this) {
        val before = now(context)
        change(before).also { after ->
            prefs(context).edit().putBoolean(ON, after.on).putLong(SINCE, after.since).apply()
            val edit = choices(context).edit()
            // Only what changed: a choice never made here doesn't replace another device's.
            AlertKind.entries.forEach { if ((it in after.kinds) != (it in before.kinds)) edit.putBoolean(it.key, it in after.kinds) }
            if (after.quiet != before.quiet) edit.putBoolean(QUIET, after.quiet)
            if (after.quietFrom != before.quietFrom) edit.putInt(FROM, after.quietFrom)
            if (after.quietTo != before.quietTo) edit.putInt(TO, after.quietTo)
            if (after.channels != before.channels) edit.putString(CHANNELS, JSONObject(after.channels).toString())
            edit.apply()
            flow.value = after
        }
    }

    /** After Setup Sync wrote the choices. True when they are different now. */
    fun reload(context: Context): Boolean = synchronized(this) {
        val before = now(context)
        read(context).also { flow.value = it } != before
    }

    private fun read(context: Context): AlertSettings {
        val usual = AlertSettings()
        val own = prefs(context)
        val chosen = choices(context)
        return AlertSettings(
            on = own.getBoolean(ON, false),
            since = own.getLong(SINCE, 0L),
            kinds = AlertKind.entries.filterTo(HashSet()) { chosen.getBoolean(it.key, it.usual) },
            quiet = chosen.getBoolean(QUIET, false),
            quietFrom = chosen.getInt(FROM, usual.quietFrom).coerceIn(0, 23),
            quietTo = chosen.getInt(TO, usual.quietTo).coerceIn(0, 23),
            channels = runCatching {
                JSONObject(chosen.getString(CHANNELS, null).orEmpty().ifBlank { "{}" }).let { o -> o.keys().asSequence().associateWith { o.optString(it) } }
            }.getOrDefault(emptyMap())
        )
    }
}
