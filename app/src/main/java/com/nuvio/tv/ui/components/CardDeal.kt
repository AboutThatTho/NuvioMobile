package com.nuvio.tv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import com.nuvio.tv.core.performance.PerformanceMode
import com.nuvio.tv.ui.theme.NuvioMotion

private const val CARD_MS = 320
private const val STAGGER_MS = 26
private const val LAST_ORDER = 17 // Cards further on leave with this one
private const val DEAL_MS = CARD_MS + LAST_ORDER * STAGGER_MS
private const val GATHER_MS = 170
private const val PILE_TILT = 7f

/** How far (0 to 1) the card that leaves the pile [order]th is on its way when the whole deal is at [progress]. */
internal fun dealtShare(progress: Float, order: Int): Float =
    ((progress * DEAL_MS - order.coerceIn(0, LAST_ORDER) * STAGGER_MS) / CARD_MS).coerceIn(0f, 1f)

/** The cards of a grid whose sort order or filter the user changes: see [rememberCardDeal]. Set anew each time the page is drawn. */
internal class CardDeal<T>(private val grid: LazyGridState, arrangement: Any?) {
    internal var dealt by mutableStateOf(arrangement)
    internal var before: List<T> = emptyList()
    internal val progress = Animatable(1f)

    /** What the grid shows now: the old cards until they are back on the pile. */
    var cards: List<T> = emptyList()
        internal set

    /** The old cards are going back to the pile; the new ones aren't in the grid yet. */
    var gathering: Boolean = false
        internal set

    /**
     * On a card of the grid, whose item has the key [key] and a content type only the cards have. Moves the drawn card
     * only: nothing is composed or laid out again while the cards are on their way, and at rest it does nothing.
     */
    fun Modifier.dealt(key: Any): Modifier = graphicsLayer {
        val now = progress.value
        if (now >= 1f) return@graphicsLayer
        Snapshot.withoutReadObservation {
            val shown = grid.layoutInfo.visibleItemsInfo
            val own = shown.firstOrNull { it.key == key }
            val pile = own?.let { shown.firstOrNull { other -> other.contentType == own.contentType } }
            if (own == null || pile == null) {
                alpha = 0f // Just added: it has its place in the next frame
            } else {
                val order = own.index - pile.index
                val share = dealtShare(now, order)
                val left = 1f - NuvioMotion.tokens.easings.emphasized.transform(share)
                translationX = (pile.offset.x - own.offset.x) * left
                translationY = (pile.offset.y - own.offset.y) * left
                rotationZ = (order % 5 - 2) * PILE_TILT * left // The pile lies a little fanned out
                alpha = (share * 5f).coerceAtMost(1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha // No buffer of its own for each card
            }
        }
    }
}

/**
 * Deals a grid's cards out from a pile when the user changes the [arrangement] (sort order, filters): the old cards go back
 * to the pile, the new ones fan out to their places. Other changes of [items] show at once. Off in Performance Mode.
 * An [arrangement] of null means still loading: the first cards are dealt out too, but not on the way back to the page.
 */
@Composable
internal fun <T> rememberCardDeal(items: List<T>, arrangement: Any?, grid: LazyGridState): CardDeal<T> {
    val deal = remember(grid) { CardDeal<T>(grid, arrangement) }
    val lighter by PerformanceMode.active.collectAsState()
    deal.gathering = !lighter && arrangement != deal.dealt
    deal.cards = if (deal.gathering) deal.before else items
    SideEffect { if (!deal.gathering) deal.before = items }
    LaunchedEffect(arrangement, lighter) {
        if (lighter) {
            deal.dealt = arrangement
            deal.progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (arrangement != deal.dealt) {
            if (deal.before.isNotEmpty()) deal.progress.animateTo(0f, tween(GATHER_MS, easing = LinearEasing)) else deal.progress.snapTo(0f)
            if (grid.canScrollBackward) grid.scrollToItem(0) // The new ones start from the top
            deal.dealt = arrangement
            withFrameNanos { } // The new cards get their places, unseen
        }
        if (deal.progress.value < 1f) deal.progress.animateTo(1f, tween(DEAL_MS, easing = LinearEasing))
    }
    return deal
}
