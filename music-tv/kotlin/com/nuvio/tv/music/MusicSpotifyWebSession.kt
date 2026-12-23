package com.nuvio.tv.music

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SpotifyWebSessionState(
    val connected: Boolean = false,
    val accountName: String? = null
)

/**
 * The Spotify sign-in: the `sp_dc` cookie from Spotify's own sign-in page. Encrypted like Music's other secrets and
 * never logged.
 */
class MusicSpotifyWebSessionStore internal constructor(private val library: MusicRuntime) {
    private var prefs: SharedPreferences? = null
    private val _state = MutableStateFlow(SpotifyWebSessionState())
    val state: StateFlow<SpotifyWebSessionState> = _state.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val store = library.musicSecurePreferences.open(context, PREFS)
        prefs = store
        val cookie = store.getString(KEY_COOKIE, null).orEmpty()
        val name = store.getString(KEY_NAME, null).orEmpty()
        _state.value = SpotifyWebSessionState(
            connected = cookie.isNotBlank(),
            accountName = name.takeIf { it.isNotBlank() }
        )
    }

    fun cookie(context: Context): String {
        init(context)
        return prefs?.getString(KEY_COOKIE, null).orEmpty()
    }

    fun save(context: Context, cookie: String, accountName: String?) {
        init(context)
        val cleanCookie = cookie.trim()
        if (cleanCookie.isBlank()) return
        val cleanName = accountName?.trim()?.takeIf { it.isNotBlank() }
        prefs?.edit()
            ?.putString(KEY_COOKIE, cleanCookie)
            ?.putString(KEY_NAME, cleanName.orEmpty())
            ?.apply()
        _state.value = SpotifyWebSessionState(connected = true, accountName = cleanName)
    }

    fun clear(context: Context) {
        init(context)
        prefs?.edit()
            ?.remove(KEY_COOKIE)
            ?.remove(KEY_NAME)
            ?.apply()
        _state.value = SpotifyWebSessionState()
    }

    private companion object {
        // The file older versions kept it in, so MusicImport finds it.
        const val PREFS = "music_spotify_web_secure"
        const val KEY_COOKIE = "sp_dc"
        const val KEY_NAME = "account_name"
    }
}
