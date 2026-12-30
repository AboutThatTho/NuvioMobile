package com.nuvio.tv.core.party

import android.content.Context
import android.text.TextUtils
import android.util.Log
import com.nuvio.tv.R
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.tvlink.TvLinkHost
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** The web page guests chat from ([PartyGuestServer]). It starts when its code is first shown, and goes with the party. */
internal object PartyScanToChat {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var server: PartyGuestServer? = null
    private var partyId: String? = null

    /** The address for the code; null without a party or a home network. */
    suspend fun address(context: Context, party: PartyRepository): String? = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val ip = DeviceIpAddress.get(app) ?: return@withContext null
        val running = lock.withLock {
            val id = party.state.value.party?.id ?: return@withContext null
            if (partyId != id) { server?.stop(); server = null }
            server ?: open(app, party)?.also { server = it; partyId = id; closeAfter(party, id) }
        }
        running?.let { "http://$ip:${it.listeningPort}${it.path}" }
    }

    private fun open(app: Context, party: PartyRepository): PartyGuestServer? {
        val look = PartyLookStore.of(app).look
        val name = party.state.value.party?.let { it.member(it.memberId)?.displayName }.orEmpty()
        val server = PartyGuestServer(
            html = { page(app) }, title = { party.state.value.party?.media?.title.orEmpty() }, tv = app.getString(R.string.party_chat_tv_of, name),
            chat = { party.chat.messages.value.readable(look.value, TvLinkHost.player) }, say = party.chat::send, react = party::react,
        )
        return runCatching { server.start(READ_TIMEOUT_MS, true); server }.onFailure { Log.w("PartyScanToChat", "The guests' page didn't start", it) }.getOrNull()
    }

    private fun closeAfter(party: PartyRepository, id: String) = scope.launch {
        party.state.map { it.party?.id }.first { it != id }
        lock.withLock { if (partyId == id) { server?.stop(); server = null; partyId = null } }
    }

    /** The page in the TV's language: its words are in the string resources. */
    internal fun page(context: Context): String {
        val words = JSONObject()
        WORDS.forEach { (key, text) -> words.put(key, context.getString(text)) }
        val locale = context.resources.configuration.locales[0] ?: Locale.ENGLISH
        val direction = if (TextUtils.getLayoutDirectionFromLocale(locale) == android.view.View.LAYOUT_DIRECTION_RTL) "rtl" else "ltr"
        return context.assets.open("party_chat.html").bufferedReader().use { it.readText() }
            .replace("{{lang}}", locale.toLanguageTag()).replace("{{dir}}", direction).replace("\"{{words}}\"", words.toString().replace("<", "\\u003c"))
    }

    private val WORDS = mapOf(
        "party" to R.string.party_title, "as" to R.string.party_chat_as, "change" to R.string.tv_setup_badge_change, "message" to R.string.party_chat_message, "send" to R.string.party_chat_send,
        "ask" to R.string.party_chat_your_name, "help" to R.string.party_chat_your_name_help, "enter" to R.string.party_chat_enter, "none" to R.string.party_chat_empty,
        "lost" to R.string.party_chat_lost, "slow" to R.string.party_chat_slow, "failed" to R.string.party_chat_not_sent,
    )
    private const val READ_TIMEOUT_MS = 10_000
}
