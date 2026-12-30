package com.nuvio.tv.youtube

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import com.nuvio.tv.R
import com.nuvio.tv.mobile.MobileMode
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The page under an upright nuTube video. MENU_SHOTS=<folder> saves pictures of it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NuTubeUprightPageTest {
    @get:Rule val compose = createComposeRule()

    private val played = mutableListOf<String>()
    private val done = mutableListOf<String>()
    private val actions = NuTubeUprightActions(
        onLoadRelated = {}, onLoadComments = {}, onChannel = { done += "channel" }, onSubscribe = { done += "subscribe" },
        onLike = { done += "like" }, onDislike = { done += "dislike" }, onComments = { done += "comments" }, onChat = { done += "chat" },
        onSave = { done += "save" }, onDownload = { done += "download" }, onHideChannel = { done += "hide" }, onSeekTo = {}, onPlay = { played += it.videoId.orEmpty() }, onOpenChannel = { _, _ -> },
    )
    private val info = YtVideoInfo(
        videoId = "v", title = "Ocarina of Time Any% v1.0 in 1:24:27 [Former WR]", author = "Player 5", channelId = "c", authorImage = null,
        subscribers = "81.3K subscribers", likeCount = "341", dislikeCount = "11", viewCount = "26K views", publishedDate = "Published on Dec 26, 2026",
        publishedAgo = "14h ago", liked = false, disliked = false, subscribed = false, commentsKey = "k", newestCommentsKey = null, liveChatKey = null,
        chapters = emptyList(), description = "The child fire temple route is really fast. I think it is going to be fairly easily gotten with this route.",
        commentCount = "54",
    )
    private val comments = listOf("I go to sleep and you WR!! Congrats", "Two lines of a comment that goes on for a while, to see that it still fits in the card", "Third")
        .map { YtComment(author = "N", text = it, likes = null, published = null, replyKey = null, replyCount = null) }

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Before fun phone() { MobileMode.phoneDevice = true }

    @After fun clear() { MobileMode.phoneDevice = false }

    private fun show(name: String, state: YtPlayerState, chat: List<YtChatLine> = emptyList()) {
        // The title slides by for some seconds: look at the page before it starts.
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { NuTubeUprightPage(state, "", actions, chat = { chat }) } } }
        settle()
        compose.picture(name)
        compose.assertTapsFit()
    }

    private fun settle(ms: Long = 500) = compose.mainClock.advanceTimeBy(ms)

    @Test
    fun `the title and facts are a line each until a tap opens the rest`() {
        show("upright closed", YtPlayerState(info = info, comments = comments))
        compose.onNodeWithText(info.description!!).assertDoesNotExist()
        settle(4_000)
        compose.picture("upright sliding")
        compose.onNodeWithText(text(R.string.mobile_more), useUnmergedTree = true).performClick()
        settle()
        compose.picture("upright open")
        compose.onNodeWithText(info.description!!, substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("26K views  ·  341 likes  ·  Published on Dec 26, 2026", useUnmergedTree = true).assertExists()
        compose.assertTapsFit()
    }

    @Test
    fun `every button does its own thing, and the less used are in the menu`() {
        show("upright buttons", YtPlayerState(info = info.copy(title = "Short Title", liked = true, subscribed = true), comments = comments))
        compose.onNodeWithContentDescription(info.author).performClick()
        compose.onNodeWithText(text(R.string.nutube_channel_subscribed)).performClick()
        compose.onNodeWithContentDescription(text(R.string.nutube_label_unlike)).performClick()
        compose.onNodeWithContentDescription(text(R.string.nutube_label_dislike)).performClick()
        for (row in listOf(R.string.nutube_download, R.string.nutube_save_to_playlist, R.string.nutube_label_channel_hide)) {
            compose.onNodeWithContentDescription(text(R.string.mobile_more)).performClick()
            settle()
            compose.picture("upright menu")
            compose.onNodeWithText(text(row)).performClick()
            settle()
        }
        assertEquals(listOf("channel", "subscribe", "like", "dislike", "download", "save", "hide"), done)
    }

    @Test
    fun `the chapters are one line until it is tapped`() {
        show("upright chapters closed", YtPlayerState(info = info.copy(chapters = listOf("The Start" to 0L, "The End" to 60_000L)), comments = comments))
        compose.onNodeWithText("The Start", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.player_chapters)).performClick()
        settle()
        compose.picture("upright chapters open")
        compose.onNodeWithText("The Start", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `the comments open from their card before there are any in it`() {
        show("upright no comments", YtPlayerState(info = info))
        compose.onNodeWithText(text(R.string.nutube_comments)).performClick()
        assertEquals(listOf("comments"), done)
    }

    @Test
    fun `a live stream has its chat's newest message in a card that opens it`() {
        show("upright live", YtPlayerState(info = info.copy(isLive = true, liveChatKey = "k", commentsKey = null)), listOf(YtChatLine("1", "@old", "Before"), YtChatLine("2", "@new", "The newest message, long enough to go on over the second line and then be cut there with dots at the end")))
        compose.onNodeWithText("Before", substring = true).assertDoesNotExist()
        compose.onNodeWithText("@new", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText(text(R.string.nutube_live_chat)).performClick()
        assertEquals(listOf("chat"), done)
    }

    @Test
    fun `the chat opens from its card before there is anything in it`() {
        show("upright live empty", YtPlayerState(info = info.copy(isLive = true, liveChatKey = "k", commentsKey = null)))
        compose.onNodeWithText(text(R.string.nutube_live_chat)).performClick()
        assertEquals(listOf("chat"), done)
    }

    @Test
    fun `the comments open from their card while they load`() {
        show("upright comments loading", YtPlayerState(info = info, commentsLoading = true))
        compose.onNodeWithText(text(R.string.nutube_comments)).performClick()
        assertEquals(listOf("comments"), done)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun `a narrow phone has room for a long channel name and the buttons`() =
        show("upright narrow", YtPlayerState(info = info.copy(author = "Kurzgesagt – In a Nutshell and Friends", subscribed = true), comments = comments))

    @Test
    @Config(qualifiers = "hi-w360dp-h740dp-port-xhdpi")
    fun `the buttons go to a line of their own beside a long word for Subscribed`() =
        show("upright long words", YtPlayerState(info = info.copy(subscribed = true), comments = comments))

    private fun video(n: Int, title: String, author: String, live: Boolean = false, kind: YtKind = YtKind.VIDEO) = YtItem(
        kind = kind, title = title, author = author, thumbnail = null, badge = "1:20:48", videoId = "r$n".takeIf { kind == YtKind.VIDEO },
        channelId = "c$n", meta = "50K views • 2 weeks ago", isLive = live,
        percentWatched = 0, source = io.mockk.mockk(relaxed = true)
    )
    private val related = listOf(
        video(1, "Help Your Toddler Talk: First Words & Animals (80 Min) Ms Rachel Baby's First Words and Songs", "Rachel Baby Academy with a Very Long Channel Name"),
        video(2, "Drew Builds Stuff", "Drew", kind = YtKind.CHANNEL),
        video(3, "We Take A Flight Abroad For The Price Of A Train Ticket!", "The Long Way Wrong"),
    )

    private fun relatedPage(name: String) {
        show(name, YtPlayerState(info = info, related = related))
        compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToIndex(5)
        settle()
        compose.picture("$name scrolled")
        compose.assertTapsFit()
        compose.onNodeWithText(related[2].title).performClick()
        assertEquals(listOf("r3"), played)
        // The dots open the queue's menu.
        compose.onAllNodesWithContentDescription(text(R.string.mui_options)).onFirst().performClick()
        settle()
        compose.picture("$name menu")
    }

    @Test fun `related videos look like Home's`() = relatedPage("upright related")

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
    fun `an upright tablet has related videos two across`() = relatedPage("upright related tablet")
}
