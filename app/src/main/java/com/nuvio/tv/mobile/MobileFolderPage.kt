package com.nuvio.tv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.ui.theme.NuvioPrimitives
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import kotlin.math.roundToInt

private val PICTURE = 170.dp

/**
 * A collection's page. Upright on a phone: its picture, and the page under it with Back and the title, which slides up
 * over the picture as you scroll and gives it back at the top (owner, Dec 29). Elsewhere it is only [content]. One layout
 * either way, so that turning the phone keeps the page as it was.
 */
@Composable
fun MobileFolderPage(title: String, imageUrl: String?, content: @Composable () -> Unit) {
    val upright = rememberIsMobileView()
    val picture = with(LocalDensity.current) { if (imageUrl.isNullOrBlank()) 0f else PICTURE.toPx() }
    var up by rememberSaveable { mutableFloatStateOf(0f) }
    val slides = remember(picture) {
        object : NestedScrollConnection {
            private fun move(by: Float): Offset {
                val before = up
                up = (up - by).coerceIn(0f, picture)
                return Offset(0f, before - up)
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource) = if (available.y < 0f) move(available.y) else Offset.Zero
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = if (available.y > 0f) move(available.y) else Offset.Zero
        }
    }
    Box(if (upright) Modifier.fillMaxSize().clipToBounds() else Modifier.fillMaxSize()) {
        if (upright && picture > 0f) Box(Modifier.fillMaxWidth().height(PICTURE).background(NuvioPrimitives.black), contentAlignment = Alignment.Center) {
            AsyncImage(model = imageUrl, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(NuvioTheme.spacing.xl))
        }
        Column(
            if (!upright) Modifier.fillMaxSize()
            else Modifier.fillMaxSize().offset { IntOffset(0, (picture - up).roundToInt()) }.background(NuvioTheme.colors.Page).nestedScroll(slides)
        ) {
            if (upright) Row(
                Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                MobileTitleBack()
                Text(
                    title, color = NuvioTheme.colors.TextPrimary, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.spokenHeading()
                )
            }
            Box(Modifier.weight(1f)) { content() }
        }
    }
}
