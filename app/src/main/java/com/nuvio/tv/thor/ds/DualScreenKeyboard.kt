package com.nuvio.tv.thor.ds

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

private const val KEY_BACKSPACE = "⌫"
private const val KEY_CLEAR = "Clear"
private const val KEY_SPACE = "Space"
private const val KEY_DONE = "Search"

private val KeyRows: List<List<String>> = listOf(
    "1234567890".map { it.toString() },
    "qwertyuiop".map { it.toString() },
    "asdfghjkl'".map { it.toString() },
    listOf("z", "x", "c", "v", "b", "n", "m", "-", ":", KEY_BACKSPACE),
    listOf(KEY_CLEAR, KEY_SPACE, KEY_DONE),
)

/** Where the controller highlight is on the keyboard, and whether the controller is typing at all. */
internal data class KeyboardUi(
    val controllerTyping: Boolean = true,
    val row: Int = 1,
    val column: Int = 0,
)

/**
 * The search keyboard on the second screen: types into the search on the main screen, so the
 * results are never covered. Works by touch, or with the controller (D-pad + A).
 */
internal object DualScreenKeyboard {
    private val mutableUi = MutableStateFlow(KeyboardUi())
    val ui: StateFlow<KeyboardUi> = mutableUi.asStateFlow()

    /** Called by the platform to hide the main screen's own keyboard when this one is used. */
    var hideSystemKeyboard: (() -> Unit)? = null

    /** Typing something other than a search (a channel name): what it is and the text so far. */
    internal class TextRequest(val placeholder: String, val doneLabel: String, val onDone: (String) -> Unit)
    internal data class Editing(val request: TextRequest, val text: String)
    private val mutableEditing = MutableStateFlow<Editing?>(null)
    val editing: StateFlow<Editing?> = mutableEditing.asStateFlow()

    fun startEditing(request: TextRequest, initial: String = "") {
        mutableEditing.value = Editing(request, initial)
        mutableUi.update { it.copy(controllerTyping = true, row = 1, column = 0) }
    }

    fun cancelEditing() {
        mutableEditing.value = null
    }

    fun visible(): Boolean = editing.value != null ||
        (DualScreenSearchBridge.query.value != null && DualScreenBridge.state.value == null)

    fun setControllerTyping(on: Boolean) = mutableUi.update { it.copy(controllerTyping = on) }

    fun press(key: String) {
        mutableEditing.value?.let { edit ->
            val text = edit.text
            when (key) {
                KEY_BACKSPACE -> mutableEditing.value = edit.copy(text = text.dropLast(1))
                KEY_CLEAR -> mutableEditing.value = edit.copy(text = "")
                KEY_SPACE -> if (text.isNotEmpty() && !text.endsWith(" ")) mutableEditing.value = edit.copy(text = "$text ")
                KEY_DONE -> {
                    mutableEditing.value = null
                    edit.request.onDone(text.trim())
                }
                // Names start with a capital, like the rest of the app.
                else -> mutableEditing.value = edit.copy(text = text + if (text.isEmpty() || text.endsWith(" ")) key.uppercase() else key)
            }
            return
        }
        val current = DualScreenSearchBridge.query.value ?: return
        hideSystemKeyboard?.invoke()
        when (key) {
            KEY_BACKSPACE -> DualScreenSearchBridge.setQuery(current.dropLast(1))
            KEY_CLEAR -> DualScreenSearchBridge.setQuery("")
            KEY_SPACE -> if (current.isNotEmpty() && !current.endsWith(" ")) DualScreenSearchBridge.setQuery("$current ")
            // Done: hand the D-pad back to the results on the main screen.
            KEY_DONE -> setControllerTyping(false)
            else -> DualScreenSearchBridge.setQuery(current + key)
        }
    }

    fun move(rowStep: Int, columnStep: Int) = mutableUi.update { current ->
        val row = (current.row + rowStep).coerceIn(0, KeyRows.lastIndex)
        val column = if (rowStep != 0) {
            // Keep roughly the same horizontal spot when moving between rows of different widths.
            val fraction = (current.column + 0.5f) / KeyRows[current.row].size
            (fraction * KeyRows[row].size).toInt().coerceIn(0, KeyRows[row].lastIndex)
        } else {
            (current.column + columnStep).coerceIn(0, KeyRows[row].lastIndex)
        }
        current.copy(row = row, column = column, controllerTyping = true)
    }

    fun pressHighlighted() {
        val current = mutableUi.value
        press(KeyRows[current.row][current.column])
    }

    fun backspace() = press(KEY_BACKSPACE)

    fun space() = press(KEY_SPACE)
}

@Composable
internal fun DualScreenSearchKeyboard(
    query: String,
    placeholder: String = "Type to search",
    doneLabel: String = KEY_DONE,
    showRecent: Boolean = true,
    onCancel: (() -> Unit)? = null,
) {
    val accent = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val ui by DualScreenKeyboard.ui.collectAsState()
    val recent = remember { emptyList<String>() }
    val press: (String) -> Unit = { key ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        DualScreenKeyboard.press(key)
    }

    val glow by Ambilight.colors.collectAsState()
    val screenLight = rememberScreenLight()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DualBackground)
            .ambilightGlow(glow) { screenLight.value }
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(DualSurface)
                .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp),
        ) {
            Text(
                text = if (query.isEmpty()) placeholder else "$query▏",
                color = if (query.isEmpty()) DualMuted else Color.White,
                fontSize = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onCancel != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Cancel",
                color = accent,
                fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onCancel() }.padding(6.dp),
            )
        }
        if (showRecent && recent.isNotEmpty() && query.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(end = 6.dp)) {
                items(recent.take(12)) { term ->
                    Text(
                        text = term,
                        color = Color.White,
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(DualSurface)
                            .clickable { DualScreenSearchBridge.setQuery(term) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            KeyRows.forEachIndexed { rowIndex, row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    row.forEachIndexed { columnIndex, key ->
                        val highlighted = ui.controllerTyping && ui.row == rowIndex && ui.column == columnIndex
                        val wide = key == KEY_SPACE
                        val action = key == KEY_DONE
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(if (wide) 2.2f else 1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    when {
                                        action -> accent
                                        highlighted -> DualSurfaceRaised
                                        else -> DualSurface
                                    },
                                )
                                .then(if (highlighted) Modifier.border(2.dp, if (action) Color.White else accent, RoundedCornerShape(9.dp)) else Modifier)
                                .clickable { press(key) },
                        ) {
                            Text(
                                text = if (action) doneLabel else key,
                                color = if (action) Color.Black else Color.White,
                                fontSize = if (key.length > 1) 13.sp else 18.sp,
                                fontWeight = if (action) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (ui.controllerTyping) {
                "A type   X delete   Y space   Start results"
            } else {
                "D-pad is on the results · Start to type again"
            },
            color = DualFaint,
            fontSize = 11.sp,
            modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}
