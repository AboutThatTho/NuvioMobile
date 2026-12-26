package com.nuvio.tv.livetv.sync

import org.json.JSONArray
import org.json.JSONObject

/**
 * nuTube's pinned channels, hidden Home rows and "Not interested" videos, combined item by item: what either device added since the last
 * sync is kept, and only what someone took off goes. Taking one side's whole list would drop the other's pins.
 */
internal object NuTubeListMerge {
    private const val PINS = LauncherSettingsSync.PREFIX + "nutube_pinned_channels/pins"
    private const val ROWS = LauncherSettingsSync.PREFIX + "nutube_hidden_rows/titles"

    private const val NOT_INTERESTED = LauncherSettingsSync.PREFIX + "nutube_not_interested/video_ids"

    /** The combined entry for [key], or null when it isn't one of these lists or only one side has it. */
    fun merge(key: String, base: JSONObject?, local: JSONObject, remote: JSONObject): JSONObject? {
        if (key != PINS && key != ROWS && key != NOT_INTERESTED) return null
        val here = items(key, local.optJSONObject(key)) ?: return null
        val there = items(key, remote.optJSONObject(key)) ?: return null
        val before = items(key, base?.optJSONObject(key)).orEmpty()
        val out = there.filterKeys { it in here || it !in before } + here.filterKeys { it !in there && it !in before }
        return when (key) {
            PINS -> JSONObject().put("t", "str").put("v", out.values.joinToString("\n"))
            NOT_INTERESTED -> JSONObject().put("t", "str").put("v", out.values.joinToString(","))
            else -> JSONObject().put("t", "s").put("v", JSONArray(out.values.sorted()))
        }
    }

    /** By what makes an item the same one: a channel's or video's id, or a row's name whatever its capitals. */
    private fun items(key: String, entry: JSONObject?): Map<String, String>? = when (val value = entry?.opt("v")) {
        is String -> when (key) {
            PINS -> value.lines().filter { it.isNotBlank() }.associateBy { it.substringBefore('\t') }
            NOT_INTERESTED -> value.split(',').filter { it.isNotBlank() }.associateBy { it }
            else -> null
        }
        is JSONArray -> (0 until value.length()).map { value.getString(it) }.associateBy { it.trim().lowercase() }.takeIf { key == ROWS }
        else -> null
    }
}
