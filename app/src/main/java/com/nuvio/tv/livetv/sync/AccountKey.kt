package com.nuvio.tv.livetv.sync

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.sync.SyncClientIdentity
import com.nuvio.tv.core.sync.putSyncOriginClientId
import com.nuvio.tv.data.remote.supabase.SupabaseProfileSettingsBlob
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.rpc
import javax.inject.Inject
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The key of a saved setup, and which of its keys it is: the number goes up each time a device is removed. */
class SetupKey(val key: ByteArray, val epoch: Long)

/** Where the key waits for the person's next device: whoever signs in to their Nuvio account gets it. Both throw when that can't be reached. */
interface AccountKey {
    suspend fun read(owner: String): SetupKey?
    /** What stands where 1.3.0-beta.3 looks: maybe the key of a setup on another server than this build's. */
    suspend fun older(owner: String): SetupKey? = null
    /** Null takes it out. */
    suspend fun write(owner: String, key: SetupKey?)
}

/**
 * Keeps the key in the person's own Nuvio account, beside their profile settings and under a name of our own
 * ([PLATFORM]): Nuvio's apps replace the settings saved as "tv" and never look at these. Our server never sees it.
 */
class NuvioAccountKey @Inject constructor(
    private val auth: AuthManager,
    private val postgrest: Postgrest,
    private val identity: SyncClientIdentity
) : AccountKey {
    override suspend fun read(owner: String): SetupKey? = KeyPlaces.read(saved(owner), KeyPlaces.name(owner, SERVER))

    override suspend fun older(owner: String): SetupKey? = KeyPlaces.read(saved(owner), owner)

    override suspend fun write(owner: String, key: SetupKey?) {
        val next = KeyPlaces.write(saved(owner), owner, SERVER, key)
        ask(owner) {
            postgrest.rpc("sync_push_profile_settings_blob", buildJsonObject {
                put("p_profile_id", PROFILE)
                put("p_settings_json", next)
                put("p_platform", PLATFORM)
                putSyncOriginClientId(identity)
            })
        }
    }

    private suspend fun saved(owner: String): JsonObject = ask(owner) {
        postgrest.rpc("sync_pull_profile_settings_blob", buildJsonObject {
            put("p_profile_id", PROFILE)
            put("p_platform", JsonPrimitive(PLATFORM))
        })
    }.decodeList<SupabaseProfileSettingsBlob>().firstOrNull()?.settingsJson ?: JsonObject(emptyMap())

    /** One request as [owner], with the login renewed once when it ran out. */
    private suspend fun <T> ask(owner: String, request: suspend () -> T): T {
        fun check() = check(auth.currentUserId == owner) { "Someone else signed in" }
        check()
        val answer = try {
            request()
        } catch (e: Exception) {
            if (!auth.refreshSessionIfJwtExpired(e)) throw e
            request()
        }
        check()
        return answer
    }

    private companion object {
        const val PLATFORM = "nuvio_launcher_setup_sync"
        const val PROFILE = 1
        val SERVER = BuildConfig.SETUP_SYNC_URL.toHttpUrlOrNull()?.host.orEmpty()
    }
}

/**
 * Where each key stands in what is kept in the Nuvio account. By account, as Nuvio lets linked accounts share these settings
 * and each has a setup of its own. And by server: test builds before 1.3.0-beta.4 had one of their own, and wrote its key over
 * the released versions' one. 1.3.0-beta.3 only looks under the account, so the key stands there too.
 */
internal object KeyPlaces {
    fun name(owner: String, server: String) = "$owner $server"

    fun read(saved: JsonObject, name: String): SetupKey? {
        val entry = saved[name] as? JsonObject ?: return null
        val key = entry["key"]?.jsonPrimitive?.contentOrNull ?: return null
        val epoch = entry["epoch"]?.jsonPrimitive?.longOrNull ?: return null
        return SetupKey(runCatching { key.fromUrl64() }.getOrNull()?.takeIf { it.size == 32 } ?: return null, epoch)
    }

    /** [saved] with [key] in both places, or without it. */
    fun write(saved: JsonObject, owner: String, server: String, key: SetupKey?): JsonObject {
        val name = name(owner, server)
        if (key != null) {
            val entry = buildJsonObject { put("key", key.key.url64()); put("epoch", key.epoch) }
            return JsonObject(saved + mapOf(name to entry, owner to entry))
        }
        val mine = read(saved, name)
        val older = read(saved, owner)
        val same = mine != null && older != null && mine.key.contentEquals(older.key)
        return JsonObject(saved - name - if (same) setOf(owner) else emptySet())
    }
}
