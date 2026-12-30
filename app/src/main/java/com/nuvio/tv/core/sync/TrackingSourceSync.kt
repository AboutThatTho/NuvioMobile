package com.nuvio.tv.core.sync

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Where the library and the watch progress come from, as the account keeps it. A device without the chosen service
 * falls back to Nuvio and remembers the choice (TrackingSourceController). That is its own affair: the account gets the
 * choice, not the fallback, which used to turn every other device to Nuvio too.
 */
internal object TrackingSourceSync {
    const val FEATURE = "trakt_settings"
    private const val REMEMBERED = "remembered_"
    /** Each source's key, and its value when Nuvio itself is the source. */
    private val sources = mapOf("watch_progress_source" to "NUVIO_SYNC", "library_source_mode" to "LOCAL")

    /** These settings with what was chosen, and nothing remembered. */
    fun chosen(settings: JsonObject): JsonObject = JsonObject(buildMap {
        putAll(settings)
        sources.forEach { (key, nuvio) ->
            val remembered = remove(REMEMBERED + key) ?: return@forEach
            if (!text(remembered).isNullOrBlank() && (text(this[key]) ?: nuvio) == nuvio) put(key, remembered)
        }
    })

    /** [chosen], to send. The account keeps a value that is merely left out, so an old remembered one is blanked. */
    fun toAccount(settings: JsonObject): JsonObject = JsonObject(buildMap {
        putAll(chosen(settings))
        sources.keys.forEach { if (it in this) put(REMEMBERED + it, blank) }
    })

    /** The setting whose sharing rule goes for [key]: a remembered source follows its source. */
    fun ruledBy(key: String): String = key.removePrefix(REMEMBERED).takeIf { it in sources } ?: key

    /**
     * An older version left Nuvio with a remembered source in the account: a fallback, or Nuvio chosen by hand since.
     * A device that has its own value for [key] keeps it.
     */
    fun unclear(account: JsonObject?, key: String): Boolean {
        val source = ruledBy(key)
        val nuvio = sources[source] ?: return false
        return !text(account?.get(REMEMBERED + source)).isNullOrBlank() && (text(account?.get(source)) ?: nuvio) == nuvio
    }

    private val blank = JsonObject(mapOf("type" to JsonPrimitive("string"), "value" to JsonPrimitive("")))
    private fun text(value: JsonElement?): String? = (value as? JsonObject)?.get("value")?.jsonPrimitive?.contentOrNull
}
