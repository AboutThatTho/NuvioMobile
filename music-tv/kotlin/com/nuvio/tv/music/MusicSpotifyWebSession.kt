package com.nuvio.tv.music

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
        if (prefs == null) reload(context)
    }

    /** Reads it again after a sync wrote it. */
    @Synchronized
    internal fun reload(context: Context) {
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

    /** Keeps a new sign-in; its name follows with [setName]. */
    fun save(context: Context, cookie: String) {
        init(context)
        prefs?.edit()?.putString(KEY_COOKIE, cookie)?.remove(KEY_NAME)?.apply()
        _state.value = SpotifyWebSessionState(connected = true)
        MusicLibrarySync.changed()
    }

    fun setName(name: String) {
        if (!_state.value.connected) return
        prefs?.edit()?.putString(KEY_NAME, name)?.apply()
        _state.value = _state.value.copy(accountName = name)
        MusicLibrarySync.changed()
    }

    fun clear(context: Context) {
        init(context)
        // Blank rather than gone: signed out, which the other devices are to follow.
        prefs?.edit()
            ?.putString(KEY_COOKIE, "")
            ?.remove(KEY_NAME)
            ?.apply()
        _state.value = SpotifyWebSessionState()
        MusicLibrarySync.changed()
    }

    @Serializable
    private data class SignIn(val cookie: String, val name: String? = null)

    /** How the sign-in travels between this person's devices ([MusicLibrarySync]). */
    internal companion object {
        // The file older versions kept it in, so MusicImport finds it.
        const val PREFS = "music_spotify_web_secure"
        private const val KEY_COOKIE = "sp_dc"
        private const val KEY_NAME = "account_name"

        private fun signIn(value: String?) = value?.takeIf { it.isNotBlank() }?.let { Json.decodeFromString<SignIn>(it) }

        /** Blank once signed out; null when nobody ever signed in here. */
        fun read(prefs: SharedPreferences): String? {
            val cookie = prefs.getString(KEY_COOKIE, null) ?: return null
            return if (cookie.isBlank()) "" else Json.encodeToString(SignIn(cookie, prefs.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }))
        }

        fun write(prefs: SharedPreferences, value: String) {
            val new = signIn(value)
            prefs.edit().putString(KEY_COOKIE, new?.cookie.orEmpty()).putString(KEY_NAME, new?.name).commit()
        }

        fun sameAccount(a: String?, b: String?): Boolean {
            val one = signIn(a)
            val other = signIn(b)
            return one?.cookie == other?.cookie || one?.name != null && one.name == other?.name
        }
    }
}
