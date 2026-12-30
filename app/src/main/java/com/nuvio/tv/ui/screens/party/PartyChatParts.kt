package com.nuvio.tv.ui.screens.party

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.party.PartyCorner
import com.nuvio.tv.core.party.PartyShown
import com.nuvio.tv.core.party.PartyTextSize

/** Someone in the party's chat, for a phone and the TV: a guest has the color their name gives, like on the guests' own page. */
internal data class PartyWriter(val name: String, val picture: String?, val color: String)

/** A color for someone without one, the same on every screen. */
internal fun partyColorOf(name: String): String {
    var sum = 0L
    name.codePoints().forEach { sum = (sum * 31 + it) and 0xFFFFFFFFL }
    return PARTY_COLORS[(sum % PARTY_COLORS.size).toInt()]
}

/** The same as in assets/party_chat.html. */
private val PARTY_COLORS = listOf("#7c5cff", "#e0527a", "#d98a2b", "#2aa889", "#3b82d6", "#a855c7")

/** [color] light enough to read a name in over a dark picture. */
internal fun partyNameColor(color: String): Color =
    lerp(runCatching { Color(android.graphics.Color.parseColor(color)) }.getOrDefault(Color.White), Color.White, 0.4f) // theme-check: ok: a person's own color, over video

/** "Alex (Sam's TV)" for a guest of [owner]'s TV. */
@Composable
internal fun partyName(name: String, owner: String?): String = if (owner.isNullOrBlank()) name else stringResource(R.string.party_chat_guest_of, name, owner)

internal val PartyShown.label: Int
    get() = when (this) {
        PartyShown.POP_UPS -> R.string.party_chat_pop_ups
        PartyShown.CHAT_BOX -> R.string.party_chat_box
        PartyShown.PHONE -> R.string.party_chat_phone_only
    }

internal val PartyCorner.label: Int
    get() = when (this) {
        PartyCorner.TOP_END -> R.string.party_chat_top_right
        PartyCorner.TOP_START -> R.string.party_chat_top_left
        PartyCorner.BOTTOM_END -> R.string.party_chat_bottom_right
        PartyCorner.BOTTOM_START -> R.string.party_chat_bottom_left
    }

internal val PartyTextSize.label: Int
    get() = when (this) {
        PartyTextSize.SMALL -> R.string.nutube_size_small
        PartyTextSize.MEDIUM -> R.string.nutube_size_medium
        PartyTextSize.LARGE -> R.string.nutube_size_large
    }
