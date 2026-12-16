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
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/**
 * Watch Together chat. Messages travel on the party's own channel as a "thor_chat" event (other Nuvio apps ignore
 * it). You can type on the TV's party panel, on your AYN Thor, or on your phone after scanning the QR code
 * ([PhoneChatServer]). How the chat sits over the video (where, with avatars or coloured names, how long it stays)
 * is set on the TV, the Thor or the phone, any time.
 */
object PartyChat {
    const val EVENT = "thor_chat"
    private const val TAG = "PartyChat"

    enum class Position(val label: String) {
        TopLeft("Top left"), Top("Top"), TopRight("Top right"),
        Left("Left"), Right("Right"),
        BottomLeft("Bottom left"), Bottom("Bottom"), BottomRight("Bottom right"),
    }

    enum class AvatarMode(val label: String) {
        Beside("Avatars beside messages"),
        Row("Avatars above the chat"),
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
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("enabled", enabled).put("position", position.name).put("avatars", avatars.name)
            .put("size", size).put("fadeSeconds", fadeSeconds).put("background", background.toDouble())

        companion object {
            fun fromJson(j: JSONObject, base: Settings = Settings()): Settings = Settings(
                enabled = if (j.has("enabled")) j.optBoolean("enabled") else base.enabled,
                position = runCatching { Position.valueOf(j.getString("position")) }.getOrDefault(base.position),
                avatars = runCatching { AvatarMode.valueOf(j.getString("avatars")) }.getOrDefault(base.avatars),
                size = if (j.has("size")) j.optInt("size").coerceIn(0, 2) else base.size,
                fadeSeconds = if (j.has("fadeSeconds")) j.optInt("fadeSeconds").coerceIn(0, 120) else base.fadeSeconds,
                background = if (j.has("background")) j.optDouble("background").toFloat().coerceIn(0f, 1f) else base.background,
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

    fun init(context: Context) {
        if (prefs != null) return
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
                if (ui.party?.id != before) mutableMessages.value = emptyList()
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
        val payload = buildJsonObject {
            put("id", JsonPrimitive(message.id))
            put("member_id", JsonPrimitive(message.memberId))
            put("name", JsonPrimitive(message.name))
            put("text", JsonPrimitive(message.text))
            put("at", JsonPrimitive(message.at))
            put("via", JsonPrimitive(via))
        }
        scope?.launch { runCatching { send(EVENT, payload) }.onFailure { Log.w(TAG, "Chat send failed", it) } }
        return true
    }

    /** A message from someone else in the party (hook in PartyRepository). */
    fun received(payload: JsonObject) {
        val party = mutableParty.value ?: return
        fun s(key: String) = (payload[key] as? JsonPrimitive)?.contentOrNull
        val memberId = s("member_id") ?: return
        if (memberId == party.memberId) return
        val text = s("text")?.trim()?.take(280)?.takeIf { it.isNotEmpty() } ?: return
        add(
            Message(
                id = s("id") ?: newId(),
                memberId = memberId,
                name = party.members.firstOrNull { it.id == memberId }?.displayName ?: s("name") ?: "Guest",
                text = text,
                at = (payload["at"] as? JsonPrimitive)?.longOrNull ?: System.currentTimeMillis(),
                mine = false,
                via = s("via") ?: "tv",
            ),
        )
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
