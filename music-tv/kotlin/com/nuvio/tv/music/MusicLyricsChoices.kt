package com.nuvio.tv.music

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** The lyrics source picked for a song with Try Another Source, kept on this device. */
class MusicLyricsChoices @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("music_lyrics_choices", Context.MODE_PRIVATE)

    fun of(videoId: String): String? = prefs.getString(videoId, null)?.substringAfter('|')

    /** Null: back to the one the app picks itself. */
    fun set(videoId: String, source: String?) {
        val edit = prefs.edit()
        if (source == null) edit.remove(videoId)
        else {
            edit.putString(videoId, "${System.currentTimeMillis()}|$source")
            val all = prefs.all
            if (all.size >= MAX) all.entries.sortedBy { (it.value as? String)?.substringBefore('|')?.toLongOrNull() ?: 0L }
                .take(all.size - MAX + 1).forEach { if (it.key != videoId) edit.remove(it.key) }
        }
        edit.apply()
    }

    private companion object {
        const val MAX = 500
    }
}
