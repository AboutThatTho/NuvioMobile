package com.nuvio.tv.livetv.mui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioLongMenu
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.launch

/** One row of [MuiReorderPanel]. */
internal class ReorderRow(val key: String, val label: String, val hint: String? = null, val logo: String? = null)

/**
 * Reorder channels / Reorder groups: the whole list in Nuvio's menu. Hold OK ticks rows, OK picks up the ticked ones
 * (or the highlighted one) and puts them down again, Up / Down carry them along together, Left / Right send them to
 * the top / bottom, Back saves. [onDone] gets the new order, or null when nothing changed.
 */
@Composable
internal fun MuiReorderPanel(
    title: String,
    subtitle: String,
    rows: List<ReorderRow>,
    startKey: String,
    /** Channels show their logo (or initials), groups only their name. */
    logos: Boolean,
    moveOneHint: String,
    onDone: (List<String>?) -> Unit,
) {
    val byKey = remember { rows.associateBy { it.key } }
    val original = remember { byKey.keys.toList() }
    var order by remember { mutableStateOf(original) }
    var ticked by remember { mutableStateOf(emptySet<String>()) }
    /** The rows being carried (they sit together in the list); empty between moves. */
    var inHand by remember { mutableStateOf(emptySet<String>()) }
    var cursor by remember { mutableStateOf(if (startKey in byKey) startKey else original.firstOrNull().orEmpty()) }
    val cursorFocus = remember { FocusRequester() }
    val listState = rememberLazyListState((original.indexOf(cursor) - 2).coerceAtLeast(0))
    val scope = rememberCoroutineScope()

    MuiReturnFocusOnClose()
    LaunchedEffect(Unit) { muiTakeFocus(cursorFocus) }

    /** Shows [next] and keeps the highlight on [key], wherever it went. */
    fun show(next: List<String>, key: String) {
        order = next
        cursor = key
        scope.launch {
            runCatching { listState.scrollToItem((next.indexOf(key) - 2).coerceAtLeast(0)) }
            muiTakeFocus(cursorFocus, firstDelayMs = 16L)
        }
    }

    fun press(key: String) {
        if (inHand.isNotEmpty()) {
            inHand = emptySet()
            ticked = emptySet()
            return
        }
        val picked = ticked.ifEmpty { setOf(key) }
        inHand = picked
        // Several rows come together where the highlight is.
        if (picked.size > 1) show(BlockMove.gather(order, picked, key), if (key in picked) key else order.first { it in picked })
    }

    fun hold(key: String) {
        if (inHand.isNotEmpty()) press(key) else ticked = if (key in ticked) ticked - key else ticked + key
    }

    fun toEnd(top: Boolean) {
        val moving = inHand.ifEmpty { ticked.ifEmpty { setOf(cursor) } }
        val lead = if (cursor in moving) cursor else order.firstOrNull { it in moving } ?: return
        show(BlockMove.toEnd(order, moving, top), lead)
        if (inHand.isEmpty()) ticked = emptySet()
    }

    val keys = Modifier.onPreviewKeyEvent { e ->
        val step = when (e.key) {
            Key.DirectionUp -> -1
            Key.DirectionDown -> 1
            Key.PageUp, Key.ChannelUp -> -8
            Key.PageDown, Key.ChannelDown -> 8
            else -> 0
        }
        val left = e.key == Key.DirectionLeft
        when {
            left || e.key == Key.DirectionRight -> {
                if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) toEnd(top = left)
                true
            }
            step != 0 && inHand.isNotEmpty() -> {
                if (e.type == KeyEventType.KeyDown) {
                    val next = BlockMove.step(order, inHand, step)
                    if (next != order) show(next, cursor)
                }
                true
            }
            else -> false
        }
    }

    val count = if (inHand.size > 1) inHand.size else ticked.size
    NuvioLongMenu(
        title = title, onDismiss = { onDone(order.takeIf { it != original }) }, state = listState,
        subtitle = if (count > 0) subtitle + "  ·  " + stringResource(R.string.iptv_guide_selected_count, count) else subtitle,
        modifier = keys,
        header = {
            // Always four lines, so the list never jumps when they change.
            val hints = when {
                inHand.isNotEmpty() -> listOf(
                    if (inHand.size > 1) stringResource(R.string.mui_reorder_move_several) else moveOneHint,
                    stringResource(R.string.iptv_guide_hint_left_right_ends),
                    stringResource(R.string.iptv_guide_hint_ok_put_down),
                )
                ticked.isNotEmpty() -> listOf(
                    stringResource(R.string.mui_reorder_pick_up_several),
                    stringResource(R.string.iptv_guide_hint_hold_ok_select),
                    stringResource(R.string.iptv_guide_hint_move_ends),
                )
                else -> listOf(
                    stringResource(R.string.iptv_guide_hint_ok_pick_up),
                    stringResource(R.string.iptv_guide_hint_hold_ok_select_several),
                    stringResource(R.string.iptv_guide_hint_left_right_send_ends),
                )
            } + stringResource(R.string.iptv_guide_hint_back_save)
            Column(Modifier.padding(horizontal = NuvioTheme.spacing.sm)) {
                hints.forEach {
                    androidx.tv.material3.Text(it, style = androidx.tv.material3.MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
                }
            }
        },
    ) {
        items(order, key = { it }) { key ->
            val row = byKey.getValue(key)
            NuvioMenuRow(
                label = row.label,
                onClick = { press(key) },
                onLongClick = { hold(key) },
                modifier = Modifier
                    .then(if (key == cursor) Modifier.focusRequester(cursorFocus) else Modifier)
                    .onFocusChanged { if (it.isFocused && inHand.isEmpty()) cursor = key },
                value = if (key in inHand) "⇅" else if (key in ticked) "✓" else null,
                description = row.hint,
                leading = if (logos) { { MuiLogo(row.logo, 32.dp, name = row.label, letters = androidx.tv.material3.LocalContentColor.current) } } else null,
            )
        }
    }
}
