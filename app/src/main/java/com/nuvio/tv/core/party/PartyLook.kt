package com.nuvio.tv.core.party

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.tv.core.tvlink.WatchedOnTv
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable enum class PartyShown { POP_UPS, CHAT_BOX, PHONE }
@Serializable enum class PartyCorner { TOP_END, TOP_START, BOTTOM_END, BOTTOM_START }
@Serializable enum class PartyTextSize { SMALL, MEDIUM, LARGE }

/** How this TV shows the watch party's messages. [background]: how dark it is behind them, in percent. */
@Serializable
data class PartyLook(
    val shown: PartyShown = PartyShown.POP_UPS, val corner: PartyCorner = PartyCorner.TOP_END, val size: PartyTextSize = PartyTextSize.MEDIUM,
    val background: Int = 70, val quiet: Boolean = false, val noSpoilers: Boolean = true,
) {
    /** Messages and reactions go over the picture. */
    val onScreen: Boolean get() = !quiet && shown != PartyShown.PHONE

    companion object { val BACKGROUNDS = listOf(40, 55, 70, 85, 100) }
}

/** The saved [PartyLook]; [of] gives the one everything shares. No Spoilers follows the user to other devices; the rest is this TV's own. */
class PartyLookStore internal constructor(context: Context) {
    private val prefs = context.getSharedPreferences("watch_party_messages", Context.MODE_PRIVATE) // sync-check: ok: listed in SharingCatalog
    private val _look = MutableStateFlow(read())
    val look: StateFlow<PartyLook> = _look.asStateFlow()
    /** Settings Sync and a restored backup write the file themselves. Kept here: the preferences hold it weakly. */
    private val written = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> _look.value = read() }

    init { prefs.registerOnSharedPreferenceChangeListener(written) }

    fun save(look: PartyLook) {
        prefs.edit().putString("shown", look.shown.name).putString("corner", look.corner.name).putString("size", look.size.name)
            .putInt("background", look.background.coerceIn(0, 100)).putBoolean("quiet", look.quiet).putBoolean("no_spoilers", look.noSpoilers).apply()
        _look.value = read()
    }

    private fun read(): PartyLook {
        val usual = PartyLook()
        return PartyLook(
            named("shown", usual.shown), named("corner", usual.corner), named("size", usual.size),
            prefs.getInt("background", usual.background).coerceIn(0, 100), prefs.getBoolean("quiet", usual.quiet), prefs.getBoolean("no_spoilers", usual.noSpoilers),
        )
    }

    private inline fun <reified T : Enum<T>> named(key: String, usual: T): T = prefs.getString(key, null)?.let { saved -> enumValues<T>().firstOrNull { it.name == saved } } ?: usual

    companion object {
        @Volatile private var only: PartyLookStore? = null
        fun of(context: Context): PartyLookStore = only ?: synchronized(this) { only ?: PartyLookStore(context.applicationContext).also { only = it } }
    }
}

/** The value after [this] one, and the first again after the last. */
internal inline fun <reified T : Enum<T>> T.next(): T = enumValues<T>().let { it[(ordinal + 1) % it.size] }

/** What may be read on this TV now: with No Spoilers, a message about a moment [player] hasn't reached waits for it. */
internal fun List<PartyChatMessage>.readable(look: PartyLook, player: WatchedOnTv?): List<PartyChatMessage> =
    if (!look.noSpoilers || player?.behindParty() != true) this else upTo(player.state().positionMs, player.partyMedia()?.key, behind = true)
