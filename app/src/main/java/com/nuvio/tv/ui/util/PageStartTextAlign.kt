package com.nuvio.tv.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection

/**
 * Keeps a line that is wider than its words at the page's own start: an English title on an Arabic page stands at the
 * right, like the rest of the page. TextAlign.Start follows the words instead (see [contentTextDirection]).
 */
@Composable
fun pageStartTextAlign(): TextAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left
