package com.nuvio.tv.core.tvlink

import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.nuvio.tv.ui.screens.settings.SettingsSearchField
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.textBoxKeys
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** A phone types in any text box that is open on the TV, through the same way in as an on-screen keyboard. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TvTypingTest {
    @get:Rule val compose = createComposeRule()
    private var page: View? = null
    private var shown = true
    private val typing = TvTyping({ page?.rootView }) { shown }
    private var search by mutableStateOf("old")
    private var password by mutableStateOf("")
    private var searchedFor: String? = null

    private fun boxes() {
        compose.setContent {
            page = LocalView.current
            Column {
                SuggestOnPhone(listOf("$search one", "$search two"))
                BasicTextField(search, { search = it }, Modifier.testTag("search").textBoxKeys(), singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { searchedFor = search }))
                BasicTextField(password, { password = it }, Modifier.testTag("password"), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            }
        }
        assertNull(look())
        compose.onNodeWithTag("search").requestFocus()
    }

    private fun look() = compose.runOnIdle { typing.look() }
    private fun type(message: PhoneSays.Type) { compose.runOnIdle { typing.type(message) }; compose.waitForIdle() }

    @Test fun `the phone's words take the place of what was in the box`() {
        boxes()
        val box = look()!!
        assertEquals(OnTvField(box.number, "old", suggestions = listOf("old one", "old two")), box)
        type(PhoneSays.Type("dune", box.number))
        assertEquals("dune", search)
        shown = false // The phone's keyboard took over from the TV's
        assertEquals(OnTvField(box.number, "dune", suggestions = listOf("dune one", "dune two")), look())
        type(PhoneSays.Type("du", box.number))
        assertEquals("du", search)
        type(PhoneSays.Type("not for this box", box.number - 1))
        assertEquals("du", search)
    }

    @Test fun `done searches for the last words, and the box opens again only by hand`() {
        boxes()
        val box = look()!!
        type(PhoneSays.Type("dune two", box.number, done = true))
        org.robolectric.shadows.ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS)
        compose.waitForIdle()
        assertEquals("dune two", searchedFor)
        assertNull(look())
        shown = false
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        assertNull(look())
        shown = true
        assertTrue(look()!!.number > box.number)
    }

    @Test fun `a TV that never says its keyboard is up opens the box all the same`() {
        shown = false
        boxes()
        val box = look()!!
        type(PhoneSays.Type("dune", box.number))
        assertEquals("dune", search)
        assertEquals(box.number, look()!!.number)
        type(PhoneSays.Type("dune", box.number, done = true))
        assertNull(look())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        assertNull(look()) // Still highlighted, but it was closed
        compose.onNodeWithTag("search").performKeyInput { pressKey(Key.DirectionCenter) }
        assertTrue(look()!!.number > box.number)
    }

    @Test fun `putting the TV's keyboard away ends it, and opening it starts it again`() {
        boxes()
        val box = look()!!
        shown = false
        assertNull(look())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        assertNull(look())
        shown = true
        assertTrue(look()!!.number > box.number)
    }

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun `Settings' search is typed in from the phone`() {
        shown = false
        var submitted = false
        search = ""
        compose.setContent {
            page = LocalView.current
            NuvioTheme { SettingsSearchField(search, { search = it }, "Search Settings", remember { FocusRequester() }, {}, {}, { submitted = true }, Modifier.testTag("button")) }
        }
        compose.onNodeWithTag("button").requestFocus()
        assertNull(look()) // Only a button so far
        compose.onNodeWithTag("button").performKeyInput { pressKey(Key.DirectionCenter) }
        val box = look()!!
        type(PhoneSays.Type("blur", box.number))
        assertEquals("blur", search)
        type(PhoneSays.Type("blur", box.number, done = true))
        org.robolectric.shadows.ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS)
        compose.waitForIdle()
        assertTrue(submitted)
        assertNull(look())
    }

    @Test fun `a password is typed but never told`() {
        boxes()
        val first = look()!!
        compose.onNodeWithTag("password").requestFocus()
        val box = look()!!
        assertTrue(box.number > first.number)
        type(PhoneSays.Type("secret", box.number))
        assertEquals("secret", password)
        assertEquals("old", search)
        assertEquals(OnTvField.Kind.PASSWORD to "", look()!!.let { it.kind to it.words })
    }
}
