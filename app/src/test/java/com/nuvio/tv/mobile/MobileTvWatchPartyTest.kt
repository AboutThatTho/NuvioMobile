package com.nuvio.tv.mobile

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.party.PartyCorner
import com.nuvio.tv.core.party.PartyError
import com.nuvio.tv.core.party.PartyLook
import com.nuvio.tv.core.party.PartyShown
import com.nuvio.tv.core.tvlink.OnTvFilm
import com.nuvio.tv.core.tvlink.OnTvPartyMessage
import com.nuvio.tv.core.tvlink.OnTvPartyPerson
import com.nuvio.tv.core.tvlink.OnTvWatchParty
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.core.tvlink.WatchPartyChange
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The remote's Watch Party tab: starting, joining, the chat and its options. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h924dp-port-xhdpi", application = android.app.Application::class)
class MobileTvWatchPartyTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val touch = TabletPill(byFinger = true)
    private val sent = mutableListOf<PhoneSays>()
    private val film = TvState("The Lantern Keeper", kind = TvState.Kind.VIDEO, playing = true, positionMs = 2_530_000, durationMs = 6_664_000, canSkip = true, canSeek = true, film = OnTvFilm(), watchParty = OnTvWatchParty(canStart = true))
    private val people = listOf(
        OnTvPartyPerson("s", "Sam", color = "#7c5cff", status = "Ready", host = true, you = true), OnTvPartyPerson("m", "Mia", color = "#e0527a", status = "Ready"), OnTvPartyPerson("t", "Theo", color = "#d98a2b", status = "Ready")
    )
    private val party = OnTvWatchParty(
        running = true, code = "K7P4XD", link = "nuvio://party/K7P4XD", title = "The Lantern Keeper", watching = true, connected = true, host = true, mostPeople = 3, people = people,
        messages = listOf(
            OnTvPartyMessage("1", "Mia", "ok this lighthouse is NOT empty", from = "m"), OnTvPartyMessage("2", "Theo", "she left the door open 😬", from = "t"), OnTvPartyMessage("3", "Sam", "told you to watch the window", from = "s", mine = true),
            OnTvPartyMessage("4", "Alex", "wait what window", from = "s", guest = true), OnTvPartyMessage("5", "Mia", "😭😭", from = "m"),
        )
    )
    private var now by mutableStateOf(film)
    private fun text(id: Int, vararg with: Any) = RuntimeEnvironment.getApplication().getString(id, *with)

    @Before fun setUp() = touch.touch()

    private fun show(state: TvState) {
        now = state
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme { Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).padding(top = 32.dp)) {
                TvCompanion("Living Room TV", PhoneTvState(connected = true, now = now, heardAt = SystemClock.elapsedRealtime()), sent::add, {}) { Text("the remote") }
            } }
        }
        settle()
    }
    private fun settle() = repeat(12) { compose.mainClock.advanceTimeBy(100); Thread.sleep(5); compose.waitForIdle() }
    private fun picture(name: String, fits: Boolean = true) { settle(); touch.picture(compose, "party-$name"); if (fits) compose.assertTapsFit() }
    private fun tap(label: String) { compose.onNodeWithText(label).performClick(); settle() }
    private fun tab() { compose.onNodeWithContentDescription(text(R.string.party_title)).performClick(); settle() }

    private fun start(name: String) {
        show(film)
        picture("$name-film")
        tab()
        picture("$name-start")
        tap(text(R.string.party_start_action))
        assertEquals(PhoneSays.WatchParty(WatchPartyChange.START), sent.last())
        compose.onNode(hasSetTextAction()).performTextInput("k7p")
        picture("$name-typing")
        compose.onNode(hasSetTextAction()).performTextInput("4xd")
        assertEquals(PhoneSays.WatchParty(WatchPartyChange.JOIN, "K7P4XD"), sent.last())
        now = film.copy(watchParty = OnTvWatchParty(canStart = true, problem = PartyError.NotFound))
        settle()
        compose.onNodeWithText(text(R.string.party_error_not_found)).assertExists()
        // The film goes while the party's own is looked for: the chat opens and stays.
        now = TvState(watchParty = party.copy(watching = false))
        settle()
        compose.onNodeWithText("told you to watch the window").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.party_chat_choose_source), substring = true).assertIsDisplayed()
        now = film.copy(watchParty = party)
        settle()
        compose.onNodeWithText("told you to watch the window").assertIsDisplayed()
    }

    @Test fun `a party starts or is joined, and the chat opens`() = start("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun `on a small phone`() = start("small")

    private fun chat(name: String) {
        show(film.copy(watchParty = party))
        tab()
        picture("$name-chat")
        compose.onNodeWithText(text(R.string.party_chat_guest_of, "Alex", "Sam")).assertIsDisplayed()
        tap("🔥")
        assertEquals(PhoneSays.React("🔥"), sent.last())
        val brb = text(R.string.party_chat_brb)
        compose.onNode(hasText(brb) or hasContentDescription(brb)).performClick()
        settle()
        assertEquals(PhoneSays.Say(text(R.string.party_chat_brb_message)), sent.last())
        compose.onNode(hasSetTextAction()).performTextInput("  hello there  ")
        compose.onNodeWithContentDescription(text(R.string.party_chat_send)).performClick()
        assertEquals(PhoneSays.Say("hello there"), sent.last())
        val long = "This one is a good deal longer than the rest of them, ".repeat(6)
        now = film.copy(watchParty = party.copy(
            title = "The Extraordinary Voyage of the Lantern Keeper and Everyone Who Followed", waiting = 3, people = people.mapIndexed { i, it -> if (i == 1) it.copy(name = "Mia With a Very Long Name Indeed", status = "Buffering") else it },
            messages = party.messages + OnTvPartyMessage("6", "Bartholomew the Third", long, from = "m", guest = true) + OnTvPartyMessage("7", "Sam", "did it send?", from = "s", mine = true, sent = false, failed = true)
        ))
        picture("$name-long")
        tap("did it send?")
        assertEquals(PhoneSays.Say("7", again = true), sent.last())
    }

    @Test fun `the chat`() = chat("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun `the chat on a small phone`() = chat("small")
    @Test @Config(qualifiers = "ta-w360dp-h640dp-port-xhdpi") fun `the chat on a small phone with long words`() = chat("small-tamil")
    @Test @Config(qualifiers = "w924dp-h411dp-land-xhdpi") fun `the chat sideways`() = chat("side")

    private fun options(name: String) {
        show(film.copy(watchParty = party))
        tab()
        compose.onNodeWithContentDescription(text(R.string.party_chat_more)).performClick()
        picture("$name-options", fits = false) // The sheet's own "tap beside it to close" lies under all of it
        tap(text(R.string.party_chat_on_tv))
        assertEquals(PhoneSays.ShowParty(PartyLook(shown = PartyShown.CHAT_BOX)), sent.last())
        tap(text(R.string.party_chat_corner))
        assertEquals(PhoneSays.ShowParty(PartyLook(corner = PartyCorner.TOP_START)), sent.last())
        tap(text(R.string.party_chat_no_spoilers))
        assertEquals(PhoneSays.ShowParty(PartyLook(noSpoilers = false)), sent.last())
        tap(text(R.string.party_host_only_title))
        assertEquals(PhoneSays.WatchParty(WatchPartyChange.ONLY_HOST), sent.last())
    }

    @Test fun `the options`() = options("phone")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun `the options on a small phone`() = options("small")

    @Test fun `without an account it says so, and an old TV has no tab`() {
        show(film.copy(watchParty = OnTvWatchParty(blocked = PartyError.SignInRequired)))
        tab()
        picture("signed-out")
        compose.onNodeWithText(text(R.string.party_sign_in_required)).assertIsDisplayed()
        now = film.copy(watchParty = null)
        settle()
        compose.onNodeWithContentDescription(text(R.string.party_title)).assertDoesNotExist()
        assertTrue(sent.isEmpty())
    }
}
