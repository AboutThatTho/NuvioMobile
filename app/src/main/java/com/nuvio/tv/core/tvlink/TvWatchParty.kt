package com.nuvio.tv.core.tvlink

import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyChatMessage
import com.nuvio.tv.core.party.PartyChatStatus
import com.nuvio.tv.core.party.PartyError
import com.nuvio.tv.core.party.PartyLook
import com.nuvio.tv.core.party.PartyMedia
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.core.party.readable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

/** The watch party the TV is in, for a phone that is its remote: the TV has the seat, and the phone writes and presses for it. */
internal class TvWatchParty(private val party: PartyRepository, private val look: StateFlow<PartyLook> = MutableStateFlow(PartyLook()), private val saveLook: (PartyLook) -> Unit = {}) {
    private var problem: PartyError? = null

    /** Changes with everything a phone shows of the party. */
    val changes: Flow<Any> = combine(party.state, party.chat.messages, party.canUse, look) { parts -> parts.toList() }

    fun look(player: WatchedOnTv?): OnTvWatchParty {
        val state = party.state.value
        val blocked = when {
            !party.available.value -> PartyError.Unavailable
            !party.canUse.value -> PartyError.SignInRequired
            else -> null
        }
        val now = state.party ?: return OnTvWatchParty(canStart = blocked == null && player?.partyMedia() != null, busy = state.busy, blocked = blocked, problem = problem, look = look.value)
        val watched = player?.partyMedia()?.key
        val all = party.chat.messages.value
        val readable = all.readable(look.value, player)
        return now.forPhone(readable.takeLast(MOST), waiting = all.size - readable.size, watching = watched == now.media.key)
            .copy(busy = state.busy, blocked = blocked, problem = problem, look = look.value)
    }

    /** True when the title the party watches has to be opened here. */
    suspend fun change(message: PhoneSays.WatchParty, player: WatchedOnTv?): Boolean {
        problem = null
        when (message.change) {
            WatchPartyChange.START -> player?.partyMedia()?.let { problem = party.create(it) }
            WatchPartyChange.JOIN -> {
                problem = party.join(message.code)
                return problem == null && isElsewhere(player)
            }
            WatchPartyChange.WATCH -> return isElsewhere(player)
            WatchPartyChange.LEAVE -> party.leave()
            WatchPartyChange.END -> party.end()
            WatchPartyChange.ONLY_HOST -> party.setHostOnly(true)
            WatchPartyChange.EVERYONE -> party.setHostOnly(false)
        }
        return false
    }

    fun say(message: PhoneSays.Say) { if (message.again) party.chat.retry(message.words) else party.chat.send(message.words) }
    fun react(emoji: String) = party.react(emoji)
    fun show(look: PartyLook) = saveLook(look)

    private fun isElsewhere(player: WatchedOnTv?) = party.state.value.party?.let { it.media.key != player?.partyMedia()?.key } == true

    private companion object {
        /** An older phone lets go of a TV that sends it more than 64 KB, and the state goes out every second. */
        const val MOST = 50
    }
}

private fun ActiveParty.forPhone(messages: List<PartyChatMessage>, waiting: Int, watching: Boolean) = OnTvWatchParty(
    running = true, code = code, link = inviteLink, title = media.title, watching = watching, connected = connected, host = isHost, hostOnly = hostOnly, mostPeople = maxMembers, waiting = waiting,
    people = members.map { OnTvPartyPerson(it.id, it.displayName, it.avatarUrl, it.avatarColor, presence[it.id]?.status?.name, host = it.id == hostMemberId, you = it.id == memberId) },
    messages = messages.map { OnTvPartyMessage(it.key, it.guest ?: it.name, it.body, it.sentAt, it.memberId, mine = it.mine && it.guest == null, guest = it.guest != null, sent = it.status == PartyChatStatus.Sent, failed = it.status == PartyChatStatus.Failed) },
)
