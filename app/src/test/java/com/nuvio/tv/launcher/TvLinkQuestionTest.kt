package com.nuvio.tv.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.R
import com.nuvio.tv.ui.testing.TabletPill
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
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
        var answer: Boolean? = null
        fun settle() = repeat(10) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme { Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) { TvLinkQuestion("John's Samsung Galaxy S25 Ultra", "4821") { answer = it } } }
        }
        settle()
        fun button(id: Int) = compose.onNode(hasText(RuntimeEnvironment.getApplication().getString(id)) and hasClickAction())
        button(R.string.action_cancel).assertIsFocused() // OK pressed by accident lets nobody in
        pill.picture(compose, "tv-question-$name-cancel")
        button(R.string.tv_link_allow).performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        pill.picture(compose, "tv-question-$name-allow")
        compose.assertNothingCutOff { settle() }
        button(R.string.tv_link_allow).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(true, answer)
    }

    @Test fun `in English`() = check("english")
    @Test @Config(qualifiers = "de-w960dp-h540dp-land-xhdpi") fun `in German`() = check("german")
    @Test @Config(qualifiers = "el-w960dp-h540dp-land-xhdpi") fun `in Greek`() = check("greek")
}
