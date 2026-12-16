package com.nuvio.tv.thor.chat

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import io.github.jan.supabase.postgrest.rpc
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/**
 * Watch Together chat, the same chat Nuvio's phone app uses: messages are sent with watch_party_send_message and
 * arrive as the party channel's "chat" event, so people on phones, tablets, the Thor and TVs all see each other. You can type on the TV's party panel, on your AYN Thor, or on your phone after scanning the QR code
 * ([PhoneChatServer]). How the chat sits over the video (where, with avatars or coloured names, how long it stays)
 * is set on the TV, the Thor or the phone, any time.
 */
object PartyChat {
    const val EVENT = "chat"
    private const val TAG = "PartyChat"

    enum class Position(val label: String) {
        TopLeft("Top left"), Top("Top"), TopRight("Top right"),
        Left("Left"), Right("Right"),
        BottomLeft("Bottom left"), Bottom("Bottom"), BottomRight("Bottom right"),
    }

    enum class AvatarMode(val label: String) {
        Beside("Nuvitars beside messages"),
        Row("Nuvitars above the chat"),
        Off("Names only"),
    }

    data class Settings(
        val enabled: Boolean = true,
        val position: Position = Position.BottomRight,
        val avatars: AvatarMode = AvatarMode.Beside,
        /** 0 small, 1 medium, 2 large. */
        val size: Int = 1,
        /** Seconds a message stays on screen; 0 keeps the latest ones up. */
        val fadeSeconds: Int = 12,
        val background: Float = 0.55f,
        /** The stage the Nuvitars stand on in the TV's Watch Together panel (see NuvitarStages). */
        val stage: String = com.nuvio.tv.thor.avatar.NuvitarStages.DEFAULT,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("enabled", enabled).put("position", position.name).put("avatars", avatars.name)
            .put("size", size).put("fadeSeconds", fadeSeconds).put("background", background.toDouble()).put("stage", stage)

        companion object {
            fun fromJson(j: JSONObject, base: Settings = Settings()): Settings = Settings(
                enabled = if (j.has("enabled")) j.optBoolean("enabled") else base.enabled,
                position = runCatching { Position.valueOf(j.getString("position")) }.getOrDefault(base.position),
                avatars = runCatching { AvatarMode.valueOf(j.getString("avatars")) }.getOrDefault(base.avatars),
                size = if (j.has("size")) j.optInt("size").coerceIn(0, 2) else base.size,
                fadeSeconds = if (j.has("fadeSeconds")) j.optInt("fadeSeconds").coerceIn(0, 120) else base.fadeSeconds,
                background = if (j.has("background")) j.optDouble("background").toFloat().coerceIn(0f, 1f) else base.background,
                stage = j.optString("stage").takeIf { s -> com.nuvio.tv.thor.avatar.NuvitarStages.ALL.any { it.id == s } } ?: base.stage,
            )
        }
    }

    data class Message(
        val id: String,
        val memberId: String,
        val name: String,
        val text: String,
        val at: Long,
        val mine: Boolean,
        val via: String,
    )

    private val mutableMessages = MutableStateFlow<List<Message>>(emptyList())
    val messages: StateFlow<List<Message>> = mutableMessages.asStateFlow()
    private val mutableSettings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = mutableSettings.asStateFlow()
    private val mutableParty = MutableStateFlow<ActiveParty?>(null)
    val party: StateFlow<ActiveParty?> = mutableParty.asStateFlow()

    private var prefs: SharedPreferences? = null
    private var scope: CoroutineScope? = null
    private var sender: (suspend (String, JsonObject) -> Unit)? = null
    private var follow: Job? = null
    private val random = SecureRandom()
    private var appContext: Context? = null

    @dagger.hilt.EntryPoint
    @dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
    interface Deps {
        fun postgrest(): io.github.jan.supabase.postgrest.Postgrest
        fun syncClientIdentity(): com.nuvio.tv.core.sync.SyncClientIdentity
    }

    /** The app's assets (the Nuvitar models the phone page loads). */
    internal fun assets(): android.content.res.AssetManager? = appContext?.assets

    /** Everyone in the party with their Nuvitar, level and status, for the phone page's room. */
    fun roomJson(): JSONObject {
        val party = mutableParty.value
        val seen = com.nuvio.tv.thor.avatar.PartyAvatars.members.value
        val mine = com.nuvio.tv.thor.avatar.AvatarStore.profile.value
        return JSONObject()
            .put("inParty", inParty())
            .put("me", party?.memberId ?: "")
            .put("host", party?.hostMemberId ?: "")
            .put("title", party?.media?.let { runCatching { it.title }.getOrNull() } ?: "")
            .put("unlocked", JSONArray(com.nuvio.tv.thor.avatar.NuvitarRewards.unlockedIds(mine)))
            .put("members", JSONArray().apply {
                party?.members?.take(8)?.forEach { m ->
                    val me = m.id == party.memberId
                    val body = if (me) mine.body else seen[m.id]?.body
                    val level = if (me) mine.level else seen[m.id]?.level
                    val title = if (me) com.nuvio.tv.thor.avatar.AvatarStore.displayTitle(mine) else seen[m.id]?.title
                    put(
                        JSONObject()
                            .put("id", m.id)
                            .put("name", m.displayName)
                            .put("mine", me)
                            .put("photo", m.avatarUrl ?: "")
                            .put("color", "#%06X".format(colorFor(m.id, party) and 0xFFFFFF))
                            .put("status", if (me) "" else party.presence[m.id]?.status?.name ?: "")
                            .apply { level?.let { put("level", it) } }
                            .apply { title?.let { put("title", it) } }
                            .apply { body?.let { put("body", it.toJson()) } },
                    )
                }
            })
    }

    private fun deps(): Deps? = appContext?.let { runCatching { dagger.hilt.android.EntryPointAccessors.fromApplication(it, Deps::class.java) }.getOrNull() }

    private suspend fun rpc(function: String, params: JsonObject): JsonObject? {
        val d = deps() ?: return null
        val body = d.postgrest().rpc(function, params).data
        return runCatching { kotlinx.serialization.json.Json.parseToJsonElement(body) as? JsonObject }.getOrNull()
    }

    private fun deviceId(): String? = runCatching { deps()?.syncClientIdentity()?.currentClientId() }.getOrNull()

    fun init(context: Context) {
        if (prefs != null) return
        appContext = context.applicationContext
        val p = context.getSharedPreferences("thor_party_chat", Context.MODE_PRIVATE)
        prefs = p
        mutableSettings.value = runCatching { Settings.fromJson(JSONObject(p.getString("settings", "{}") ?: "{}")) }.getOrDefault(Settings())
        PhoneChatServer.start()
    }

    /** The party channel opened (hook in PartyRepository). */
    fun attach(session: CoroutineScope, state: StateFlow<PartyUiState>, send: suspend (String, JsonObject) -> Unit) {
        scope = session
        sender = send
        follow?.cancel()
        follow = session.launch {
            state.collect { ui ->
                val before = mutableParty.value?.id
                mutableParty.value = ui.party
                if (ui.party?.id != before) {
                    mutableMessages.value = emptyList()
                    ui.party?.let { p -> session.launch { loadHistory(p) } }
                }
                com.nuvio.tv.thor.ThorLinkTv.onChatChanged()
            }
        }
    }

    fun detach() {
        follow?.cancel()
        follow = null
        scope = null
        sender = null
        mutableParty.value = null
        mutableMessages.value = emptyList()
        com.nuvio.tv.thor.ThorLinkTv.onChatChanged()
    }

    fun inParty(): Boolean = mutableParty.value != null && sender != null

    /** Sends [text] to the party as you. [via] is "tv", "thor" or "phone". */
    fun post(text: String, via: String): Boolean {
        val party = mutableParty.value ?: return false
        val send = sender ?: return false
        val clean = text.trim().take(280)
        if (clean.isEmpty()) return false
        val me = party.members.firstOrNull { it.id == party.memberId }
        val message = Message(
            id = newId(),
            memberId = party.memberId,
            name = me?.displayName ?: "Me",
            text = clean,
            at = System.currentTimeMillis(),
            mine = true,
            via = via,
        )
        add(message)
        val device = deviceId()
        scope?.launch {
            runCatching {
                if (device == null) error("no device id")
                val result = rpc("watch_party_send_message", buildJsonObject {
                    put("p_party_id", JsonPrimitive(party.id))
                    put("p_device_id", JsonPrimitive(device))
                    put("p_body", JsonPrimitive(clean))
                    put("p_client_id", JsonPrimitive(message.id))
                })
                if (result?.get("message") == null) error((result?.get("error") as? JsonPrimitive)?.contentOrNull ?: "not sent")
            }.onFailure {
                Log.w(TAG, "Chat send failed", it)
                // Older Nuvio TV Thor builds still listen for this.
                runCatching { send("thor_chat", buildJsonObject {
                    put("id", JsonPrimitive(message.id)); put("member_id", JsonPrimitive(message.memberId))
                    put("name", JsonPrimitive(message.name)); put("text", JsonPrimitive(message.text)); put("at", JsonPrimitive(message.at))
                }) }
            }
        }
        return true
    }

    /** A chat message (hook in PartyRepository), in Nuvio's format: id, member_id, name, body, client_id, sent_at. */
    fun received(payload: JsonObject) {
        val party = mutableParty.value ?: return
        fun s(key: String) = (payload[key] as? JsonPrimitive)?.contentOrNull
        val memberId = s("member_id") ?: return
        val text = (s("body") ?: s("text"))?.trim()?.take(280)?.takeIf { it.isNotEmpty() } ?: return
        val clientId = s("client_id")
        val id = clientId ?: s("id")?.let { "srv-$it" } ?: newId()
        // Our own message coming back from the server: already shown.
        if (memberId == party.memberId && mutableMessages.value.any { it.id == id }) return
        val at = (payload["sent_at"] as? JsonPrimitive)?.longOrNull ?: (payload["at"] as? JsonPrimitive)?.longOrNull ?: System.currentTimeMillis()
        add(
            Message(
                id = id,
                memberId = memberId,
                name = party.members.firstOrNull { it.id == memberId }?.displayName ?: s("name")?.takeIf { it.isNotBlank() } ?: "Guest",
                text = text,
                at = if (at < 10_000_000_000L) at * 1000 else at,
                mine = memberId == party.memberId,
                via = "nuvio",
            ),
        )
    }

    /** Messages sent before we joined (or while the TV was away). */
    private suspend fun loadHistory(party: ActiveParty) {
        val device = deviceId() ?: return
        val result = runCatching {
            rpc("watch_party_list_messages", buildJsonObject {
                put("p_party_id", JsonPrimitive(party.id))
                put("p_device_id", JsonPrimitive(device))
            })
        }.onFailure { Log.w(TAG, "Chat history failed", it) }.getOrNull() ?: return
        val list = result["messages"] as? kotlinx.serialization.json.JsonArray ?: return
        if (mutableParty.value?.id != party.id) return
        list.forEach { (it as? JsonObject)?.let(::received) }
    }

    private fun add(message: Message) {
        if (mutableMessages.value.any { it.id == message.id }) return
        mutableMessages.value = (mutableMessages.value + message).takeLast(100)
        com.nuvio.tv.thor.ThorLinkTv.onChatMessage(message)
    }

    fun update(change: (Settings) -> Settings) {
        val next = change(mutableSettings.value)
        mutableSettings.value = next
        prefs?.edit()?.putString("settings", next.toJson().toString())?.apply()
        com.nuvio.tv.thor.ThorLinkTv.onChatChanged()
    }

    fun applyJson(json: JSONObject) = update { Settings.fromJson(json, it) }

    private fun newId(): String = java.lang.Long.toHexString(random.nextLong()) + java.lang.Long.toHexString(System.nanoTime())

    /** Each person's colour: the same on every screen, so names are easy to tell apart. */
    val COLORS = listOf(0xFF5AC8FA, 0xFFFF9F0A, 0xFF30D158, 0xFFFF6482, 0xFFBF5AF2, 0xFFFFD60A, 0xFF64D2FF, 0xFFFF453A)

    fun colorFor(memberId: String, party: ActiveParty?): Long {
        val index = party?.members?.indexOfFirst { it.id == memberId }?.takeIf { it >= 0 }
            ?: (memberId.hashCode() and 0x7fffffff)
        return COLORS[index % COLORS.size]
    }

    /** For the Thor and the phone. */
    fun stateJson(sinceAt: Long = 0L): JSONObject {
        val party = mutableParty.value
        return JSONObject()
            .put("inParty", inParty())
            .put("me", party?.memberId ?: "")
            .put("settings", mutableSettings.value.toJson())
            .put("members", JSONArray().apply {
                party?.members?.forEach { m ->
                    put(JSONObject().put("id", m.id).put("name", m.displayName).put("color", "#%06X".format(colorFor(m.id, party) and 0xFFFFFF)))
                }
            })
            .put("messages", JSONArray().apply {
                mutableMessages.value.filter { it.at > sinceAt }.forEach { put(messageJson(it)) }
            })
    }

    fun messageJson(m: Message): JSONObject = JSONObject()
        .put("id", m.id).put("member", m.memberId).put("name", m.name).put("text", m.text).put("at", m.at)
        .put("mine", m.mine).put("color", "#%06X".format(colorFor(m.memberId, mutableParty.value) and 0xFFFFFF))
}
