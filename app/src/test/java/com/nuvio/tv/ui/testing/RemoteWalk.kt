package com.nuvio.tv.ui.testing

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasRequestFocusAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import org.junit.Assert.assertTrue

/**
 * Walks a page with the remote: from every control the highlight gets to, all four directions. Fails when a control that can be
 * pressed is never reached, or when a press leaves nothing highlighted. The walk starts where the page puts the highlight, or
 * on its first control. [settle] lets the page's animations finish; [skip] leaves out what isn't meant to be reached (say why).
 */
@OptIn(ExperimentalTestApi::class)
fun ComposeContentTestRule.assertRemoteReachesAll(skip: (String) -> Boolean = { false }, settle: () -> Unit) {
    fun controls() = onAllNodes(hasRequestFocusAction()).fetchSemanticsNodes().let { all -> all.filter { it.root === all.last().root } }
        .filter { it.config.getOrNull(SemanticsProperties.Disabled) == null && it.config.getOrNull(SemanticsActions.OnClick) != null }
        .filter { it.layoutInfo.isPlaced && !it.boundsInRoot.isEmpty }
    fun lit() = controls().firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }
    fun light(id: Int): Boolean {
        repeat(2) { // A grid that remembers its place sends the first request there; from inside it, the second one arrives
            val node = controls().firstOrNull { it.id == id } ?: return false // Scrolled away: its neighbours were walked from it once
            runOnUiThread { node.config[SemanticsActions.RequestFocus].action!!() }
            settle()
            if (lit()?.id == id) return true
        }
        return false
    }
    val first = lit() ?: controls().first().also { light(it.id) }
    val names = linkedMapOf(first.id to first.label())
    val problems = linkedSetOf<String>()
    val waiting = ArrayDeque(listOf(first.id))
    while (waiting.isNotEmpty() && names.size < MOST) {
        val from = waiting.removeFirst()
        for (key in listOf(Key.DirectionDown, Key.DirectionRight, Key.DirectionUp, Key.DirectionLeft)) {
            if (!light(from)) break
            onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }
            settle()
            val at = lit()
            if (at == null) problems += "nothing is highlighted after ${key.word()} on \"${names[from]}\""
            else if (names.put(at.id, at.label()) == null) waiting += at.id
        }
    }
    controls().filter { it.id !in names && !skip(it.label()) }.forEach { problems += "\"${it.label()}\" can't be reached" }
    assertTrue("With the remote (docs/THEME.md):\n" + problems.joinToString("\n"), problems.isEmpty())
}

private const val MOST = 150 // A list without an end

private fun Key.word() = when (this) { Key.DirectionDown -> "Down"; Key.DirectionRight -> "Right"; Key.DirectionUp -> "Up"; else -> "Left" }

private fun SemanticsNode.label(): String =
    config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ") ?: "$boundsInRoot"
