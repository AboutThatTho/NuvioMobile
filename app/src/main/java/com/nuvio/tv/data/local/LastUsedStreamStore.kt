package com.nuvio.tv.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONObject

/** What tells the source a film or episode last played from apart from the others in its list. */
data class LastUsedStream(
    val addonName: String?,
    val name: String?,
    val description: String? = null,
    val title: String? = null,
    val filename: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    /** Links can carry keys, so only a fingerprint is kept ([streamUrlFingerprint]). */
    val urlFingerprint: String? = null,
    val usedAtMs: Long = 0L
)

/**
 * The source each film or episode last played from, per profile, for the "Last Used" badge. Unlike
 * [StreamLinkCacheDataStore] it is kept whether or not Reuse Last Link is on, and it can't play anything itself.
 */
@Singleton
class LastUsedStreamStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    private fun store() = factory.get(profileManager.activeProfileId.value, "last_used_streams")

    fun observe(contentKey: String): Flow<LastUsedStream?> {
        val key = prefKey(contentKey)
        return store().data.map { prefs -> prefs[key]?.let(::decodeLastUsedStream) }.distinctUntilChanged()
    }

    suspend fun save(contentKey: String, used: LastUsedStream) {
        val key = prefKey(contentKey)
        store().edit { prefs ->
            prefs[key] = encodeLastUsedStream(used)
            val entries = prefs.asMap().mapNotNull { (stored, value) ->
                (value as? String)?.let { stored to (decodeLastUsedStream(it)?.usedAtMs ?: 0L) }
            }
            if (entries.size > MAX_ENTRIES) {
                entries.sortedByDescending { it.second }.drop(KEPT_ENTRIES).forEach { prefs.remove(it.first) }
            }
        }
    }

    private fun prefKey(contentKey: String) = stringPreferencesKey("used_" + sha256(contentKey))

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Access {
        fun lastUsedStreams(): LastUsedStreamStore
    }

    companion object {
        private const val MAX_ENTRIES = 500
        private const val KEPT_ENTRIES = 400

        fun get(context: Context): LastUsedStreamStore =
            EntryPointAccessors.fromApplication(context.applicationContext, Access::class.java).lastUsedStreams()
    }
}

/** The key one film or episode is remembered under, the same from the source page and the player. */
fun lastUsedStreamKey(contentType: String?, videoId: String?): String? =
    if (contentType.isNullOrBlank() || videoId.isNullOrBlank()) null else "${contentType.lowercase()}|$videoId"

fun streamUrlFingerprint(url: String?): String? = url?.takeIf { it.isNotBlank() }?.let(::sha256)

internal fun encodeLastUsedStream(used: LastUsedStream): String = JSONObject().apply {
    putOpt("addon", used.addonName)
    putOpt("name", used.name)
    putOpt("description", used.description)
    putOpt("title", used.title)
    putOpt("filename", used.filename)
    putOpt("hash", used.infoHash)
    putOpt("file", used.fileIdx)
    putOpt("url", used.urlFingerprint)
    put("at", used.usedAtMs)
}.toString()

internal fun decodeLastUsedStream(text: String): LastUsedStream? = runCatching {
    val json = JSONObject(text)
    fun string(key: String) = if (json.has(key)) json.getString(key) else null
    LastUsedStream(
        addonName = string("addon"),
        name = string("name"),
        description = string("description"),
        title = string("title"),
        filename = string("filename"),
        infoHash = string("hash"),
        fileIdx = if (json.has("file")) json.getInt("file") else null,
        urlFingerprint = string("url"),
        usedAtMs = json.optLong("at", 0L)
    )
}.getOrNull()

private fun sha256(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
