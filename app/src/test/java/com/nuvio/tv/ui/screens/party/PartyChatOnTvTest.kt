package com.nuvio.tv.ui.screens.party

import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyChatMessage
import com.nuvio.tv.core.party.PartyCorner
import com.nuvio.tv.core.party.PartyLook
import com.nuvio.tv.core.party.PartyLookStore
import com.nuvio.tv.core.party.PartyMedia
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.core.party.PartyScanToChat
import com.nuvio.tv.core.party.PartyMember
import com.nuvio.tv.core.party.PartyMemberStatus
import com.nuvio.tv.core.party.PartyPresence
import com.nuvio.tv.core.party.PartyProfile
import com.nuvio.tv.core.party.PartyReaction
import com.nuvio.tv.core.party.PartyShown
import com.nuvio.tv.core.party.PartyTextSize
import com.nuvio.tv.core.party.PartyUiState
import com.nuvio.tv.data.local.SubtitleStyleSettings
import com.nuvio.tv.ui.screens.player.PlaybackTimelineState
import com.nuvio.tv.ui.screens.player.PlayerPartyLayer
import com.nuvio.tv.ui.screens.player.PlayerUiState
import com.nuvio.tv.ui.screens.player.PlayerViewModel
import com.nuvio.tv.ui.screens.player.StyledSubtitleBlock
import com.nuvio.tv.ui.screens.player.StyledSubtitleCues
import com.nuvio.tv.ui.screens.player.StyledSubtitleOverlay
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The watch party's messages over the picture, and the player's panel with the code guests scan. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class PartyChatOnTvTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val screen = TabletPill()
    private val movie = PartyMedia("movie", "tt1", "movie", title = "The Lantern Keeper")
    private val members = listOf(PartyMember("s", "Sam", avatarColor = "#7c5cff"), PartyMember("m", "Mia", avatarColor = "#e0527a"), PartyMember("t", "Theo", avatarColor = "#d98a2b"))
    private val party = ActiveParty("p", "K7P4XD", "s", "s", members, members.associate { it.id to PartyPresence(it.id, PartyMemberStatus.Ready, movie.key) }, movie, 3, connected = true)
    private fun message(id: Long, from: PartyMember, words: String, guest: String? = null, moment: Long? = 1L) =
        PartyChatMessage("id:$id", id, from.id, from.displayName, words, id, mine = from.id == "s", guest = guest, momentMs = moment, mediaKey = movie.key)
    private val old = message(1, members[1], "from before", moment = null)
    private val talk = listOf(
        message(2, members[2], "she left the door open 😬"), message(3, members[0], "told you to watch the window"), message(4, members[0], "wait what window", guest = "Alex"), message(5, members[1], "ok this lighthouse is NOT empty")
    )
    private var messages by mutableStateOf(listOf(old))
    private var look by mutableStateOf(PartyLook())
    private val reactions = MutableSharedFlow<PartyReaction>(extraBufferCapacity = 8)
    private fun text(id: Int, vararg with: Any) = RuntimeEnvironment.getApplication().getString(id, *with)

    private fun show(content: @Composable BoxScope.() -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0C1433), Color(0xFFB87A55)))), content = content) } }
        settle()
    }
    private fun settle(ms: Int = 1_200) = repeat(ms / 100) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
    private fun overlay() = show { PartyChatOnTv(party, messages, reactions, look, PaddingValues(34.dp, 30.dp)) }

    @Test fun `messages pop up, but not your own or old ones, and go again`() {
        overlay()
        compose.onNodeWithText("from before").assertDoesNotExist()
        messages = messages + talk
        settle()
        screen.picture(compose, "party-popups")
        compose.onNodeWithText("ok this lighthouse is NOT empty").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.party_chat_guest_of, "Alex", "Sam")).assertIsDisplayed()
        compose.onNodeWithText("told you to watch the window").assertDoesNotExist()
        settle(8_000)
        compose.onNodeWithText("ok this lighthouse is NOT empty").assertDoesNotExist()
    }

    @Test fun `quiet mode shows nothing, also not later`() {
        look = PartyLook(quiet = true)
        overlay()
        messages = messages + talk
        reactions.tryEmit(PartyReaction("🔥", "Mia"))
        settle()
        look = PartyLook()
        settle()
        compose.onNodeWithText("ok this lighthouse is NOT empty").assertDoesNotExist()
        compose.onNodeWithText("🔥").assertDoesNotExist()
    }

    @Test fun `the chat box in every corner and size`() {
        messages = messages + talk + message(6, members[1], "This one is a good deal longer than the rest of them, ".repeat(5))
        overlay()
        PartyCorner.entries.forEach { corner -> PartyTextSize.entries.forEach { size ->
            look = PartyLook(PartyShown.CHAT_BOX, corner, size)
            settle(300)
            screen.picture(compose, "party-box-$corner-$size".lowercase())
            compose.onNodeWithText("told you to watch the window", substring = true).assertIsDisplayed()
        } }
    }

    @Test fun `reactions float up and go`() {
        overlay()
        listOf("😂" to "Mia", "😮" to "Theo", "😂" to "Alex", "🔥" to "Mia").forEach { (emoji, name) -> reactions.tryEmit(PartyReaction(emoji, name)); settle(400) }
        screen.picture(compose, "party-reactions")
        compose.onNodeWithText("🔥").assertIsDisplayed()
        settle(4_000)
        compose.onNodeWithText("🔥").assertDoesNotExist()
    }

    private fun panel(name: String, address: String?) {
        show {
            PartyPanel(
                PartyUiState(party), PartyProfile("Sam", null, null), movie, isSupported = true, canStart = true, canShareStream = true, onStart = {}, onSwitchParty = {}, onWatchWithParty = {}, onLeave = {}, onEnd = {}, onRemove = {},
                onHostOnlyChange = {}, onSharingChange = {}, behindMs = null, onCatchUp = {}, onClose = {}, chatAddress = address, modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
        screen.picture(compose, "party-panel-$name")
        compose.assertNothingCutOff { settle(600) }
        screen.picture(compose, "party-panel-$name-end")
    }
    @Test fun `the panel with the code to scan`() = panel("wifi", "http://192.168.1.24:41234/chat/abcdefghjk/")
    @Test fun `the panel without a home network`() = panel("no-wifi", null)

    private val repository = mockk<PartyRepository>(relaxed = true) {
        every { state } returns MutableStateFlow(PartyUiState(party))
        every { available } returns MutableStateFlow(true)
        every { canUse } returns MutableStateFlow(true)
        every { chat } returns mockk { every { messages } returns MutableStateFlow(talk) }
    }
    private val model = mockk<PartyViewModel>(relaxed = true) { every { party } returns repository }

    @Test fun `the party in Quick Settings`() {
        show { PartyDrawerContent({}, Modifier.width(420.dp).background(NuvioTheme.colors.BackgroundElevated), model) }
        screen.picture(compose, "party-drawer")
        compose.assertNothingCutOff { settle(600) }
        screen.picture(compose, "party-drawer-end")
    }

    @Test fun `the full page`() {
        asTelevision()
        show { PartyScreen("", {}, {}, model) }
        screen.picture(compose, "party-page")
        compose.assertNothingCutOff { settle(600) }
        screen.picture(compose, "party-page-end")
    }

    @Test fun `messages stay off the subtitles`() {
        val line = "I heard something upstairs, and I am quite sure that\nthis lighthouse has been empty for years."
        val live = MutableStateFlow(listOf(old))
        every { repository.chat } returns mockk { every { messages } returns live; every { reactions } returns this@PartyChatOnTvTest.reactions }
        every { repository.playback } returns MutableStateFlow(null)
        every { repository.notices } returns MutableSharedFlow()
        val player = mockk<PlayerViewModel>(relaxed = true) {
            every { party } returns repository
            every { partyMedia } returns movie
            every { playbackTimeline } returns MutableStateFlow(PlaybackTimelineState())
        }
        val store = PartyLookStore.of(RuntimeEnvironment.getApplication())
        show {
            StyledSubtitleOverlay(StyledSubtitleCues(listOf(StyledSubtitleBlock(AnnotatedString(line)))), SubtitleStyleSettings(), textSizePx = 58f, liftPx = 0f)
            PlayerPartyLayer(player, party, PlayerUiState(showLoadingOverlay = false, showControls = false, selectedSubtitleTrackIndex = 0), onTv = true, raised = false, dim = Modifier)
        }
        PartyShown.entries.filter { it != PartyShown.PHONE }.forEach { shown -> PartyCorner.entries.forEach { corner ->
            store.save(PartyLook(shown, corner, PartyTextSize.LARGE))
            live.value = listOf(old)
            settle(300)
            live.value = listOf(old) + talk
            settle()
            screen.picture(compose, "party-subtitles-$shown-$corner".lowercase())
            val words = compose.onNodeWithText("ok this lighthouse is NOT empty", substring = true).getBoundsInRoot()
            val subtitle = compose.onNodeWithText(line).getBoundsInRoot()
            assertTrue("$shown $corner: $words over $subtitle", words.bottom <= subtitle.top)
        } }
    }

    @Test fun `the guests' page has its words, and none of its marks are left`() {
        val page = PartyScanToChat.page(RuntimeEnvironment.getApplication())
        assertFalse("{{" in page)
        assertTrue(text(R.string.party_chat_enter) in page)
    }

    @Test fun `how messages show is kept, and a restored backup is taken in`() {
        val app = RuntimeEnvironment.getApplication()
        val store = PartyLookStore(app)
        val changed = PartyLook(PartyShown.CHAT_BOX, PartyCorner.BOTTOM_START, PartyTextSize.LARGE, 40, quiet = true, noSpoilers = false)
        store.save(changed)
        assertEquals(changed, store.look.value)
        app.getSharedPreferences("watch_party_messages", 0).edit().clear().putBoolean("no_spoilers", true).commit()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(PartyLook(), store.look.value)
    }

    @Test fun `the menu of how messages show`() {
        show { PartyMessagesMenu(look, { look = it }) {} }
        screen.picture(compose, "party-menu")
        compose.assertNothingCutOff { settle(600) }
        screen.picture(compose, "party-menu-end")
    }
}
