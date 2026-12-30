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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.liskovsoft.youtubeapi.community.ChannelTab
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.OnTvChapter
import com.nuvio.tv.core.tvlink.OnTvChoice
import com.nuvio.tv.core.tvlink.OnTvFilm
import com.nuvio.tv.core.tvlink.OnTvGame
import com.nuvio.tv.core.tvlink.OnTvParty
import com.nuvio.tv.core.tvlink.OnTvPerson
import com.nuvio.tv.core.tvlink.OnTvPlaylist
import com.nuvio.tv.core.tvlink.PartyChange
import com.nuvio.tv.core.tvlink.PartyRequest
import com.nuvio.tv.core.tvlink.PhoneSays
import com.nuvio.tv.core.tvlink.QueuePlace
import com.nuvio.tv.core.tvlink.TvState
import com.nuvio.tv.core.tvlink.WaitingSong
import com.nuvio.tv.core.tvlink.WaitingVideo
import com.nuvio.tv.livetv.sports.GameDetails
import com.nuvio.tv.livetv.sports.GameExtras
import com.nuvio.tv.livetv.sports.GameMoment
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.Lineup
import com.nuvio.tv.livetv.sports.MomentKind
import com.nuvio.tv.livetv.sports.Performer
import com.nuvio.tv.livetv.sports.Side
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.SportsEventCodec
import com.nuvio.tv.livetv.sports.SportsStrings
import com.nuvio.tv.livetv.sports.StatLine
import com.nuvio.tv.livetv.sports.TableRow
import com.nuvio.tv.livetv.sports.TeamInfo
import com.nuvio.tv.livetv.sports.sportsText
import com.nuvio.tv.music.StoredSong
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.NuTubeChannel
import com.nuvio.tv.youtube.YouTubePlayerViewModel
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.YtChatLine
import com.nuvio.tv.youtube.YtComment
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtKind
import com.nuvio.tv.youtube.YtPlayerState
import com.nuvio.tv.youtube.YtRow
import com.nuvio.tv.youtube.YtUiState
import com.nuvio.tv.youtube.YtVideoInfo
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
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

private const val SMALL = "w360dp-h640dp-port-xhdpi"

/** The phone's page about the nuTube video or the song on the TV. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h924dp-port-xhdpi", application = android.app.Application::class)
class MobileTvCompanionTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val touch = TabletPill(byFinger = true)

    private val sent = mutableListOf<PhoneSays>()
    private var openedPage: BrowseItem? = null
    private var now by mutableStateOf(TvState())
    private fun text(id: Int, vararg with: Any) = RuntimeEnvironment.getApplication().getString(id, *with)

    /** A mock runs none of the class's own set-up, and its default arguments read this. */
    @Before fun setUp() {
        touch.touch()
        SportsStrings.init(RuntimeEnvironment.getApplication())
        YouTubePlayerViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }.set(about, details)
    }

    private val long = "We Restored a Hundred Year Old Clock That Nobody Else Would Touch, and Then It Rang for the First Time"
    private val video = TvState(
        long, "The Workshop", TvState.Kind.VIDEO, playing = false, positionMs = 310_000, durationMs = 4_000_000, canSkip = true, canSeek = true, nuTube = "v1",
        videos = listOf(WaitingVideo("q1", "Queued: $long", "A Channel With Quite a Long Name", "3 days ago", "12:00:00"), WaitingVideo("p1", "From the Playlist", "The Workshop", null, "9:12", queued = false))
    )
    private val song = TvState(
        "The Long Way Home After Midnight, Live From the Old Harbour Hall", "The Workshop Band and Friends", TvState.Kind.MUSIC, playing = true, positionMs = 61_000, durationMs = 240_000,
        canSkip = true, canSeek = true, song = "s0", liked = true, playlists = listOf(OnTvPlaylist("p1", "Sunday Morning", has = true), OnTvPlaylist("p2", "Songs for a Very Long Drive Through the Night and Back Again")),
        songFacts = StoredSong("s0", "The Long Way Home", "The Workshop Band", artistId = "UCband", albumId = "MPREalbum", albumName = "Harbour"), songs = List(12) { WaitingSong("s${it + 1}", if (it == 1) long else "Song ${it + 1}", "Artist ${it + 1}") }
    )

    private val info = YtVideoInfo(
        "v1", long, "The Workshop", "UC1", null, "1.2M", "12K", null, "316K views", null, liked = true, disliked = false, subscribed = false, commentsKey = "c", newestCommentsKey = "n", liveChatKey = null,
        chapters = listOf("Opening" to 0L, "Taking the Whole Thing Apart Without Losing a Single One of the Many Screws" to 300_000L) + (3..12).map { "Chapter $it" to it * 300_000L }, commentCount = "2.4K"
    )
    private fun related(n: Int) = YtItem(kind = YtKind.VIDEO, videoId = "r$n", title = "Related $n", author = "Someone", meta = "1 day ago", thumbnail = null, badge = "4:00", isLive = false, channelId = "UC2", percentWatched = 0, source = mockk(relaxed = true))
    private val details = MutableStateFlow(
        YtPlayerState(
            info, signedIn = true, related = (1..6).map(::related),
            comments = List(12) { YtComment("@viewer$it", if (it == 0) "Look. $long" else "Comment $it", "12", "2 days ago", "k$it", if (it == 0) "3" else null, id = "c$it") }
        )
    )
    private val about = mockk<YouTubePlayerViewModel>(relaxed = true) {
        every { state } returns details
        every { _state } returns details
        every { chat } returns MutableStateFlow(List(30) { YtChatLine("$it", "@viewer$it", "Message $it") })
    }

    private fun show(name: String, state: TvState) {
        now = state
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme { Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).padding(top = 32.dp)) {
                TvCompanion("Living Room TV", PhoneTvState(connected = true, now = now, heardAt = SystemClock.elapsedRealtime()), sent::add, { openedPage = it }, { about }, { channelPage }, onOpenPerson = { id, name -> opened = id to name }, gameDetails = { game, delay -> asked = game to delay; stats }) {}
            } }
        }
        picture(name)
    }

    private fun settle() = repeat(12) { compose.mainClock.advanceTimeBy(100); Thread.sleep(10); compose.waitForIdle() }
    private fun picture(name: String) { settle(); touch.picture(compose, "companion-$name"); compose.assertTapsFit() }
    private fun tap(label: String) { compose.onNodeWithText(label).performClick(); settle() }

    private fun half(label: Int) { compose.onNodeWithContentDescription(text(label)).performClick(); settle() }

    private fun nuTube(name: String) {
        show("nutube-$name", video)
        verify { about.load("v1"); about.loadRelated() }
        compose.onNodeWithText("@viewer0", substring = true).assertIsDisplayed()
        tap(text(R.string.player_chapters)); picture("nutube-$name-chapters")
        tap("Opening")
        assertEquals(PhoneSays.Seek(0), sent.last())
        tap(text(R.string.playback_section_up_next)); picture("nutube-$name-next")
        tap("From the Playlist")
        assertEquals("p1", (sent.last() as PhoneSays.Play).what.id)
        compose.onAllNodesWithContentDescription(text(R.string.nutube_queue_add)).onFirst().performClick()
        assertEquals(QueuePlace.LAST, (sent.last() as PhoneSays.Video).place)
    }

    private val channelState = MutableStateFlow(YtUiState(loading = false))
    private val channelPage = mockk<YouTubeViewModel>(relaxed = true) { every { state } returns channelState }

    private fun channel(name: String) {
        channelState.value = YtUiState(
            loading = false, rows = listOf(YtRow("Videos", (1..9).map(::related).mapIndexed { i, it -> if (i == 1) it.copy(title = long) else it }), YtRow("Shorts", listOf(related(20).copy(isShorts = true)))),
            channel = NuTubeChannel("UC1", "The Workshop", handle = "@theworkshop", facts = listOf("1.2M subscribers", "412 videos"))
        )
        show("channel-$name-before", video)
        tap(long)
        picture("channel-$name")
        compose.onNodeWithText("Related 20").assertDoesNotExist()
        compose.onAllNodesWithContentDescription(text(R.string.nutube_queue_add)).onFirst().performClick()
        assertEquals(QueuePlace.LAST, (sent.last() as PhoneSays.Video).place)
        tap("Related 1")
        assertEquals("r1", (sent.last() as PhoneSays.Play).what.id)
        now = video.copy(nuTube = "v2") // The TV went on: the channel stays
        settle()
        compose.onNodeWithText("Related 1").assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        settle()
        compose.onNodeWithText("Related 1").assertDoesNotExist()
    }

    @Test fun `the channel's videos can be queued`() = channel("phone")
    @Test @Config(qualifiers = "ta-$SMALL") fun `the channel in Tamil`() = channel("tamil")
    @Test @Config(qualifiers = "iw-$SMALL") fun `the channel in Hebrew`() = channel("hebrew")
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun `the channel on a phone held sideways`() = channel("sideways")

    @Test fun `a nuTube video opens on its comments`() = nuTube("phone")
    @Test @Config(qualifiers = "de-$SMALL") fun `a nuTube video on a small phone in German`() = nuTube("german")
    @Test @Config(qualifiers = "ta-$SMALL") fun `a nuTube video in Tamil`() = nuTube("tamil")
    @Test @Config(qualifiers = "iw-$SMALL") fun `a nuTube video in Hebrew`() = nuTube("hebrew")
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun `a nuTube video on a phone held sideways`() = nuTube("sideways")
    @Test @Config(qualifiers = "sw800dp-w800dp-h1280dp-port-xhdpi") fun `a nuTube video on a tablet`() = nuTube("tablet")

    private fun addSongs(name: String) {
        now = song
        compose.mainClock.autoAdvance = false
        val results = listOf(Song("s2", long, "Someone", null), Song("n1", "New Song", "The Workshop Band and Friends", null))
        compose.setContent { NuvioTheme { Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).padding(top = 32.dp)) {
            TvAddSongsPage(now, sent::add, find = { _, words -> results.takeIf { words == "rain" }.orEmpty() }) {}
        } } }
        settle()
        compose.onNode(hasSetTextAction()).performTextInput("rain")
        picture("add-songs-$name")
        compose.onNodeWithContentDescription(text(R.string.nutube_queue_remove)).performClick()
        assertEquals(PhoneSays.PickSong("s2", 0, remove = true), sent.last())
        compose.onNodeWithContentDescription(text(R.string.nutube_queue_add)).performClick(); settle()
        assertEquals("n1", (sent.last() as PhoneSays.QueueSong).song.videoId)
        compose.onNodeWithContentDescription(text(R.string.nutube_queue_added)).assertIsDisplayed()
    }

    @Test fun `songs are added without leaving the remote`() = addSongs("phone")
    @Test @Config(qualifiers = "ta-$SMALL") fun `adding songs in Tamil`() = addSongs("tamil")

    @Test fun `a video whose details didn't come can be asked for again`() {
        details.value = YtPlayerState()
        show("nutube-failed", video)
        tap(text(R.string.nutube_try_again))
        verify { about.retry() }
    }

    @Test fun `a channel that doesn't answer can be asked again`() {
        channelState.value = YtUiState(loading = false, error = "No answer", channel = NuTubeChannel("UC1", "The Workshop"))
        show("channel-failed", video)
        tap(long)
        picture("channel-failed-page")
        compose.onNodeWithText("No answer").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.nutube_try_again)).assertIsDisplayed()
    }

    @Test fun `the front page's videos stay when the Videos tab has none`() {
        val first = YtUiState(loading = false, rows = listOf(YtRow("Videos", listOf(related(1)))), channel = NuTubeChannel("UC1", "The Workshop"))
        channelState.value = first
        show("channel-front", video)
        tap(long)
        channelState.value = first.copy(rows = emptyList(), channel = first.channel?.copy(tab = ChannelTab(ChannelTab.Kind.VIDEOS, "p")))
        settle()
        compose.onNodeWithText("Related 1").assertIsDisplayed()
    }

    private val party = OnTvParty(
        running = true, url = "http://192.168.68.66:43009/party/3968addfdd/", asksFirst = true,
        requests = listOf(PartyRequest("r1", long, "The Workshop Band and Friends", "Maximilian"), PartyRequest("r2", "Rain", "Someone"))
    )

    /** Not performScrollTo, which waits for a clock that stands still here. */
    private fun toEnd() { compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5_000f) }; settle() }

    private fun partyPage(name: String) {
        var shown by mutableStateOf(OnTvParty(error = "Couldn't start the party."))
        var closed = 0
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).padding(top = 32.dp)) { TvPartyPage(shown, sent::add) { closed++ } } } }
        picture("party-$name-start")
        toEnd()
        tap(text(R.string.music_party_start_button))
        shown = party
        picture("party-$name")
        compose.onNodeWithContentDescription(text(R.string.music_party_approve, "Rain")).performClick()
        compose.onNodeWithContentDescription(text(R.string.music_party_decline, long)).performClick()
        toEnd()
        tap(text(R.string.tv_link_party_ask))
        tap(text(R.string.tv_link_party_open))
        picture("party-$name-end")
        compose.onNodeWithText(text(R.string.music_party_end)).performClick()
        assertEquals(
            listOf<PhoneSays>(
                PhoneSays.Party(PartyChange.START), PhoneSays.Party(PartyChange.ACCEPT, "r2"), PhoneSays.Party(PartyChange.DECLINE, "r1"),
                PhoneSays.Party(PartyChange.ASK_NOT), PhoneSays.Party(PartyChange.LOCK), PhoneSays.Party(PartyChange.END)
            ), sent
        )
        assertEquals(1, closed)
        shown = party.copy(requests = emptyList())
        picture("party-$name-quiet")
    }

    @Test fun `the party`() = partyPage("phone")
    @Test @Config(qualifiers = "de-$SMALL") fun `the party on a small phone in German`() = partyPage("german")
    @Test @Config(qualifiers = "ta-$SMALL") fun `the party in Tamil`() = partyPage("tamil")
    @Test @Config(qualifiers = "iw-$SMALL") fun `the party in Hebrew`() = partyPage("hebrew")
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun `the party on a phone held sideways`() = partyPage("sideways")

    private fun songWithParty(name: String) {
        show("party-song-$name", song.copy(party = OnTvParty()))
        compose.onNodeWithContentDescription(text(R.string.music_sidebar_party)).performClick()
        assertTrue(PhoneTvPages.party)
        PhoneTvPages.close()
        now = song.copy(party = party, songs = song.songs.mapIndexed { at, one -> if (at < 2) one.copy(by = "Maximilian") else one })
        picture("party-song-$name-on")
        tap(text(R.string.music_party_notification_title))
        assertTrue(PhoneTvPages.party)
        PhoneTvPages.close()
        now = TvState(party = party.copy(requests = emptyList()))
        picture("party-song-$name-waiting")
        compose.onNodeWithText(text(R.string.music_party_waiting_first)).assertIsDisplayed()
    }

    @Test fun `a song with a party`() = songWithParty("phone")
    @Test @Config(qualifiers = "de-$SMALL") fun `a song with a party on a small phone in German`() = songWithParty("german")
    @Test @Config(qualifiers = "ta-$SMALL") fun `a song with a party in Tamil`() = songWithParty("tamil")

    @Test @Config(qualifiers = SMALL) fun `a live video opens on its chat`() {
        details.value = details.value.copy(info = info.copy(liveChatKey = "live", chapters = emptyList()), comments = emptyList())
        show("live", video.copy(durationMs = 0, canSeek = false, canSkip = false))
        compose.onNodeWithText("Message 29", substring = true).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.player_chapters)).assertDoesNotExist()
    }

    @Test fun `its comments are looked up as it starts`() {
        details.value = details.value.copy(comments = emptyList())
        show("no-comments", video)
        verify(exactly = 1) { about.loadComments(any()) }
    }

    @Test fun `what the last video had is not shown for the next`() {
        show("switching", video.copy(nuTube = "v2", title = "Another Video"))
        compose.onNodeWithText("Another Video").assertIsDisplayed()
        compose.onNodeWithText("@viewer0", substring = true).assertDoesNotExist()
    }

    private var asked: Pair<SportsEvent, Long>? = null
    private var stats by mutableStateOf(GameDetails())
    private fun team(id: String, name: String, color: Long) = TeamInfo("soccer/ger.1", id, name, "$name Fussballverein 1909", id.uppercase(), null, color, null, null)
    private val match = SportsEvent(
        "espn:1", "soccer/ger.1", 1_000L, true, GameState.LIVE, "Match", null, "72'",
        away = Side(team("bor", "Borussia Moenchengladbach", 0x00AA55), "1", "8-4-5", winner = false, home = false),
        home = Side(team("wol", "Wolverhampton Wanderers", 0xFFAA00), "2", "9-2-6", winner = false, home = true)
    )

    private fun game(name: String) {
        show("game-$name-loading", TvState("Sky Sports Main Event UHD", "", TvState.Kind.LIVE, playing = true, game = OnTvGame(SportsEventCodec.encode(listOf(match)), 30_000)))
        assertEquals("espn:1" to 30_000L, asked?.let { it.first.id to it.second })
        stats = GameDetails(
            GameExtras(
                stats = listOf("Possession" to 54.0, "Shots on Goal" to 7.0, "Accurate Passes in the Final Third" to 88.0).map { (label, n) -> StatLine(label, "$n", "${100 - n}", n, 100 - n) } +
                    List(12) { StatLine("Stat $it", "$it", "3", it.toDouble(), 3.0) },
                lineups = listOf("Wolverhampton Wanderers", "Borussia Moenchengladbach").map { side -> Lineup(side, null, "4-2-3-1", List(11) { "Firstname Lastname-Hyphenated $it" }) },
                performers = listOf(Performer("Goals", "Alexander Lastname", "2", "wol", value = 2.0), Performer("Goals", "Someone Else", "1", "bor", value = 1.0)),
                moments = listOf(GameMoment("12'", MomentKind.GOAL, true, "Goal", "Alexander Lastname with a long name", assist = "Bernardo Longsurname"), GameMoment("44'", MomentKind.YELLOW, false, "Yellow Card", "Someone Else")),
                table = List(18) { TableRow("${it + 1}", if (it == 3) "Borussia Moenchengladbach" else "Team $it", "17", "+12", "38", it == 3) }, tableHeadCode = "soccer",
                venue = "Volkswagen Arena", city = "Wolfsburg", referee = "Felix Zwayer", attendance = 28_917, homeWin = 50.0, awayWin = 25.0, draw = 25.0, winHistory = listOf(0.4f, 0.5f, 0.7f)
            )
        )
        picture("game-$name")
        for ((n, label) in listOf(R.string.sportsui_stats, R.string.sportsui_lineups, R.string.sportsui_top_players, R.string.sportsui_table, R.string.sportsui_win_chance, R.string.sportsui_match_info).withIndex()) {
            if (n == 3) { compose.onNodeWithText(sportsText(R.string.sportsui_lineups)).performTouchInput { (1_500f * if (name == "hebrew") -1 else 1).let { by -> swipe(center, center.copy(x = centerX - by)) } }; settle() }
            compose.onNodeWithText(sportsText(label)).assertIsDisplayed()
            tap(sportsText(label)); picture("game-$name-$n")
        }
    }

    @Test fun `a game has its score and stats`() = game("phone")
    @Test @Config(qualifiers = "de-$SMALL") fun `a game on a small phone in German`() = game("german")
    @Test @Config(qualifiers = "iw-$SMALL") fun `a game in Hebrew`() = game("hebrew")
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun `a game on a phone held sideways`() = game("sideways")
    @Test @Config(qualifiers = "sw800dp-w800dp-h1280dp-port-xhdpi") fun `a game on a tablet`() = game("tablet")

    private var opened: Pair<Int, String>? = null

    private fun film(name: String) {
        show("film-$name", TvState(
            "The Lord of the Rings: The Fellowship of the Ring Extended Edition", "Breaking Bad", TvState.Kind.VIDEO, playing = false, positionMs = 610_000, durationMs = 9_000_000, canSkip = true, canSeek = true,
            film = OnTvFilm(
                cast = List(14) { OnTvPerson(if (it == 1) "Christopher Longfirstname van der Longlastname-Hyphenated" else "Actor $it", if (it == 1) "Commander Jonathan Archibald Longcharacter of the Northern Watch" else "Role $it", null, it.takeIf { n -> n != 2 }) },
                chapters = List(20) { OnTvChapter(if (it == 2) long else "Chapter ${it + 1}", it * 300_000L) },
                audio = listOf(OnTvChoice("0", "English Dolby Atmos 7.1", "English  •  TrueHD", on = true), OnTvChoice("1", "Commentary with the director, the writers and most of the cast", "English  •  AAC")),
                subtitles = listOf(OnTvChoice("off", "None"), OnTvChoice("internal:3", "English (SDH)", "Built-in", on = true, group = "English"), OnTvChoice("addon:x", "English", "OpenSubtitles v3  •  The.Lord.of.the.Rings.2001.EXTENDED.2160p.UHD.BluRay.x265-GROUP", group = "English"), OnTvChoice("internal:4", "Forced", "Built-in", group = "Deutsch"))
            )
        ))
        tap("Actor 0")
        assertEquals(0 to "Actor 0", opened)
        tap("Actor 2") // Nothing to open
        assertEquals(0 to "Actor 0", opened)
        tap(text(R.string.player_chapters)); picture("film-$name-chapters")
        tap("Chapter 4")
        assertEquals(PhoneSays.Seek(900_000), sent.last())
        tap(text(R.string.subtitle_dialog_title)); picture("film-$name-subtitles")
        tap("None")
        assertEquals(PhoneSays.Choose(audio = false, "off"), sent.last())
        compose.onNodeWithText(text(R.string.audio_dialog_title)).performSemanticsAction(SemanticsActions.OnClick) // Past the edge where the names are long
        settle(); picture("film-$name-audio")
        tap("Commentary with the director, the writers and most of the cast")
        assertEquals(PhoneSays.Choose(audio = true, "1"), sent.last())
    }

    @Test fun `a film has its cast, chapters, subtitles and sound`() = film("phone")
    @Test @Config(qualifiers = "de-$SMALL") fun `a film on a small phone in German`() = film("german")
    @Test @Config(qualifiers = "ta-$SMALL") fun `a film in Tamil`() = film("tamil")
    @Test @Config(qualifiers = "iw-$SMALL") fun `a film in Hebrew`() = film("hebrew")
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun `a film on a phone held sideways`() = film("sideways")

    private fun music(name: String) {
        show("music-$name", song)
        compose.onNodeWithText("Song 1").performClick()
        assertEquals(PhoneSays.PickSong("s1", 0, remove = false), sent.last())
        compose.onAllNodesWithContentDescription(text(R.string.nutube_queue_remove)).onFirst().performClick()
        assertEquals(PhoneSays.PickSong("s1", 0, remove = true), sent.last())
        compose.onNodeWithContentDescription(text(R.string.music_menu_unlike)).performClick()
        assertEquals(PhoneSays.Like("s0", false), sent.last())
        compose.onNodeWithText(song.detail).performClick(); settle()
        assertEquals("UCband", openedPage?.browseId)
        compose.onNodeWithContentDescription(text(R.string.music_p2_add_to_playlist)).performClick()
        picture("music-$name-playlists")
        tap("Sunday Morning")
        assertEquals(PhoneSays.InPlaylist("s0", "p1", false), sent.last())
        tap(text(R.string.music_action_new_playlist))
        assertEquals(PhoneSays.InPlaylist("s0", "", true), sent.last())
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick(); settle()
        tap(text(R.string.tv_link_add_songs))
        picture("music-$name-add")
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick(); settle()
        now = song.copy(songs = emptyList())
        picture("music-$name-last")
        compose.onNodeWithText(text(R.string.music_p2_this_is_the_last_track)).assertIsDisplayed()
    }

    @Test fun `a song has its queue`() = music("phone")
    @Test @Config(qualifiers = "de-$SMALL") fun `a song on a small phone in German`() = music("german")
    @Test @Config(qualifiers = "ta-$SMALL") fun `a song in Tamil`() = music("tamil")
    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun `a song on a phone held sideways`() = music("sideways")

    @Test @Config(qualifiers = SMALL) fun `the sheet it is in goes nearly to the top`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme { MobileSheet(onDismiss = {}, fills = true) { TvPages(PhoneTvState(tv = NearbyTv("a", "Living Room TV", "", 1), connected = true, now = song, heardAt = SystemClock.elapsedRealtime())) {} } }
        }
        settle()
        touch.picture(compose, "companion-sheet")
        compose.onNodeWithText("Song 3").assertIsDisplayed()
        half(R.string.tv_link_remote)
        touch.picture(compose, "companion-sheet-remote")
        toEnd()
        compose.onNodeWithText(text(R.string.music_mx_disconnect)).assertIsDisplayed()
    }

    @Test fun `a tap and a drag on the seek bar go there once the finger lifts`() {
        show("seek", song.copy(playing = false))
        val bar = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        bar.performTouchInput { down(centerLeft); moveTo(center); moveTo(center.copy(x = width * 0.75f)) }
        settle()
        assertTrue(sent.isEmpty())
        compose.onNodeWithText("3:00").assertIsDisplayed()
        bar.performTouchInput { up() }
        settle()
        assertEquals(180_000f, (sent.single() as PhoneSays.Seek).positionMs.toFloat(), 2_000f)
        bar.performTouchInput { down(center); up() }
        settle()
        assertEquals(120_000f, (sent.last() as PhoneSays.Seek).positionMs.toFloat(), 2_000f)
    }

    @Test fun `the remote is a tap away and stays when the song changes`() {
        show("tabs", song)
        half(R.string.tv_link_remote)
        compose.onNodeWithText(text(R.string.tv_link_add_songs)).assertDoesNotExist()
        now = song.copy(song = "s1", title = "Song 1")
        settle()
        compose.onNodeWithText(text(R.string.tv_link_add_songs)).assertDoesNotExist()
        half(R.string.music_nav_label)
        compose.onNodeWithText(text(R.string.tv_link_add_songs)).assertIsDisplayed()
    }
}
