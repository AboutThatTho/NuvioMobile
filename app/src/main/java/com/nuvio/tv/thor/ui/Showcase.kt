package com.nuvio.tv.thor.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage

/** The shared look of Nuvio TV Thor's own sections: a big hero for whatever is focused, and rows of artwork. */
object Look {
    val Ink = Color(0xFF0B0D12)
    val Card = Color(0xFF1A1D24)
    val Muted = Color(0xFFB4BAC4)
    val Gold = Color(0xFFF5C451)
    val Live = Color(0xFFE5484D)

    /** A pleasant colour for something with no artwork, always the same for the same name. */
    fun colorFor(name: String): Color {
        val palette = listOf(0xFF6D5BD0, 0xFF2E86DE, 0xFF0FB9B1, 0xFF20BF6B, 0xFFF7B731, 0xFFFA8231, 0xFFEB3B5A, 0xFFA55EEA, 0xFF3867D6, 0xFF8854D0)
        return Color(palette[Math.floorMod(name.lowercase().hashCode(), palette.size)])
    }

    fun parse(hex: String?): Color? = hex?.let { runCatching { Color(android.graphics.Color.parseColor(if (it.startsWith("#")) it else "#$it")) }.getOrNull() }
}

/**
 * A section: [backdrop] fills the top right behind the hero and fades into the page, [tint] colours the glow,
 * [header] is the title line, [hero] describes the focused item (and [heroSide] can sit on its right), and [rows]
 * scroll underneath.
 */
@Composable
fun Showcase(
    backdrop: String?,
    tint: Color,
    header: @Composable RowScope.() -> Unit,
    hero: @Composable ColumnScope.() -> Unit,
    heroSide: (@Composable BoxScope.() -> Unit)? = null,
    heroHeight: Dp = 236.dp,
    rows: LazyListScope.() -> Unit,
) {
    val glow by animateColorAsState(tint, tween(600), label = "glow")
    Box(Modifier.fillMaxSize().background(Look.Ink)) {
        Box(Modifier.fillMaxWidth().height(heroHeight + 120.dp).background(Brush.radialGradient(listOf(glow.copy(alpha = 0.38f), Color.Transparent), radius = 1400f)))
        Crossfade(targetState = backdrop, animationSpec = tween(450), label = "backdrop", modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(0.70f).height(heroHeight + 110.dp)) { url ->
            if (url != null) {
                Box(Modifier.fillMaxSize()) {
                    AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Look.Ink, 0.45f to Look.Ink.copy(alpha = 0.55f), 1f to Color.Transparent)))
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Look.Ink)))
                }
            }
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 36.dp, end = 36.dp, top = 18.dp), verticalAlignment = Alignment.CenterVertically, content = header)
            Box(Modifier.fillMaxWidth().height(heroHeight).padding(start = 36.dp, end = 36.dp, top = 8.dp)) {
                Column(Modifier.fillMaxHeight().widthIn(max = 560.dp), verticalArrangement = Arrangement.Center, content = hero)
                heroSide?.let { Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight(), contentAlignment = Alignment.Center, content = it) }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 48.dp)) { rows() }
        }
    }
}

/** A row: its name, an optional note, and its tiles side by side. */
fun LazyListScope.shelf(key: String, title: String, note: String? = null, tiles: LazyListScope.() -> Unit) {
    item(key = key) { ShelfRow(title, note, tiles) }
}

@Composable
fun ShelfRow(title: String, note: String? = null, tiles: LazyListScope.() -> Unit) {
    Column(Modifier.padding(bottom = 6.dp)) {
        Row(Modifier.padding(start = 36.dp), verticalAlignment = Alignment.Bottom) {
            Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            note?.let { Text("   $it", color = Look.Muted, fontSize = 13.sp) }
        }
        LazyRow(
            contentPadding = PaddingValues(start = 36.dp, end = 60.dp, top = 10.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top,
            content = tiles,
        )
    }
}

/** A focusable tile that lifts, glows and gets a white edge when focused. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Tile(
    width: Dp,
    height: Dp,
    glow: Color = Color.White,
    shape: RoundedCornerShape = RoundedCornerShape(12.dp),
    onFocus: () -> Unit = {},
    onFocusChange: (Boolean) -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), label = "tile")
    Box(
        Modifier
            .size(width, height)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (focused) Modifier.shadow(18.dp, shape, ambientColor = glow, spotColor = glow) else Modifier)
            .clip(shape)
            .background(Look.Card)
            .border(if (focused) 3.dp else 0.dp, if (focused) Color.White else Color.Transparent, shape)
            .onFocusChanged {
                if (focused != it.isFocused) {
                    focused = it.isFocused
                    onFocusChange(it.isFocused)
                    if (it.isFocused) onFocus()
                }
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) { content(focused) }
}

/** A 2:3 poster with a title under it. */
@Composable
fun PosterTile(
    image: String?,
    title: String,
    caption: String? = null,
    badge: (@Composable BoxScope.() -> Unit)? = null,
    width: Dp = 120.dp,
    glow: Color = Color.White,
    onFocus: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(width)) {
        Tile(width, width * 1.5f, glow = glow, onFocus = onFocus, onFocusChange = { focused = it }, onLongClick = onLongClick, onClick = onClick) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Look.colorFor(title).copy(alpha = 0.55f), Look.Card))), contentAlignment = Alignment.Center) {
                Text(title, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 4, modifier = Modifier.padding(10.dp))
            }
            image?.let { AsyncImage(model = it, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            badge?.invoke(this)
        }
        Spacer(Modifier.height(8.dp))
        Text(title, color = if (focused) Color.White else Color.White.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        caption?.let { Text(it, color = Look.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** A small rounded label: DUB, LIVE, ON AIR… */
@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier, textColor: Color = Look.Ink) {
    Text(
        text, color = textColor, fontSize = 10.sp, fontWeight = FontWeight.Black, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** The hero's big title. */
@Composable
fun HeroTitle(text: String, size: Int = 34) {
    Text(text, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = (size + 4).sp)
}

/** The hero's meta line: parts separated by dots, the first one optionally coloured. */
@Composable
fun MetaLine(parts: List<String>, lead: String? = null, leadColor: Color = Look.Gold) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        lead?.let {
            Text(it, color = leadColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (parts.isNotEmpty()) Spacer(Modifier.width(14.dp))
        }
        Text(parts.joinToString("   ·   "), color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The hero's description. */
@Composable
fun Blurb(text: String?, lines: Int = 3) {
    if (text.isNullOrBlank()) return
    Text(text, color = Color.White.copy(alpha = 0.78f), fontSize = 14.sp, lineHeight = 20.sp, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
}

/** A pill button for the header (Shuffle, Search, a day…). */
@Composable
fun Pill(label: String, on: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val bg = when { focused -> Color.White; on -> Color.White.copy(alpha = 0.18f); else -> Color.White.copy(alpha = 0.07f) }
    Text(
        label, color = if (focused) Look.Ink else Color.White, fontSize = 14.sp, fontWeight = if (on || focused) FontWeight.Bold else FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Square artwork for a station or channel: its logo on a colour of its own, or its initials. */
@Composable
fun BoxScope.LogoArt(logo: String?, name: String, padding: Dp = 16.dp) {
    val c = Look.colorFor(name)
    var loaded by remember(logo) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(c, c.copy(alpha = 0.45f), Look.Card))), contentAlignment = Alignment.Center) {
        if (!loaded) Text(initials(name), color = Color.White.copy(alpha = 0.6f), fontSize = 30.sp, fontWeight = FontWeight.Black)
    }
    if (!logo.isNullOrBlank()) {
        Box(Modifier.fillMaxSize().padding(padding).clip(RoundedCornerShape(12.dp)).background(if (loaded) Color.White.copy(alpha = 0.94f) else Color.Transparent)) {
            AsyncImage(
                model = logo, contentDescription = name, contentScale = ContentScale.Fit,
                onSuccess = { loaded = true }, onError = { loaded = false },
                modifier = Modifier.fillMaxSize().padding(8.dp),
            )
        }
    }
}

fun initials(name: String): String =
    name.split(' ', '-', '_', '.').filter { it.firstOrNull()?.isLetterOrDigit() == true }.take(2).joinToString("") { it.take(1) }.uppercase().ifBlank { "♪" }
