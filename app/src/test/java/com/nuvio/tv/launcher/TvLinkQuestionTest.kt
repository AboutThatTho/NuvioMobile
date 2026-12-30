package com.nuvio.tv.launcher

import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.R
import com.nuvio.tv.core.tvlink.Refusal
import com.nuvio.tv.core.tvlink.TvLinkHost
import com.nuvio.tv.core.tvlink.TvLinkHost.Answer
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.domain.model.AppSkin
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The question on the TV about a new phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi", application = android.app.Application::class)
class TvLinkQuestionTest {
    @get:Rule(order = 1) val compose = createComposeRule()
    @get:Rule(order = 0) val pill = TabletPill()
    /** A test before this one may have left the device being touched, where nothing is highlighted. */
    @get:Rule(order = -1) val byRemote = object : ExternalResource() {
        override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    private fun check(name: String) {
        asTelevision()
        var answer: Answer? = null
        fun settle() = repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { TvLinkQuestion("John's Samsung Galaxy S25 Ultra", "4821") { answer = it } } }
        }
        settle()
        fun button(id: Int) = compose.onNode(hasText(RuntimeEnvironment.getApplication().getString(id)) and hasClickAction())
        button(R.string.tv_link_dont_allow).assertIsFocused() // OK pressed by accident lets nobody in
        pill.picture(compose, "tv-question-$name-cancel")
        button(R.string.tv_link_allow).performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        pill.picture(compose, "tv-question-$name-allow")
        compose.assertNothingCutOff { settle() }
        button(R.string.tv_link_allow).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(Answer.ALLOW, answer)
    }

    private fun overVideo(name: String, skin: AppSkin = AppSkin.CLASSIC, allowKey: Int = KeyEvent.KEYCODE_DPAD_RIGHT) {
        asTelevision()
        val answers = mutableListOf<Answer>()
        val player = FocusRequester()
        var asked by mutableStateOf(true)
        fun settle() = repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        fun key(code: Int, action: Int, sinceMs: Long = 0L) = SystemClock.uptimeMillis().let { TvLinkQuestionKeys.onKey(KeyEvent(it - sinceMs, it, action, code, 0)) }
        fun press(code: Int) { assertTrue(key(code, KeyEvent.ACTION_DOWN)); assertTrue(key(code, KeyEvent.ACTION_UP)) }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme(launcherSkin = skin) {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.White, Color.Red, Color.Yellow)))) {
                    Box(Modifier.testTag("player").focusRequester(player).focusable().fillMaxSize())
                    if (asked) TvLinkQuestionOverVideo("John's Samsung Galaxy S25 Ultra", "4821") { answers += it }
                }
            }
        }
        settle()
        compose.runOnUiThread { player.requestFocus() }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue("Meant for the video", answers.isEmpty())
        SystemClock.sleep(1_000)
        assertFalse("Began before the question", key(KeyEvent.KEYCODE_BACK, KeyEvent.ACTION_UP))
        assertFalse(key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.ACTION_DOWN))
        pill.picture(compose, "tv-question-video-$name-no")
        press(allowKey)
        settle()
        pill.picture(compose, "tv-question-video-$name-allow")
        press(KeyEvent.KEYCODE_BACK)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        press(if (allowKey == KeyEvent.KEYCODE_DPAD_RIGHT) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(Answer.NOT_NOW, Answer.ALLOW, Answer.DONT_ALLOW), answers)
        compose.onNodeWithTag("player").assertIsFocused() // The player keeps its highlight all along
        // Gone while a key is down: the rest of that press isn't the video's.
        assertTrue(key(KeyEvent.KEYCODE_BACK, KeyEvent.ACTION_DOWN))
        asked = false
        settle()
        assertTrue(key(KeyEvent.KEYCODE_BACK, KeyEvent.ACTION_UP))
        assertFalse(key(KeyEvent.KEYCODE_BACK, KeyEvent.ACTION_DOWN))
        assertEquals(3, answers.size)
    }

    @Test fun `over a video`() = overVideo("english")
    @Test fun `over a video in Glass`() = overVideo("glass", AppSkin.GLASS)
    @Test @Config(qualifiers = "de-w960dp-h540dp-land-xhdpi") fun `over a video in German`() = overVideo("german")
    @Test @Config(qualifiers = "ta-w960dp-h540dp-land-xhdpi") fun `over a video in Tamil`() = overVideo("tamil")
    @Test @Config(qualifiers = "iw-w960dp-h540dp-land-xhdpi") fun `over a video in Hebrew`() = overVideo("hebrew", allowKey = KeyEvent.KEYCODE_DPAD_LEFT)

    @Test fun `a phone tried again is always asked about, but not right after a second Don't Allow`() {
        TvLinkHost.start(RuntimeEnvironment.getApplication())
        fun <T> wait(what: Deferred<T>): T { repeat(400) { if (what.isCompleted) return@repeat; Shadows.shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }; return runBlocking { what.await() } }
        fun cannot(phone: String) = wait(GlobalScope.async(Dispatchers.Default) { TvLinkHost.cannotAsk(phone) })
        fun ask(phone: String) = GlobalScope.async(Dispatchers.Default) { TvLinkHost.ask(phone, "Phone", "1") }.also {
            repeat(400) { _ -> if (TvLinkHost.asking.value?.phone != phone) { Shadows.shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) } }
        }
        fun answered(phone: String, answer: Answer) = ask(phone).let { TvLinkHost.answer(answer); wait(it) }
        repeat(3) { assertNull(cannot("p")); assertEquals(Refusal.NOT_NOW, answered("p", Answer.NOT_NOW)) }

        val first = ask("p")
        assertEquals("Another phone waits its turn", Refusal.BUSY, cannot("other"))
        assertNull("Its own old question gives way", cannot("p"))
        assertEquals(Refusal.NOT_NOW, wait(first))

        assertEquals(Refusal.DENIED, answered("p", Answer.DONT_ALLOW))
        assertNull(cannot("p"))
        assertEquals(Refusal.DENIED, answered("p", Answer.DONT_ALLOW))
        assertEquals(Refusal.DENIED, cannot("p"))
        assertNull(cannot("other"))
    }

    @Test fun `in English`() = check("english")
    @Test @Config(qualifiers = "de-w960dp-h540dp-land-xhdpi") fun `in German`() = check("german")
    @Test @Config(qualifiers = "el-w960dp-h540dp-land-xhdpi") fun `in Greek`() = check("greek")
}
