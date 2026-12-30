package com.nuvio.tv.ui.testing

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import org.junit.Assert.assertTrue

/** The five screens a page is looked at on (docs/THEME.md, "Checks on five screens"): `@Config(qualifiers = Screens.TV)`. */
object Screens {
    const val TV = "w960dp-h540dp-land-television-xhdpi"
    const val PHONE = "w411dp-h924dp-port-xhdpi"
    const val PHONE_SIDEWAYS = "w740dp-h360dp-land-xhdpi"
    const val TABLET = "sw800dp-w800dp-h1280dp-port-xhdpi"
    const val TABLET_SIDEWAYS = "sw800dp-w1280dp-h800dp-land-xhdpi"
}

private const val ALIGNED = 1f // dp

/**
 * Fails unless the things called [names] (their text or spoken name; the first of each on the page) start on one line, within
 * 1 dp. A control counts from its own edge and not its words', so name a heading and the first card or tab under it.
 */
fun ComposeContentTestRule.assertSameStart(vararg names: String) {
    val starts = names.map { name ->
        val named = SemanticsMatcher("called $name") { it.called(name) }
        val nodes = onAllNodes(named).fetchSemanticsNodes()
        assertTrue("\"$name\" is not on the page", nodes.isNotEmpty())
        name to nodes.first().boundsInRoot.left / density.density
    }
    val apart = starts.maxOf { it.second } - starts.minOf { it.second }
    assertTrue("Not in line, $apart dp apart (docs/THEME.md): " + starts.joinToString { "\"${it.first}\" at ${it.second} dp" }, apart <= ALIGNED)
}

private fun SemanticsNode.called(name: String): Boolean =
    config.getOrNull(SemanticsProperties.Text)?.any { it.text.contains(name) } == true ||
        config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.contains(name) } == true
