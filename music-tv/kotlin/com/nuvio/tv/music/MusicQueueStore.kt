/*
 * Nuvio One by zoga2o3-ops and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicQueueStore.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import android.content.Context
import com.music.bitchord.data.model.Song
import org.json.JSONArray
import org.json.JSONObject

/** The queue as it was when the app last went away. */
data class RestoredMusicQueue(
    val songs: List<Song>,
    val index: Int,
    val positionMs: Long,
    val durationMs: Long,
    val repeatMode: RepeatMode,
    val shuffle: Boolean
)

/**
 * Small persistent snapshot of the Music queue and playhead.
 *
 * The queue lives outside ExoPlayer so a process restart would otherwise lose it. This is
 * deliberately a SharedPreferences string rather than another database: it is one row,
 * written rarely, and read once when the player is first built. The playhead changes every few
 * seconds, so it has a file of its own: a queue can be thousands of songs.
 */
internal class MusicQueueStorage internal constructor(private val library: MusicRuntime) {
    private val PREFS = "nuvio_music_queue"
    private val PLAYHEAD_PREFS = "nuvio_music_queue_playhead"
    private val KEY_SNAPSHOT = "snapshot"
    /** The songs written last. Only for [MusicSaver]'s thread. */
    private var written: List<Song>? = null

    fun save(context: Context, state: MusicPlayerStore.State) {
        if (library.removed) return
        if (state.queue.isEmpty() || state.index !in state.queue.indices) {
            clear(context)
            return
        }
        MusicSaver.save(library.name(PREFS)) {
            if (library.removed) return@save
            if (state.queue !== written) {
                val songs = JSONArray().apply { state.queue.forEach { song -> put(songJson(song)) } }
                write(context, PREFS, JSONObject().put("songs", songs))
                written = state.queue
            }
            write(context, PLAYHEAD_PREFS, JSONObject().apply {
                put("index", state.index)
                put("positionMs", state.positionMs.coerceAtLeast(0L))
                put("durationMs", state.durationMs.coerceAtLeast(0L))
                put("repeat", state.repeatMode.name)
                put("shuffle", state.shuffle)
            })
        }
    }

    private fun write(context: Context, file: String, json: JSONObject) {
        library.musicSecurePreferences.open(context, file).edit().putString(KEY_SNAPSHOT, json.toString()).apply()
    }

    private fun read(context: Context, file: String): JSONObject? =
        library.musicSecurePreferences.open(context, file).getString(KEY_SNAPSHOT, null)?.let(::JSONObject)

    fun restore(context: Context): RestoredMusicQueue? = runCatching {
        MusicSaver.finish() // Of this profile's last time open.
        val snapshot = read(context, PREFS) ?: return null
        val songsJson = snapshot.optJSONArray("songs") ?: return null
        // Until 1.3.0-beta.2 the playhead was saved with the songs.
        val json = read(context, PLAYHEAD_PREFS) ?: snapshot
        val songs = buildList {
            for (index in 0 until songsJson.length()) {
                songFromJson(songsJson.optJSONObject(index))?.let(::add)
            }
        }
        if (songs.isEmpty()) return null
        val savedIndex = json.optInt("index", 0)
        val index = savedIndex.coerceIn(0, songs.lastIndex)
        val repeat = runCatching {
            RepeatMode.valueOf(json.optString("repeat", RepeatMode.OFF.name))
        }.getOrDefault(RepeatMode.OFF)
        RestoredMusicQueue(
            songs = songs,
            index = index,
            positionMs = json.optLong("positionMs", 0L).coerceAtLeast(0L),
            durationMs = json.optLong("durationMs", 0L).coerceAtLeast(0L),
            repeatMode = repeat,
            shuffle = json.optBoolean("shuffle", false)
        )
    }.getOrNull()

    fun clear(context: Context) = MusicSaver.save(library.name(PREFS)) {
        written = null
        if (!library.removed) for (file in listOf(PREFS, PLAYHEAD_PREFS)) {
            library.musicSecurePreferences.open(context, file).edit().remove(KEY_SNAPSHOT).apply()
        }
    }

    private fun songJson(song: Song): JSONObject = JSONObject().apply {
        put("videoId", song.videoId)
        put("title", song.title)
        put("artist", song.artist)
        put("thumbnailUrl", song.thumbnailUrl ?: JSONObject.NULL)
        put("durationText", song.durationText ?: JSONObject.NULL)
        put("artistId", song.artistId ?: JSONObject.NULL)
        put("albumId", song.albumId ?: JSONObject.NULL)
        put("albumName", song.albumName ?: JSONObject.NULL)
        put("isVideo", song.isVideo)
        put("isVideoOrigin", song.isVideoOrigin)
        put("localUri", song.localUri ?: JSONObject.NULL)
        put("localPath", song.localPath ?: JSONObject.NULL)
        put("downloadFormat", song.downloadFormat ?: JSONObject.NULL)
        put("trackNumber", song.trackNumber ?: JSONObject.NULL)
        put("radioName", song.radioName ?: JSONObject.NULL)
    }

    private fun songFromJson(json: JSONObject?): Song? {
        if (json == null) return null
        val videoId = json.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        return Song(
            videoId = videoId,
            title = json.optString("title", videoId),
            artist = json.optString("artist"),
            thumbnailUrl = json.stringOrNull("thumbnailUrl"),
            durationText = json.stringOrNull("durationText"),
            artistId = json.stringOrNull("artistId"),
            albumId = json.stringOrNull("albumId"),
            albumName = json.stringOrNull("albumName"),
            isVideo = json.optBoolean("isVideo", false),
            isVideoOrigin = json.optBoolean("isVideoOrigin", false),
            localUri = json.stringOrNull("localUri"),
            localPath = json.stringOrNull("localPath"),
            downloadFormat = json.stringOrNull("downloadFormat"),
            trackNumber = if (json.isNull("trackNumber")) null else json.optInt("trackNumber"),
            radioName = json.stringOrNull("radioName")
        )
    }

    private fun JSONObject.stringOrNull(name: String): String? =
        if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }
}
