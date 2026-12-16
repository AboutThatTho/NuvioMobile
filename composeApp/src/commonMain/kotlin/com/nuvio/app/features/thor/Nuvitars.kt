package com.nuvio.app.features.thor

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Nuvitars in Watch Together, shared with Nuvio TV Thor: each person's Nuvitar rides along in the party's
 * presence and status messages as an extra "thor_avatar" field ({look, body, level}), which other Nuvio apps
 * ignore. Ours comes from the TV (over the Thor Link) and is kept, so it's there even when the TV isn't.
 */
object Nuvitars {
    private const val KEY = "nuvitar_me"

    /** What the TV last told us about you (its "me" message, as text). */
    val meJson = MutableStateFlow<String?>(null)
    /** Everyone else's, by party member id. */
    val members = MutableStateFlow<Map<String, JsonObject>>(emptyMap())

    internal fun load() {
        meJson.value = ThorStore.get(KEY)
    }

    fun setMe(json: String) {
        if (json == meJson.value) return
        meJson.value = json
        ThorStore.put(KEY, json)
    }

    /** {look, body, level} for presence, or null with no Nuvitar. */
    fun own(): JsonObject? {
        val me = runCatching { Json.parseToJsonElement(meJson.value ?: return null).jsonObject }.getOrNull() ?: return null
        val look = me["look"]?.takeIf { it is JsonObject }
        val body = me["body"]?.takeIf { it is JsonObject }
        if (look == null && body == null) return null
        return JsonObject(buildMap {
            look?.let { put("look", it) }
            body?.let { put("body", it) }
            me["level"]?.let { put("level", it) }
            me["title"]?.let { put("title", it) }
        })
    }

    fun withOwn(presence: JsonObject): JsonObject = own()?.let { JsonObject(presence + ("thor_avatar" to it)) } ?: presence

    fun seen(memberId: String?, payload: JsonElement?) {
        val obj = runCatching { payload?.jsonObject }.getOrNull() ?: return
        val id = memberId ?: (obj["member_id"] as? JsonPrimitive)?.contentOrNull ?: return
        val extra = runCatching { obj["thor_avatar"]?.jsonObject }.getOrNull() ?: return
        if (members.value[id] == extra) return
        members.value = members.value + (id to extra)
    }

    fun clear() {
        members.value = emptyMap()
    }
}
