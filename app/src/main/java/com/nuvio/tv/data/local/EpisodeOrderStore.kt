package com.nuvio.tv.data.local

import android.util.Log
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.EpisodeOrder
import com.nuvio.tv.domain.model.EpisodeOrders
import com.nuvio.tv.domain.model.Meta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The playback order each profile picked for a show, saved whole, so it holds without a connection.
 * Keeps [EpisodeOrders] at the active profile's; with the setting off that is none, and the picks stay.
 */
@Singleton
class EpisodeOrderStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager,
    private val playerSettings: PlayerSettingsDataStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Whether shows offer their other orders. */
    val enabled = playerSettings.playerSettings.map { it.playbackOrders }.distinctUntilChanged()

    fun start() {
        scope.launch {
            combine(
                profileManager.activeProfileId.flatMapLatest { factory.get(it, FEATURE).data }.map(::readEpisodeOrders),
                enabled
            ) { orders, on -> if (on) orders else emptyMap() }.distinctUntilChanged().collect(EpisodeOrders::set)
        }
    }

    /** Lists [meta]'s episodes in [order] from now on, or in their own again when it is null. */
    suspend fun choose(meta: Meta, order: EpisodeOrder?) {
        val ids = listOfNotNull(meta.id, meta.imdbId).filter { it.isNotBlank() }.distinct()
        factory.get(profileManager.activeProfileId.value, FEATURE).edit { prefs ->
            if (order == null) ids.forEach { prefs.remove(keyOf(it)) }
            else order.toJson().let { json -> ids.forEach { prefs[keyOf(it)] = json } }
        }
    }

    private companion object {
        const val FEATURE = "episode_orders"
        const val PREFIX = "order:"

        fun keyOf(contentId: String) = stringPreferencesKey(PREFIX + contentId)

        fun readEpisodeOrders(prefs: Preferences): Map<String, EpisodeOrder> = prefs.asMap().mapNotNull { (key, value) ->
            if (!key.name.startsWith(PREFIX)) return@mapNotNull null
            (value as? String)?.toEpisodeOrder()?.let { key.name.removePrefix(PREFIX) to it }
        }.toMap()
    }
}

internal fun EpisodeOrder.toJson(): String = JSONObject()
    .put("id", id).put("name", name).putOpt("type", type)
    .put("numbers", JSONArray(numbers.flatMap { (own, shown) -> listOf(own.first, own.second, shown.first, shown.second) }))
    .toString()

internal fun String.toEpisodeOrder(): EpisodeOrder? = runCatching {
    val json = JSONObject(this)
    val flat = json.getJSONArray("numbers")
    EpisodeOrder(json.getString("id"), json.getString("name"), (0 until flat.length() step 4).associate { i ->
        (flat.getInt(i) to flat.getInt(i + 1)) to (flat.getInt(i + 2) to flat.getInt(i + 3))
    }, json.optInt("type").takeIf { it > 0 })
}.onFailure { Log.w("EpisodeOrderStore", "Skipped an unreadable playback order", it) }.getOrNull()
