package com.nuvio.tv.ui.testing

import android.app.Application
import android.content.pm.PackageManager
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasRequestFocusAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf
import kotlin.math.abs

/** Makes the test's device a television, as Compose scrolls the highlighted item differently there. Call it before drawing the page. */
fun asTelevision() = shadowOf(ApplicationProvider.getApplicationContext<Application>().packageManager)
    .setSystemFeature(PackageManager.FEATURE_LEANBACK, true)

private const val SLACK = 1.5f // Rounding, in pixels

/**
 * Highlights every button, tab, card and setting on the screen in turn, and fails when the highlighted one is cut off
 * on any side, covers part of another, or lies over text that isn't its own. Every UI change is checked with it
 * (docs/THEME.md, "Nothing cut off or covered"). [settle] lets the page's animations finish; [skip] leaves out what
 * overlaps on purpose (say why where you pass it).
 */
fun ComposeContentTestRule.assertNothingCutOff(skip: (String) -> Boolean = { false }, settle: () -> Unit) {
    val focusable = hasRequestFocusAction()
    fun nodes(matcher: SemanticsMatcher, unmerged: Boolean = false) = onAllNodes(matcher, unmerged).fetchSemanticsNodes(atLeastOneRootRequired = false)
    val problems = linkedSetOf<String>()
    var checked = 0
    val anyText = SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)
    for (id in nodes(focusable).map { it.id }) {
        val one = SemanticsMatcher("node $id") { it.id == id }
        val before = nodes(one).firstOrNull() ?: continue // The page changed as the highlight moved
        if (skip(before.name())) continue
        runOnIdle { before.config.getOrNull(SemanticsActions.RequestFocus)?.action?.invoke() }
        settle()
        val lit = nodes(one).firstOrNull() ?: continue
        if (lit.config.getOrNull(SemanticsProperties.Focused) != true) continue
        checked++
        val name = lit.name()
        val whole = lit.drawn(cut = false)
        val seen = lit.drawn()
        val cut = buildList {
            if (seen.left - whole.left > SLACK && !lit.freeAt { it.left == seen.left && it.scrollsOnlyDown() }) add("left")
            if (seen.top - whole.top > SLACK && !lit.freeAt { it.top == seen.top && it.scrollsOnlyAcross() }) add("top")
            if (whole.right - seen.right > SLACK && !lit.freeAt { it.right == seen.right && it.scrollsOnlyDown() }) add("right")
            if (whole.bottom - seen.bottom > SLACK && !lit.freeAt { it.bottom == seen.bottom && it.scrollsOnlyAcross() }) add("bottom")
        }
        if (cut.isNotEmpty()) problems += "\"$name\" is cut off on the ${cut.joinToString(" and ")}: $seen of $whole"
        val family = lit.family()
        nodes(focusable).filter { it.id !in family && it.root === lit.root && !skip(it.name()) && it.drawn().overlaps(seen) }
            .forEach { problems += "\"$name\" covers part of \"${it.name()}\": $seen and ${it.drawn()}" }
        nodes(anyText, unmerged = true).filter { it.id !in family && it.root === lit.root && it.drawn().overlaps(seen) }
            .filterNot { text -> generateSequence(text) { it.parent }.any { it.id in family && it.id == lit.id || skip(it.name()) } }
            .forEach { problems += "\"$name\" lies over the text \"${it.name()}\": $seen and ${it.drawn()}" }
    }
    assertTrue("Nothing on the screen could be highlighted, so nothing was checked", checked > 0)
    assertTrue("Cut off or covered (docs/THEME.md):\n" + problems.joinToString("\n"), problems.isEmpty())
}

private fun Rect.overlaps(other: Rect) = intersect(other).let { it.width > SLACK && it.height > SLACK }

/**
 * A row that scrolls sideways cuts at its ends only: above and below it Compose lets things stand out by 30 dp, but the
 * bounds it reports are cut there as well. The same goes for the sides of a list. [edge] finds that row or list.
 */
private fun SemanticsNode.freeAt(edge: (Scroller) -> Boolean): Boolean =
    generateSequence(parent) { it.parent }.any { node ->
        val across = node.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null
        val down = node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null
        (across || down) && edge(Scroller(node.boundsInRoot, across, down))
    }

private class Scroller(bounds: Rect, private val across: Boolean, private val down: Boolean) {
    val left = bounds.left
    val top = bounds.top
    val right = bounds.right
    val bottom = bounds.bottom
    fun scrollsOnlyAcross() = across && !down
    fun scrollsOnlyDown() = down && !across
}

/**
 * Where the node is drawn, its lift included; [cut] false: where it would be if nothing cut it off. The lift may sit
 * inside the focusable part (a TV Button's does), so this takes the largest part of it that is lifted.
 */
private fun SemanticsNode.drawn(cut: Boolean = true): Rect {
    val inner = layoutInfo.coordinates
    val page = inner.findRootCoordinates()
    fun lift(part: LayoutCoordinates) = if (part.size.width == 0) 1f else page.localBoundingBoxOf(part, clipBounds = false).width / part.size.width
    val lifted = lift(inner)
    val part = layoutInfo.getModifierInfo().map { it.coordinates }
        .filter { it.size.width <= size.width && it.size.height <= size.height && abs(lift(it) - lifted) < 0.001f }
        .maxByOrNull { it.size.width.toLong() * it.size.height } ?: inner
    val bounds = page.localBoundingBoxOf(part, clipBounds = cut)
    return if (cut) bounds.intersect(Rect(0f, 0f, page.size.width.toFloat(), page.size.height.toFloat())) else bounds
}

/** The node, what it sits in and what it holds. */
private fun SemanticsNode.family(): Set<Int> = buildSet {
    generateSequence(this@family) { it.parent }.forEach { add(it.id) }
    fun down(node: SemanticsNode) { node.children.forEach { add(it.id); down(it) } }
    down(this@family)
}

private fun SemanticsNode.name(): String =
    config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }?.takeIf { it.isNotBlank() }
        ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")?.takeIf { it.isNotBlank() }
        ?: "unnamed $id"
