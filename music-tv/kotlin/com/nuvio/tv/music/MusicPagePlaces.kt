package com.nuvio.tv.music

import android.view.View
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull

/**
 * Where you were on Music's pages: a page that another one opens over keeps how far it was scrolled and the card OK was
 * pressed on, and Back returns to both.
 */
@Stable
internal class MusicPagePlaces(private val view: View, private val scrolls: SaveableStateHolder) {
    private class Page(val key: String, var pressed: Offset? = null)

    /** The page shown, last, and those under it. */
    private val open = ArrayDeque<Page>()

    /** Draws the page [key], as far down as it was left. */
    @Composable
    fun Show(key: String, content: @Composable () -> Unit) {
        Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key in OK) open.lastOrNull()?.pressed = focused()?.boundsInRoot?.center
            false
        }) { scrolls.SaveableStateProvider(key, content) }
    }

    /** [pages] are the open ones, the shown one last. True when Back came to that one. */
    fun update(pages: List<String>): Boolean {
        val before = open.associateBy { it.key }
        val back = open.lastOrNull()?.key != pages.last() && pages.last() in before
        open.filter { it.key !in pages }.forEach { scrolls.removeState(it.key) }
        open.clear()
        pages.forEach { open.addLast(before[it] ?: Page(it)) }
        return back
    }

    /** Whether the highlight is anywhere here. */
    fun highlighted(): Boolean = focused() != null

    /** Puts the highlight back on the card the shown page was left from. */
    suspend fun goBack(): Boolean {
        repeat(20) { frame ->
            withFrameNanos { }
            if (frame > 1 && back()) return true // After the page's own start
        }
        return false
    }

    private fun back(): Boolean {
        val at = open.lastOrNull()?.pressed ?: return false
        open.last().pressed = null
        val card = nodes().filter { it.config.getOrNull(SemanticsActions.RequestFocus) != null && it.boundsInRoot.contains(at) }
            .minByOrNull { it.boundsInRoot.width * it.boundsInRoot.height }
        return card?.config?.getOrNull(SemanticsActions.RequestFocus)?.action?.invoke() == true
    }

    private fun focused(): SemanticsNode? = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }

    private fun nodes(): Sequence<SemanticsNode> {
        fun under(node: SemanticsNode): Sequence<SemanticsNode> = sequenceOf(node) + node.children.asSequence().flatMap(::under)
        return (view as? RootForTest)?.semanticsOwner?.let { under(it.unmergedRootSemanticsNode) }.orEmpty()
    }

    private companion object { val OK = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter) }
}

@Composable
internal fun rememberMusicPagePlaces(): MusicPagePlaces {
    val view = LocalView.current
    val scrolls = rememberSaveableStateHolder()
    return remember(view) { MusicPagePlaces(view, scrolls) }
}

/**
 * A page under Music's top bar: Left and Right stop at its edges, and Up from its top goes to [top] (the tab you're on),
 * not to whichever button of the bar happens to be right above.
 */
internal fun Modifier.musicPageEdges(top: () -> Boolean): Modifier = focusProperties {
    onExit = {
        when (requestedFocusDirection) {
            FocusDirection.Left, FocusDirection.Right -> cancelFocusChange()
            FocusDirection.Up -> top()
            else -> Unit
        }
    }
}.focusGroup()

/** Left and Right stop at the ends of this row instead of leaving it for something above or below. */
internal fun Modifier.stayInRow(): Modifier = focusProperties {
    onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
}.focusGroup()

/** A collection's page ([MusicCollectionHeader] and what is under it): while the highlight is in the header, all of the header shows. */
@OptIn(ExperimentalFoundationApi::class)
@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
@Composable
internal fun MusicHeaderScroll(list: LazyListState, art: MusicPageArt, content: @Composable () -> Unit) {
    val usual = LocalBringIntoViewSpec.current
    val spec = remember(list, art, usual) {
        object : BringIntoViewSpec {
            override val scrollAnimationSpec: AnimationSpec<Float> get() = usual.scrollAnimationSpec
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                if (art.inHeader && list.firstVisibleItemIndex == 0) -list.firstVisibleItemScrollOffset.toFloat()
                else usual.calculateScrollDistance(offset, size, containerSize)
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}
