package com.nuvio.tv.ui.components

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.nuvio.tv.ui.util.contentLayoutDirection

private val MarqueeVelocity = 45.dp
internal const val MarqueeIterations = 3

/**
 * Single-line text that scrolls (marquees) horizontally while [focused] if the content overflows,
 * and otherwise ellipsizes.
 *
 * The layout direction is derived from the text's own content (via [contentLayoutDirection]), so RTL titles
 * marquee correctly even when the app's ambient layout direction is LTR, and vice versa.
 */
@Composable
fun FocusMarqueeText(
    text: String,
    focused: Boolean,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    fadeEnd: Boolean = false,
) = FocusMarqueeText(AnnotatedString(text), focused, style, modifier, color, textAlign, fadeEnd = fadeEnd)

/** The same for a text with pictures in it, [inlineContent]. */
@Composable
fun FocusMarqueeText(
    text: AnnotatedString,
    focused: Boolean,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
    /** While it scrolls, a text too long for its room fades out at its end instead of being cut there. */
    fadeEnd: Boolean = false,
) {
    val currentDirection = LocalLayoutDirection.current
    val textDirection = remember(text) { text.text.contentLayoutDirection() }
    val needsDirectionOverride = textDirection != currentDirection

    var room by remember { mutableIntStateOf(0) }
    var length by remember { mutableIntStateOf(0) }
    val textModifier = if (focused) {
        val fade = if (fadeEnd) Modifier.onSizeChanged { room = it.width }.textEndFade { length > room } else Modifier
        modifier.then(fade).basicMarquee(iterations = MarqueeIterations, velocity = MarqueeVelocity)
            .then(if (fadeEnd) Modifier.onSizeChanged { length = it.width } else Modifier)
    } else {
        modifier
    }
    val textOverflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis

    val content = @Composable {
        Text(
            text = text,
            modifier = textModifier,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = textOverflow,
            textAlign = textAlign,
            inlineContent = inlineContent,
        )
    }

    if (needsDirectionOverride) {
        CompositionLocalProvider(LocalLayoutDirection provides textDirection) {
            content()
        }
    } else {
        content()
    }
}
