package com.nuvio.tv.core.tvlink

import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * A connected phone is the keyboard of whatever text box is open on the TV. It writes the way an on-screen keyboard
 * does, so every box in Nuvio works without knowing about phones. Main thread.
 */
internal class TvTyping(private val window: () -> View? = TvKeyPresses::focusedWindow, private val keyboard: (View) -> Boolean? = ::keyboardShown) {
    private var view: View? = null
    private var box: InputConnection? = null
    private var about = EditorInfo()
    private var number = System.currentTimeMillis() // Never one an earlier start or another TV gave
    private var isOpen = false
    /** The TV's own keyboard went away for the phone's, so its going doesn't end the typing. */
    private var fromPhone = false
    /** The TV's keyboard has been seen up for this box. Some TVs never tell, so one that wasn't seen says nothing. */
    private var seen = false
    /** Done on the phone, or the TV's keyboard was put away: the same box is over with until it is opened again. */
    private var over = false
    private var okThen = 0
    /** After the phone's done the TV's keyboard gets until then to go away. */
    private var goneBy = 0L

    /** The text box being typed in, or null. */
    fun look(): OnTvField? {
        val found = window()?.findFocus()?.takeIf { it.onCheckIsTextEditor() } ?: return ended()
        // Another box: the connection to the last one no longer answers.
        val words = (if (found === view) words() else null) ?: run {
            val info = EditorInfo()
            box = found.onCreateInputConnection(info) ?: return ended()
            view = found
            about = info
            isOpen = false
            seen = false
            over = false
            words() ?: return ended()
        }
        when (keyboard(found)) {
            true -> if (!over || SystemClock.elapsedRealtime() >= goneBy) { seen = true; over = false }
            false -> if (seen && !(isOpen && fromPhone)) finish(goneBy = 0L)
            null -> Unit
        }
        if (over && okPresses != okThen) over = false
        if (over) return null
        if (!isOpen) {
            isOpen = true
            fromPhone = false
            number++
        }
        val kind = kindOf(about.inputType)
        val secret = kind == OnTvField.Kind.PASSWORD || kind == OnTvField.Kind.PIN
        return OnTvField(number, if (secret) "" else words, kind, suggestions?.invoke()?.distinct()?.take(MOST))
    }

    /** What the phone has typed so far takes the place of what is in the box; [PhoneSays.Type.done] is its keyboard's own action (search, done). */
    fun type(message: PhoneSays.Type) {
        if (look()?.number != message.number) return
        val box = box ?: return
        if (!fromPhone) {
            fromPhone = true
            view?.let { it.context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(it.windowToken, 0) }
        }
        val before = words().orEmpty()
        if (before != message.words) {
            box.beginBatchEdit()
            box.finishComposingText()
            box.setSelection(0, before.length)
            box.commitText(message.words, 1)
            box.endBatchEdit()
        }
        if (!message.done) return
        val action = (about.imeOptions and EditorInfo.IME_MASK_ACTION).takeIf { it > EditorInfo.IME_ACTION_NONE } ?: EditorInfo.IME_ACTION_DONE
        view?.postDelayed({ box.performEditorAction(action) }, TAKES_IN_MS) // The page has to see the last letters first
        finish(goneBy = SystemClock.elapsedRealtime() + GOES_AWAY_MS)
    }

    private fun finish(goneBy: Long) {
        isOpen = false
        seen = false
        over = true
        okThen = okPresses
        this.goneBy = goneBy
    }

    private fun words(): String? = box?.getExtractedText(ExtractedTextRequest(), 0)?.text?.toString()

    private fun ended(): OnTvField? {
        view = null
        box = null
        isOpen = false
        return null
    }

    private fun kindOf(type: Int): OnTvField.Kind {
        val variation = type and InputType.TYPE_MASK_VARIATION
        val number = type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_NUMBER
        return when {
            variation == (if (number) InputType.TYPE_NUMBER_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_PASSWORD) -> if (number) OnTvField.Kind.PIN else OnTvField.Kind.PASSWORD
            number -> OnTvField.Kind.NUMBER
            else -> OnTvField.Kind.TEXT
        }
    }

    companion object {
        private const val MOST = 8
        private const val TAKES_IN_MS = 150L
        private const val GOES_AWAY_MS = 1_500L

        /** Whether the TV's keyboard is up; null before Android 11, which doesn't say. */
        private fun keyboardShown(view: View): Boolean? = if (Build.VERSION.SDK_INT < 30) null else ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true

        /** How often OK was pressed on a text box, which opens it again ([com.nuvio.tv.ui.util.textBoxKeys]). */
        private var okPresses = 0
        fun openedAgain() { okPresses++ }

        /** From the search page that is open: what it suggests for the words so far, its recent searches before any. */
        var suggestions: (() -> List<String>)? = null
    }
}

/** On a search page: a phone typing in its box shows these [words] to pick from too. */
@Composable
internal fun SuggestOnPhone(words: List<String>) {
    val latest by rememberUpdatedState(words)
    val mine = remember { { latest } }
    DisposableEffect(Unit) {
        TvTyping.suggestions = mine
        onDispose { if (TvTyping.suggestions === mine) TvTyping.suggestions = null }
    }
}
