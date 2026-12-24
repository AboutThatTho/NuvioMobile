package com.nuvio.tv.ui.screens.discover

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.core.discover.DiscoverWatch
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus

private const val OPEN_MS = 280

/**
 * The kind of title the page shows, as one button that slides out into the other kinds. Choosing one, Back and leaving
 * them close it again. While another page is showing ([on] false) the button only goes back to its own.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun DiscoverKindPicker(
    watch: DiscoverWatch,
    regional: Boolean,
    countryOn: Boolean,
    on: Boolean,
    button: Modifier,
    onWatch: (DiscoverWatch) -> Unit,
    onCountry: () -> Unit
) {
    var open by remember { mutableStateOf(false) }
    var inside by remember { mutableStateOf(false) }
    val word = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    // Null is Regional. Kept as they were while the row closes, so the words don't change under the eye.
    var others by remember { mutableStateOf(emptyList<DiscoverWatch?>()) }
    fun close() {
        word.tryRequestFocus()
        open = false
    }
    LaunchedEffect(on) { if (!on) open = false }
    LaunchedEffect(inside) { if (!inside) open = false }
    LaunchedEffect(open) { if (open) first.requestFocusAfterFrames() }
    BackHandler(enabled = open) { close() }

    Row(Modifier.onFocusChanged { inside = it.hasFocus }) {
        NuvioTab(
            text = stringResource(if (countryOn) R.string.discover_regional else watch.labelRes),
            selected = on,
            onClick = {
                when {
                    !on -> onWatch(watch)
                    open -> open = false
                    else -> {
                        others = (if (regional) DiscoverWatch.entries + null else DiscoverWatch.entries) - (if (countryOn) null else watch)
                        open = true
                    }
                }
            },
            // Room to grow into while focused, so it and the word beside it never overlap.
            modifier = Modifier.padding(end = NuvioTheme.spacing.md).then(button).focusRequester(word),
            restColor = Color.Transparent,
            trailing = {
                Icon(
                    if (open) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    null,
                    Modifier.size(NuvioTheme.spacing.lg)
                )
            }
        )
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(tween(OPEN_MS)) + expandHorizontally(tween(OPEN_MS)),
            exit = fadeOut(tween(OPEN_MS / 2)) + shrinkHorizontally(tween(OPEN_MS))
        ) {
            Row(Modifier.padding(end = NuvioTheme.spacing.sm), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                others.forEachIndexed { index, kind ->
                    DiscoverWord(
                        label = stringResource(kind?.labelRes ?: R.string.discover_regional),
                        onClick = {
                            close()
                            if (kind == null) onCountry() else onWatch(kind)
                        },
                        modifier = if (index == 0) Modifier.focusRequester(first) else Modifier
                    )
                }
            }
        }
    }
}
