package com.nuvio.tv.livetv.sync

import android.content.Context
import com.nuvio.tv.music.MusicLibrarySync
import org.json.JSONObject

/** Music's Liked Songs, playlists and Spotify sign-in in the saved setup ([MusicLibrarySync]), one entry each for every profile. The lists always combine song by song. */
internal object MusicListMerge {
    private const val PREFIX = LauncherSettingsSync.PREFIX + "music_library/"
    private const val NEW = "new"
    private const val GONE = "gone"
    private const val BACKUP = "backup"

    fun combines(key: String) = key.startsWith(PREFIX)

    /** The Spotify sign-in goes with the other logins. */
    fun isSignIn(key: String) = combines(key) && MusicLibrarySync.isSignIn(key.removePrefix(PREFIX))

    fun exportInto(context: Context, data: JSONObject) {
        for ((key, entry) in MusicLibrarySync.export(context)) {
            data.put(PREFIX + key, entry(entry.value).apply { if (entry.new != null) put(NEW, entry.new); if (entry.gone) put(GONE, true) })
        }
    }

    fun restoreFrom(context: Context, data: JSONObject) {
        data.keys().asSequence().filter(::combines).forEach { key ->
            val entry = data.optJSONObject(key) ?: return@forEach
            val value = value(entry) ?: return@forEach
            // One list that can't be read must not keep the rest of the setup from coming in.
            runCatching { MusicLibrarySync.restore(context, key.removePrefix(PREFIX), value, inStep = !entry.optBoolean(BACKUP)) }
        }
    }

    /**
     * The combined entry for [key], or null when it isn't one of these or only one side has it. A list no sync has written
     * here yet can't have had anything taken off, unless [base] is this device's own first upload: an older version of
     * the app passed these lists on without having them.
     */
    fun merge(key: String, base: JSONObject?, local: JSONObject, remote: JSONObject): JSONObject? {
        if (!combines(key)) return null
        val mine = local.optJSONObject(key)
        val here = value(mine) ?: return null
        val there = value(remote.optJSONObject(key)) ?: return null
        val agreed = base?.optJSONObject(key)
        if (agreed == null && mine?.optBoolean(GONE) == true) return entry(here)
        val firstTime = mine?.optString(NEW).orEmpty()
        val before = if (firstTime.isNotEmpty() && agreed?.optString(NEW) != firstTime) null else value(agreed)
        return entry(MusicLibrarySync.combine(key.removePrefix(PREFIX), before, here, there) ?: there)
    }

    /** [saved] for a device that takes it over its own setup, plus the songs already here: nobody gives up a library for a setting. */
    fun withLocalItems(saved: JSONObject, local: JSONObject): JSONObject {
        val out = JSONObject(saved.toString())
        saved.keys().forEach { key -> merge(key, null, local, saved)?.let { out.put(key, it) } }
        return out
    }

    /** A backup adds to what is here now. */
    fun combineBackup(context: Context, data: JSONObject) {
        if (data.keys().asSequence().none(::combines)) return
        val here = JSONObject().also { exportInto(context, it) }
        data.keys().asSequence().filter { combines(it) && !isSignIn(it) }.toList().forEach { key ->
            data.put(key, (merge(key, null, here, data) ?: JSONObject(data.getJSONObject(key).toString())).put(BACKUP, true))
        }
    }

    /** A backup file has no Spotify sign-in: it is for this person's own devices only. */
    fun dropSignIns(data: JSONObject) = data.keys().asSequence().filter(::isSignIn).toList().forEach { data.remove(it) }

    /** [data] without the songs, for when all of it is too big to save. Null: there are none. */
    fun without(data: JSONObject): JSONObject? =
        if (data.keys().asSequence().none(::isList)) null else JSONObject().apply { data.keys().forEach { if (!isList(it)) put(it, data.get(it)) } }

    private fun isList(key: String) = combines(key) && !isSignIn(key)

    private fun entry(value: String) = JSONObject().put("t", "str").put("v", value)
    private fun value(entry: JSONObject?) = (entry?.opt("v") as? String)?.takeIf { entry.opt("t") == "str" }
}
