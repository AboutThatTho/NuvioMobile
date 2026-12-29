package com.nuvio.tv.core.tvlink

import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration
import org.robolectric.shadows.ShadowSystemClock

/** A phone types in any text box that is open on the TV, through the same way in as an on-screen keyboard. */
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
                BasicTextField(search, { search = it }, Modifier.testTag("search"), singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { searchedFor = search }))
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

    @Test fun `highlighted alone does not open it, and leaving the box ends it`() {
        shown = false
        boxes()
        assertNull(look())
        shown = true
        assertNotNull(look())
        shown = false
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
