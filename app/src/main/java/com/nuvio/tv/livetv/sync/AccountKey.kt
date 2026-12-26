package com.nuvio.tv.livetv.sync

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

/** The key of a saved setup, and which of its keys it is: the number goes up each time a device is removed. */
class SetupKey(val key: ByteArray, val epoch: Long)

/** Where the key waits for the person's next device: whoever signs in to their Nuvio account gets it. Both throw when that can't be reached. */
interface AccountKey {
    suspend fun read(owner: String): SetupKey?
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
    override suspend fun read(owner: String): SetupKey? = saved(owner)[owner]?.let { entry ->
        val key = (entry as? JsonObject)?.get("key")?.jsonPrimitive?.contentOrNull ?: return null
        val epoch = entry["epoch"]?.jsonPrimitive?.longOrNull ?: return null
        SetupKey(runCatching { key.fromUrl64() }.getOrNull()?.takeIf { it.size == 32 } ?: return null, epoch)
    }

    override suspend fun write(owner: String, key: SetupKey?) {
        // By account: Nuvio lets linked accounts share these settings, and each has a setup of its own.
        val next = saved(owner).toMutableMap()
        if (key == null) next.remove(owner)
        else next[owner] = buildJsonObject { put("key", key.key.url64()); put("epoch", key.epoch) }
        ask(owner) {
            postgrest.rpc("sync_push_profile_settings_blob", buildJsonObject {
                put("p_profile_id", PROFILE)
                put("p_settings_json", JsonObject(next))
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
    }
}
